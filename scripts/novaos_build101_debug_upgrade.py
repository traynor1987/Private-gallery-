"""Prove the unsigned Build 100 to 101 replacement from raw, exact-source Android receipts."""

import argparse
from hashlib import sha256
from io import BytesIO
import os
from pathlib import Path
import re
import shutil
from zipfile import ZipFile

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_admission import REPO_ID
from novaos_build100_evidence import check_badging, positive_int, verify_api
from novaos_build100_intake import commit_tree, git, is_sha, require
from novaos_build100_upgrade_receipts import BUILD101_WORKSPACE, DEBUG_PACKAGE, PHASES, verify_debug_upgrade_receipts
from novaos_build101_receipts import parse, verified_run
from novaos_build101_release_assets import BASELINE_CODE, BASELINE_RELEASE, BASELINE_SOURCE, BASELINE_TAG, CODE, VERSION, baseline_state
from novaos_release_dispatch import REPOSITORY

WORKFLOW = ".github/workflows/novaos-build101-debug-upgrade.yml"
BRANCH = "review/novaos-build101-debug-upgrade"
JOB = "Populated Build 100 to 101 debug upgrade"
ARTIFACT = "novaos-build101-populated-debug-upgrade"
UPLOAD = "Retain authenticated populated debug upgrade evidence"
STEPS = {
    "Authenticate exact-source preview and published Build 100",
    "Build isolated Build 100 and 101 debug packages",
    "Verify populated Build 100 to 101 debug replacement",
    "Verify raw upgrade receipts and exact installed bytes",
    UPLOAD,
}
BASELINE_TREE = "33b4c35967e53cfb64d90687d2ef42fd5616c4a8"
RAW_REPORTS = {
    "android17-sdk.json", "android17-sdk-source.properties", "apks.sha256", "baseline-badging.txt",
    "candidate-badging.txt", "test-badging.txt", "test-manifest.txt", "debug-signers.txt", "restart.json",
    "phase-receipts.json", "installed-version.txt", "downgrade.txt", "after-downgrade.json", "focused-preview.json",
    *(f"{phase}.txt" for phase in PHASES),
}
ARCHIVE_MEMBERS = {"receipt.json", *RAW_REPORTS}
BASELINE = {"source": BASELINE_SOURCE, "tree": BASELINE_TREE, "tag": BASELINE_TAG,
            "release_id": BASELINE_RELEASE, "version_code": BASELINE_CODE}


def context(repo, env=os.environ):
    ref = f"refs/heads/{BRANCH}"
    source, tree, run = (env.get(key, "") for key in ("NOVAOS_BUILD101_SOURCE", "NOVAOS_BUILD101_TREE", "GITHUB_RUN_ID"))
    expected = {
        "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted", "GITHUB_EVENT_NAME": "push",
        "GITHUB_REPOSITORY": REPOSITORY, "GITHUB_REPOSITORY_ID": str(REPO_ID), "GITHUB_REF": ref,
        "GITHUB_WORKFLOW_REF": f"{REPOSITORY}/{WORKFLOW}@{ref}", "GITHUB_WORKFLOW_SHA": source,
        "GITHUB_SHA": source, "GITHUB_JOB": "debug_upgrade", "GITHUB_RUN_ATTEMPT": "1",
    }
    require(is_sha(source) and is_sha(tree) and re.fullmatch(r"[1-9][0-9]*", run)
            and all(env.get(key) == value for key, value in expected.items()), "Unexpected hosted unsigned debug upgrade context")
    require(git(repo, "rev-parse", "HEAD").decode().strip() == source and commit_tree(repo, source) == tree
            and commit_tree(repo, BASELINE_SOURCE) == BASELINE_TREE, "Build 100 or exact candidate Git object differs")
    git(repo, "merge-base", "--is-ancestor", BASELINE_SOURCE, source)
    return source, tree, int(run)


def prepare_sources(work):
    for folder, code, name in (("baseline", BASELINE_CODE, BASELINE_TAG[1:]), ("candidate", CODE, VERSION)):
        build = work / folder / "app/build.gradle.kts"
        text = build.read_text()
        require(text.count(f"versionCode = {code}\n") == 1 and text.count(f'versionName = "{name}"\n') == 1,
                f"Wrong release version in the frozen {folder} source")
        changes = {"output.versionCode.set(71)": f"output.versionCode.set({code})",
                   'output.versionName.set("1.7.38.7-TEST-ONLY")': f'output.versionName.set("{name}")'}
        for old, new in changes.items():
            require(text.count(old) == 1, f"Unexpected debug version anchor in {folder}")
            text = text.replace(old, new)
        build.write_text(text)


def materialize_fixture(work):
    baseline = work / "baseline"
    fixture_dir = baseline / "scripts/fixtures"
    output = baseline / "app/src/androidTest/java/uk/co/traynor/privategallery"
    for source_name, target_name in (("Build100HiddenUpgrade94Test.kt", "core/hidden/HiddenUpgrade94Test.kt"),
                                     ("Build100LauncherProcess70Test.kt", "launcher/LauncherProcess70Test.kt")):
        target = output / target_name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(fixture_dir / source_name, target)
    target = output / "upgrade/Build100InstalledApkWitness.kt"
    target.parent.mkdir(parents=True, exist_ok=True)
    witness = (fixture_dir / target.name).read_text()
    for old, new in (('Triple("baseline", 99L, "2.0.0")', 'Triple("baseline", 100L, "2.1.0")'),
                     ('Triple("candidate", 100L, "2.1.0")', 'Triple("candidate", 101L, "2.1.1")')):
        require(witness.count(old) == 1, "Archived installed-APK witness anchor differs")
        witness = witness.replace(old, new)
    target.write_text(witness)


def preview_identity(record, source, tree):
    require(isinstance(record, dict) and record.keys() == {"source", "tree", "run_id", "job_id", "artifact_id",
                                                          "artifact_digest", "screenshots"}
            and record["source"] == source and record["tree"] == tree
            and all(positive_int(record[key]) for key in ("run_id", "job_id", "artifact_id"))
            and isinstance(record["artifact_digest"], str) and re.fullmatch(r"sha256:[a-f0-9]{64}", record["artifact_digest"])
            and record["screenshots"] == ["cover-conversations.png", "cover-hidden.png", "cover-revealed.png", "cover-thread.png", "inner-dark.png"],
            "Unsigned upgrade requires an authenticated exact-source focused preview")
    return record


def runtime_summary(archive, source, tree, run_id):
    return debug_summary(archive, source, tree, run_id, BASELINE, CODE, VERSION, BUILD101_WORKSPACE, preview_identity)


def debug_summary(archive, source, tree, run_id, baseline, code, version, workspace, check_preview):
    sdk = parse(archive.read("android17-sdk.json"))
    verify_api(archive, "android17-sdk.json")
    require(sdk.get("platform") == "android-37.1" and sdk.get("metadata_sha256") ==
            sha256(archive.read("android17-sdk-source.properties")).hexdigest(), "Stable SDK metadata bytes differ")
    check_badging(archive, "baseline-badging.txt", baseline["version_code"], baseline["tag"][1:])
    check_badging(archive, "candidate-badging.txt", code, version)
    test_badge = archive.read("test-badging.txt").decode()
    manifest = archive.read("test-manifest.txt").decode()
    require(re.search(r"(?m)^package: name='" + re.escape(DEBUG_PACKAGE + ".test") + r"'\s", test_badge)
            and len(re.findall(r"(?m)^\s*E: instrumentation\b", manifest)) == 1
            and re.findall(r'A: android:targetPackage\([^)]*\)="([^"]+)"', manifest) == [DEBUG_PACKAGE]
            and len(re.findall(r'A: android:name\([^)]*\)="androidx\.test\.runner\.AndroidJUnitRunner"', manifest)) == 1,
            "Unsigned instrumentation does not target the isolated debug package")
    installed = archive.read("installed-version.txt").decode()
    require(re.findall(r"(?m)^\s*versionCode=(\d+)\b", installed) == [str(code)]
            and re.findall(r"(?m)^\s*versionName=([^\s]+)\s*$", installed) == [version], "Wrong final installed debug version")
    restart = parse(archive.read("restart.json"))
    require(restart == {"package": DEBUG_PACKAGE, "operation": "force-stop", "pidof_exit": 1, "pidof_stdout": ""},
            "Missing process-death witness for the populated debug package")
    phases = verify_debug_upgrade_receipts(archive, source=source, tree=tree, workspace=workspace)
    evidence = phases["apk_sha256"]
    downgrade = archive.read("downgrade.txt")
    require(b"INSTALL_FAILED_VERSION_DOWNGRADE" in downgrade and b"Success" not in downgrade.splitlines(),
            "Android downgrade rejection is missing")
    require(parse(archive.read("after-downgrade.json")) == {
        "version_code": code, "app_sha256": evidence["candidate"], "instrumentation_sha256": evidence["test"],
        "signer_sha256": phases["signer_sha256"], "downgrade_sha256": sha256(downgrade).hexdigest(),
    }, "Installed debug APKs differ after the rejected downgrade")
    focused = check_preview(parse(archive.read("focused-preview.json")), source, tree)
    return {"schema": 1, "lane": "populated_debug", "decision": "PASS", "source": source, "tree": tree,
            "baseline": baseline, "version_code": code, "api_level": 37, "run_id": run_id, "attempt": 1,
            "transport": "disposable-debug-package-replacement", "focused_preview": focused, **phases,
            "reports": {name: sha256(archive.read(name)).hexdigest() for name in sorted(RAW_REPORTS)}}


def verify(data, source, tree, run_id):
    require(data.keys() == ARCHIVE_MEMBERS, "Unsigned debug archive must contain all exact raw reports")
    buffer = BytesIO()
    with ZipFile(buffer, "w") as archive:
        for name in RAW_REPORTS:
            archive.writestr(name, data[name])
    with ZipFile(buffer) as archive:
        expected = runtime_summary(archive, source, tree, run_id)
    require(parse(data["receipt.json"]) == expected, "Unsigned upgrade summary differs from the raw APK and runtime evidence")
    return expected


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("context", "attest", "prepare-sources", "fixture", "verify"))
    parser.add_argument("directory", type=Path, nargs="?")
    args = parser.parse_args()
    source, tree, run = context(Path.cwd())
    if args.mode == "context":
        return
    if args.mode == "prepare-sources":
        prepare_sources(args.directory)
    elif args.mode == "fixture":
        materialize_fixture(args.directory)
    elif args.mode == "attest":
        from collect_novaos_security_shards import preview

        api = GitHub(os.environ["GH_TOKEN"])
        current = api.get(f"actions/runs/{run}")
        verified_run(api, run, current["workflow_id"], WORKFLOW, source, tree, BRANCH, "push", running=True)
        baseline_state(api)
        result = preview_identity(preview(api, source, tree), source, tree)
        args.directory.mkdir(parents=True, exist_ok=True)
        with (args.directory / "focused-preview.json").open("x") as output:
            output.write(canonical(result) + "\n")
    else:
        require({item.name for item in args.directory.iterdir()} == RAW_REPORTS, "Unsigned runtime output differs from the receipt allowlist")
        buffer = BytesIO()
        with ZipFile(buffer, "w") as archive:
            for name in RAW_REPORTS:
                archive.write(args.directory / name, arcname=name)
        with ZipFile(buffer) as archive, (args.directory / "receipt.json").open("x") as receipt:
            receipt.write(canonical(runtime_summary(archive, source, tree, run)) + "\n")


if __name__ == "__main__":
    main()
