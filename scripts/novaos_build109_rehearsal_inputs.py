"""Authenticate and reuse the exact retained Build 109 unsigned inputs; no compiler or key access."""
import argparse
from hashlib import sha256
from pathlib import Path
import os
import subprocess
from zipfile import ZipFile

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_baseline import digest_file
from novaos_build100_evidence import ArtifactPin
from novaos_build100_intake import commit_tree, git, require
from novaos_build104_dispatch import owner
from novaos_build104_receipts import latest_job, parse, verified_run
from novaos107_rehearsal_artifact import artifact, authenticated_archive
from novaos_build109_rehearsal_pins import *
from novaos_build109_rehearsal_runtime import check_fixture_manifest, check_original_signature, hosted_context
from novaos_build109_release_assets import inspect_candidate
from verify_signed_upgrade1711 import verify as verify_payload, SIGNATURE

APP_JOB_NAME = "Exact reviewed unsigned production-equivalent package"
FIXTURE_JOB_NAME = "Compile exact Build 108 populated-upgrade instrumentation"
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

def preparation(api):
    run = verified_run(api, PREP_RUN, None, PREP_WORKFLOW, PREP_SOURCE, PREP_TREE, PREP_BRANCH, "push")
    require(run["run_attempt"] == 1 and owner(run["actor"]) and owner(run["triggering_actor"]),
            "Preparation must be the first exact owner run")
    app = latest_job(api, run, APP_JOB_NAME, {"Admit exact owner push and temporary qualification scope",
        "Authenticate prior independent manifest witnesses, version-only transform and admitted producer",
        "Verify exact unsigned production-equivalent APK", APP_UPLOAD, TEXT_UPLOAD,
        "Dispose of runner-local admitted binaries"})
    fixture_run = verified_run(api, FIXTURE_RUN, None, FIXTURE_WORKFLOW, FIXTURE_SOURCE, FIXTURE_TREE, FIXTURE_BRANCH, "push")
    require(fixture_run["run_attempt"] == 1 and owner(fixture_run["actor"]) and owner(fixture_run["triggering_actor"]),
            "Corrected fixture must be the first exact owner run")
    fixture = latest_job(api, fixture_run, FIXTURE_JOB_NAME, {"Authenticate frozen product and original release evidence",
        "Reproduce previously authenticated fixture and advance to versions 108 and 109",
        "Compile baseline ABI instrumentation without production credentials", FIXTURE_UPLOAD,
        "Clean disposable unsigned worktrees"})
    require(app["id"] == APP_JOB and fixture["id"] == FIXTURE_JOB, "Wrong preparation jobs")
    for source, tree in ((PREP_SOURCE, PREP_TREE), (FIXTURE_SOURCE, FIXTURE_TREE)):
        wrapper = api.get(f"git/commits/{source}")
        require(wrapper["sha"] == source and wrapper["tree"]["sha"] == tree
                and [p["sha"] for p in wrapper["parents"]] == [CANDIDATE], "Preparation wrapper differs from exact product")
    for identity, name, digest, size, run_id, head, branch in (
          (APP_ARTIFACT, "novaos109-rehearsal-app-attempt-1", APP_ARCHIVE, 103542845, PREP_RUN, PREP_SOURCE, PREP_BRANCH),
          (FIXTURE_ARTIFACT, "novaos109-rehearsal-fixture-attempt-1", FIXTURE_ARCHIVE, FIXTURE_ARCHIVE_SIZE, FIXTURE_RUN, FIXTURE_SOURCE, FIXTURE_BRANCH)):
        meta = api.get(f"actions/artifacts/{identity}")
        source = meta["workflow_run"]
        require(meta["id"] == identity and meta["name"] == name and meta["size_in_bytes"] == size
                and meta["expired"] is False and meta["digest"] == "sha256:" + digest
                and source["id"] == run_id and source["head_sha"] == head
                and source["head_branch"] == branch and source["repository_id"] == source["head_repository_id"] == 1374324372,
                "Preparation transfer expired or changed")
    return run, app, fixture_run, fixture

def verify_app_receipt(raw, producer):
    record = parse(same_digest(raw, APP_RECEIPT, "unsigned package receipt"))
    same_digest(producer, PRODUCER_RECEIPT, "approved producer receipt")
    identity = record["identity"]
    require(record["product_commit"] == CANDIDATE and record["derivative_commit"] == "4358907daca1f5c12375d0cfa07aec5cf7b40660"
            and record["status"] == "unsigned-candidate-verified-for-rehearsal" and record["apk_retained"] is True
            and record["checks"] == CHECKS and record["runtime_aar_sha256"] == "8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e"
            and identity["sha256"] == APP_SHA256 and identity["bytes"] == 222828732
            and identity["package"] == "uk.co.traynor.privategallery" and identity["versionCode"] == 109
            and identity["versionName"] == "2.6.6" and identity["signed"] is False
            and identity["expected_manifest_sha256"] == "6f9d3c9158d3d7b6ecdecba177aa49bd5571834fadacdac9931dfc3f54003a07"
            and identity["merged_manifest_contract_sha256"] == "f9de867ea58f231b240e70b7b378ec3ccb0fecbfdab49263475c46e94823f26b"
            and identity["source_manifest_declarations_checked"] == 74, "Incomplete package verification")
    return record

def verify_fixture_receipt(raw):
    r = parse(same_digest(raw, FIXTURE_RECEIPT, "compiled fixture receipt"))
    require(r["decision"] == "COMPILED" and r["source"] == CANDIDATE and r["tree"] == CANDIDATE_TREE
            and r["baseline"] == BASELINE and r["baseline_tree"] == BASELINE_TREE
            and r["prior_controls"] == "f8ea05fac160e3060f0f09800aae381cb7197c6e"
            and r["prior_fixture_sha256"] == "2c251f0c0274eb00b22251973b13639edb47a86e69e7b38304248c95c780996a"
            and r["prior_107_fixture_sha256"] == "24fbabee059c7ee16bed43944262c302b169cd96e57d9691fd682b89aa51cd9d"
            and r["prior_108_fixture_sha256"] == "365ec05336e5eab064d20d5c1e31787c471042f1d91f5ea7a355d1b5c8a20b71"
            and r["fixture_sha256"] == "c881690527526d2b2c76773067a8dcd3bfc1d523af28cca224c16981e5806a34"
            and r["baseline_gradle_sha256"] == "f0a1dd599125aceae1e07d1956556f8fce13a9d820efe7c975f779a6a0e94445"
            and r["transformed_gradle_sha256"] == "624a8b1299f289e1ad9d55c816ff94ed8c1c274890ca8ff4ac4f1013b10d058c"
            and r["instrumentation_sha256"] == FIXTURE_SHA256, "Wrong populated fixture provenance")
    return r

def verify_combined_review(raw, recovery_raw):
    review = parse(same_digest(raw, INDEPENDENT_REVIEW_SHA256, "independent combined review"))
    recovery = parse(same_digest(recovery_raw, RECOVERY_RECEIPT, "review-only recovery receipt"))
    proof = review["independent_full_receipt"]
    require(review["decision"] == "INDEPENDENT_COMBINED_EVIDENCE_PASS_NOT_PRODUCTION_RELEASE"
            and review["origin_run_id"] == 51952860302 and review["origin_run_conclusion"] == "failure"
            and review["origin_aggregate_conclusion"] == "failure"
            and review["source"] == "f1f04ebbefd8f55f188da3b78431fcec9de6f2ce"
            and review["tree"] == "d2ff9f65f8f7582ffcb923a69b3e3b9a9fa2c834"
            and review["recovery"]["run_id"] == RECOVERY_RUN
            and review["recovery"]["job_id"] == RECOVERY_JOB and review["recovery"]["artifact_id"] == RECOVERY_ARTIFACT
            and review["recovery"]["artifact_digest"] == "sha256:" + RECOVERY_ARCHIVE
            and review["recovery"]["separate_identity"] is True
            and sorted(s["shard"] for s in review["original_shards"]) == [1,3,4,5,6,7,8]
            and sum(s["android_cases"] for s in review["original_shards"]) == 1531
            and review["recovery"]["android_cases"] == 137
            and recovery["decision"] == "REVIEW_REQUIRED_NOT_CERTIFICATION"
            and recovery["origin_source"] == review["source"] and recovery["origin_tree"] == review["tree"]
            and recovery["origin_run_id"] == review["origin_run_id"]
            and recovery["original_plan_sha256"] == review["origin_plan_sha256"]
            and recovery["recovered_shard"] == 2 and recovery["recovered_android_cases"] == 137
            and recovery["all_android_cases"] == proof["android_cases"] == 1668
            and recovery["jvm_cases"] == proof["jvm_cases"] == 1241 and proof["decision"] == "PASS"
            and proof["debug_apk_sha256"] == review["app_sha256"]
            and proof["source_sha"] == review["source"] and proof["source_tree"] == review["tree"]
            and set(recovery["full_proof"]) == {"api_level","arm64_libtor_sha256","arm64_runtime_receipt_sha256",
                "backup_restart_boundaries","broad_cases","guardian_checkpoints","owned_route_cases","tor_aar_sha256",
                "tor_origin_completed_gets","tor_provenance_sha256","tor_refusal_cases"}
            and {k:proof[k] for k in recovery["full_proof"]} == recovery["full_proof"],
            "Independent review or recovered evidence differs")
    return review

def authenticate_combined_review(api):
    from io import BytesIO
    run = verified_run(api, RECOVERY_RUN, None, ".github/workflows/novaos109-shard2-recovery.yml",
                       "9b8f464baa26db472ae7161cb2e8276f2cace5f7", "fd9763d503caf0b6969f26a719e914accd5d26fc",
                       "review/novaos109-shard2-recovery-v3", "push")
    require(run["run_attempt"] == 1 and owner(run["actor"]) and owner(run["triggering_actor"]), "Wrong recovery authority")
    job = latest_job(api, run, "Recover Android 17 security shard 2 only",
                     {"Authenticate original shared inputs and seven original shard receipts",
                      "Run original complete Android security shard 2", "Remove disposable security fixtures",
                      "Verify complete recovered shard results", "Verify all original case reports with recovered shard (review only)",
                      "Retain recovery-only evidence for independent admission"})
    require(job["id"] == RECOVERY_JOB, "Wrong recovery aggregation job")
    archive, _ = authenticated_archive(api, run, job, ArtifactPin(RECOVERY_RUN, 1, RECOVERY_JOB, RECOVERY_ARTIFACT, RECOVERY_ARCHIVE),
                  "novaos109-shard2-recovery-v3-review-only", "Retain recovery-only evidence for independent admission", 64 << 20, exact_catalog=True)
    with ZipFile(BytesIO(archive)) as z:
        name = "novaos109-recovery-review/recovery-review.json"
        require(z.namelist().count(name) == 1 and z.getinfo(name).file_size < (1 << 20), "Missing bounded recovery review")
        review = verify_combined_review((Path(__file__).resolve().parents[1]/INDEPENDENT_REVIEW_PATH).read_bytes(), z.read(name))
    origin=api.get("actions/runs/51952860302")
    require(origin["id"] == 51952860302 and origin["head_sha"] == review["source"]
            and origin["head_commit"]["tree_id"] == review["tree"] and origin["conclusion"] == "failure"
            and origin["status"] == "completed" and origin["repository"]["id"] == origin["head_repository"]["id"] == 1374324372
            and origin["event"] == "push" and owner(origin["actor"]), "Original evidence provenance differs")
    origin_commit=api.get(f"git/commits/{review['source']}")
    require(origin_commit["sha"] == review["source"] and origin_commit["tree"]["sha"] == review["tree"]
            and [p["sha"] for p in origin_commit["parents"]] == [CANDIDATE], "Original certified wrapper is not the exact product")
    for row in review["original_shards"]:
        meta=api.get(f"actions/artifacts/{row['artifact_id']}")
        require(meta["id"] == row["artifact_id"] and meta["expired"] is False
                and meta["digest"] == row["artifact_digest"] and meta["workflow_run"]["id"] == origin["id"]
                and meta["workflow_run"]["head_sha"] == review["source"], "Original passing shard evidence expired or changed")
    return review

def authenticate_evidence(api):
    run, app, fixture_run, fixture = preparation(api)
    text = artifact(api, run, app, ArtifactPin(PREP_RUN, 1, APP_JOB, TEXT_ARTIFACT, TEXT_ARCHIVE),
            "novaos109-rehearsal-package-metadata-attempt-1", TEXT_UPLOAD,
            {"unsigned-package-receipt.json", "provenance.txt", "unsigned-preflight-auth.json",
             "producer-reuse.json", "android17-sdk.json", "cleanup.txt", "version-only-manifest-receipt.json"}, 1 << 20)
    verify_app_receipt(text["unsigned-package-receipt.json"], text["producer-reuse.json"])
    fixture_data = artifact(api, fixture_run, fixture, ArtifactPin(FIXTURE_RUN, 1, FIXTURE_JOB, FIXTURE_ARTIFACT, FIXTURE_ARCHIVE),
             "novaos109-rehearsal-fixture-attempt-1", FIXTURE_UPLOAD,
             {"android17-sdk-source.properties", "android17-sdk.json", FIXTURE_MEMBER, "fixture-inputs.json"}, 32 << 20)
    verify_fixture_receipt(fixture_data["fixture-inputs.json"])
    same_digest(fixture_data[FIXTURE_MEMBER], FIXTURE_SHA256, "corrected baseline fixture bytes")
    authenticate_combined_review(api)
    # Bind the complete immutable preparation and security pinset into the accepted intent.
    return sha256(canonical(list(PREPARATION_EVIDENCE)).encode()).hexdigest()

def verify_unsigned(path, tools):
    require(path.is_file() and not path.is_symlink() and digest_file(path) == APP_SHA256, "Wrong unsigned APK")
    badging = subprocess.check_output([tools / "aapt2", "dump", "badging", path], text=True, timeout=90).splitlines()
    package = "package: name='uk.co.traynor.privategallery' versionCode='109' versionName='2.6.6'"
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
    hosted_context(os.environ, authority)
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos109-intake" and not root.is_symlink(), "Unexpected intake")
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
    run, app, fixture_run, fixture = preparation(api)
    app_data = artifact(api, run, app, ArtifactPin(PREP_RUN, 1, APP_JOB, APP_ARTIFACT, APP_ARCHIVE),
             "novaos109-rehearsal-app-attempt-1", APP_UPLOAD, {APP_MEMBER, APP_REC_MEMBER, PRODUCER_MEMBER}, 256 << 20)
    verify_app_receipt(app_data[APP_REC_MEMBER], app_data[PRODUCER_MEMBER])
    same_digest(app_data[APP_MEMBER], APP_SHA256, "unsigned app bytes")
    fixture_data = artifact(api, fixture_run, fixture, ArtifactPin(FIXTURE_RUN, 1, FIXTURE_JOB, FIXTURE_ARTIFACT, FIXTURE_ARCHIVE),
             "novaos109-rehearsal-fixture-attempt-1", FIXTURE_UPLOAD,
             {"android17-sdk-source.properties", "android17-sdk.json", FIXTURE_MEMBER, "fixture-inputs.json"}, 32 << 20)
    verify_fixture_receipt(fixture_data["fixture-inputs.json"])
    same_digest(fixture_data[FIXTURE_MEMBER], FIXTURE_SHA256, "baseline fixture bytes")
    directory = root / "transfer"
    directory.mkdir(mode=0o700)
    for name, data in (("app-unsigned.apk",app_data[APP_MEMBER]),("compiled-instrumentation.apk",fixture_data[FIXTURE_MEMBER])):
        with (directory/name).open("xb") as f: f.write(data)
        (directory/name).chmod(0o400)
    (directory/"prepared-inputs.json").write_text(canonical(prepared_manifest(authority))+"\n")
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
