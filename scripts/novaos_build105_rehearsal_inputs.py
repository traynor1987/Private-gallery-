"""Prepare and authenticate unsigned inputs for the hosted Build 105 rehearsal."""

from hashlib import sha256
import os
from pathlib import Path
import shutil
import subprocess
from zipfile import ZipFile

from collect_novaos_whats_up_pr_first import canonical
from novaos_build100_baseline import digest_file
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import commit_tree, git, is_sha, require
from novaos_build105_rehearsal_receipt import verify_rehearsal_authority
from novaos_build105_rehearsal_runtime import (
    BRANCH, OWNER, REF, REPOSITORY, REPOSITORY_ID, WORKFLOW, check_fixture_manifest, hosted_context,
)
from novaos_build105_release_assets import BASELINE_SHA256, CODE, VERSION, verify_assets
from prepare_novaos_build105_rehearsal_fixture import BASELINE, BASELINE_TREE, fixture_sources
from rehearse_in_app_update85 import PACKAGE
from verify_signed_upgrade1711 import SIGNATURE

BUILD_JOB = "Prepare unsigned Build 105 release and instrumentation"
BUILD = "Build unsigned release, lint and baseline instrumentation"
INPUT_ARTIFACT = "novaos-build105-unsigned-signer-inputs"
UPLOAD = "Transfer verified unsigned signing inputs"
UNSIGNED = "app-unsigned.apk"
COMPILED = "compiled-instrumentation.apk"
MANIFEST = "prepared-inputs.json"
ARCHIVE_MEMBERS = {UNSIGNED, COMPILED, MANIFEST}
RELEASE_BUILD = "app/build.gradle.kts"
SIGNER_ASSERTION = b'''  tasks.configureEach {
    if (name.contains("release", ignoreCase = true)) {
      doFirst {
        check(releaseSigningConfigured) {
          "Release builds require the permanent Private Gallery signing credentials. Refusing a debug-signed release."
        }
      }
    }
  }
'''


def unsigned_gradle(original):
    require(original.count(SIGNER_ASSERTION) == 1, "Reviewed release signer assertion differs")
    return original.replace(SIGNER_ASSERTION, b"")


def unsigned_apk(path, tools):
    require(path.is_file() and not path.is_symlink(), "Expected a regular unsigned release APK")
    badging = subprocess.check_output([tools / "aapt", "dump", "badging", path], text=True, timeout=60).splitlines()
    package = f"package: name='{PACKAGE}' versionCode='{CODE}' versionName='{VERSION}'"
    require(any(line == package or line.startswith(package + " ") for line in badging)
            and {"sdkVersion:'37'", "targetSdkVersion:'37'"} <= set(badging)
            and not any(line.startswith("application-debuggable") for line in badging),
            "Unsigned app must be the non-debuggable Build 105 release variant")
    with ZipFile(path) as apk, path.open("rb") as stream:
        names = apk.namelist()
        require(len(names) == len(set(names)) and {"AndroidManifest.xml", "classes.dex"} <= set(names)
                and all(name == "META-INF/MANIFEST.MF" or not SIGNATURE.fullmatch(name) for name in names)
                and apk.start_dir >= 16, "Invalid unsigned archive or existing JAR signature")
        stream.seek(apk.start_dir - 16)
        require(stream.read(16) != b"APK Sig Block 42", "Unsigned release already has an APK signing block")


def trusted_worktree(root, source, tree):
    require(root.is_dir() and not root.is_symlink()
            and git(root, "rev-parse", "HEAD").decode().strip() == source
            and commit_tree(root, source) == tree and not git(root, "status", "--porcelain", "--untracked-files=no"),
            "Expected an exact pristine Git worktree")


def prepared_manifest(directory, authority, original):
    fields = ("stage", "build_source", "tree", "controls", "controls_tree", "intent_sha256", "owner_commit",
              "owner_tree", "run_id")
    return {**{field: authority[field] for field in fields}, "schema": 1,
            "original_gradle_sha256": sha256(original).hexdigest(),
            "unsigned_gradle_sha256": sha256(unsigned_gradle(original)).hexdigest(),
            "app_sha256": digest_file(directory / UNSIGNED), "instrumentation_sha256": digest_file(directory / COMPILED)}


def verify_prepared(directory, tools, authority, original, prepared):
    compiled = directory / COMPILED
    require(not directory.is_symlink() and compiled.is_file() and not compiled.is_symlink(),
            "Expected regular instrumentation in the prepared transfer")
    require(prepared == prepared_manifest(directory, authority, original)
            and prepared["app_sha256"] != prepared["instrumentation_sha256"],
            "Prepared APK digests or exact Git inputs differ")
    unsigned_apk(directory / UNSIGNED, tools)
    subprocess.run([tools / "zipalign", "-c", "-P", "16", "4", directory / UNSIGNED], check=True, timeout=120)
    check_fixture_manifest(tools, compiled)


def preparation_context(env, authority):
    verify_rehearsal_authority(authority)
    expected = {
        "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted", "GITHUB_EVENT_NAME": "push",
        "GITHUB_REPOSITORY": REPOSITORY, "GITHUB_REPOSITORY_ID": REPOSITORY_ID, "GITHUB_REF": REF,
        "GITHUB_RUN_ATTEMPT": "1", "GITHUB_JOB": "prepare_unsigned", "GITHUB_ACTOR": OWNER,
        "GITHUB_TRIGGERING_ACTOR": OWNER, "GITHUB_ACTOR_ID": str(authority["owner_id"]),
        "GITHUB_SHA": authority["owner_commit"], "GITHUB_WORKFLOW_SHA": authority["owner_commit"],
        "GITHUB_WORKFLOW_REF": f"{REPOSITORY}/{WORKFLOW}@{REF}", "GITHUB_RUN_ID": str(authority["run_id"]),
    }
    require(all(env.get(key) == value for key, value in expected.items()), "Expected authenticated hosted unsigned preparation")


def build(repo, root, tools, authority):
    preparation_context(os.environ, authority)
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos105-intake" and not root.is_symlink()
            and tools == Path(os.environ["ANDROID_HOME"]).resolve() / "build-tools" / "36.0.0",
            "Unsigned preparation paths differ from the hosted inputs")
    source, baseline = root / "source", root / "baseline-source"
    trusted_worktree(source, authority["build_source"], authority["tree"])
    trusted_worktree(baseline, BASELINE, BASELINE_TREE)
    verify_assets(root / "baseline", tools, BASELINE_SHA256, baseline=True)
    for path in ("gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties"):
        require((source / path).read_bytes() == (baseline / path).read_bytes(), "Baseline Gradle wrapper differs")
    init = root.parent / "novaos100-compose-seed.gradle"
    require(init.is_file() and not init.is_symlink(), "Missing reviewed Compose seed")
    env = {key: value for key, value in os.environ.items()
           if key not in {"GH_TOKEN", "GITHUB_TOKEN", "KEYSTORE_BASE64", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD"}
           and not key.startswith(("ORG_GRADLE_PROJECT_PRIVATE_GALLERY_", "PRIVATE_GALLERY_SIGNING_"))}
    for path, data in fixture_sources(repo).items():
        (baseline / path).write_bytes(data)
    subprocess.run(["bash", ".github/scripts/retry_gradle_plugin_resolution.sh", "--init-script", init],
                   cwd=baseline, env=env, check=True, timeout=1200)
    subprocess.run(["./gradlew", "--init-script", init, "assembleDebugAndroidTest", "--no-daemon",
                    "-Pkotlin.incremental=false", "--console=plain"], cwd=baseline, env=env, check=True, timeout=3600)
    gradle = source / RELEASE_BUILD
    original = gradle.read_bytes()
    transformed = unsigned_gradle(original)
    gradle.write_bytes(transformed)
    try:
        subprocess.run(["bash", ".github/scripts/retry_gradle_plugin_resolution.sh", "--init-script", init],
                       cwd=source, env=env, check=True, timeout=1200)
        subprocess.run(["./gradlew", "--init-script", init, "lintRelease", "assembleRelease",
                        "--no-daemon", "--console=plain"], cwd=source, env=env, check=True, timeout=3600)
        require(gradle.read_bytes() == transformed
                and git(source, "diff", "--name-only").decode().splitlines() == [RELEASE_BUILD],
                "Unsigned build modified reviewed source inputs")
    finally:
        gradle.write_bytes(original)
    fresh = root / "transfer"
    fresh.mkdir(mode=0o700)
    assembled = source / "app/build/outputs/apk/release/app-release-unsigned.apk"
    unsigned_apk(assembled, tools)
    subprocess.run([tools / "zipalign", "-f", "-P", "16", "4", assembled, fresh / UNSIGNED], check=True, timeout=120)
    shutil.copyfile(baseline / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk", fresh / COMPILED)
    prepared = prepared_manifest(fresh, authority, original)
    verify_prepared(fresh, tools, authority, original, prepared)
    (fresh / MANIFEST).write_text(canonical(prepared) + "\n")


def collect(api, root, tools, authority, artifact_id, expected_digest):
    from novaos_build104_receipts import artifact, latest_job, parse, verified_run

    hosted_context(os.environ, authority)
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos105-intake" and not root.is_symlink()
            and tools == Path(os.environ["ANDROID_HOME"]).resolve() / "build-tools" / "36.0.0",
            "Prepared transfer paths differ from the hosted inputs")
    require(positive_int(artifact_id) and is_sha(expected_digest, 64), "Missing exact unsigned transfer identity")
    run = verified_run(api, authority["run_id"], authority["workflow_id"], WORKFLOW, authority["owner_commit"],
                       authority["owner_tree"], BRANCH, "push", running=True)
    job = latest_job(api, run, BUILD_JOB, {BUILD, UPLOAD})
    pin = ArtifactPin(run["id"], 1, job["id"], artifact_id, expected_digest)
    data = artifact(api, run, job, pin, INPUT_ARTIFACT, UPLOAD, ARCHIVE_MEMBERS, 256 << 20, exact_catalog=True)
    directory = root / "transfer"
    directory.mkdir(mode=0o700)
    for name, raw in data.items():
        (directory / name).write_bytes(raw)
    source = root / "source"
    trusted_worktree(source, authority["build_source"], authority["tree"])
    verify_prepared(directory, tools, authority, (source / RELEASE_BUILD).read_bytes(), parse(data[MANIFEST]))
