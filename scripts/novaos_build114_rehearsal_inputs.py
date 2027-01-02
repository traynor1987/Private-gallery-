"""Authenticate and reuse the exact retained Build 114 unsigned inputs; no compiler or key access."""
import argparse
from hashlib import sha256
from pathlib import Path
import os
import subprocess
from zipfile import ZipFile
from io import BytesIO
from stat import S_IFMT, S_IFREG

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_baseline import digest_file
from novaos_build100_evidence import ArtifactPin
from novaos_build100_intake import commit_tree, git, is_sha, require
from novaos_build104_dispatch import owner
from novaos_build104_receipts import check_job, latest_job, paged_items, parse, verified_run, attempt_jobs
from novaos107_rehearsal_artifact import artifact, verify_upload_log
from novaos_build114_rehearsal_pins import *
from novaos_build114_rehearsal_runtime import check_fixture_manifest, check_original_signature, hosted_context
from novaos_build114_release_assets import inspect_candidate
from verify_signed_upgrade1711 import verify as verify_payload, SIGNATURE

APP_JOB_NAME = "Preserve exact verified original APK and evidence archives"
FIXTURE_JOB_NAME = "Compile exact Build 113 populated-upgrade instrumentation"
APP_UPLOAD = "Retain original verified ZIP archives without rebuilding or signing"
FIXTURE_UPLOAD = "Retain authenticated temporary baseline fixture"
TEXT_UPLOAD = "Retain exact bounded manifest and JVM text evidence"
APP_MEMBER = "unsigned-114.apk"
APP_REC_MEMBER = "unsigned-package-receipt.json"
PRODUCER_MEMBER = "producer-reuse.json"
APP_NAME = "novaos114-preserved-exact-unsigned-archives-attempt-1"
FIXTURE_NAME = "novaos114-rehearsal-fixture-v2-attempt-1"
CERT_NAME = f"novaos-security-aggregate-attempt-{CERT_ATTEMPT}"
FIXTURE_MEMBER = "compiled-instrumentation.apk"
TRANSFER = {"app-unsigned.apk", "compiled-instrumentation.apk", "prepared-inputs.json"}
CHECKS = ["compile", "lint", "classpath-and-assets", "merged-manifest", "unsigned-zip",
          "no-signer", "backup-exclusions", "pinned-model-and-runtime", "Tor-native",
          "OCR-two-64-bit-ABI", "16KiB-alignment"]

def same_digest(data, expected, label):
    require(sha256(data).hexdigest() == expected, f"Changed {label}")
    return data

def require_complete_pinset():
    numbers = (PREP_RUN, PREP_WORKFLOW_ID, APP_JOB, APP_ARTIFACT, APP_ARCHIVE_SIZE, APP_BYTES,
               ORIGINAL_TEXT_ARTIFACT, ORIGINAL_TEXT_ARCHIVE_SIZE, FIXTURE_RUN, FIXTURE_WORKFLOW_ID, FIXTURE_JOB,
               FIXTURE_ARTIFACT, FIXTURE_ARCHIVE_SIZE, CERT_RUN, CERT_WORKFLOW_ID, CERT_JOB, CERT_ARTIFACT,
               CERT_ARCHIVE_SIZE)
    commits = (CANDIDATE,CANDIDATE_TREE,PUBLISHED_BASELINE,BASELINE_TREE,BASELINE_PRODUCT,PREP_SOURCE,PREP_TREE,
               FIXTURE_SOURCE,FIXTURE_TREE,CERT_SOURCE,CERT_TREE)
    require(type(CERT_ATTEMPT) is int and CERT_ATTEMPT >= 1 and all(type(x) is int and x > 0 for x in numbers) and all(is_sha(x) for x in commits)
            and all(is_sha(x,64) for x in PREPARATION_EVIDENCE)
            and APP_ARCHIVE_SIZE <= 256 << 20 and APP_BYTES <= 256 << 20
            and FIXTURE_ARCHIVE_SIZE <= 32 << 20 and ORIGINAL_TEXT_ARCHIVE_SIZE <= 1 << 20 and CERT_ARCHIVE_SIZE <= 1 << 20
            and len({APP_ARTIFACT,ORIGINAL_TEXT_ARTIFACT,FIXTURE_ARTIFACT,CERT_ARTIFACT}) == 4 and set(SHARDS)==set(range(1,9)),
            "Incomplete or unbounded Build 114 preparation pins")

def verify_fixture_receipt(raw):
    require(sha256(raw).hexdigest() == FIXTURE_RECEIPT, "Fixture receipt differs")
    r = parse(raw)
    require(r["schema"] == 1 and r["decision"] == "COMPILED"
            and r["source"] == CANDIDATE and r["tree"] == CANDIDATE_TREE
            and r["baseline"] == PUBLISHED_BASELINE and r["baseline_tree"] == BASELINE_TREE
            and r["baseline_product"] == BASELINE_PRODUCT and r["prior_controls"] == FIXTURE_PRIOR_CONTROLS
            and r["prior_fixture_sha256"] == FIXTURE_PRIOR_SHA256
            and all(r[f"prior_{n}_fixture_sha256"] == v for n,v in (
                (107,FIXTURE_107_SHA256),(108,FIXTURE_108_SHA256),(109,FIXTURE_109_SHA256),
                (110,FIXTURE_110_SHA256),(111,FIXTURE_111_SHA256),(112,FIXTURE_112_SHA256),(113,FIXTURE_113_SHA256)))
            and all(is_sha(r[k],64) for k in ("fixture_sha256","baseline_gradle_sha256","transformed_gradle_sha256"))
            and r["instrumentation_sha256"] == FIXTURE_SHA256, "Wrong populated fixture provenance")
    # Archive digest fixes the complete receipt including new source and Gradle hashes.
    return r

def verify_aggregate(raw):
    r = parse(raw)
    require(r["schema"] == 1 and r["decision"] == "PASS" and r["attempt"] == CERT_ATTEMPT
            and r["product_source"] == CANDIDATE and r["product_tree"] == CANDIDATE_TREE
            and r["android_cases"] == 1743 and r["jvm_cases"] == 1404
            and r["plan_sha256"] == PLAN_SHA256 and r["scope_sha256"] == SCOPE and r["required_inventory_sha256"] == INVENTORY
            and r["model_admission_sha256"] == MODEL_ADMISSION and r["runtime_aar_sha256"] == RUNTIME_AAR
            and r["build114_inventory_sha256"] == INVENTORY_114 and r["build114_partition_sha256"] == PARTITION and r["model_package_receipt_sha256"] == MODEL_PACKAGE and r["qualification_pin_sha256"] == QUALIFICATION_PIN
            and r["prepare"]["artifact_id"] == 18427023097 and r["prepare"]["attempt"] == 1
            and r["prepare"]["artifact_digest"] in (PREPARED,"sha256:"+PREPARED),
            "Wrong aggregate coverage, scope or immutable shared inputs")
    rows=r["shards"]
    require(len(rows)==8 and {x["shard"] for x in rows}==set(SHARDS)
            and sum(x["android_cases"] for x in rows)==1743, "Incomplete aggregate shard inventory")
    for row in rows:
        a,aid,d=SHARDS[row["shard"]]
        require((row["attempt"],row["artifact_id"],row["artifact_digest"])==(a,aid,"sha256:"+d),
                "Substituted passing shard")
    return r

def authenticate_certification(api):
    run=verified_run(api,CERT_RUN,CERT_WORKFLOW_ID,CERT_WORKFLOW,CERT_SOURCE,CERT_TREE,CERT_BRANCH,"push")
    require(run["run_attempt"]==CERT_ATTEMPT and owner(run["actor"]) and owner(run["triggering_actor"]),"Wrong certification run")
    wrapper=api.get(f"git/commits/{CERT_SOURCE}")
    require(wrapper["tree"]["sha"]==CERT_TREE and [p["sha"] for p in wrapper["parents"]]==[CANDIDATE],"Wrong certification wrapper")
    job=check_job(api.get(f"actions/jobs/{CERT_JOB}"),run,CERT_ATTEMPT,"Aggregate Android 17 security shards",
                  {"Authenticate and aggregate security evidence","Retain aggregate evidence"})
    verify_artifact_metadata(api,run,CERT_ARTIFACT,CERT_NAME,CERT_ARCHIVE,CERT_ARCHIVE_SIZE)
    data=artifact(api,run,job,ArtifactPin(CERT_RUN,CERT_ATTEMPT,CERT_JOB,CERT_ARTIFACT,CERT_ARCHIVE),
                  CERT_NAME,"Retain aggregate evidence",{"receipt.json"},1<<20)
    receipt=verify_aggregate(data["receipt.json"])
    jobs = attempt_jobs(api, run)
    prepare = latest_job(api, run, "Prepare shared Android 17 security inputs", {"Retain shared security inputs"}, inventory=jobs)
    require(prepare["run_attempt"] == 1 and prepare["id"] == receipt["prepare"]["job_id"], "Wrong shared preparation job")
    verify_artifact_metadata(api,run,18427023097,"novaos-security-inputs-attempt-1",PREPARED,128390822)
    recipient = latest_job(api,run,"Focused authenticated APK recipient diagnostic",{"Verify shared security inputs","Run focused recipient diagnostic","Verify focused recipient execution","Retain recipient diagnostic proof"},inventory=jobs)
    require(recipient["run_attempt"] == 1, "Wrong recipient diagnostic")
    verify_artifact_metadata(api,run,18427383138,"novaos114-recipient-probe-attempt-1",RECIPIENT,145197)
    for row in receipt["shards"]:
        shard=row["shard"]; attempt,aid,digest=SHARDS[shard]
        check_job(api.get(f"actions/jobs/{row['job_id']}"),run,attempt,f"Android 17 security shard {shard}",
                  {"Verify shared security inputs","Run Android security shard","Verify shard results","Retain shard evidence"})
        require(latest_job(api,run,f"Android 17 security shard {shard}",{"Verify shard results","Retain shard evidence"},inventory=jobs)["id"] == row["job_id"], "Aggregate does not bind latest original passing shard")
        meta=api.get(f"actions/artifacts/{aid}")
        verify_artifact_metadata(api,run,aid,f"novaos-security-shard-{shard}-attempt-{attempt}",digest,meta["size_in_bytes"])
    return receipt

def read_original_archive(data, size, digest, names, limit):
    require(len(data) == size and sha256(data).hexdigest() == digest, "Original retained archive differs")
    with ZipFile(BytesIO(data)) as z:
        rows=z.infolist()
        require(len(rows)==len(names) and {x.filename for x in rows}==names
                and all(S_IFMT(x.external_attr >> 16) in (0,S_IFREG) and not x.is_dir() for x in rows)
                and sum(x.file_size for x in rows)<=limit, "Wrong original archive inventory")
        return {x.filename:z.read(x) for x in rows}

TEXT_MEMBERS={"cleanup.txt","android17-sdk.json","android17-sdk-source.properties",
 "jvm-TEST-uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest.xml",
 "jvm-TEST-uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest.xml",
 "jvm-TEST-uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest.xml","jvm-inventory.json",
 "prior-unsigned-package-receipt.json","producer-reuse.json","provenance.txt","runtime-evidence.txt",
 "semantic.json","semantic.python-versions.txt","sensitive.json","sensitive.python-versions.txt",
 "unsigned-package-receipt.json","unsigned-preflight-auth.json"}

def preserved_application(data):
    require(set(data)=={"18429700810.zip","18428878301.zip","preservation-receipt.json"}, "Wrong custody object")
    record=parse(data["preservation-receipt.json"])
    require(record=={"schema":1,"decision":"PRESERVED_EXACT_UNSIGNED_ARCHIVES","original_run":ORIGINAL_RUN,
        "original_job":ORIGINAL_JOB,"original_wrapper":ORIGINAL_SOURCE,"original_tree":ORIGINAL_TREE,
        "product":CANDIDATE,"apk_bytes":APP_BYTES,"apk_sha256":APP_SHA256,
        "original_receipt_sha256":ORIGINAL_RECEIPT,"rebuilt":False,"signed":False,
        "original_archives":{"18429700810":{"bytes":ORIGINAL_APP_ARCHIVE_SIZE,"name":"novaos114-retained-unsigned-apk-attempt-1","sha256":ORIGINAL_APP_ARCHIVE},
         "18428878301":{"bytes":ORIGINAL_TEXT_ARCHIVE_SIZE,"name":"novaos114-retained-unsigned-metadata-attempt-1","sha256":ORIGINAL_TEXT_ARCHIVE}}}, "Wrong preservation receipt")
    app=read_original_archive(data["18429700810.zip"],ORIGINAL_APP_ARCHIVE_SIZE,ORIGINAL_APP_ARCHIVE,{APP_MEMBER},256<<20)
    text=read_original_archive(data["18428878301.zip"],ORIGINAL_TEXT_ARCHIVE_SIZE,ORIGINAL_TEXT_ARCHIVE,TEXT_MEMBERS,1<<20)
    same_digest(text[APP_REC_MEMBER],ORIGINAL_RECEIPT,"original unsigned package receipt")
    verify_app_receipt(text[APP_REC_MEMBER],text[PRODUCER_MEMBER])
    return same_digest(app[APP_MEMBER],APP_SHA256,"original unsigned APK")

def prepare_receipts(api, run, app, fixture_run, fixture):
    data=artifact(api,run,app,ArtifactPin(PREP_RUN,1,APP_JOB,APP_ARTIFACT,APP_ARCHIVE),
                  APP_NAME,APP_UPLOAD,{"18429700810.zip","18428878301.zip","preservation-receipt.json"},256<<20,exact_catalog=True)
    application=preserved_application(data)
    fixture_data=artifact(api,fixture_run,fixture,ArtifactPin(FIXTURE_RUN,1,FIXTURE_JOB,FIXTURE_ARTIFACT,FIXTURE_ARCHIVE),
                  FIXTURE_NAME,FIXTURE_UPLOAD,{"android17-sdk-source.properties","android17-sdk.json",FIXTURE_MEMBER,"fixture-inputs.json"},32<<20,exact_catalog=True)
    verify_fixture_receipt(fixture_data["fixture-inputs.json"])
    same_digest(fixture_data[FIXTURE_MEMBER],FIXTURE_SHA256,"baseline fixture bytes")
    return application,fixture_data

def authenticate_evidence(api):
    run, app, fixture_run, fixture=preparation(api)
    prepare_receipts(api,run,app,fixture_run,fixture)
    authenticate_certification(api)
    return sha256(canonical(list(PREPARATION_EVIDENCE)).encode()).hexdigest()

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
    return preparation_evidence(api)


def preparation_evidence(api):
    """Read-only custody validation, independent of pending certification. Not an admission."""
    run = verified_run(api, PREP_RUN, PREP_WORKFLOW_ID, PREP_WORKFLOW, PREP_SOURCE, PREP_TREE, PREP_BRANCH, "push")
    require(run["run_attempt"] == 1 and owner(run["actor"]) and owner(run["triggering_actor"]),
            "Preparation must be the first exact owner run")
    app = latest_job(api, run, APP_JOB_NAME, {"Admit exact owner-approved preservation only",
        "Authenticate original successful job and retrieve byte-identical archives", APP_UPLOAD,
        "Dispose of runner-local copies"})
    fixture_run = verified_run(api, FIXTURE_RUN, FIXTURE_WORKFLOW_ID, FIXTURE_WORKFLOW, FIXTURE_SOURCE, FIXTURE_TREE, FIXTURE_BRANCH, "push")
    require(fixture_run["run_attempt"] == 1 and owner(fixture_run["actor"]) and owner(fixture_run["triggering_actor"]),
            "Corrected fixture must be the first exact owner run")
    fixture = latest_job(api, fixture_run, FIXTURE_JOB_NAME, {"Authenticate frozen candidate, released baseline and prior baseline security evidence",
        "Reproduce previously authenticated fixture and advance to versions 113 and 114",
        "Prepare pinned Android 17 toolchain",
        "Stage the same pinned Tesseract 4.1.0 model for the existing build verifier",
        "Compile baseline ABI instrumentation without production credentials", FIXTURE_UPLOAD,
        "Clean disposable unsigned worktrees"})
    require(app["id"] == APP_JOB and fixture["id"] == FIXTURE_JOB, "Wrong preparation jobs")
    app, fixture = confirm_job_record(api,app), confirm_job_record(api,fixture)
    app_catalog = paged_items(api,f"actions/runs/{PREP_RUN}/artifacts","artifacts")
    fixture_catalog = paged_items(api,f"actions/runs/{FIXTURE_RUN}/artifacts","artifacts")
    require({(x["id"],x["name"]) for x in app_catalog} == {(APP_ARTIFACT,APP_NAME)}
            and {(x["id"],x["name"]) for x in fixture_catalog} == {(FIXTURE_ARTIFACT,FIXTURE_NAME)},
            "Unexpected extra or missing preparation artifacts")
    for source, tree,parent in ((PREP_SOURCE, PREP_TREE, ORIGINAL_SOURCE), (FIXTURE_SOURCE, FIXTURE_TREE,CANDIDATE)):
        wrapper = api.get(f"git/commits/{source}")
        require(wrapper["sha"] == source and wrapper["tree"]["sha"] == tree
                and [p["sha"] for p in wrapper["parents"]] == [parent], "Preparation wrapper differs")
    # The preservation job reauthenticated original run/job/archives before copying.
    # Verify that historical job and upload log again, even after original ZIP expiry.
    original=verified_run(api,ORIGINAL_RUN,477173910,".github/workflows/novaos114-retained-unsigned.yml",
                         ORIGINAL_SOURCE,ORIGINAL_TREE,"diagnostic/novaos114-retained-unsigned-once","push")
    require(original["run_attempt"]==1 and owner(original["actor"]) and owner(original["triggering_actor"]), "Wrong original run")
    old=check_job(api.get(f"actions/jobs/{ORIGINAL_JOB}"),original,1,"Exact previously verified unsigned package custody",
             {"Verify exact unsigned production-equivalent APK","Retain exact unsigned APK only (public Actions artifact; separately owner-authorized)",TEXT_UPLOAD})
    log=api.download(f"actions/jobs/{ORIGINAL_JOB}/logs",limit=32<<20).decode("utf-8")
    verify_upload_log(old,log,"Retain exact unsigned APK only (public Actions artifact; separately owner-authorized)",
        "novaos114-retained-unsigned-apk-attempt-1",ArtifactPin(ORIGINAL_RUN,1,ORIGINAL_JOB,ORIGINAL_APP_ARTIFACT,ORIGINAL_APP_ARCHIVE),ORIGINAL_APP_ARCHIVE_SIZE)
    verify_upload_log(old,log,TEXT_UPLOAD,"novaos114-retained-unsigned-metadata-attempt-1",
        ArtifactPin(ORIGINAL_RUN,1,ORIGINAL_JOB,ORIGINAL_TEXT_ARTIFACT,ORIGINAL_TEXT_ARCHIVE),ORIGINAL_TEXT_ARCHIVE_SIZE)
    verify_artifact_metadata(api,run,APP_ARTIFACT,APP_NAME,APP_ARCHIVE,APP_ARCHIVE_SIZE,catalog=app_catalog)
    verify_artifact_metadata(api,fixture_run,FIXTURE_ARTIFACT,FIXTURE_NAME,FIXTURE_ARCHIVE,FIXTURE_ARCHIVE_SIZE,catalog=fixture_catalog)
    return run, app, fixture_run, fixture

def verify_app_receipt(raw, producer):
    record = parse(raw)
    pv = parse(producer)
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
            and identity["package"] == "uk.co.traynor.privategallery" and identity["versionCode"] == 114
            and identity["versionName"] == "2.6.11" and identity["signed"] is False
            and identity["expected_manifest_sha256"] == EXPECTED_MANIFEST
            and identity["merged_manifest_contract_sha256"] == MERGED_MANIFEST
            and identity["source_manifest_declarations_checked"] == MANIFEST_DECLARATIONS
            and identity["native_abis"] == ["arm64-v8a", "armeabi-v7a", "x86", "x86_64"],
            "Incomplete package verification")
    return record


def verify_unsigned(path, tools):
    require_complete_pinset()
    require(path.is_file() and not path.is_symlink() and path.stat().st_size == APP_BYTES and digest_file(path) == APP_SHA256, "Wrong unsigned APK")
    badging = subprocess.check_output([tools / "aapt2", "dump", "badging", path], text=True, timeout=90).splitlines()
    package = "package: name='uk.co.traynor.privategallery' versionCode='114' versionName='2.6.11'"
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
            "certification_run": CERT_RUN, "certification_artifact": CERT_ARTIFACT,
            "certification_archive_sha256": CERT_ARCHIVE}

def verify_collected(root, tools, authority):
    require_complete_pinset()
    hosted_context(os.environ, authority)
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos114-intake" and not root.is_symlink(), "Unexpected intake")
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
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos114-intake"
            and root.is_dir() and not root.is_symlink(), "Unexpected intake")
    run, app, fixture_run, fixture = preparation(api)
    application,fixture_data=prepare_receipts(api,run,app,fixture_run,fixture)
    authenticate_certification(api)
    directory = root / "transfer"
    directory.mkdir(mode=0o700)
    for name, data in (("app-unsigned.apk",application),("compiled-instrumentation.apk",fixture_data[FIXTURE_MEMBER])):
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

