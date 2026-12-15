"""Prepare an allowlisted signed output and verify it again before publication."""

import argparse
from pathlib import Path
import os
import shutil

from collect_novaos_whats_up_pr_first import GitHub, canonical, ref
from novaos_build100_baseline import APK, CHECKSUM, METADATA, digest_file
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import is_sha, require
from novaos_build105_production_admission import hosted
from novaos_build104_receipts import RECEIPT, artifact, attempt_jobs, latest_job, parse, verified_run
from novaos_build105_completed_rehearsal import CLEANUP_JOB, CLEANUP_STEP, REHEARSAL_STEPS, REHEARSAL_UPLOAD
from novaos_build105_rehearsal_receipt import PRODUCTION, verify_rehearsal_receipt
from novaos_build105_release_assets import (
    BASELINE_CODE, BASELINE_SHA256, CODE, CANDIDATE_TAG as TAG, PUBLISHED_RELEASE, VERSION, baseline_state,
    expected_metadata, verify_assets,
)
from novaos_build105_rehearsal_inputs import BUILD, BUILD_JOB, UPLOAD
from novaos_build105_rehearsal_runtime import BRANCH, WORKFLOW
import publish_verified_novaos as stable

PRODUCTION_ARTIFACT = "novaos-build105-verified-production"
PRODUCTION_JOB = "Build 105 signed production upgrade"
PRODUCTION_UPLOAD = "Retain only verified production inputs"
SIGN_STEPS = REHEARSAL_STEPS - {REHEARSAL_UPLOAD}

PUBLISH_INPUTS = {APK, CHECKSUM, METADATA, "notes.md", RECEIPT}


def staged_receipt(receipt, authority):
    require(authority["stage"] == PRODUCTION and receipt.get("audit") == authority["audit"]
            and receipt.get("rehearsal") == authority["rehearsal"] and authority["rehearsal"],
            "Production upgrade receipt does not bind the same approved rehearsal and audit")
    return verify_rehearsal_receipt(receipt, authority, stage=PRODUCTION)


def stage(root, tools):
    authority = parse((root / "intake.json").read_bytes())
    receipt = parse((root / RECEIPT).read_bytes())
    digest = staged_receipt(receipt, authority)
    assets = root / "publication"
    assets.mkdir(mode=0o700)
    shutil.copyfile(root / "candidate.apk", assets / APK)
    shutil.copyfile(root / RECEIPT, assets / RECEIPT)
    (assets / CHECKSUM).write_text(f"{digest}  {APK}\n")
    (assets / METADATA).write_text(canonical(expected_metadata(digest, VERSION, CODE)) + "\n")
    (assets / "notes.md").write_text("NovaOS 2.4.0 Build 105 brings Wave C Utilities, Health and Mind, plus updates to What’s Up, Sanctuary, Driving Mode and Nova Home.\n")
    verify_assets(assets, tools, digest, extras=("notes.md", RECEIPT))


def publish(api, root, tools, artifact_id, archive_digest):
    require(positive_int(artifact_id) and is_sha(archive_digest, 64), "Missing exact signed production archive identity")
    authority = hosted(Path.cwd(), publication=True)
    run = verified_run(api, authority["run_id"], authority["workflow_id"], WORKFLOW, authority["owner_commit"],
                       authority["owner_tree"], BRANCH, "push", running=True)
    history = attempt_jobs(api, run)
    latest_job(api, run, BUILD_JOB, {BUILD, UPLOAD}, inventory=history)
    latest_job(api, run, CLEANUP_JOB, {CLEANUP_STEP}, inventory=history)
    job = latest_job(api, run, PRODUCTION_JOB, SIGN_STEPS | {PRODUCTION_UPLOAD, "Stage verified production inputs"}, inventory=history)
    pin = ArtifactPin(run["id"], 1, job["id"], artifact_id, archive_digest)
    raw = artifact(api, run, job, pin, PRODUCTION_ARTIFACT, PRODUCTION_UPLOAD, PUBLISH_INPUTS,
                   256 << 20, exact_catalog=True)
    digest = staged_receipt(parse(raw[RECEIPT]), authority)
    assets = root / "assets"
    assets.mkdir(mode=0o700)
    for name in PUBLISH_INPUTS - {RECEIPT}:
        (assets / name).write_bytes(raw[name])
    verify_assets(assets, tools, digest, extras=("notes.md",))
    candidate = {"previous_release_id": PUBLISHED_RELEASE, "tag": TAG, "version_code": CODE, "baseline_code": BASELINE_CODE, "baseline_sha256": BASELINE_SHA256,
                 "source": authority["merge"], "apk_sha256": digest}
    expected = {name: "sha256:" + digest_file(assets / name) for name in stable.ASSETS}

    def guard():
        require(hosted(Path.cwd(), publication=True) == authority, "Authority changed before publishing Build 105")
        ref(api, "main", candidate["source"])
        baseline_state(api)
        verify_assets(assets, tools, digest, extras=("notes.md",))
        require({name: "sha256:" + digest_file(assets / name) for name in stable.ASSETS} == expected,
                "Verified release bytes changed before publication")

    guard()
    require(stable.find_release(TAG) is None and not stable.verify_tag(candidate, allow_missing=True),
            "Existing Build 105 tag or release requires separately reviewed recovery")
    stable.ensure_tag(candidate)
    print(stable.publish(candidate, assets, before_promote=guard))
    latest = stable.confirmed_release(TAG, expected, stable=True, release_id=candidate["release_id"],
                                      previous_release_id=PUBLISHED_RELEASE)
    candidate.update(release_id=latest["id"], asset_sha256={name: value[7:] for name, value in expected.items()})
    (root / "candidate.json").write_text(canonical(candidate) + "\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("stage", "publish"))
    parser.add_argument("root", type=Path)
    parser.add_argument("--artifact", type=int)
    parser.add_argument("--artifact-sha256")
    args = parser.parse_args()
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0"
    if args.mode == "stage":
        stage(args.root, tools)
    else:
        publish(GitHub(os.environ.get("GH_TOKEN", "")), args.root, tools, args.artifact, args.artifact_sha256)


if __name__ == "__main__":
    main()
