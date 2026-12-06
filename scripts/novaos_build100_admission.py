"""Check a frozen Build 100 manual-audit packet against supplied observations.

There is no network or trusted collector here. Digests pin the supplied bytes.
A successful offline result authenticates neither the observations nor the
original reviewer and grants no release authority.
"""

import argparse
from hashlib import sha256
import json
from pathlib import Path
import subprocess
from zipfile import BadZipFile

import novaos_build100_baseline as baseline
import novaos_build100_manual_audit as manual_audit
from novaos_build100_chain import plan_chain
from novaos_build100_evidence import ArtifactEvidence, ArtifactPin, BRANCH, positive_int, verify_candidate_evidence
from novaos_build100_intake import LANES, git, is_sha, plan_intake, require, tree_entries
from novaos_build100_runtime import verify_runtime_evidence


REPO_ID = 1374324372
OWNER_ID = 16270479
OWNER_LOGIN = "traynor1987"
API = f"https://api.github.com/repos/{baseline.REPOSITORY}"
WORKFLOW = ".github/workflows/novaos-build100-protected.yml"
MAIN_REF = "refs/heads/main"
OWNER = (OWNER_ID, OWNER_LOGIN)
CONTROL_PINS = ("controls_receipt_sha256", "controls_task_sha256")
REHEARSAL_PINS = CONTROL_PINS + ("candidate_receipt_sha256", "candidate_task_sha256", "ci_bundle_sha256")


def exact_fields(value, fields, label):
    require(isinstance(value, dict) and value.keys() == fields, f"Unexpected {label} fields")


def unique_object(pairs):
    value = dict(pairs)
    require(len(value) == len(pairs), "Duplicate JSON object key in review bundle")
    return value


def canonical_json(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":")).encode("utf-8")


def load_pinned_json(path, checksum, label):
    require(is_sha(checksum, 64) and path.is_file() and not path.is_symlink(),
            f"Expected a local {label} JSON file and its pinned SHA-256")
    contents = path.read_bytes()
    require(sha256(contents).hexdigest() == checksum, f"{label.capitalize()} SHA-256 differs from its pin")
    return json.loads(contents, object_pairs_hook=unique_object)


def check_ref(ref, expected):
    repo = ref.get("repo") if isinstance(ref, dict) else None
    return (isinstance(repo, dict) and repo.get("id") == REPO_ID
            and repo.get("full_name") == baseline.REPOSITORY and ref.get("ref") == expected)


def account(record, label):
    require(isinstance(record, dict) and positive_int(record.get("id"))
            and isinstance(record.get("login"), str) and record["login"]
            and record["login"] == record["login"].strip()
            and record.get("type") == "User", f"Missing user account in supplied {label}")
    return record["id"], record["login"].casefold()


def check_pr(entry, label, head, parent):
    exact_fields(entry, {"number", "snapshot"}, f"{label} PR observation")
    number = entry["number"]
    snapshot = entry["snapshot"]
    require(positive_int(number) and isinstance(snapshot, dict) and snapshot.get("number") == number
            and snapshot.get("url") == f"{API}/pulls/{number}", f"Wrong supplied {label} PR identity")
    head_ref, base = snapshot.get("head"), snapshot.get("base")
    require(isinstance(head_ref, dict), f"Missing supplied {label} PR head")
    expected_branch = BRANCH if label == "production" else head_ref.get("ref")
    require(isinstance(expected_branch, str) and expected_branch and expected_branch != "main"
            and check_ref(head_ref, expected_branch) and check_ref(base, "main") and head_ref.get("sha") == head,
            f"{label.capitalize()} PR must bind the exact reviewed head and target same-repository main")
    if label == "control":
        require(snapshot.get("state") == "closed" and snapshot.get("merged") is True
                and snapshot.get("merge_commit_sha") == parent, "Wrong reviewed control PR merge on main")
        require(account(snapshot.get("merged_by"), "controls merge actor") == OWNER,
                "Controls merge observation does not identify the exact owner account")
    else:
        require(snapshot.get("state") == "open" and snapshot.get("merged") is False
                and base.get("sha") == parent, "Production PR must be open over the exact control parent on main")
    return account(snapshot.get("user"), f"{label} PR author")


def check_pull_requests(pull_requests, plan):
    exact_fields(pull_requests, {"control", "production"}, "pull request observations")
    parent = plan["control_parent"]
    heads = {"control": plan["control_head"], "production": plan["candidate"]}
    authors = {label: check_pr(pull_requests[label], label, head, parent)[0] for label, head in heads.items()}
    require(pull_requests["control"]["number"] != pull_requests["production"]["number"],
            "Control and production PRs must be distinct")
    return {label: f"github:{user_id}" for label, user_id in authors.items()}


def acceptance_message(mode, pins):
    """Return the exact owner message; it contains no SHA of its own commit."""
    if mode == "controls":
        subject = "Accept NovaOS Build 100 controls audit"
        fields = CONTROL_PINS
    else:
        require(mode == "rehearsal", "Unknown Build 100 owner action")
        subject = "Accept NovaOS Build 100 rehearsal audit [novaos-build100-rehearsal-authorization]"
        fields = REHEARSAL_PINS
    exact_fields(pins, set(fields), f"{mode} audit acceptance pins")
    require(all(is_sha(value, 64) for value in pins.values()), "Invalid owner acceptance digest")
    trailers = "\n".join(f"NovaOS-Build100-{key.replace('_', '-')}: {pins[key]}" for key in fields)
    return f"{subject}\n\n{trailers}"


def check_acceptance_commit(repo, commit, mode, pins):
    expected = acceptance_message(mode, pins)
    message = git(repo, "show", "-s", "--format=%B", commit).decode("utf-8").rstrip("\n")
    require(message == expected, f"Exact {mode} owner acceptance message does not match the audit pins")
    return expected


def check_owner_observations(repo, observed, plan, intake, pins):
    # Local snapshots model the Build 99 predicates. A hosted implementation
    # must establish their provenance separately and recheck before signer use.
    exact_fields(observed, {"pin", "current_run_id", "event", "run", "main_ref"}, "rehearsal observations")
    pin = observed["pin"]
    exact_fields(pin, {"commit", "tree"}, "rehearsal marker pin")
    require(all(is_sha(value) for value in pin.values()), "Invalid rehearsal marker pin")
    head = pin["commit"]
    plan_chain(repo, intake, {"rehearsal": pin})

    event, run, live = observed["event"], observed["run"], observed["main_ref"]
    require(all(isinstance(value, dict) for value in (event, run, live)), "Missing owner event or run snapshot")
    event_head = event.get("head_commit")
    require(event.get("ref") == MAIN_REF and event.get("before") == plan["control_parent"]
            and event.get("after") == head and event.get("created") is False and event.get("forced") is False
            and isinstance(event_head, dict) and event_head.get("id") == head
            and account(event.get("sender"), "rehearsal event sender") == OWNER,
            "Rehearsal event differs from the exact non-forced owner push")
    live_object = live.get("object")
    require(live.get("ref") == MAIN_REF and isinstance(live_object, dict)
            and live_object.get("type") == "commit" and live_object.get("sha") == head,
            "Observed main moved after the rehearsal marker")
    run_repo = run.get("repository")
    require(positive_int(observed["current_run_id"]) and run.get("id") == observed["current_run_id"]
            and isinstance(run_repo, dict) and run_repo.get("id") == REPO_ID
            and run_repo.get("full_name") == baseline.REPOSITORY
            and run.get("head_sha") == head and run.get("head_branch") == "main" and run.get("event") == "push"
            and type(run.get("run_attempt")) is int and run["run_attempt"] == 1
            and run.get("path") in (WORKFLOW, f"{WORKFLOW}@{MAIN_REF}")
            and account(run.get("actor"), "rehearsal run actor") == OWNER
            and account(run.get("triggering_actor"), "rehearsal triggering actor") == OWNER,
            "Rehearsal run differs from the exact first-attempt owner workflow")
    check_acceptance_commit(repo, plan["control_parent"], "controls", {key: pins[key] for key in CONTROL_PINS})
    message = check_acceptance_commit(repo, head, "rehearsal", pins)
    require(isinstance(event_head.get("message"), str) and event_head["message"].rstrip("\n") == message,
            "Rehearsal event message differs from the owner acceptance commit")


def controls_digest(repo, control_tree, paths):
    """Hash sorted canonical path, Git mode, and raw blob SHA-256 records."""
    entries = tree_entries(repo, control_tree)
    records = []
    for path in sorted(paths):
        require(path in entries, f"Missing reviewed control blob {path}")
        mode, kind, identity = entries[path].split()
        require(mode == "100644" and kind == "blob" and is_sha(identity), f"Invalid reviewed control blob {path}")
        content = git(repo, "cat-file", "blob", identity)
        records.append({"path": path, "mode": mode, "sha256": sha256(content).hexdigest()})
    return sha256(canonical_json(records)).hexdigest()


def local_directory(folder):
    require(folder.is_dir() and not folder.is_symlink(), f"Expected a local directory at {folder.name}")
    return folder


def archive_evidence(folder, evidence_pin, record, lane):
    exact_fields(record, {"run", "job", "artifact", "upload_log"}, f"{lane} CI bundle")
    require(all(isinstance(record[key], dict) for key in ("run", "job", "artifact"))
            and isinstance(record["upload_log"], str), f"Invalid {lane} GitHub CI snapshots")
    pin = ArtifactPin(*(evidence_pin[key] for key in ("run", "attempt", "job", "artifact", "sha256")))
    archive = folder / f"{pin.sha256}.zip"
    size = record["artifact"].get("size_in_bytes")
    require(archive.is_file() and not archive.is_symlink() and positive_int(size) and archive.stat().st_size == size,
            f"Missing or wrong-sized local {lane} archive")
    return ArtifactEvidence(pin, record["run"], record["job"], record["artifact"], record["upload_log"], archive.read_bytes())


def check_ci(repo, folder, ci, plan):
    job_fields = {"prerequisite_job_id", "effective_debug_job_id"}
    snapshot_fields = {"latest_full", "effective_jobs"}
    log_fields = {"prerequisite_log", "effective_debug_upload_log"}
    exact_fields(ci, set(LANES) | job_fields | snapshot_fields | log_fields, "CI evidence")
    require(all(positive_int(ci[key]) for key in job_fields)
            and len({plan["evidence_identities"]["full"]["job"], *(ci[key] for key in job_fields)}) == 3
            and all(isinstance(ci[key], dict) for key in snapshot_fields)
            and all(isinstance(ci[key], str) for key in log_fields), "Invalid effective full CI snapshots or logs")
    lanes = {lane: archive_evidence(folder, plan["evidence_identities"][lane], ci[lane], lane) for lane in LANES}
    source, tree = plan["candidate"], plan["candidate_tree"]
    provenance = verify_candidate_evidence(source, tree, **lanes,
                                           **{key: ci[key] for key in job_fields | snapshot_fields | log_fields})
    full = lanes["full"]
    runtime = verify_runtime_evidence(repo, full.archive, source, tree, full.pin.sha256)
    return {"provenance": provenance, "raw_runtime": runtime}


def check_baseline(folder, tools, record):
    exact_fields(record, {"release", "tag_ref", "candidate_tag_refs"}, "Build 99 baseline")
    refs = record["candidate_tag_refs"]
    require(isinstance(refs, list) and all(isinstance(ref, dict) and isinstance(ref.get("ref"), str)
            and ref["ref"].startswith(f"refs/tags/{baseline.CANDIDATE_TAG}")
            and ref["ref"] != f"refs/tags/{baseline.CANDIDATE_TAG}" for ref in refs),
            "Supplied Build 100 tag snapshot must show the exact release tag is unused")
    require(all(isinstance(record[key], dict) for key in ("release", "tag_ref")), "Invalid Build 99 release snapshots")
    baseline.verify_baseline_release(record["release"], record["tag_ref"])
    digest = baseline.verify_baseline_assets(folder, tools)
    baseline.updater_identity({"tag": baseline.CANDIDATE_TAG, "version_code": baseline.CANDIDATE_CODE,
                               "baseline_code": baseline.BASELINE_CODE, "baseline_sha256": digest})
    return {"tag": baseline.BASELINE_TAG, "sha256": digest, "proposed_tag": baseline.CANDIDATE_TAG}


def verify_admission(repo, bundle, bundle_sha256, tools, owner_observations, observations_sha256):
    """Check a local manual review packet. Matching snapshots grant no authority."""
    require(bundle.resolve() != owner_observations.resolve() and bundle_sha256 != observations_sha256,
            "Owner observations require their own file and separately pinned digest")
    record = load_pinned_json(bundle, bundle_sha256, "review bundle")
    observed = load_pinned_json(owner_observations, observations_sha256, "owner observations")
    exact_fields(record, {"schema", "intake", "ci", "baseline"}, "admission bundle")
    exact_fields(observed, {"schema", "bundle_sha256", "pull_requests", "rehearsal"}, "owner observations")
    require(type(record["schema"]) is int and record["schema"] == 2 and type(observed["schema"]) is int
            and observed["schema"] == 2 and observed["bundle_sha256"] == bundle_sha256,
            "Owner observations do not bind this manual audit bundle schema and digest")

    plan = plan_intake(repo, record["intake"])
    author_ids = check_pull_requests(observed["pull_requests"], plan)
    ci_sha = sha256(manual_audit.canonical_json(record["ci"])).hexdigest()
    digest = controls_digest(repo, plan["control_tree"], plan["control_paths"])
    audit_pins = manual_audit.check_manual_audits(repo, local_directory(bundle.parent / "audit"),
                                                 plan, author_ids, ci_sha, digest)
    check_owner_observations(repo, observed["rehearsal"], plan, record["intake"],
                             {**audit_pins, "ci_bundle_sha256": ci_sha})
    evidence = check_ci(repo, local_directory(bundle.parent / "archives"), record["ci"], plan)
    verified_baseline = check_baseline(local_directory(bundle.parent / "baseline"), tools, record["baseline"])
    return {"decision": "offline_admission_review_only", "bundle_sha256": bundle_sha256,
            "owner_observations_sha256": observations_sha256, "intake": plan,
            "review_pins": audit_pins, "ci": evidence, "baseline": verified_baseline,
            "review_custody": "owner_observations_and_original_task_still_require_verification",
            "reviewer_origin": "unverified", "release_authority": "none"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repository", type=Path, default=Path.cwd())
    parser.add_argument("--bundle", type=Path, required=True)
    parser.add_argument("--bundle-sha256", required=True)
    parser.add_argument("--android-tools", type=Path, required=True)
    parser.add_argument("--owner-observations", type=Path, required=True)
    parser.add_argument("--owner-observations-sha256", required=True)
    args = parser.parse_args()
    try:
        result = verify_admission(args.repository, args.bundle, args.bundle_sha256, args.android_tools,
                                  args.owner_observations, args.owner_observations_sha256)
    except (ValueError, OSError, KeyError, TypeError, AttributeError, BadZipFile, subprocess.CalledProcessError) as error:
        parser.error(str(error))
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
