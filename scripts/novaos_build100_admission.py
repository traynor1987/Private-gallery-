"""Check a frozen Build 100 manual-audit packet against supplied observations.

There is no network or trusted collector here. Digests pin the supplied bytes.
A successful offline result authenticates neither the observations nor the
original reviewer and grants no release authority.
"""

import argparse
from datetime import datetime, timezone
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
from novaos_build100_manual_audit import timestamp
from novaos_build100_runtime import verify_runtime_evidence


REPO_ID = 1374324372
OWNER_ID = 16270479
OWNER_LOGIN = "traynor1987"
API = f"https://api.github.com/repos/{baseline.REPOSITORY}"
WORKFLOW = ".github/workflows/novaos-build100-protected.yml"
MAIN_REF = "refs/heads/main"
OWNER = (OWNER_ID, OWNER_LOGIN)
CONTROL_PR = {"id": 5674076350, "number": 92, "head_ref": "review/novaos-build100-safeguards"}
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


def same_repository(repo):
    return isinstance(repo, dict) and repo.get("id") == REPO_ID and repo.get("full_name") == baseline.REPOSITORY


def check_ref(ref, expected):
    return isinstance(ref, dict) and same_repository(ref.get("repo")) and ref.get("ref") == expected


def account(record, label):
    require(isinstance(record, dict) and positive_int(record.get("id"))
            and isinstance(record.get("login"), str) and record["login"]
            and record["login"] == record["login"].strip()
            and record.get("type") == "User"
            and record.get("url") == f"https://api.github.com/users/{record['login']}",
            f"Missing GitHub user account in supplied {label}")
    return record["id"], record["login"].casefold()


def check_pr(entry, label, head, parent, stable_main, observed_at):
    exact_fields(entry, {"number", "snapshot"}, f"{label} PR observation")
    number = entry["number"]
    snapshot = entry["snapshot"]
    require(positive_int(number) and isinstance(snapshot, dict) and positive_int(snapshot.get("id"))
            and positive_int(snapshot.get("number")) and snapshot["number"] == number
            and snapshot.get("url") == f"{API}/pulls/{number}",
            f"Wrong supplied {label} PR identity")
    head_ref, base = snapshot.get("head"), snapshot.get("base")
    branch = CONTROL_PR["head_ref"] if label == "control" else BRANCH
    require(check_ref(head_ref, branch) and check_ref(base, "main") and head_ref.get("sha") == head,
            f"{label.capitalize()} PR must bind the exact reviewed head and target same-repository main")
    identity = {"id": snapshot["id"], "number": number, "head_ref": branch}
    created = timestamp(snapshot.get("created_at"), f"{label} PR creation")
    updated = timestamp(snapshot.get("updated_at"), f"{label} PR update")
    require(created <= updated <= observed_at and type(snapshot.get("draft")) is bool,
            f"Inconsistent time or draft state in supplied {label} PR")
    if label == "control":
        require(identity == CONTROL_PR, "Wrong reviewed controls PR identity")
        merged_at = timestamp(snapshot.get("merged_at"), "controls PR merge")
        closed_at = timestamp(snapshot.get("closed_at"), "controls PR closure")
        require(snapshot.get("state") == "closed" and snapshot.get("merged") is True
                and snapshot["draft"] is False and snapshot.get("merge_commit_sha") == parent
                and base.get("sha") == stable_main and created <= merged_at <= closed_at <= updated,
                "Wrong reviewed control PR merge on main")
        require(account(snapshot.get("merged_by"), "controls merge actor") == OWNER,
                "Controls merge observation does not identify the exact owner account")
    else:
        require(snapshot.get("state") == "open" and snapshot.get("merged") is False
                and {"closed_at", "merged_at", "merged_by"} <= snapshot.keys()
                and all(snapshot[key] is None for key in ("closed_at", "merged_at", "merged_by"))
                and base.get("sha") == parent, "Production PR must be open over the exact control parent on main")
    author_id, author_login = account(snapshot.get("user"), f"{label} PR author")
    return {"identity": identity, "author_id": f"github:{author_id}", "author_login": author_login,
            "draft": snapshot["draft"], "created_at": created, "closed_at": snapshot["closed_at"],
            "merged_at": merged_at if label == "control" else None, "updated_at": updated}


def check_pull_requests(pull_requests, plan, observed_at):
    exact_fields(pull_requests, {"control", "production"}, "pull request observations")
    parent = plan["control_parent"]
    heads = {"control": plan["control_head"], "production": plan["candidate"]}
    prs = {label: check_pr(pull_requests[label], label, head, parent, plan["stable_main"], observed_at)
           for label, head in heads.items()}
    require(all(prs["control"]["identity"][key] != prs["production"]["identity"][key] for key in ("id", "number")),
            "Control and production PRs must be distinct")
    return prs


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


def check_capture(snapshot, invocation, plan, now):
    exact_fields(snapshot, {"observed_at", "pull_requests", "run", "main_ref"}, "GitHub observation capture")
    captured = timestamp(snapshot["observed_at"], "observation capture")
    run, live = snapshot["run"], snapshot["main_ref"]
    require(isinstance(run, dict) and isinstance(live, dict), "Missing owner run or main ref snapshot")
    head = invocation["pin"]["commit"]
    live_object = live.get("object")
    require(live.get("ref") == MAIN_REF and live.get("url") == f"{API}/git/refs/heads/main"
            and isinstance(live_object, dict) and live_object.get("type") == "commit"
            and live_object.get("sha") == head and live_object.get("url") == f"{API}/git/commits/{head}",
            "Observed main moved after the rehearsal marker")
    run_id = invocation["current_run_id"]
    commit = run.get("head_commit")
    require(positive_int(run_id) and run.get("id") == run_id and run.get("url") == f"{API}/actions/runs/{run_id}"
            and same_repository(run.get("repository")) and same_repository(run.get("head_repository"))
            and run.get("head_sha") == head and run.get("head_branch") == "main" and run.get("event") == "push"
            and isinstance(commit, dict) and commit.get("id") == head and commit.get("tree_id") == invocation["pin"]["tree"]
            and positive_int(run.get("workflow_id")) and run.get("status") == "in_progress"
            and "conclusion" in run and run["conclusion"] is None
            and type(run.get("run_attempt")) is int and run["run_attempt"] == 1
            and run.get("path") in (WORKFLOW, f"{WORKFLOW}@{MAIN_REF}")
            and account(run.get("actor"), "rehearsal run actor") == OWNER
            and account(run.get("triggering_actor"), "rehearsal triggering actor") == OWNER,
            "Rehearsal run differs from the exact first-attempt owner workflow")
    created = timestamp(run.get("created_at"), "rehearsal run creation")
    started = timestamp(run.get("run_started_at"), "rehearsal run start")
    updated = timestamp(run.get("updated_at"), "rehearsal run update")
    require(created <= started <= updated <= captured <= now, "Owner observations fall outside the current run window")
    identity = {"created_at": created, "started_at": started, "workflow_id": run["workflow_id"], "path": run["path"]}
    return {"captured_at": captured, "run_identity": identity,
            "run_updated_at": updated, "pull_requests": check_pull_requests(snapshot["pull_requests"], plan, captured)}


def check_owner_captures(observed, plan):
    # These captures are supplied data. A future hosted collector must perform
    # the observations within the current invocation and recheck at signer use.
    invocation = observed["rehearsal"]
    exact_fields(invocation, {"pin", "current_run_id", "event"}, "rehearsal invocation")
    pin = invocation["pin"]
    exact_fields(pin, {"commit", "tree"}, "rehearsal marker pin")
    require(all(is_sha(value) for value in pin.values()), "Invalid rehearsal marker pin")
    now = datetime.now(timezone.utc)
    initial = check_capture(observed["initial"], invocation, plan, now)
    recheck = check_capture(observed["recheck"], invocation, plan, now)
    require(initial["captured_at"] < recheck["captured_at"] and initial["run_identity"] == recheck["run_identity"]
            and initial["run_updated_at"] <= recheck["run_updated_at"],
            "Owner recheck must follow the initial capture for the same current run")
    require(initial["pull_requests"] == recheck["pull_requests"],
            "Pull request observations moved between initial capture and owner recheck")
    return recheck


def check_owner_observations(repo, invocation, plan, intake, pins):
    pin = invocation["pin"]
    head = pin["commit"]
    plan_chain(repo, intake, {"rehearsal": pin})
    event = invocation["event"]
    require(isinstance(event, dict), "Missing rehearsal push event snapshot")
    event_head = event.get("head_commit")
    require(same_repository(event.get("repository")) and event.get("ref") == MAIN_REF
            and event.get("before") == plan["control_parent"] and event.get("after") == head
            and event.get("created") is False and event.get("forced") is False and event.get("deleted") is False
            and isinstance(event_head, dict) and event_head.get("id") == head
            and account(event.get("sender"), "rehearsal event sender") == OWNER,
            "Rehearsal event differs from the exact non-forced owner push")
    check_acceptance_commit(repo, plan["control_parent"], "controls", {key: pins[key] for key in CONTROL_PINS})
    message = check_acceptance_commit(repo, head, "rehearsal", pins)
    require(isinstance(event_head.get("message"), str) and event_head["message"].rstrip("\n") == message,
            "Rehearsal event message differs from the owner acceptance commit")


def commit_timestamp(repo, commit):
    seconds = int(git(repo, "show", "-s", "--format=%ct", commit))
    return datetime.fromtimestamp(seconds, timezone.utc)


def check_review_chronology(repo, plan, invocation, capture, completed):
    controls_head = commit_timestamp(repo, plan["control_head"])
    control_acceptance = commit_timestamp(repo, plan["control_parent"])
    controls_merged = capture["pull_requests"]["control"]["merged_at"]
    production_created = capture["pull_requests"]["production"]["created_at"]
    marker = commit_timestamp(repo, invocation["pin"]["commit"])
    # Git committer times have second precision. An acceptance message contains
    # the completed task digest, so a task and commit may share that second.
    require(controls_head <= completed["controls"]
            and completed["controls"].replace(microsecond=0) <= control_acceptance <= controls_merged <= production_created,
            "Controls audit and authenticated merge must precede the production PR opening")
    require(completed["candidate"].replace(microsecond=0) <= marker <= capture["run_identity"]["created_at"],
            "Candidate audit must precede the rehearsal marker and current run")
    return production_created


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


def check_ci_chronology(ci, debug, production_created, audit_completed):
    captured = timestamp(ci["run_inventory"]["captured_at"], "candidate CI inventory capture")
    selected = (("focused", ci["latest_focused"], ci["latest_focused"].get("updated_at")),
                ("full", ci["latest_full"], ci["latest_full"].get("updated_at")),
                ("debug", debug.run, debug.job.get("completed_at")))
    for lane, run, terminal in selected:
        created = timestamp(run.get("created_at"), f"selected {lane} CI run creation")
        started = timestamp(run.get("run_started_at"), f"selected {lane} CI attempt start")
        completed = timestamp(terminal, f"selected {lane} CI completion")
        require(production_created <= created <= started <= completed <= captured,
                f"Selected {lane} CI must run after the production PR opens and finish before inventory capture")
    require(captured <= audit_completed, "Candidate audit must follow the selected successful CI inventory capture")


def check_ci(repo, folder, ci, plan, production_created, audit_completed):
    job_fields = {"prerequisite_job_id", "effective_debug_job_id"}
    snapshot_fields = {"latest_focused", "latest_full", "effective_jobs", "attempt_history", "run_inventory",
                       "focused_artifact_inventory"}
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
    check_ci_chronology(ci, lanes["debug"], production_created, audit_completed)
    full = lanes["full"]
    runtime = verify_runtime_evidence(repo, full.archive, source, tree, full.pin.sha256)
    return {"provenance": provenance, "raw_runtime": runtime}


def check_baseline(folder, tools, record, observed):
    exact_fields(record, {"latest_release", "baseline_tag_ref", "candidate_tag_ref"}, "Build 99 baseline")
    baseline.verify_release_observations(record["latest_release"], record["baseline_tag_ref"], record["candidate_tag_ref"])
    initial_at = timestamp(observed["initial"]["observed_at"], "initial owner capture")
    recheck_at = timestamp(observed["recheck"]["observed_at"], "recheck owner capture")
    for key, label in (("latest_release", "Latest stable release"), ("baseline_tag_ref", "Build 99 tag"),
                       ("candidate_tag_ref", "Build 100 tag")):
        observed_at = timestamp(record[key]["observed_at"], label)
        require(initial_at <= observed_at <= recheck_at, f"{label} observation must fall within the owner capture window")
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
    exact_fields(observed, {"schema", "bundle_sha256", "initial", "recheck", "rehearsal"}, "owner observations")
    require(type(record["schema"]) is int and record["schema"] == 6 and type(observed["schema"]) is int
            and observed["schema"] == 6 and observed["bundle_sha256"] == bundle_sha256,
            "Owner observations do not bind this manual audit bundle schema and digest")

    plan = plan_intake(repo, record["intake"])
    capture = check_owner_captures(observed, plan)
    prs = capture["pull_requests"]
    author_ids = {label: pr["author_id"] for label, pr in prs.items()}
    pr_identities = {label: pr["identity"] for label, pr in prs.items()}
    ci_sha = sha256(manual_audit.canonical_json(record["ci"])).hexdigest()
    digest = controls_digest(repo, plan["control_tree"], plan["control_paths"])
    audit_pins, completed = manual_audit.check_manual_audits(repo, local_directory(bundle.parent / "audit"),
                                                            plan, author_ids, pr_identities, ci_sha, digest)
    check_owner_observations(repo, observed["rehearsal"], plan, record["intake"],
                             {**audit_pins, "ci_bundle_sha256": ci_sha})
    production_created = check_review_chronology(repo, plan, observed["rehearsal"], capture, completed)
    evidence = check_ci(repo, local_directory(bundle.parent / "archives"), record["ci"], plan,
                        production_created, completed["candidate"])
    verified_baseline = check_baseline(local_directory(bundle.parent / "baseline"), tools, record["baseline"], observed)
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
