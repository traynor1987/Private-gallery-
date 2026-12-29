"""Authenticate original Build 112 evidence for the isolated shard-8 recovery.

Never invoke the ordinary branch-dependent collector entry point, alter the
original archive bytes, or produce a full certification receipt.
"""
from hashlib import sha256
from io import BytesIO
import json
import os
from pathlib import Path, PurePosixPath
from shutil import copytree
from stat import S_IFMT, S_IFREG
from zipfile import ZipFile

import collect_novaos_security_shards as collector
import novaos_security_shard_evidence as evidence
import novaos_security_shard_runtime as runtime
from collect_novaos_whats_up_pr_first import GitHub
from novaos_build100_admission import same_repository
from novaos_build100_evidence import unique_receipt_object
from novaos_build107_package_receipt import from_reviewed_checkout
from novaos_build112_scope import REVIEW, REVIEW_SHA256, approved_review, check_local_authenticated_receipt
from novaos_release_dispatch import owner
from novaos_security_shards import BASELINE, discovered_cases
from verify_novaos99_full_evidence import exact_cases, require, same_text, sha256_file, xml_cases

RECORD = Path("docs/novaos112/recovery-staging/recovery-record.json")
ROOT = Path("app/build/shard8-recovery")
ADMISSION = ROOT / "admission.json"
SOURCE = "75add727673a17ea3704eabe88094828d80b9a87"
TREE = "b6b56a5447adafb6283f224015bb5e8a58a984a3"
RUN = 52556203433
ATTEMPT = 2
PLAN_SHA = "d0142b5589ee1f4c1883ee6ab78efe0acd852021a6c2ec56fedf3dc05dd9b921"
DIAG_BRANCH = "review/novaos112-shard8-offline-diagnostic"
DIAG_WORKFLOW = ".github/workflows/novaos112-shard8-selector-diagnostic.yml"
DIAG_WORKFLOW_ID = 473323575
DIAG_TREE = "0f1352cd9b29cf02e41ebd1049cf206d87fa5047"
DIAG_NAME = "novaos112-shard8-selector-diagnostic-metadata"
DIAG_UPLOAD = "Retain sanitized diagnostic metadata"
DIAG_STEPS = {
    "Bind exact development source (not release certification)",
    "Prepare pinned API 37 and compiler",
    "Verify the pinned Tesseract model before compilation",
    "Compile exact debug app and instrumentation, no release signer or APK upload",
    "Prepare API 37 emulator", "Prepare immutable runner-local diagnostic script",
    "Synthetic Android feature verification", "Require exact synthetic Android test inventory",
    DIAG_UPLOAD, "Clean runner-local package and debug signer",
}
DIAG_FILES = {
    "android17-sdk-source.properties", "android17-sdk.json", "android-inventory.json",
    "app-debug-androidTest.apk.debug-certs.txt", "app-debug.apk.debug-certs.txt",
    "debug-apk-sha256.txt", "effective-debug-manifest-sha256.txt", "network-scope.txt",
    "provenance.txt", "version-code.txt", "version-name.txt",
}
TESS_SHA = "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2"


def record():
    item = runtime.read_json(RECORD)
    require(item["schema"] == 1 and item["scope"] == "SHARD8_RECOVERY_ORIGINAL_EVIDENCE_NOT_CERTIFICATION"
            and (item["original_source"], item["original_tree"], item["original_run"],
                 item["original_attempt"], item["plan_sha256"]) == (SOURCE, TREE, RUN, ATTEMPT, PLAN_SHA)
            and item["expected"] == {"android": 1729, "jvm": 1346, "recovery_android": 230}
            and [x["shard"] for x in item["retained"]] == list(range(1, 8))
            and item["correction"]["diagnostic_run"] == 52579371569
            and item["correction"]["diagnostic_source"] == "06d78057e06f8da6da9cebbea7014dd0e59fd176",
            "Wrong reviewed recovery record")
    ids = [item["original_inputs"]["id"], item["recipient"]["id"],
           item["correction"]["diagnostic_artifact"], *[x["id"] for x in item["retained"]]]
    require(len(ids) == len(set(ids)), "Repeated original artifact ID")
    return item


def original_run(api):
    run = api.get(f"actions/runs/{RUN}")
    require(run.get("id") == RUN and run.get("run_attempt") == ATTEMPT
            and run.get("head_sha") == SOURCE and run.get("head_commit", {}).get("tree_id") == TREE
            and run.get("head_branch") == evidence.BUILD112_BRANCH and run.get("event") == "push"
            and evidence.matching_path(run.get("path"), evidence.WORKFLOW_PATH, evidence.BUILD112_BRANCH)
            and all(same_repository(run.get(k)) for k in ("repository", "head_repository"))
            and all(owner(run.get(k)) for k in ("actor", "triggering_actor"))
            and run.get("status") == "completed" and run.get("conclusion") == "failure",
            "Original exact owner run changed")
    workflow = api.get(f"actions/workflows/{run['workflow_id']}")
    require(workflow.get("id") == run["workflow_id"] and workflow.get("path") == evidence.WORKFLOW_PATH,
            "Original security workflow registration changed")
    return run


def authenticate(api, run, job, catalog, pin, upload, dest=None):
    observed = collector.artifact_for(catalog, pin["name"])
    require(observed["id"] == pin["id"] and observed["digest"] == "sha256:" + pin["sha256"],
            "Pinned artifact differs: " + pin["name"])
    raw, proof = collector.authenticate_artifact(api, run, job, observed, pin["name"], upload)
    # Keep the downloaded ZIP byte-for-byte; extraction uses the original
    # bounded archive validator and separately verifies every receipt hash.
    with (ROOT / "archives" / (pin["name"] + ".zip")).open("xb") as stream:
        stream.write(raw)
    identity = {"id": pin["id"], "name": pin["name"], "sha256": proof.sha256,
                "job_id": job["id"], "attempt": job["run_attempt"]}
    if dest is not None:
        return evidence.read_archive(raw, observed, dest), identity
    return raw, identity


def verify_plan(item, shared, receipt):
    plan_path = shared / "plan.json"
    require(sha256_file(plan_path) == PLAN_SHA, "Original plan bytes changed")
    plan = runtime.read_json(plan_path)
    require(plan["schema"] == receipt["schema"] == 1 and receipt["decision"] == "PASS"
            and receipt["attempt"] == 1 and all(receipt[k] == plan[k] for k in evidence.BINDINGS)
            and (plan["source"], plan["tree"], plan["run_id"]) == (SOURCE, TREE, RUN),
            "Original preparation receipt binding changed")
    require([s["shard"] for s in plan["shards"]] == list(range(1, 9))
            and plan["shards"][7]["work"] == item["shard8_work"], "Original shard work differs")
    all_cases = [case for s in plan["shards"] for task in s["work"] for case in task["cases"]]
    jvm = plan["jvm_cases"]
    require(len(all_cases) == len(set(all_cases)) == 1729 and len(jvm) == len(set(jvm)) == 1346,
            "Original Android or JVM inventory incomplete")
    cases = [case for work in plan["shards"][7]["work"] for case in work["cases"]]
    require(len(cases) == 230 and item["correction"]["test"] in cases
            and all(work["fixture"] is None for work in plan["shards"][7]["work"]),
            "Unexpected recovery work or dedicated fixture")
    for file, key in ((runtime.APP, "app_sha256"), (runtime.TEST, "instrumentation_sha256"),
                      (runtime.OUT / "discovery.txt", "discovery_sha256"),
                      (runtime.OUT / "toolchain.json", "toolchain_sha256"),
                      (runtime.OUT / "photo-package-verification.json", "model_package_receipt_sha256")):
        require(sha256_file(shared / file) == plan[key], "Original input digest mismatch: " + str(file))
    require(sha256_file(BASELINE) == plan["baseline_sha256"], "Historical baseline changed")
    exact_cases(discovered_cases((shared / runtime.OUT / "discovery.txt").read_text()),
                set(all_cases), "Original Android discovery")
    exact_cases(xml_cases(shared / runtime.JVM), set(jvm), "Original JVM execution")
    require(sha256_file(shared / runtime.MODEL) == TESS_SHA, "Original Tesseract model differs")
    runtime.verify_apk_metadata(shared)
    runtime.verify_input_hashes(shared, plan)
    runtime.verify_compose_seed(shared / "novaos100-compose-seed")
    same_text(shared / runtime.OUT / "source-sha.txt", SOURCE)
    same_text(shared / runtime.OUT / "source-tree.txt", TREE)
    same_text(shared / runtime.OUT / "runtime-exit-status.txt", "0")
    scope = approved_review(REVIEW.read_bytes())
    scope = {**scope, "sha256": REVIEW_SHA256, "source": SOURCE, "tree": TREE}
    for key in ("product_source", "product_tree", "model_admission_sha256",
                "required_inventory_sha256", "runtime_aar_sha256",
                "build111_inventory_sha256", "qualification_pin_sha256"):
        require(plan[key] == scope[key], "Original independently reviewed scope mismatch: " + key)
    require(plan["scope_sha256"] == REVIEW_SHA256, "Original approved scope pin changed")
    check_local_authenticated_receipt(scope, shared / runtime.OUT / "focused-preview.json")
    # The old candidate's authenticated preparation archive establishes
    # origin. Verify its actual package assets and native libraries independently
    # against unchanged canonical reviewed inputs in the recovery checkout.
    from_reviewed_checkout(Path.cwd(), shared / runtime.APP,
                           shared / runtime.OUT / "photo-package-verification.json", scope)
    return plan


def verify_retained(receipt, plan, pin, root, shared):
    shard, attempt = pin["shard"], pin["attempt"]
    require(receipt["schema"] == 1 and receipt["decision"] == "PASS"
            and receipt["shard"] == shard and receipt["attempt"] == attempt
            and receipt["plan_sha256"] == PLAN_SHA and all(receipt[k] == plan[k] for k in evidence.BINDINGS),
            "Original retained shard receipt mismatch")
    cases = receipt["android_cases"]
    require(isinstance(cases, list) and len(cases) == len(set(cases)), "Original shard duplicate cases")
    expected = {c for task in plan["shards"][shard - 1]["work"] for c in task["cases"]}
    exact_cases(set(cases), expected, f"Original retained shard {shard}")
    exact_cases(runtime.verify_shard_reports(root, shared, plan, shard), expected, f"Original shard reports {shard}")
    return len(cases)


def verify_recipient(root, receipt, plan, shared):
    # The canonical verifier's class-archive path depends on GITHUB_REF.
    # Reuse its exact selector and report contract with an explicit original
    # archive root, rather than spoofing the original workflow environment.
    from novaos107_recipient_probe import choice
    from novaos107_connected_classes import ARCHIVE
    selection, cases = choice(plan)
    out = root / runtime.OUT
    same_text(out / "broad-batches.txt", selection)
    batch = out / "broad-results/batch-1"
    require({p.name for p in batch.parent.iterdir()} == {"batch-1"}, "Extra original recipient batch")
    same_text(batch / "gradle-status.txt", "0")
    exact_cases(xml_cases(batch), set(cases), "Exact original recipient cases")
    same_text(out / "runtime-exit-status.txt", "0")
    same_text(out / "fixture-cleanup-status.txt", "0")
    require(runtime.read_json(out / "toolchain-proof.json") ==
            {"sha256": plan["toolchain_sha256"], "decision": "PASS"}, "Wrong original recipient toolchain")
    expected = {"decision": "PASS", "diagnostic_only": True, "selection": selection, "cases": cases,
                "source": plan["source"], "tree": plan["tree"], "run_id": plan["run_id"],
                "app_sha256": plan["app_sha256"], "instrumentation_sha256": plan["instrumentation_sha256"],
                "class_archive_sha256": sha256_file(shared / ARCHIVE)}
    require({k: v for k, v in receipt.items() if k != "files"} == expected, "Original recipient receipt changed")


def verify_diagnostic(raw, correction, shared):
    with ZipFile(BytesIO(raw)) as archive:
        entries = archive.infolist()
        require(len(entries) == len(DIAG_FILES) and {e.filename for e in entries} == DIAG_FILES
                and sum(e.file_size for e in entries) <= 1 << 20, "Unexpected diagnostic metadata inventory")
        for entry in entries:
            path = PurePosixPath(entry.filename)
            require(not path.is_absolute() and len(path.parts) == 1 and not entry.is_dir()
                    and S_IFMT(entry.external_attr >> 16) in (0, S_IFREG) and not entry.flag_bits & 1,
                    "Unsafe diagnostic metadata entry")
        provenance = ("scope=SHARD8_SELECTOR_DEBUG_DIAGNOSTIC_NOT_CERTIFICATION\n"
                      f"product={correction['diagnostic_source']}\n"
                      f"product_tree={DIAG_TREE}\n"
                      f"workflow_commit={correction['diagnostic_source']}\n"
                      f"run={correction['diagnostic_run']}\nattempt=1\n")
        require(archive.read("provenance.txt").decode() == provenance, "Diagnostic provenance differs")
        case = correction["test"]
        inv = json.loads(archive.read("android-inventory.json"), object_pairs_hook=unique_receipt_object)
        require(inv == {"count": 1, "exact": True, "expected": [case], "observed": [{"case": case, "status": "pass"}],
                        "pass": True, "required_count": 1, "scope": "SYNTHETIC_DEBUG_DIAGNOSTIC_ONLY"},
                "Corrected diagnostic did not pass its exact single case")
        require(archive.read("android17-sdk.json") == (shared / runtime.OUT / "android17-sdk.json").read_bytes()
                and archive.read("version-code.txt") == b"112\n"
                and archive.read("version-name.txt") == b"2.6.9-TEST-ONLY\n",
                "Unexpected corrected diagnostic platform or debug version")
        target = ROOT / "diagnostic"
        target.mkdir()
        for entry in entries:
            with (target / entry.filename).open("xb") as stream:
                stream.write(archive.read(entry))


def diagnostic(api, item, shared):
    correction = item["correction"]
    run = collector.owner_run(api, correction["diagnostic_run"], correction["diagnostic_source"], DIAG_TREE,
                              DIAG_BRANCH, DIAG_WORKFLOW, completed=True)
    require(run["workflow_id"] == DIAG_WORKFLOW_ID and run["run_attempt"] == 1
            and all(owner(run.get(k)) for k in ("actor", "triggering_actor")), "Wrong correction diagnostic owner/run")
    job = collector.successful(collector.jobs(api, run, 1)["jobs"], "focused", DIAG_STEPS)
    require(job["id"] == correction["diagnostic_job"], "Correction diagnostic job changed")
    catalog = collector.pages(api, f"actions/runs/{run['id']}/artifacts", "artifacts")
    raw, identity = authenticate(api, run, job, catalog,
          {"id": correction["diagnostic_artifact"], "sha256": correction["diagnostic_sha256"], "name": DIAG_NAME},
          DIAG_UPLOAD)
    verify_diagnostic(raw, correction, shared)
    require(api.get(f"actions/runs/{run['id']}") == run, "Diagnostic run changed during admission")
    return {**identity, "run_id": run["id"], "source": correction["diagnostic_source"], "tree": DIAG_TREE}


def admit(api, current):
    item = record()
    repo = os.environ["GITHUB_REPOSITORY"]
    workflow = os.environ["GITHUB_WORKFLOW_REF"].removeprefix(repo + "/").split("@", 1)[0]
    live = collector.owner_run(api, current["run_id"], current["source"], current["tree"],
                               current["branch"], workflow, completed=False)
    require(all(owner(live.get(k)) for k in ("actor", "triggering_actor")), "Wrong current recovery run owner")
    run = original_run(api)
    attempts = {n: collector.jobs(api, run, n) for n in range(1, ATTEMPT + 1)}
    latest = evidence.latest_jobs(run, attempts)
    require(latest[evidence.job_name(8)][1]["conclusion"] == "failure", "Original shard 8 failure missing")
    catalog = collector.pages(api, f"actions/runs/{RUN}/artifacts", "artifacts")
    prep = collector.successful(attempts[1]["jobs"], collector.PREPARE_JOB, collector.PREPARE_STEPS | {
        "Verify the exact Build 112 protected scope", "Verify retained exact Build 112 case and fixture inventory"})
    ROOT.mkdir(parents=True, exist_ok=False)
    (ROOT / "archives").mkdir()
    (ROOT / "retained").mkdir()
    shared = ROOT / "original"
    receipt, prepared = authenticate(api, run, prep, catalog, item["original_inputs"], collector.PREPARE_UPLOAD, shared)
    plan = verify_plan(item, shared, receipt)
    retained = []
    for pin in item["retained"]:
        number = pin["shard"]
        attempt, job = latest[evidence.job_name(number)]
        require(attempt == pin["attempt"] and pin["name"] == evidence.artifact_name(number, attempt)
                and evidence.successful_job(job, evidence.MANDATORY_STEPS), "Original passing producer changed")
        destination = ROOT / "retained" / f"shard-{number}"
        receipt, identity = authenticate(api, run, job, catalog, pin, evidence.SHARD_UPLOAD, destination)
        count = verify_retained(receipt, plan, pin, destination, shared)
        retained.append({**identity, "shard": number, "cases": count})
    require(sum(x["cases"] for x in retained) == 1499, "Original seven-shard case total differs")
    from novaos107_recipient_probe import NAME, UPLOAD, artifact_name
    require(item["recipient"]["name"] == artifact_name(evidence.BUILD112_BRANCH), "Wrong original recipient name")
    recipient_job = collector.successful(attempts[1]["jobs"], "Focused authenticated APK recipient diagnostic",
                     {"Verify shared security inputs", "Run focused recipient diagnostic",
                      "Remove disposable security fixtures", NAME, UPLOAD})
    recipient_path = ROOT / "recipient"
    receipt, recipient = authenticate(api, run, recipient_job, catalog, item["recipient"], UPLOAD, recipient_path)
    verify_recipient(recipient_path, receipt, plan, shared)
    corrected = diagnostic(api, item, shared)
    require(api.get(f"actions/runs/{RUN}") == run, "Original run changed during admission")
    compose = Path(os.environ["RUNNER_TEMP"]) / "novaos100-compose-seed"
    copytree(shared / compose.name, compose)
    runtime.initialize_compose_seed()
    data = {"schema": 1, "scope": "ORIGINAL_EVIDENCE_ADMITTED_FOR_SHARD8_RECOVERY_NOT_CERTIFICATION",
            "execution": current, "original_run": RUN, "original_attempt": ATTEMPT, "plan_sha256": PLAN_SHA,
            "original_inputs": prepared, "recipient": recipient, "retained": retained, "diagnostic": corrected,
            "original_app_sha256": plan["app_sha256"], "original_instrumentation_sha256": plan["instrumentation_sha256"]}
    runtime.write_json(ADMISSION, data)
    return data


if __name__ == "__main__":
    from novaos112_shard8_recovery_guard import guard
    current = guard("bootstrap")
    admit(GitHub(os.environ.pop("GH_TOKEN", "")), current)
    guard("admitted")
    print("PASS: original seven-shard evidence and correction diagnostic admitted for isolated recovery; NOT CERTIFICATION")
