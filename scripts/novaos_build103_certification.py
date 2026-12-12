"""Generate or verify Build 103 unsigned evidence and its published Build 102 baseline.

This read-only intake sub-gate issues no rehearsal, signer or publication authority.
The future protected caller must supply its own approved exact source and evidence pins.
"""

import argparse
from functools import partial
from hashlib import sha256
import os
from pathlib import Path
import sys

from collect_novaos_security_shards import (
    BUILD103_PREVIEW_ARTIFACT, BUILD103_PREVIEW_BRANCH, BUILD103_PREVIEW_SHOTS, BUILD103_PREVIEW_STEPS,
    BUILD103_PREVIEW_UPLOAD, BUILD103_PREVIEW_WORKFLOW, owner_run, read_preview,
)
from collect_novaos_whats_up_pr_first import GitHub
from novaos_build100_admission import canonical_json
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import commit_tree, git, is_sha, require
from novaos_build101_admission import AGGREGATE_JOB, AGGREGATE_STEPS, check_shards, object_fields, verified_payload
from novaos_build103_debug_upgrade import PREVIEW_PIN, SOURCE, TREE
from novaos_build103_receipts import RECEIPT, artifact, latest_job, paged_items, parse, verified_run
from novaos_build103_release_assets import PUBLISHED_RELEASE, PUBLISHED_SHA256, PUBLISHED_SOURCE, TAG, published_release
from novaos_build102_scope import MANIFEST as PREVIOUS_MANIFEST
from novaos_release_dispatch import owner
from novaos_security_shard_evidence import BUILD103_BRANCH, WORKFLOW_PATH

MANIFEST = PREVIOUS_MANIFEST.with_name("build103-protected-scope.json")
PIN_FIELDS = {"workflow_id", "workflow_sha256", "run", "attempt", "job", "id", "sha256"}
AGGREGATE_ARTIFACT = "novaos-security-aggregate-attempt-{attempt}"
AGGREGATE_UPLOAD = "Retain aggregate evidence"


def load_plan(raw, expected_sha256, source, tree):
    plan = verified_payload(raw, expected_sha256, 32 << 10, "Build 103 certification evidence plan")
    object_fields(plan, {"schema", "source", "tree", "scope_sha256", "focused", "security_shards"}, "Build 103 evidence plan")
    require(type(plan["schema"]) is int and plan["schema"] == 1 and is_sha(source) and is_sha(tree)
            and plan["source"] == source and plan["tree"] == tree and is_sha(plan["scope_sha256"], 64),
            "Build 103 evidence plan has a different candidate or protected scope")
    focused, shards = plan["focused"], plan["security_shards"]
    for pin in (focused, shards):
        object_fields(pin, PIN_FIELDS, "Build 103 Actions pin")
        require(all(positive_int(pin[field]) for field in ("workflow_id", "run", "attempt", "job", "id"))
                and all(is_sha(pin[field], 64) for field in ("workflow_sha256", "sha256")), "Invalid Build 103 Actions pin")
    require(all(focused[field] != shards[field] for field in ("workflow_id", "run", "job", "id")),
            "Build 103 evidence lanes must have separate Actions identities")
    return plan


def checked_job(api, repo, pin, source, tree, workflow, branch, name, steps):
    workflow_bytes = git(repo, "show", f"{source}:{workflow}")
    require(sha256(workflow_bytes).hexdigest() == pin["workflow_sha256"], "Build 103 workflow bytes differ from the reviewed evidence")
    run = verified_run(api, pin["run"], pin["workflow_id"], workflow, source, tree, branch, "push")
    history = paged_items(api, f"actions/workflows/{pin['workflow_id']}/runs", "workflow_runs", branch=branch,
                          event="push", head_sha=source)
    require(len(history) == 1 and history[0]["id"] == run["id"], "Build 103 evidence lane has multiple runs for the same source")
    job = latest_job(api, run, name, steps)
    require(job["id"] == pin["job"] and job["run_attempt"] == pin["attempt"] == run["run_attempt"],
            "Build 103 evidence must come from the current exact job and attempt")
    return run, job, ArtifactPin(run["id"], pin["attempt"], job["id"], pin["id"], pin["sha256"])


def verify_baseline(api):
    published_release(api.get("releases/latest"), api.get(f"git/ref/tags/{TAG}"))


def verify_certification(api, repo, *, source, tree, evidence_bytes, evidence_sha256, inspect_aggregate=None):
    plan = load_plan(evidence_bytes, evidence_sha256, source, tree)
    preview_pin = plan["focused"]
    require((source, tree) == (SOURCE, TREE)
            and (preview_pin["run"], preview_pin["job"], preview_pin["id"], "sha256:" + preview_pin["sha256"]) == PREVIEW_PIN,
            "Certification does not match the populated debug upgrade source and preview")
    scope = git(repo, "show", f"{source}:{MANIFEST}")
    require(commit_tree(repo, source) == tree and sha256(scope).hexdigest() == plan["scope_sha256"],
            "Build 103 Git objects or protected scope differ from the reviewed evidence")
    verify_baseline(api)

    focused, focused_job, focused_pin = checked_job(
        api, repo, plan["focused"], source, tree, BUILD103_PREVIEW_WORKFLOW, BUILD103_PREVIEW_BRANCH,
        "preview", BUILD103_PREVIEW_STEPS,
    )
    verify_preview = partial(read_preview, source=source, tree=tree, build=103)
    artifact(api, focused, focused_job, focused_pin, BUILD103_PREVIEW_ARTIFACT, BUILD103_PREVIEW_UPLOAD,
             {RECEIPT} | BUILD103_PREVIEW_SHOTS, 64 << 20, extra_members=True, validate_archive=verify_preview)

    run, job, pin = checked_job(
        api, repo, plan["security_shards"], source, tree, WORKFLOW_PATH, BUILD103_BRANCH, AGGREGATE_JOB, AGGREGATE_STEPS,
    )
    require(owner(run.get("actor")) and owner(run.get("triggering_actor")), "Build 103 security run lacks the authenticated owner push")
    name = AGGREGATE_ARTIFACT.format(attempt=pin.attempt)
    payload = artifact(api, run, job, pin, name, AGGREGATE_UPLOAD, {RECEIPT}, 1 << 20)
    report = parse(payload[RECEIPT])
    require(type(report.get("schema")) is int and report["schema"] == 1 and report.get("decision") == "PASS"
            and report.get("source") == source and report.get("tree") == tree
            and report.get("run_id") == run["id"] and report.get("attempt") == pin.attempt,
            "Build 103 aggregate receipt differs from the exact successful attempt")
    check_shards(api, run, report, plan["focused"], scope_sha256=plan["scope_sha256"], build=103)
    if inspect_aggregate is not None:
        inspect_aggregate(api, run, report)
    require(api.get(f"actions/runs/{run['id']}") == run and api.get(f"actions/runs/{focused['id']}") == focused,
            "Build 103 evidence changed during the last provenance recheck")
    verify_baseline(api)
    return {"source": source, "tree": tree, "scope_sha256": plan["scope_sha256"],
            "certification_sha256": evidence_sha256, "focused_run": focused["id"], "security_run": run["id"],
            "baseline_release": PUBLISHED_RELEASE,
            "baseline_source": PUBLISHED_SOURCE, "baseline_sha256": PUBLISHED_SHA256}


def observed_pin(api, repo, source, tree, run_id, workflow, branch, job_name, steps, artifact_name):
    run = owner_run(api, run_id, source, tree, branch, workflow, completed=True)
    job = latest_job(api, run, job_name, steps)
    attempt = run["run_attempt"]
    require(job["run_attempt"] == attempt, f"{job_name} did not run in the current Actions attempt")
    name = artifact_name.format(attempt=attempt)
    catalog = paged_items(api, f"actions/runs/{run_id}/artifacts", "artifacts")
    matches = [row for row in catalog if row.get("name") == name]
    require(len(matches) == 1 and matches[0].get("expired") is False, f"Missing or competing current artifact: {name}")
    digest = matches[0].get("digest")
    require(isinstance(digest, str) and digest.startswith("sha256:") and is_sha(digest[7:], 64),
            f"Missing exact archive digest: {name}")
    return {"workflow_id": run["workflow_id"], "workflow_sha256": sha256(git(repo, "show", f"{source}:{workflow}")).hexdigest(),
            "run": run_id, "attempt": attempt, "job": job["id"], "id": matches[0]["id"], "sha256": digest[7:]}


def render_plan(api, repo, *, source, tree, focused_run, security_run, inspect_aggregate=None):
    """Read the two pinned runs and emit canonical evidence only after full verification."""
    require(is_sha(source) and is_sha(tree) and commit_tree(repo, source) == tree, "Expected the exact local candidate tree")
    require(all(positive_int(run) for run in (focused_run, security_run)) and focused_run != security_run,
            "Expected distinct focused and security run IDs")
    scope = git(repo, "show", f"{source}:{MANIFEST}")
    focused = observed_pin(api, repo, source, tree, focused_run, BUILD103_PREVIEW_WORKFLOW, BUILD103_PREVIEW_BRANCH,
                           "preview", BUILD103_PREVIEW_STEPS, BUILD103_PREVIEW_ARTIFACT)
    shards = observed_pin(api, repo, source, tree, security_run, WORKFLOW_PATH, BUILD103_BRANCH,
                          AGGREGATE_JOB, AGGREGATE_STEPS, AGGREGATE_ARTIFACT)
    raw = canonical_json({"schema": 1, "source": source, "tree": tree, "scope_sha256": sha256(scope).hexdigest(),
                          "focused": focused, "security_shards": shards})
    verify_certification(api, repo, source=source, tree=tree, evidence_bytes=raw, evidence_sha256=sha256(raw).hexdigest(),
                         inspect_aggregate=inspect_aggregate)
    return raw


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", required=True, type=Path, help="Local checkout containing the exact candidate object")
    parser.add_argument("--source", required=True, help="Full candidate commit SHA")
    parser.add_argument("--tree", required=True, help="Full candidate tree SHA")
    parser.add_argument("--focused-run", required=True, type=int)
    parser.add_argument("--security-run", required=True, type=int)
    args = parser.parse_args()
    api = GitHub(os.environ.pop("GH_TOKEN", ""))
    sys.stdout.buffer.write(render_plan(api, args.repo, source=args.source, tree=args.tree,
                                        focused_run=args.focused_run, security_run=args.security_run))


if __name__ == "__main__":
    main()
