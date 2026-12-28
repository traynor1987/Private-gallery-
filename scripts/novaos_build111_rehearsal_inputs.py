"""Authenticate and reuse the exact retained Build 111 unsigned inputs; no compiler or key access."""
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
from novaos107_rehearsal_artifact import artifact
from novaos_build111_rehearsal_pins import *
from novaos_build111_certification_history import certification_attempt_jobs
from novaos_build111_rehearsal_runtime import check_fixture_manifest, check_original_signature, hosted_context
from novaos_build111_release_assets import inspect_candidate
from verify_signed_upgrade1711 import verify as verify_payload, SIGNATURE

APP_JOB_NAME = "Exact reviewed unsigned production-equivalent package"
FIXTURE_JOB_NAME = "Compile exact Build 110 populated-upgrade instrumentation"
APP_UPLOAD = "Transfer verified unsigned APK for the protected rehearsal"
FIXTURE_UPLOAD = "Retain authenticated temporary baseline fixture"
TEXT_UPLOAD = "Retain exact bounded manifest text evidence"
APP_MEMBER = "nova107-rehearsal-app/app-unsigned.apk"
APP_REC_MEMBER = "nova107-unsigned-package-evidence/unsigned-package-receipt.json"
PRODUCER_MEMBER = "nova107-unsigned-package-evidence/producer-reuse.json"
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
               FIXTURE_ARTIFACT, FIXTURE_ARCHIVE_SIZE)
    commits = (PREP_SOURCE, PREP_TREE, FIXTURE_SOURCE, FIXTURE_TREE)
    digests = (APP_ARCHIVE, APP_SHA256, APP_RECEIPT, PRODUCER_RECEIPT,
               TEXT_ARCHIVE, FIXTURE_ARCHIVE, FIXTURE_SHA256, FIXTURE_RECEIPT,
               *PREPARATION_EVIDENCE)
    require(all(type(value) is int and value > 0 for value in numbers)
            and all(is_sha(value) for value in commits)
            and all(is_sha(value, 64) for value in digests),
            "Build 111 preparation pins have not been authenticated")
    require(APP_ARCHIVE_SIZE <= 256 << 20 and APP_BYTES <= 256 << 20
            and FIXTURE_ARCHIVE_SIZE <= 32 << 20 and TEXT_ARCHIVE_SIZE <= 1 << 20
            and PREP_RUN != FIXTURE_RUN and PREP_SOURCE != FIXTURE_SOURCE
            and len({APP_ARTIFACT, FIXTURE_ARTIFACT, TEXT_ARTIFACT}) == 3,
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


def preparation(api):
    require_complete_pinset()
    run = verified_run(api, PREP_RUN, PREP_WORKFLOW_ID, PREP_WORKFLOW, PREP_SOURCE, PREP_TREE, PREP_BRANCH, "push")
    require(run["run_attempt"] == 1 and owner(run["actor"]) and owner(run["triggering_actor"]),
            "Preparation must be the first exact owner run")
    app = latest_job(api, run, APP_JOB_NAME, {"Admit exact owner push and temporary qualification scope",
        "Authenticate frozen Build 111 aggregate before unsigned preparation",
        "Prepare pinned Android 17 toolchain",
        "Verify the pinned Tesseract model before compilation",
        "Authenticate prior independent manifest witnesses, exact voice manifest delta and admitted producer",
        "Verify exact unsigned production-equivalent APK", APP_UPLOAD, TEXT_UPLOAD,
        "Dispose of runner-local admitted binaries"})
    fixture_run = verified_run(api, FIXTURE_RUN, FIXTURE_WORKFLOW_ID, FIXTURE_WORKFLOW, FIXTURE_SOURCE, FIXTURE_TREE, FIXTURE_BRANCH, "push")
    require(fixture_run["run_attempt"] == 1 and owner(fixture_run["actor"]) and owner(fixture_run["triggering_actor"]),
            "Corrected fixture must be the first exact owner run")
    fixture = latest_job(api, fixture_run, FIXTURE_JOB_NAME, {"Authenticate frozen product and original release evidence",
        "Reproduce previously authenticated fixture and advance to versions 110 and 111",
        "Prepare pinned Android 17 toolchain",
        "Stage the same pinned Tesseract 4.1.0 model for the existing build verifier",
        "Compile baseline ABI instrumentation without production credentials", FIXTURE_UPLOAD,
        "Clean disposable unsigned worktrees"})
    require(app["id"] == APP_JOB and fixture["id"] == FIXTURE_JOB, "Wrong preparation jobs")
    for source, tree in ((PREP_SOURCE, PREP_TREE), (FIXTURE_SOURCE, FIXTURE_TREE)):
        wrapper = api.get(f"git/commits/{source}")
        require(wrapper["sha"] == source and wrapper["tree"]["sha"] == tree
                and [p["sha"] for p in wrapper["parents"]] == [CANDIDATE], "Preparation wrapper differs from exact product")
    for evidence_run, identity, name, digest, size in (
          (run, APP_ARTIFACT, "novaos111-rehearsal-app-attempt-1", APP_ARCHIVE, APP_ARCHIVE_SIZE),
          (run, TEXT_ARTIFACT, "novaos111-rehearsal-package-metadata-attempt-1", TEXT_ARCHIVE, TEXT_ARCHIVE_SIZE),
          (fixture_run, FIXTURE_ARTIFACT, "novaos111-rehearsal-fixture-attempt-1", FIXTURE_ARCHIVE, FIXTURE_ARCHIVE_SIZE)):
        verify_artifact_metadata(api, evidence_run, identity, name, digest, size)
    return run, app, fixture_run, fixture

def verify_app_receipt(raw, producer):
    record = parse(same_digest(raw, APP_RECEIPT, "unsigned package receipt"))
    same_digest(producer, PRODUCER_RECEIPT, "approved producer receipt")
    identity = record["identity"]
    require(record["product_commit"] == CANDIDATE and record["derivative_commit"] == DERIVATIVE
            and record["status"] == "unsigned-candidate-verified-for-rehearsal" and record["apk_retained"] is True
            and record["checks"] == CHECKS and record["runtime_aar_sha256"] == RUNTIME_AAR
            and identity["sha256"] == APP_SHA256 and identity["bytes"] == APP_BYTES
            and identity["package"] == "uk.co.traynor.privategallery" and identity["versionCode"] == 111
            and identity["versionName"] == "2.6.8" and identity["signed"] is False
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
            and r["prior_controls"] == FIXTURE_PRIOR_CONTROLS
            and r["prior_fixture_sha256"] == FIXTURE_PRIOR_SHA256
            and r["prior_107_fixture_sha256"] == FIXTURE_107_SHA256
            and r["prior_108_fixture_sha256"] == FIXTURE_108_SHA256
            and r["prior_109_fixture_sha256"] == FIXTURE_109_SHA256
            and r["prior_110_fixture_sha256"] == FIXTURE_110_SHA256
            and r["fixture_sha256"] == FIXTURE_SOURCE_SHA256
            and r["baseline_gradle_sha256"] == FIXTURE_BASELINE_GRADLE
            and r["transformed_gradle_sha256"] == FIXTURE_TRANSFORMED_GRADLE
            and r["instrumentation_sha256"] == FIXTURE_SHA256, "Wrong populated fixture provenance")
    return r


CERT_AGG_NAME = "Aggregate Android 17 security shards"
CERT_AGG_UPLOAD = "Retain aggregate evidence"
CERT_SHARD_STEPS = {"Verify shared security inputs", "Prepare the same Android 17 toolchain",
                    "Start disposable security fixtures", "Run Android security shard",
                    "Remove disposable security fixtures", "Verify shard results", "Retain shard evidence"}
CERT_INPUT_STEPS = {"Require verified focused preview", "Verify the exact Build 111 protected scope",
                    "Set up exact-source Android 17 preparation", "Prepare exact admitted model and runtime inputs",
                    "Verify the pinned Tesseract model before compilation", "Build and check exact-source debug artifacts",
                    "Run host security gates", "Save resolved Gradle dependencies for shard recipients",
                    "Prepare and identify Android 17 toolchain", "Discover exact APK tests and verify ARM64 runtime",
                    "Verify and plan shared security inputs", "Verify retained exact Build 111 case and fixture inventory",
                    "Retain shared security inputs", "Dispose of private rebuilt source and native inputs"}


def certification_history():
    first = [(f"Android 17 security shard {number}", job, "failure")
             for number, job in CERT_ORIGINAL_FAILURES]
    first += [(f"Android 17 security shard {number}", job, "success")
              for number, attempt, job, *_ in CERT_SHARDS if attempt == 1]
    second = [(f"Android 17 security shard {number}", job, "success")
              for number, attempt, job, *_ in CERT_SHARDS if attempt == 2]
    return {1: sorted(first), 2: sorted(second), 3: []}


def verify_certification_receipt(raw):
    """Verify the complete V4 PASS, not a separate recovery-only qualification."""
    require(len(raw) == CERT_RECEIPT_BYTES, "Wrong certification receipt size")
    r = parse(same_digest(raw, CERT_RECEIPT, "exact V4 certification receipt"))
    require(r["schema"] == 1 and r["decision"] == "PASS" and r["run_id"] == CERT_RUN
            and r["attempt"] == 3 and r["source"] == CERT_SOURCE and r["tree"] == CERT_TREE
            and r["product_source"] == CANDIDATE and r["product_tree"] == CANDIDATE_TREE
            and r["scope_sha256"] == CERT_SCOPE and r["plan_sha256"] == CERT_PLAN
            and r["runtime_aar_sha256"] == RUNTIME_AAR
            and r["android_cases"] == CERT_ANDROID and r["jvm_cases"] == CERT_JVM,
            "Wrong or incomplete Build 111 V4 certification")
    require([(row["shard"], row["attempt"], row["job_id"], row["artifact_id"],
              row["artifact_digest"], row["android_cases"]) for row in r["shards"]]
            == [(number, attempt, job, artifact_id, "sha256:" + digest, cases)
                for number, attempt, job, artifact_id, digest, cases, _ in CERT_SHARDS]
            and sum(row["android_cases"] for row in r["shards"]) == CERT_ANDROID,
            "The exact eight certified shard identities or case counts differ")
    require([item["attempt"] for item in r["attempt_history"]] == [1, 2, 3]
            and {item["attempt"]: sorted((row["name"], row["job_id"], row["conclusion"]) for row in item["shards"])
                 for item in r["attempt_history"]} == certification_history(),
            "Original and repeated shard executions differ from certification")
    require(r["prepare"]["attempt"] == 1 and r["prepare"]["job_id"] == CERT_PREP_JOB
            and r["prepare"]["artifact_id"] == CERT_PREP_ARTIFACT
            and r["prepare"]["artifact_digest"] == "sha256:" + CERT_PREP_ARCHIVE,
            "Certified shared inputs differ")
    fixtures = r["fixtures"]
    require(set(fixtures) == {"api_level", "arm64_libtor_sha256", "arm64_runtime_receipt_sha256",
                             "backup_restart_boundaries", "broad_cases", "guardian_checkpoints",
                             "owned_route_cases", "tor_aar_sha256", "tor_origin_completed_gets",
                             "tor_provenance_sha256", "tor_refusal_cases"}
            and fixtures["api_level"] == 37 and fixtures["backup_restart_boundaries"] == 8
            and fixtures["broad_cases"] == 1542 and fixtures["guardian_checkpoints"] == 2
            and fixtures["owned_route_cases"] == 153
            and sorted(fixtures["tor_origin_completed_gets"].values()) == [1, 7]
            and len(fixtures["tor_refusal_cases"]) == 2
            and all(is_sha(fixtures[name], 64) for name in ("arm64_libtor_sha256",
                    "arm64_runtime_receipt_sha256", "tor_aar_sha256", "tor_provenance_sha256")),
            "Incomplete certified Android 17, Tor, guardian or restart witnesses")
    return r


def authenticate_certification(api):
    run = verified_run(api, CERT_RUN, CERT_WORKFLOW_ID, CERT_WORKFLOW, CERT_SOURCE, CERT_TREE, CERT_BRANCH, "push")
    require(type(run["run_attempt"]) is int and run["run_attempt"] == 3
            and owner(run["actor"]) and owner(run["triggering_actor"]),
            "Wrong exact V4 certification run or authority")
    initial = api.get(f"actions/runs/{CERT_RUN}/attempts/1")
    require(initial["id"] == CERT_RUN and initial["run_attempt"] == 1
            and initial["status"] == "completed" and initial["conclusion"] == "failure"
            and all(initial[k] == run[k] for k in ("head_sha", "head_branch", "event", "workflow_id", "path"))
            and initial["head_commit"]["tree_id"] == CERT_TREE
            and initial["repository"]["id"] == initial["head_repository"]["id"] == 1374324372
            and owner(initial["actor"]) and owner(initial["triggering_actor"]),
            "Original failed attempt has different provenance")
    wrapper = api.get(f"git/commits/{CERT_SOURCE}")
    require(wrapper["sha"] == CERT_SOURCE and wrapper["tree"]["sha"] == CERT_TREE
            and [parent["sha"] for parent in wrapper["parents"]] == [CANDIDATE],
            "Certified V4 wrapper is not the exact product")

    # Normalize GitHub's relisted carried-forward jobs before requiring the
    # specific successful original executions and the one actual shard rerun and aggregate-only retry.
    jobs = certification_attempt_jobs(api, run)
    require(set(jobs) == {1, 2, 3}, "Unexpected certification attempt inventory")
    for attempt, expected in certification_history().items():
        observed = sorted((row["name"], row["id"], row["conclusion"])
                          for row in jobs[attempt] if row["name"].startswith("Android 17 security shard "))
        require(observed == expected, "Certification job attempt history differs")
    first_agg = [row for row in jobs[1] if row["name"] == CERT_AGG_NAME]
    require(len(first_agg) == 1 and first_agg[0]["id"] == CERT_ORIGINAL_AGG_JOB
            and first_agg[0]["status"] == "completed" and first_agg[0]["conclusion"] == "failure",
            "Original aggregate must remain a failed execution")
    second = api.get(f"actions/runs/{CERT_RUN}/attempts/2")
    require(second["id"] == CERT_RUN and second["run_attempt"] == 2
            and second["status"] == "completed" and second["conclusion"] == "failure"
            and all(second[k] == run[k] for k in ("head_sha", "head_branch", "event", "workflow_id", "path"))
            and second["head_commit"]["tree_id"] == CERT_TREE
            and second["repository"]["id"] == second["head_repository"]["id"] == 1374324372
            and owner(second["actor"]) and owner(second["triggering_actor"]),
            "Second failed aggregate attempt has different provenance")
    second_agg = [row for row in jobs[2] if row["name"] == CERT_AGG_NAME]
    require(len(second_agg) == 1 and second_agg[0]["id"] == CERT_SECOND_AGG_JOB
            and second_agg[0]["status"] == "completed" and second_agg[0]["conclusion"] == "failure",
            "Second aggregate must remain a failed execution")
    job = latest_job(api, run, CERT_AGG_NAME, {"Authenticate and aggregate security evidence", CERT_AGG_UPLOAD},
                     inventory=jobs)
    require(job["id"] == CERT_AGG_JOB and job["run_attempt"] == 3, "Wrong certification aggregation job")
    catalog = paged_items(api, f"actions/runs/{CERT_RUN}/artifacts", "artifacts")
    verify_artifact_metadata(api, run, CERT_AGG_ARTIFACT, "novaos-security-aggregate-attempt-3",
                             CERT_AGG_ARCHIVE, CERT_AGG_ARCHIVE_SIZE, catalog=catalog)
    data = artifact(api, run, job, ArtifactPin(CERT_RUN, 3, CERT_AGG_JOB, CERT_AGG_ARTIFACT, CERT_AGG_ARCHIVE),
                    "novaos-security-aggregate-attempt-3", CERT_AGG_UPLOAD, {"receipt.json"}, 1 << 20)
    r = verify_certification_receipt(data["receipt.json"])

    shared = latest_job(api, run, "Prepare shared Android 17 security inputs", CERT_INPUT_STEPS, inventory=jobs)
    require(shared["id"] == CERT_PREP_JOB and shared["run_attempt"] == 1,
            "Wrong certified shared-input job")
    verify_artifact_metadata(api, run, CERT_PREP_ARTIFACT, "novaos-security-inputs-attempt-1",
                             CERT_PREP_ARCHIVE, CERT_PREP_ARCHIVE_SIZE, catalog=catalog)
    for number, attempt, job_id, artifact_id, digest, _, size in CERT_SHARDS:
        name = f"Android 17 security shard {number}"
        shard = latest_job(api, run, name, CERT_SHARD_STEPS, inventory=jobs)
        require(shard["id"] == job_id and shard["run_attempt"] == attempt,
                "Wrong original passing shard job")
        verify_artifact_metadata(api, run, artifact_id, f"novaos-security-shard-{number}-attempt-{attempt}",
                                 digest, size, catalog=catalog)
    require(api.get(f"actions/runs/{CERT_RUN}") == run
            and api.get(f"actions/runs/{CERT_RUN}/attempts/1") == initial
            and api.get(f"actions/runs/{CERT_RUN}/attempts/2") == second
            and paged_items(api, f"actions/runs/{CERT_RUN}/artifacts", "artifacts") == catalog,
            "Certification evidence changed during verification")
    return r


def authenticate_evidence(api):
    run, app, fixture_run, fixture = preparation(api)
    text = artifact(api, run, app, ArtifactPin(PREP_RUN, 1, APP_JOB, TEXT_ARTIFACT, TEXT_ARCHIVE),
            "novaos111-rehearsal-package-metadata-attempt-1", TEXT_UPLOAD,
            {"unsigned-package-receipt.json", "provenance.txt", "unsigned-preflight-auth.json",
             "producer-reuse.json", "android17-sdk.json", "cleanup.txt", "voice-manifest-receipt.json"}, 1 << 20)
    verify_app_receipt(text["unsigned-package-receipt.json"], text["producer-reuse.json"])
    fixture_data = artifact(api, fixture_run, fixture, ArtifactPin(FIXTURE_RUN, 1, FIXTURE_JOB, FIXTURE_ARTIFACT, FIXTURE_ARCHIVE),
             "novaos111-rehearsal-fixture-attempt-1", FIXTURE_UPLOAD,
             {"android17-sdk-source.properties", "android17-sdk.json", FIXTURE_MEMBER, "fixture-inputs.json"}, 32 << 20)
    verify_fixture_receipt(fixture_data["fixture-inputs.json"])
    same_digest(fixture_data[FIXTURE_MEMBER], FIXTURE_SHA256, "corrected baseline fixture bytes")
    authenticate_certification(api)
    # Bind the complete immutable preparation and security pinset into the accepted intent.
    return sha256(canonical(list(PREPARATION_EVIDENCE)).encode()).hexdigest()

def verify_unsigned(path, tools):
    require_complete_pinset()
    require(path.is_file() and not path.is_symlink() and path.stat().st_size == APP_BYTES and digest_file(path) == APP_SHA256, "Wrong unsigned APK")
    badging = subprocess.check_output([tools / "aapt2", "dump", "badging", path], text=True, timeout=90).splitlines()
    package = "package: name='uk.co.traynor.privategallery' versionCode='111' versionName='2.6.8'"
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
            "application_archive_sha256": APP_ARCHIVE, "fixture_archive_sha256": FIXTURE_ARCHIVE}

def verify_collected(root, tools, authority):
    require_complete_pinset()
    hosted_context(os.environ, authority)
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos111-intake" and not root.is_symlink(), "Unexpected intake")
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
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos111-intake"
            and root.is_dir() and not root.is_symlink(), "Unexpected intake")
    run, app, fixture_run, fixture = preparation(api)
    app_data = artifact(api, run, app, ArtifactPin(PREP_RUN, 1, APP_JOB, APP_ARTIFACT, APP_ARCHIVE),
             "novaos111-rehearsal-app-attempt-1", APP_UPLOAD, {APP_MEMBER, APP_REC_MEMBER, PRODUCER_MEMBER}, 256 << 20)
    verify_app_receipt(app_data[APP_REC_MEMBER], app_data[PRODUCER_MEMBER])
    same_digest(app_data[APP_MEMBER], APP_SHA256, "unsigned app bytes")
    fixture_data = artifact(api, fixture_run, fixture, ArtifactPin(FIXTURE_RUN, 1, FIXTURE_JOB, FIXTURE_ARTIFACT, FIXTURE_ARCHIVE),
             "novaos111-rehearsal-fixture-attempt-1", FIXTURE_UPLOAD,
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
