"""Authenticate and reuse the exact retained Build 112 unsigned inputs; no compiler or key access."""
import argparse
from hashlib import sha256
from pathlib import Path
import os
import subprocess
from zipfile import ZipFile

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_baseline import digest_file
from novaos_build100_evidence import ArtifactPin
from novaos_build100_intake import commit_tree, git, is_sha, require
from novaos_build104_dispatch import owner
from novaos_build104_receipts import check_job, latest_job, paged_items, parse, verified_run
from novaos107_rehearsal_artifact import artifact, verify_upload_log
from novaos_build112_rehearsal_pins import *
from novaos_build112_rehearsal_runtime import check_fixture_manifest, check_original_signature, hosted_context
from novaos_build112_release_assets import inspect_candidate
from verify_signed_upgrade1711 import verify as verify_payload, SIGNATURE

APP_JOB_NAME = "Exact retained unsigned package after qualification"
FIXTURE_JOB_NAME = "Compile exact Build 111 populated-upgrade instrumentation"
APP_UPLOAD = "Retain exact unsigned APK only (public Actions artifact; no signing)"
FIXTURE_UPLOAD = "Retain authenticated temporary baseline fixture"
TEXT_UPLOAD = "Retain exact bounded manifest text evidence"
APP_MEMBER = "unsigned-112.apk"
APP_REC_MEMBER = "unsigned-package-receipt.json"
PRODUCER_MEMBER = "producer-reuse.json"
APP_NAME = "novaos112-unsigned-v3-retained-apk-attempt-1"
TEXT_NAME = "novaos112-unsigned-v3-retained-package-attempt-1"
FIXTURE_NAME = "novaos112-rehearsal-fixture-attempt-1"
MIXED_NAME = "novaos112-mixed-origin-admission-receipt-attempt-1"
FIXTURE_MEMBER = "compiled-instrumentation.apk"
TRANSFER = {"app-unsigned.apk", "compiled-instrumentation.apk", "prepared-inputs.json"}
CHECKS = ["compile", "lint", "classpath-and-assets", "merged-manifest", "unsigned-zip",
          "no-signer", "backup-exclusions", "pinned-model-and-runtime", "Tor-native",
          "OCR-two-64-bit-ABI", "16KiB-alignment"]

def same_digest(data, expected, label):
    require(sha256(data).hexdigest() == expected, f"Changed {label}")
    return data

def require_complete_pinset():
    """Unresolved prep pins are an admission failure, never trust-on-first-use."""
    numbers = (PREP_RUN, PREP_WORKFLOW_ID, APP_JOB, APP_ARTIFACT, APP_ARCHIVE_SIZE, APP_BYTES,
               TEXT_ARTIFACT, TEXT_ARCHIVE_SIZE, FIXTURE_RUN, FIXTURE_WORKFLOW_ID, FIXTURE_JOB,
               FIXTURE_ARTIFACT, FIXTURE_ARCHIVE_SIZE, MIXED_RUN, MIXED_WORKFLOW_ID, MIXED_JOB, MIXED_ARTIFACT, MIXED_ARCHIVE_SIZE, MIXED_RECEIPT_BYTES)
    commits = (PREP_SOURCE, PREP_TREE, FIXTURE_SOURCE, FIXTURE_TREE, MIXED_SOURCE, MIXED_TREE, NORMAL_SOURCE, NORMAL_TREE, RECOVERY_SOURCE, RECOVERY_TREE, DIAGNOSTIC_SOURCE, DIAGNOSTIC_TREE)
    digests = (APP_ARCHIVE, APP_SHA256, APP_RECEIPT, PRODUCER_RECEIPT,
               TEXT_ARCHIVE, FIXTURE_ARCHIVE, FIXTURE_SHA256, FIXTURE_RECEIPT,
               *PREPARATION_EVIDENCE)
    require(all(type(value) is int and value > 0 for value in numbers)
            and all(is_sha(value) for value in commits)
            and all(is_sha(value, 64) for value in digests),
            "Build 112 preparation pins have not been authenticated")
    require(APP_ARCHIVE_SIZE <= 256 << 20 and APP_BYTES <= 256 << 20
            and FIXTURE_ARCHIVE_SIZE <= 32 << 20 and TEXT_ARCHIVE_SIZE <= 1 << 20
            and PREP_RUN != FIXTURE_RUN and PREP_SOURCE != FIXTURE_SOURCE
            and MIXED_ARCHIVE_SIZE <= 1 << 20 and MIXED_RECEIPT_BYTES <= 1 << 20
            and len({APP_ARTIFACT, FIXTURE_ARTIFACT, TEXT_ARTIFACT, MIXED_ARTIFACT}) == 4,
            "Unexpected preparation identity or unbounded artifact")


def verify_artifact_metadata(api, run, identity, name, digest, size, *, catalog=None):
    meta = api.get(f"actions/artifacts/{identity}")
    source = meta["workflow_run"]
    require(meta["id"] == identity and meta["name"] == name
            and type(meta["size_in_bytes"]) is int and meta["size_in_bytes"] == size
            and meta["expired"] is False and meta["digest"] == "sha256:" + digest
            and source["id"] == run["id"] and source["head_sha"] == run["head_sha"]
            and source["head_branch"] == run["head_branch"]
            and source["repository_id"] == source["head_repository_id"] == 1374324372,
            f"Evidence expired or changed: {name}")
    if catalog is not None:
        matches = [row for row in catalog if row["name"] == name or row["id"] == identity]
        require(len(matches) == 1 and all(matches[0].get(field) == meta.get(field)
                for field in ("id", "name", "size_in_bytes", "digest", "expired", "workflow_run")),
                f"Evidence inventory differs: {name}")
    return meta


def confirm_job_record(api, row):
    live = api.get(f"actions/jobs/{row['id']}")
    require(all(live.get(k) == row.get(k) for k in ("id", "name", "run_id", "run_attempt",
            "head_sha", "head_branch", "status", "conclusion", "steps")),
            "Independent job record differs from exact attempt inventory")
    return live


def preparation(api):
    require_complete_pinset()
    run = verified_run(api, PREP_RUN, PREP_WORKFLOW_ID, PREP_WORKFLOW, PREP_SOURCE, PREP_TREE, PREP_BRANCH, "push")
    require(run["run_attempt"] == 1 and owner(run["actor"]) and owner(run["triggering_actor"]),
            "Preparation must be the first exact owner run")
    app = latest_job(api, run, APP_JOB_NAME, {"Admit exact owner push and temporary qualification scope",
        "Prepare pinned Android 17 toolchain",
        "Verify the pinned Tesseract model before compilation",
        "Reauthenticate certified prior manifest witness, exact Build 112 delta and admitted producer",
        "Verify exact unsigned production-equivalent APK", APP_UPLOAD, TEXT_UPLOAD,
        "Dispose of runner-local admitted binaries"})
    fixture_run = verified_run(api, FIXTURE_RUN, FIXTURE_WORKFLOW_ID, FIXTURE_WORKFLOW, FIXTURE_SOURCE, FIXTURE_TREE, FIXTURE_BRANCH, "push")
    require(fixture_run["run_attempt"] == 1 and owner(fixture_run["actor"]) and owner(fixture_run["triggering_actor"]),
            "Corrected fixture must be the first exact owner run")
    fixture = latest_job(api, fixture_run, FIXTURE_JOB_NAME, {"Authenticate frozen candidate, released baseline and prior baseline security evidence",
        "Reproduce previously authenticated fixture and advance to versions 111 and 112",
        "Prepare pinned Android 17 toolchain",
        "Stage the same pinned Tesseract 4.1.0 model for the existing build verifier",
        "Compile baseline ABI instrumentation without production credentials", FIXTURE_UPLOAD,
        "Clean disposable unsigned worktrees"})
    require(app["id"] == APP_JOB and fixture["id"] == FIXTURE_JOB, "Wrong preparation jobs")
    app, fixture = confirm_job_record(api,app), confirm_job_record(api,fixture)
    app_catalog = paged_items(api,f"actions/runs/{PREP_RUN}/artifacts","artifacts")
    fixture_catalog = paged_items(api,f"actions/runs/{FIXTURE_RUN}/artifacts","artifacts")
    require({(x["id"],x["name"]) for x in app_catalog} == {(APP_ARTIFACT,APP_NAME),(TEXT_ARTIFACT,TEXT_NAME)}
            and {(x["id"],x["name"]) for x in fixture_catalog} == {(FIXTURE_ARTIFACT,FIXTURE_NAME)},
            "Unexpected extra or missing preparation artifacts")
    for source, tree in ((PREP_SOURCE, PREP_TREE), (FIXTURE_SOURCE, FIXTURE_TREE)):
        wrapper = api.get(f"git/commits/{source}")
        require(wrapper["sha"] == source and wrapper["tree"]["sha"] == tree
                and [p["sha"] for p in wrapper["parents"]] == [CANDIDATE], "Preparation wrapper differs from exact product")
    for evidence_run, identity, name, digest, size in (
          (run, APP_ARTIFACT, APP_NAME, APP_ARCHIVE, APP_ARCHIVE_SIZE),
          (run, TEXT_ARTIFACT, TEXT_NAME, TEXT_ARCHIVE, TEXT_ARCHIVE_SIZE),
          (fixture_run, FIXTURE_ARTIFACT, FIXTURE_NAME, FIXTURE_ARCHIVE, FIXTURE_ARCHIVE_SIZE)):
        verify_artifact_metadata(api, evidence_run, identity, name, digest, size,
                                 catalog=app_catalog if evidence_run["id"]==PREP_RUN else fixture_catalog)
    return run, app, fixture_run, fixture

def verify_app_receipt(raw, producer):
    record = parse(same_digest(raw, APP_RECEIPT, "unsigned package receipt"))
    pv = parse(same_digest(producer, PRODUCER_RECEIPT, "approved producer receipt"))
    require(pv == {"artifact_id":18151696824,
                   "artifact_sha256":"526161c3d1a198dd4014ffa9e6e1c6ca9a7e8ee9f31acc5f6c482e6ee65618e3",
                   "bundle_sha256":"9d87bf7006cd13b20a9574604c7e0010624570d23d4377c5f83878add18a0055",
                   "entries":34, "job_id":162488021103, "metadata_id":18150049514,
                   "metadata_sha256":"ede32969499b28334f39a69380e0bf4db975e679d2bb012ee2ead99b4250642c",
                   "run":52520375183, "scope":"REUSED_EXACT_ADMITTED_INPUTS_ONLY",
                   "source":"cc1560b8ff46787f8f60632f7d9f688c79d1099b",
                   "wrapper":"5c570b345070c69573f816d20df43357731c2229"},
            "Approved model/runtime producer identity differs")
    identity = record["identity"]
    require(record["product_commit"] == CANDIDATE and record["derivative_commit"] == DERIVATIVE
            and record["status"] == "unsigned-candidate-verified-retained-runner-local-only" and record["apk_retained"] is True
            and record["checks"] == CHECKS and record["runtime_aar_sha256"] == RUNTIME_AAR
            and identity["sha256"] == APP_SHA256 and identity["bytes"] == APP_BYTES
            and identity["package"] == "uk.co.traynor.privategallery" and identity["versionCode"] == 112
            and identity["versionName"] == "2.6.9" and identity["signed"] is False
            and identity["expected_manifest_sha256"] == EXPECTED_MANIFEST
            and identity["merged_manifest_contract_sha256"] == MERGED_MANIFEST
            and identity["source_manifest_declarations_checked"] == MANIFEST_DECLARATIONS
            and identity["native_abis"] == ["arm64-v8a", "armeabi-v7a", "x86", "x86_64"],
            "Incomplete package verification")
    return record


def verify_fixture_receipt(raw):
    r = parse(same_digest(raw, FIXTURE_RECEIPT, "compiled fixture receipt"))
    require(r["schema"] == 1 and r["decision"] == "COMPILED"
            and r["source"] == CANDIDATE and r["tree"] == CANDIDATE_TREE
            and r["baseline"] == BASELINE and r["baseline_tree"] == BASELINE_TREE
            and r["baseline_product"] == BASELINE_PRODUCT
            and r["prior_controls"] == FIXTURE_PRIOR_CONTROLS
            and r["prior_fixture_sha256"] == FIXTURE_PRIOR_SHA256
            and r["prior_107_fixture_sha256"] == FIXTURE_107_SHA256
            and r["prior_108_fixture_sha256"] == FIXTURE_108_SHA256
            and r["prior_109_fixture_sha256"] == FIXTURE_109_SHA256
            and r["prior_110_fixture_sha256"] == FIXTURE_110_SHA256
            and r["prior_111_fixture_sha256"] == FIXTURE_111_SHA256
            and r["fixture_sha256"] == FIXTURE_SOURCE_SHA256
            and r["baseline_gradle_sha256"] == FIXTURE_BASELINE_GRADLE
            and r["transformed_gradle_sha256"] == FIXTURE_TRANSFORMED_GRADLE
            and r["instrumentation_sha256"] == FIXTURE_SHA256, "Wrong populated fixture provenance")
    return r


MIXED_JOB_NAME = "Authenticate and reconcile exact retained/recovered security evidence"
MIXED_UPLOAD = "Retain only mixed-origin admission receipt"
MIXED_STEPS = {"Authenticate immutable recovery parent and evidence-only overlay",
               "Authenticate live provenance and all 3075 unique cases",
               MIXED_UPLOAD, "Remove runner-local evidence"}


def verify_mixed_receipt(raw):
    """Authenticate the independent live mixed-origin receipt; NEVER call it normal certification."""
    require(len(raw) == MIXED_RECEIPT_BYTES, "Wrong mixed-origin receipt size")
    r = parse(same_digest(raw, MIXED_RECEIPT, "exact live mixed-origin receipt"))
    n, recovery, proof = r["normal"], r["recovery"], r["live_read_only_proof"]
    require(r["schema"] == 1 and r["decision"] == "PASS_EVIDENCE_ONLY"
            and r["scope"] == "BUILD112_MIXED_ORIGIN_EVIDENCE_REVIEW_NOT_NORMAL_CERTIFICATION"
            and r["normal_aggregate_pass"] is False and r["normal_aggregate_artifact"] is None
            and r["production_authorization"] is False
            and r["inventory"] == MIXED_INVENTORY
            and sum((MIXED_RETAINED_ANDROID, MIXED_RECOVERED_ANDROID)) == MIXED_ANDROID
            and (r["inventory"]["unique_android"], r["inventory"]["unique_jvm"]) == (MIXED_ANDROID, MIXED_JVM)
            and r["original_pins_sha256"] == MIXED_ORIGINAL_PIN_DIGEST
            and r["correction"] == MIXED_CORRECTION
            and r["review_comment_id"] == MIXED_REVIEW_COMMENT,
            "Mixed-origin receipt scope, unique inventory, or correction differs")
    require(n["run"] == NORMAL_RUN and n["source"] == NORMAL_SOURCE and n["tree"] == NORMAL_TREE
            and n["conclusion"] == n["aggregate_conclusion"] == "failure"
            and n["latest_attempt"] == 2 and n["aggregate_job"] == NORMAL_RETRY_AGG_JOB
            and n["product_and_scope"] == NORMAL_SCOPE
            and n["product_and_scope"]["product_source"] == CANDIDATE
            and n["product_and_scope"]["product_tree"] == CANDIDATE_TREE
            and n["product_and_scope"]["runtime_aar_sha256"] == RUNTIME_AAR
            and n["retained"] == NORMAL_RETAINED
            and [x["shard"] for x in n["retained"]] == list(range(1, 8))
            and sum(x["android_cases"] for x in n["retained"]) == MIXED_RETAINED_ANDROID
            and [(x["attempt"], x["job_id"], x["conclusion"]) for x in n["original_failed_shard8_attempts"]]
            == [(a, j, "failure") for a, j in NORMAL_FAILED_SHARD8],
            "Normal failed aggregate or retained-shard identities differ")
    require(recovery["execution"] == MIXED_RECOVERY_EXECUTION
            and recovery["artifact_id"] == MIXED_RECOVERY_ARTIFACT
            and recovery["artifact_sha256"] == MIXED_RECOVERY_ARCHIVE
            and recovery["case_set_sha256"] == MIXED_RECOVERY_CASESET
            and recovery["execution"]["source"] == RECOVERY_SOURCE
            and recovery["execution"]["tree"] == RECOVERY_TREE
            and recovery["execution_plan_scope"] == "SHARD8_RECOVERY_EXECUTION_NOT_CERTIFICATION"
            and recovery["app_and_test_payload_proof"]["scope"] == "DEBUG_PAYLOAD_EQUIVALENCE_ONLY_NOT_CERTIFICATION"
            and recovery["compiled_test_class_proof"]["scope"] == "COMPILED_TEST_CLASS_EQUIVALENCE_NOT_CERTIFICATION",
            "Separate recovery scope or exact evidence differs")
    require(proof["repo"] == "traynor1987/Private-gallery-" and proof["repository_id"] == 1374324372
            and proof["issue_anchor_live_fetched"] is True
            and proof["run_attempts"] == MIXED_LIVE_ATTEMPTS
            and proof["artifacts"] == MIXED_LIVE_WITNESSES
            and len(proof["artifacts"]) == 11
            and proof["original_aggregate_attempt1_job"] == NORMAL_ORIGINAL_AGG_JOB
            and proof["original_aggregate_attempt1_conclusion"] == "failure",
            "Formal independent live provenance proof missing")
    return r


def origin_run(api, run_id, workflow_id, workflow, source, tree, branch, attempt, conclusion):
    if conclusion == "success":
        run = verified_run(api, run_id, workflow_id, workflow, source, tree, branch, "push")
    else:
        run = api.get(f"actions/runs/{run_id}")
        w = api.get(f"actions/workflows/{workflow_id}")
        require(w["id"] == workflow_id and w["path"] == workflow and w["state"] == "active"
                and run["id"] == run_id and run["workflow_id"] == workflow_id
                and run["path"] in (workflow, f"{workflow}@refs/heads/{branch}")
                and run["head_sha"] == source and run["head_commit"]["tree_id"] == tree
                and run["head_branch"] == branch and run["event"] == "push"
                and run["status"] == "completed" and run["conclusion"] == "failure",
                "Wrong exact failed normal run")
    require(run["run_attempt"] == attempt and all(owner(run[k]) for k in ("actor", "triggering_actor"))
            and all(run[k]["id"] == 1374324372 and run[k]["full_name"] == "traynor1987/Private-gallery-"
                    for k in ("repository", "head_repository")), "Wrong origin repository or owner")
    return run


def original_attempt(api, run, n, conclusion):
    row = api.get(f"actions/runs/{run['id']}/attempts/{n}")
    require(row["id"] == run["id"] and row["run_attempt"] == n
            and row["status"] == "completed" and row["conclusion"] == conclusion
            and all(row[k] == run[k] for k in ("head_sha", "head_branch", "event", "workflow_id", "path"))
            and row["head_commit"]["tree_id"] == run["head_commit"]["tree_id"]
            and all(owner(row[k]) for k in ("actor", "triggering_actor"))
            and all(row[k]["id"] == 1374324372 for k in ("repository", "head_repository")),
            "Original/recovery attempt provenance differs")
    return row


def origin_job(api, run, attempt, job_id, name, conclusion, steps):
    catalog = paged_items(api, f"actions/runs/{run['id']}/attempts/{attempt}/jobs", "jobs")
    listed = [j for j in catalog if j["id"] == job_id]
    job = api.get(f"actions/jobs/{job_id}")
    require(len(listed) == 1 and job["id"] == job_id and job["name"] == name
            and job["run_id"] == run["id"] and job["run_attempt"] == attempt
            and job["head_sha"] == run["head_sha"] and job["head_branch"] == run["head_branch"]
            and job["status"] == "completed" and job["conclusion"] == conclusion
            and all(listed[0].get(k) == job.get(k) for k in ("id", "name", "run_id", "run_attempt", "head_sha", "head_branch", "status", "conclusion")),
            "Missing or changed exact original/recovery job")
    for step_name, expected in steps.items():
        matches = [x for x in job["steps"] if x["name"] == step_name]
        require(len(matches) == 1 and matches[0]["status"] == "completed"
                and matches[0]["conclusion"] == expected, "Wrong origin step: " + step_name)
    return job


def authenticate_mixed_evidence(api):
    """Pin formal independent live proof and recheck original failed/recovery-success identities.
    Underlying archives were fully downloaded and validated by formal job; at use their
    identities, successful step/upload witnesses, and run conclusions are checked live.
    """
    run = verified_run(api, MIXED_RUN, MIXED_WORKFLOW_ID, MIXED_WORKFLOW, MIXED_SOURCE, MIXED_TREE, MIXED_BRANCH, "push")
    require(run["run_attempt"] == 1 and owner(run["actor"]) and owner(run["triggering_actor"]),
            "Formal evidence run is not the first exact owner run")
    wrapper = api.get(f"git/commits/{MIXED_SOURCE}")
    require(wrapper["sha"] == MIXED_SOURCE and wrapper["tree"]["sha"] == MIXED_TREE
            and [p["sha"] for p in wrapper["parents"]] == [RECOVERY_SOURCE],
            "Formal mixed-evidence wrapper is not the exact recovery overlay")
    job = latest_job(api, run, MIXED_JOB_NAME, MIXED_STEPS)
    require(job["id"] == MIXED_JOB and job["run_attempt"] == 1, "Wrong formal evidence job")
    job = confirm_job_record(api,job)
    catalog = paged_items(api, f"actions/runs/{MIXED_RUN}/artifacts", "artifacts")
    verify_artifact_metadata(api, run, MIXED_ARTIFACT, MIXED_NAME, MIXED_ARCHIVE,
                             MIXED_ARCHIVE_SIZE, catalog=catalog)
    data = artifact(api, run, job, ArtifactPin(MIXED_RUN, 1, MIXED_JOB, MIXED_ARTIFACT, MIXED_ARCHIVE),
                    MIXED_NAME, MIXED_UPLOAD, {"receipt.json"}, 1 << 20, exact_catalog=True)
    r = verify_mixed_receipt(data["receipt.json"])
    n = origin_run(api, NORMAL_RUN, NORMAL_WORKFLOW_ID, NORMAL_WORKFLOW, NORMAL_SOURCE,
                   NORMAL_TREE, NORMAL_BRANCH, 2, "failure")
    recovery = origin_run(api, RECOVERY_RUN, RECOVERY_WORKFLOW_ID, RECOVERY_WORKFLOW, RECOVERY_SOURCE,
                          RECOVERY_TREE, RECOVERY_BRANCH, 1, "success")
    diagnostic = origin_run(api, DIAGNOSTIC_RUN, DIAGNOSTIC_WORKFLOW_ID, DIAGNOSTIC_WORKFLOW, DIAGNOSTIC_SOURCE,
                            DIAGNOSTIC_TREE, DIAGNOSTIC_BRANCH, 1, "success")
    sources = {x["id"]: x for x in (n, recovery, diagnostic)}
    for commit, tree, parent in ORIGIN_COMMIT_CHAIN:
        row = api.get(f"git/commits/{commit}")
        require(row["sha"] == commit and row["tree"]["sha"] == tree
                and [p["sha"] for p in row["parents"]] == [parent], "Mixed origin Git lineage changed")
    for rid, attempt, conclusion in ((NORMAL_RUN,1,"failure"),(NORMAL_RUN,2,"failure"),
                                      (RECOVERY_RUN,1,"success"),(DIAGNOSTIC_RUN,1,"success")):
        original_attempt(api, sources[rid], attempt, conclusion)
    for attempt,jid in ((1,NORMAL_ORIGINAL_AGG_JOB),(2,NORMAL_RETRY_AGG_JOB)):
        origin_job(api,n,attempt,jid,"Aggregate Android 17 security shards","failure",
                   {"Authenticate and aggregate security evidence":"failure","Retain aggregate evidence":"skipped"})
    failed_steps = {"Run Android security shard":"failure", "Verify shard results":"skipped",
                    "Retain shard evidence":"skipped","Retain failed shard diagnostics":"success"}
    for attempt,jid in NORMAL_FAILED_SHARD8:
        origin_job(api,n,attempt,jid,"Android 17 security shard 8","failure",failed_steps)
    for attempt,shard,jid in NORMAL_OTHER_FAILED:
        origin_job(api,n,attempt,jid,f"Android 17 security shard {shard}","failure",failed_steps)
    catalogs = {rid: paged_items(api,f"actions/runs/{rid}/artifacts","artifacts") for rid in sources}
    require(not any("aggregate" in a["name"] for a in catalogs[NORMAL_RUN])
            and len(catalogs[RECOVERY_RUN]) == len(catalogs[DIAGNOSTIC_RUN]) == 1,
            "Unexpected normal aggregate or isolated origin artifacts")
    names = {
        r["normal"]["input_artifact"]["id"]: (r["normal"]["input_artifact"]["name"], "Prepare shared Android 17 security inputs"),
        r["normal"]["recipient"]["id"]: (r["normal"]["recipient"]["name"], "Focused authenticated APK recipient diagnostic"),
        **{row["id"]:(row["name"],f"Android 17 security shard {row['shard']}") for row in NORMAL_RETAINED},
        MIXED_CORRECTION["diagnostic_artifact"]: ("novaos112-shard8-selector-diagnostic-metadata","focused"),
        MIXED_RECOVERY_ARTIFACT: ("novaos112-shard8-recovery-evidence-attempt-1","Recover exact 230 Android 17 shard 8 cases (not certification)"),
    }
    require(set(names) == {x["artifact_id"] for x in MIXED_LIVE_WITNESSES}, "Origin artifact identity set differs")
    for witness in MIXED_LIVE_WITNESSES:
        rid, aid = witness["run_id"], witness["artifact_id"]
        origin = sources[rid]
        name, job_name = names[aid]
        mandatory = {witness["upload_step"]:"success"}
        if aid == r["normal"]["input_artifact"]["id"]:
            required = ("Verify the exact Build 112 protected scope","Run host security gates",
                        "Verify retained exact Build 112 case and fixture inventory")
        elif aid == r["normal"]["recipient"]["id"]:
            required = ("Verify shared security inputs","Verify focused recipient execution")
        elif rid == NORMAL_RUN:
            required = ("Verify shared security inputs","Run Android security shard",
                        "Remove disposable security fixtures","Verify shard results")
        elif rid == DIAGNOSTIC_RUN:
            required = ("Bind exact development source (not release certification)",
                        "Require exact synthetic Android test inventory","Clean runner-local package and debug signer")
        else:
            required = ("Authenticate original seven, original inputs and exact correction",
                        "Prepare the exact Android 17 toolchain","Reuse exact approved producer artifact only",
                        "Compile corrected normal debug test pair and verify exact package payload",
                        "Run exact recovered Android security shard 8","Remove disposable security fixtures",
                        "Verify exact recovered shard 8 results","Dispose of runner-local debug signer and private inputs")
        mandatory.update({x:"success" for x in required})
        originjob = origin_job(api,origin,witness["attempt"],witness["job_id"],job_name,"success",mandatory)
        verify_artifact_metadata(api,origin,aid,name,witness["archive_sha256"],witness["size_bytes"],catalog=catalogs[rid])
        pin = ArtifactPin(rid,witness["attempt"],witness["job_id"],aid,witness["archive_sha256"])
        log = api.download(f"actions/jobs/{originjob['id']}/logs",limit=64<<20).decode("utf-8")
        verify_upload_log(originjob,log,witness["upload_step"],name,pin,witness["size_bytes"])
        exact_messages = [f"SHA256 digest of uploaded artifact zip is {pin.sha256}",
                         f"Artifact {name} has been successfully uploaded! Final size is {witness['size_bytes']} bytes. Artifact ID is {aid}",
                         f"Artifact download URL: https://github.com/traynor1987/Private-gallery-/actions/runs/{rid}/artifacts/{aid}"]
        require(sha256("\n".join(exact_messages).encode()).hexdigest() == witness["upload_log_witness_sha256"],
                "Live origin upload witness differs from formal receipt")
    require(api.get(f"actions/runs/{MIXED_RUN}") == run
            and paged_items(api,f"actions/runs/{MIXED_RUN}/artifacts","artifacts") == catalog
            and all(api.get(f"actions/runs/{rid}") == old and
                    paged_items(api,f"actions/runs/{rid}/artifacts","artifacts") == catalogs[rid]
                    for rid,old in sources.items()), "Evidence provenance changed during verification")
    return r


def authenticate_evidence(api):
    run, app, fixture_run, fixture = preparation(api)
    text = artifact(api, run, app, ArtifactPin(PREP_RUN, 1, APP_JOB, TEXT_ARTIFACT, TEXT_ARCHIVE),
            TEXT_NAME, TEXT_UPLOAD,
            {"unsigned-package-receipt.json", "provenance.txt", "unsigned-preflight-auth.json",
             "producer-reuse.json", "android17-sdk.json", "cleanup.txt", "voice-manifest-receipt.json"}, 1 << 20)
    verify_app_receipt(text["unsigned-package-receipt.json"], text["producer-reuse.json"])
    fixture_data = artifact(api, fixture_run, fixture, ArtifactPin(FIXTURE_RUN, 1, FIXTURE_JOB, FIXTURE_ARTIFACT, FIXTURE_ARCHIVE),
             FIXTURE_NAME, FIXTURE_UPLOAD,
             {"android17-sdk-source.properties", "android17-sdk.json", FIXTURE_MEMBER, "fixture-inputs.json"}, 32 << 20)
    verify_fixture_receipt(fixture_data["fixture-inputs.json"])
    same_digest(fixture_data[FIXTURE_MEMBER], FIXTURE_SHA256, "corrected baseline fixture bytes")
    authenticate_mixed_evidence(api)
    # Bind the complete immutable preparation and security pinset into the accepted intent.
    return sha256(canonical(list(PREPARATION_EVIDENCE)).encode()).hexdigest()

def verify_unsigned(path, tools):
    require_complete_pinset()
    require(path.is_file() and not path.is_symlink() and path.stat().st_size == APP_BYTES and digest_file(path) == APP_SHA256, "Wrong unsigned APK")
    badging = subprocess.check_output([tools / "aapt2", "dump", "badging", path], text=True, timeout=90).splitlines()
    package = "package: name='uk.co.traynor.privategallery' versionCode='112' versionName='2.6.9'"
    require(any(line == package or line.startswith(package + " ") for line in badging)
            and "minSdkVersion:'37'" in badging and "targetSdkVersion:'37'" in badging
            and not any(line.startswith("application-debuggable") for line in badging), "Wrong production package")
    with ZipFile(path) as apk, path.open("rb") as stream:
        names = apk.namelist()
        require(len(names) == len(set(names)) and {"AndroidManifest.xml", "classes.dex"} <= set(names)
                and all(name == "META-INF/MANIFEST.MF" or not SIGNATURE.fullmatch(name) for name in names)
                and apk.start_dir >= 16, "Invalid unsigned archive or existing JAR signature")
        stream.seek(apk.start_dir - 16)
        require(stream.read(16) != b"APK Sig Block 42", "Unsigned app contains a signing block")
    subprocess.run([tools / "zipalign", "-c", "-P", "16", "4", path], check=True, timeout=120)

def prepared_manifest(authority):
    fields = ("stage", "build_source", "tree", "controls", "controls_tree", "intent_sha256",
              "owner_commit", "owner_tree", "run_id")
    return {**{field: authority[field] for field in fields}, "schema": 1,
            "app_sha256": APP_SHA256, "instrumentation_sha256": FIXTURE_SHA256,
            "preparation_run": PREP_RUN, "fixture_preparation_run": FIXTURE_RUN, "application_artifact": APP_ARTIFACT, "fixture_artifact": FIXTURE_ARTIFACT,
            "application_archive_sha256": APP_ARCHIVE, "fixture_archive_sha256": FIXTURE_ARCHIVE,
            "mixed_evidence_run": MIXED_RUN, "mixed_evidence_artifact": MIXED_ARTIFACT,
            "mixed_evidence_receipt_sha256": MIXED_RECEIPT}

def verify_collected(root, tools, authority):
    require_complete_pinset()
    hosted_context(os.environ, authority)
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos112-intake" and not root.is_symlink(), "Unexpected intake")
    directory = root / "transfer"
    require(directory.is_dir() and not directory.is_symlink() and {p.name for p in directory.iterdir()} == TRANSFER
            and all(p.is_file() and not p.is_symlink() for p in directory.iterdir()), "Unexpected preparation transfer")
    source = root / "source"
    require(not source.is_symlink() and git(source,"rev-parse","HEAD").decode().strip() == CANDIDATE
            and commit_tree(source,CANDIDATE) == CANDIDATE_TREE
            and not git(source,"status","--porcelain","--untracked-files=all","--ignored=matching"), "Frozen signing checkout changed")
    record = parse((directory/"prepared-inputs.json").read_bytes())
    require(record == prepared_manifest(authority), "Preparation manifest changed")
    verify_unsigned(directory/"app-unsigned.apk", tools)
    require(digest_file(directory/"compiled-instrumentation.apk") == FIXTURE_SHA256, "Compiled fixture changed")
    check_fixture_manifest(tools, directory/"compiled-instrumentation.apk")
    return record

def collect(api, root, tools, authority):
    hosted_context(os.environ, authority)
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos112-intake"
            and root.is_dir() and not root.is_symlink(), "Unexpected intake")
    run, app, fixture_run, fixture = preparation(api)
    text = artifact(api, run, app, ArtifactPin(PREP_RUN, 1, APP_JOB, TEXT_ARTIFACT, TEXT_ARCHIVE),
            TEXT_NAME, TEXT_UPLOAD,
            {"unsigned-package-receipt.json", "provenance.txt", "unsigned-preflight-auth.json",
             "producer-reuse.json", "android17-sdk.json", "cleanup.txt", "voice-manifest-receipt.json"}, 1 << 20)
    verify_app_receipt(text[APP_REC_MEMBER], text[PRODUCER_MEMBER])
    app_data = artifact(api, run, app, ArtifactPin(PREP_RUN, 1, APP_JOB, APP_ARTIFACT, APP_ARCHIVE),
             APP_NAME, APP_UPLOAD, {APP_MEMBER}, 256 << 20)
    same_digest(app_data[APP_MEMBER], APP_SHA256, "unsigned app bytes")
    authenticate_mixed_evidence(api)
    fixture_data = artifact(api, fixture_run, fixture, ArtifactPin(FIXTURE_RUN, 1, FIXTURE_JOB, FIXTURE_ARTIFACT, FIXTURE_ARCHIVE),
             FIXTURE_NAME, FIXTURE_UPLOAD,
             {"android17-sdk-source.properties", "android17-sdk.json", FIXTURE_MEMBER, "fixture-inputs.json"}, 32 << 20)
    verify_fixture_receipt(fixture_data["fixture-inputs.json"])
    same_digest(fixture_data[FIXTURE_MEMBER], FIXTURE_SHA256, "baseline fixture bytes")
    directory = root / "transfer"
    directory.mkdir(mode=0o700)
    for name, data in (("app-unsigned.apk",app_data[APP_MEMBER]),("compiled-instrumentation.apk",fixture_data[FIXTURE_MEMBER])):
        with (directory/name).open("xb") as f: f.write(data)
        (directory/name).chmod(0o400)
    with (directory/"prepared-inputs.json").open("x") as stream:
        stream.write(canonical(prepared_manifest(authority))+"\n")
    (directory/"prepared-inputs.json").chmod(0o400)
    verify_collected(root,tools,authority)

def signed(root, tools, authority):
    prepared=verify_collected(root,tools,authority)
    app, fixture = root/"candidate.apk",root/"instrumentation.apk"
    apk=inspect_candidate(app,tools)
    check_original_signature(tools,app)
    check_original_signature(tools,fixture)
    check_fixture_manifest(tools,fixture)
    verify_payload(root/"transfer/app-unsigned.apk",app)
    verify_payload(root/"transfer/compiled-instrumentation.apk",fixture)
    subprocess.run([tools/"zipalign","-c","-P","16","4",app],check=True,timeout=120)
    receipt={"unsigned_apk_sha256":prepared["app_sha256"],"compiled_fixture_sha256":prepared["instrumentation_sha256"],
             "signed_apk_sha256":apk,"signed_fixture_sha256":digest_file(fixture)}
    with (root/"signed-inputs.json").open("x") as f:f.write(canonical(receipt)+"\n")

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("mode",choices=["collect","check","signed"])
    p.add_argument("root",type=Path)
    a=p.parse_args()
    root=a.root.absolute()
    tools=Path(os.environ["ANDROID_HOME"]).resolve()/"build-tools/36.0.0"
    authority=parse((root/"intake.json").read_bytes())
    if a.mode=="collect":collect(GitHub(os.environ["GH_TOKEN"]),root,tools,authority)
    elif a.mode=="check":verify_collected(root,tools,authority)
    else:signed(root,tools,authority)

if __name__=="__main__":main()

