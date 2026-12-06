"""Bind a local Build 100 review bundle without granting any release authority.

The bundle SHA-256 pins supplied JSON bytes. It does not authenticate the source
of the GitHub snapshots, reviewers, or logs inside the bundle. Any later use by
a protected release workflow requires independently authenticated custody.
"""

import argparse
from hashlib import sha256
import json
from pathlib import Path
import subprocess
from zipfile import BadZipFile

import novaos_build100_baseline as baseline
from novaos_build100_evidence import ArtifactEvidence, ArtifactPin, BRANCH, positive_int, verify_candidate_evidence
from novaos_build100_intake import LANES, git, is_sha, plan_intake, require, tree_entries
from novaos_build100_runtime import verify_runtime_evidence


REPO_ID = 1374324372
OWNER_ID = 16270479
OWNER_LOGIN = "traynor1987"
API = f"https://api.github.com/repos/{baseline.REPOSITORY}"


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
    exact_fields(entry, {"number", "snapshot", "review"}, f"{label} PR bundle")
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
    else:
        require(snapshot.get("state") == "open" and snapshot.get("merged") is False
                and base.get("sha") == parent, "Production PR must be open over the exact control parent on main")
    return account(snapshot.get("user"), f"{label} PR author")


def check_review(entry, label, head, excluded):
    review = entry["review"]
    number = entry["number"]
    require(isinstance(review, dict) and positive_int(review.get("id")) and review.get("state") == "APPROVED"
            and review.get("commit_id") == head and review.get("pull_request_url") == f"{API}/pulls/{number}"
            and isinstance(review.get("submitted_at"), str) and review["submitted_at"],
            f"Supplied {label} review must record approval of the exact PR head")
    reviewer_id, reviewer_login = account(review.get("user"), f"{label} reviewer")
    require(all(reviewer_id != author_id and reviewer_login != author_login for author_id, author_login in excluded),
            f"Supplied {label} reviewer must be separate from both PR authors and the release owner")
    return {"pr": number, "review": review["id"], "commit": head, "reviewer_id": reviewer_id,
            "reviewer_login": review["user"]["login"]}


def check_pull_requests(pull_requests, plan):
    exact_fields(pull_requests, {"control", "production"}, "pull request")
    parent = plan["control_parent"]
    heads = {"control": plan["control_head"], "production": plan["candidate"]}
    excluded = {(OWNER_ID, OWNER_LOGIN)}
    excluded.update(check_pr(pull_requests[label], label, head, parent) for label, head in heads.items())
    require(pull_requests["control"]["number"] != pull_requests["production"]["number"],
            "Control and production PRs must be distinct")
    witnesses = {label: check_review(pull_requests[label], label, head, excluded) for label, head in heads.items()}
    require(witnesses["control"]["review"] != witnesses["production"]["review"],
            "Control and production review receipts must be distinct")
    return witnesses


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


def check_authority(repo, authority, bundle_sha256, plan, witnesses):
    exact_fields(authority, {"schema", "bundle_sha256", "control", "production", "ci_pins"}, "review authority")
    require(type(authority["schema"]) is int and authority["schema"] == 1
            and authority["bundle_sha256"] == bundle_sha256, "Independent review authority does not pin this bundle")
    require(canonical_json(authority["ci_pins"]) == canonical_json(plan["evidence_identities"]),
            "Independent review authority does not pin the exact CI evidence")
    for label, tree in (("control", plan["control_tree"]), ("production", plan["candidate_tree"])):
        witness = witnesses[label]
        expected = {"pr": witness["pr"], "head": witness["commit"], "tree": tree,
                    "review": witness["review"], "reviewer_id": witness["reviewer_id"]}
        if label == "control":
            expected["controls_sha256"] = controls_digest(repo, tree, plan["control_paths"])
        require(canonical_json(authority[label]) == canonical_json(expected),
                f"Trusted review authority differs from the exact {label} reviewer or control bytes")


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


def verify_admission(repo, bundle, bundle_sha256, tools, review_authority, review_authority_sha256):
    """Validate exact local inputs and return an offline review result."""
    require(bundle.resolve() != review_authority.resolve() and bundle_sha256 != review_authority_sha256,
            "Review authority requires its own file and separately pinned digest")
    record = load_pinned_json(bundle, bundle_sha256, "review bundle")
    authority = load_pinned_json(review_authority, review_authority_sha256, "review authority")
    exact_fields(record, {"schema", "intake", "pull_requests", "ci", "baseline"}, "admission bundle")
    require(type(record["schema"]) is int and record["schema"] == 1, "Unsupported admission bundle schema")

    plan = plan_intake(repo, record["intake"])
    witnesses = check_pull_requests(record["pull_requests"], plan)
    check_authority(repo, authority, bundle_sha256, plan, witnesses)
    evidence = check_ci(repo, local_directory(bundle.parent / "archives"), record["ci"], plan)
    verified_baseline = check_baseline(local_directory(bundle.parent / "baseline"), tools, record["baseline"])
    return {"decision": "offline_admission_review_only", "bundle_sha256": bundle_sha256,
            "review_authority_sha256": review_authority_sha256, "intake": plan,
            "supplied_review_witnesses": witnesses, "ci": evidence, "baseline": verified_baseline,
            "review_custody": "independent_authentication_still_required",
            "release_authority": "separate_owner_authorization_required"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repository", type=Path, default=Path.cwd())
    parser.add_argument("--bundle", type=Path, required=True)
    parser.add_argument("--bundle-sha256", required=True)
    parser.add_argument("--android-tools", type=Path, required=True)
    parser.add_argument("--review-authority", type=Path, required=True)
    parser.add_argument("--review-authority-sha256", required=True)
    args = parser.parse_args()
    try:
        result = verify_admission(args.repository, args.bundle, args.bundle_sha256, args.android_tools,
                                  args.review_authority, args.review_authority_sha256)
    except (ValueError, OSError, KeyError, TypeError, AttributeError, BadZipFile, subprocess.CalledProcessError) as error:
        parser.error(str(error))
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
