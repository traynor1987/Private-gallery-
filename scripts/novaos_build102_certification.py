"""Verify Build 102 unsigned certification evidence and the published Build 101 baseline.

This read-only intake sub-gate issues no rehearsal, signer or publication authority.
The future protected caller must supply its own approved exact source and evidence pins.
"""

from functools import partial
from hashlib import sha256

from collect_novaos_security_shards import (
    BUILD102_PREVIEW_ARTIFACT, BUILD102_PREVIEW_BRANCH, BUILD102_PREVIEW_SHOTS, BUILD102_PREVIEW_STEPS,
    BUILD102_PREVIEW_UPLOAD, BUILD102_PREVIEW_WORKFLOW, read_preview,
)
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import commit_tree, git, is_sha, require
from novaos_build101_admission import AGGREGATE_JOB, AGGREGATE_STEPS, check_shards, object_fields, verified_payload
from novaos_build101_receipts import RECEIPT, artifact, latest_job, paged_items, parse, verified_run
from novaos_build101_release_assets import PUBLISHED_RELEASE, PUBLISHED_SHA256, PUBLISHED_SOURCE, TAG, published_release
from novaos_build102_scope import MANIFEST
from novaos_release_dispatch import owner
from novaos_security_shard_evidence import BUILD102_BRANCH, WORKFLOW_PATH

PIN_FIELDS = {"workflow_id", "workflow_sha256", "run", "attempt", "job", "id", "sha256"}
AGGREGATE_UPLOAD = "Retain aggregate evidence"


def load_plan(raw, expected_sha256, source, tree):
    plan = verified_payload(raw, expected_sha256, 32 << 10, "Build 102 certification evidence plan")
    object_fields(plan, {"schema", "source", "tree", "scope_sha256", "focused", "security_shards"}, "Build 102 evidence plan")
    require(type(plan["schema"]) is int and plan["schema"] == 1 and is_sha(source) and is_sha(tree)
            and plan["source"] == source and plan["tree"] == tree and is_sha(plan["scope_sha256"], 64),
            "Build 102 evidence plan has a different candidate or protected scope")
    focused, shards = plan["focused"], plan["security_shards"]
    for pin in (focused, shards):
        object_fields(pin, PIN_FIELDS, "Build 102 Actions pin")
        require(all(positive_int(pin[field]) for field in ("workflow_id", "run", "attempt", "job", "id"))
                and all(is_sha(pin[field], 64) for field in ("workflow_sha256", "sha256")), "Invalid Build 102 Actions pin")
    require(all(focused[field] != shards[field] for field in ("workflow_id", "run", "job", "id")),
            "Build 102 evidence lanes must have separate Actions identities")
    return plan


def checked_job(api, repo, pin, source, tree, workflow, branch, name, steps):
    workflow_bytes = git(repo, "show", f"{source}:{workflow}")
    require(sha256(workflow_bytes).hexdigest() == pin["workflow_sha256"], "Build 102 workflow bytes differ from the reviewed evidence")
    run = verified_run(api, pin["run"], pin["workflow_id"], workflow, source, tree, branch, "push")
    history = paged_items(api, f"actions/workflows/{pin['workflow_id']}/runs", "workflow_runs", branch=branch,
                          event="push", head_sha=source)
    require(len(history) == 1 and history[0]["id"] == run["id"], "Build 102 evidence lane has multiple runs for the same source")
    job = latest_job(api, run, name, steps)
    require(job["id"] == pin["job"] and job["run_attempt"] == pin["attempt"] == run["run_attempt"],
            "Build 102 evidence must come from the current exact job and attempt")
    return run, job, ArtifactPin(run["id"], pin["attempt"], job["id"], pin["id"], pin["sha256"])


def verify_baseline(api):
    published_release(api.get("releases/latest"), api.get(f"git/ref/tags/{TAG}"))


def verify_certification(api, repo, *, source, tree, evidence_bytes, evidence_sha256):
    plan = load_plan(evidence_bytes, evidence_sha256, source, tree)
    scope = git(repo, "show", f"{source}:{MANIFEST}")
    require(commit_tree(repo, source) == tree and sha256(scope).hexdigest() == plan["scope_sha256"],
            "Build 102 Git objects or protected scope differ from the reviewed evidence")
    verify_baseline(api)

    focused, focused_job, focused_pin = checked_job(
        api, repo, plan["focused"], source, tree, BUILD102_PREVIEW_WORKFLOW, BUILD102_PREVIEW_BRANCH,
        "preview", BUILD102_PREVIEW_STEPS,
    )
    verify_preview = partial(read_preview, source=source, tree=tree, build=102)
    artifact(api, focused, focused_job, focused_pin, BUILD102_PREVIEW_ARTIFACT, BUILD102_PREVIEW_UPLOAD,
             {RECEIPT} | BUILD102_PREVIEW_SHOTS, 64 << 20, extra_members=True, validate_archive=verify_preview)

    run, job, pin = checked_job(
        api, repo, plan["security_shards"], source, tree, WORKFLOW_PATH, BUILD102_BRANCH, AGGREGATE_JOB, AGGREGATE_STEPS,
    )
    require(owner(run.get("actor")) and owner(run.get("triggering_actor")), "Build 102 security run lacks the authenticated owner push")
    name = f"novaos-security-aggregate-attempt-{pin.attempt}"
    payload = artifact(api, run, job, pin, name, AGGREGATE_UPLOAD, {RECEIPT}, 1 << 20)
    report = parse(payload[RECEIPT])
    require(type(report.get("schema")) is int and report["schema"] == 1 and report.get("decision") == "PASS"
            and report.get("source") == source and report.get("tree") == tree
            and report.get("run_id") == run["id"] and report.get("attempt") == pin.attempt,
            "Build 102 aggregate receipt differs from the exact successful attempt")
    check_shards(api, run, report, plan["focused"], scope_sha256=plan["scope_sha256"])
    require(api.get(f"actions/runs/{run['id']}") == run and api.get(f"actions/runs/{focused['id']}") == focused,
            "Build 102 evidence changed during the last provenance recheck")
    verify_baseline(api)
    return {"source": source, "tree": tree, "scope_sha256": plan["scope_sha256"],
            "certification_sha256": evidence_sha256, "focused_run": focused["id"], "security_run": run["id"],
            "baseline_release": PUBLISHED_RELEASE,
            "baseline_source": PUBLISHED_SOURCE, "baseline_sha256": PUBLISHED_SHA256}
