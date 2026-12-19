"""Prepare and authenticate unsigned inputs for the hosted Build 106 rehearsal."""

import argparse
from hashlib import sha256
import os
from pathlib import Path
import shutil
import subprocess
import time
from urllib.error import HTTPError, URLError
from zipfile import ZipFile

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_baseline import digest_file
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import commit_tree, git, is_sha, require
from novaos_build101_receipts import parse
from novaos_build106_production_receipt import verify_production_authority, REHEARSED_UNSIGNED_SHA256
from novaos_build106_production_runtime import (
    BRANCH, OWNER, REF, REPOSITORY, REPOSITORY_ID, WORKFLOW, check_fixture_manifest,
    check_original_signature, hosted_context,
)
from novaos_build106_release_assets import BASELINE_SHA256, CODE, VERSION, inspect_candidate, verify_assets
from prepare_novaos_build106_rehearsal_fixture import BASELINE, BASELINE_TREE, fixture_sources
from rehearse_in_app_update85 import PACKAGE
from verify_signed_upgrade1711 import SIGNATURE, verify as verify_payload

BUILD_JOB = "Prepare unsigned Build 106 release and instrumentation"
BUILD = "Build unsigned release, lint and baseline instrumentation"
INPUT_ARTIFACT = "novaos-build106-unsigned-signer-inputs"
UPLOAD = "Transfer verified unsigned signing inputs"
UNSIGNED = "app-unsigned.apk"
COMPILED = "compiled-instrumentation.apk"
MANIFEST = "prepared-inputs.json"
TRANSFER_WITNESS = "transfer-witness.json"
ARCHIVE_MEMBERS = {UNSIGNED, COMPILED, MANIFEST}
RELEASE_BUILD = "app/build.gradle.kts"
COMPOSE_INIT_SHA256 = "1d59be3424830fb9e2488326fade09f0adedc9985309ffee24293b1b79df030e"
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
            "Unsigned app must be the non-debuggable Build 106 release variant")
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
            and commit_tree(root, source) == tree
            and not git(root, "status", "--porcelain", "--untracked-files=all", "--ignored=matching"),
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
            and prepared["app_sha256"] == REHEARSED_UNSIGNED_SHA256
            and prepared["app_sha256"] != prepared["instrumentation_sha256"],
            "Prepared APK digests or exact Git inputs differ")
    unsigned_apk(directory / UNSIGNED, tools)
    subprocess.run([tools / "zipalign", "-c", "-P", "16", "4", directory / UNSIGNED], check=True, timeout=120)
    check_fixture_manifest(tools, compiled)


def preparation_context(env, authority):
    verify_production_authority(authority)
    expected = {
        "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted", "GITHUB_EVENT_NAME": "push",
        "GITHUB_REPOSITORY": REPOSITORY, "GITHUB_REPOSITORY_ID": REPOSITORY_ID, "GITHUB_REF": REF,
        "GITHUB_RUN_ATTEMPT": "1", "GITHUB_JOB": "prepare_unsigned", "GITHUB_ACTOR": OWNER,
        "GITHUB_TRIGGERING_ACTOR": OWNER, "GITHUB_ACTOR_ID": str(authority["owner_id"]),
        "GITHUB_SHA": authority["owner_commit"], "GITHUB_WORKFLOW_SHA": authority["owner_commit"],
        "GITHUB_WORKFLOW_REF": f"{REPOSITORY}/{WORKFLOW}@{REF}", "GITHUB_RUN_ID": str(authority["run_id"]),
    }
    require(all(env.get(key) == value for key, value in expected.items()), "Expected authenticated hosted unsigned preparation")


def compile_unsigned_release(source, init, env):
    # Keep the product Gradle configuration unchanged. The cold release Kotlin
    # daemon exhausted its inherited 2 GiB heap after the baseline compilation.
    # Give this invocation a bounded 3 GiB heap and limit concurrent workers.
    print("Release compiler: Kotlin daemon heap 3 GiB; maximum Gradle workers 2", flush=True)
    gradle = source / RELEASE_BUILD
    original = gradle.read_bytes()
    transformed = unsigned_gradle(original)
    gradle.write_bytes(transformed)
    try:
        subprocess.run(["bash", ".github/scripts/retry_gradle_plugin_resolution.sh", "--init-script", init],
                       cwd=source, env=env, check=True, timeout=1200)
        subprocess.run(["./gradlew", "--init-script", init, "lintRelease", "assembleRelease",
                        "--no-daemon", "--console=plain",
                        "-Pkotlin.daemon.jvmargs=-Xmx3g", "--max-workers=2"], cwd=source, env=env, check=True, timeout=3600)
        require(gradle.read_bytes() == transformed
                and git(source, "diff", "--name-only").decode().splitlines() == [RELEASE_BUILD],
                "Unsigned build modified reviewed source inputs")
    finally:
        gradle.write_bytes(original)
    return original


def build(repo, root, tools, authority):
    from novaos_security_shard_runtime import verify_compose_seed

    preparation_context(os.environ, authority)
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos106-intake" and not root.is_symlink()
            and tools == Path(os.environ["ANDROID_HOME"]).resolve() / "build-tools" / "36.0.0",
            "Unsigned preparation paths differ from the hosted inputs")
    source, baseline = root / "source", root / "baseline-source"
    trusted_worktree(source, authority["build_source"], authority["tree"])
    trusted_worktree(baseline, BASELINE, BASELINE_TREE)
    verify_assets(root / "baseline", tools, BASELINE_SHA256, baseline=True)
    for path in ("gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties"):
        require((source / path).read_bytes() == (baseline / path).read_bytes(), "Baseline Gradle wrapper differs")
    init = root.parent / "novaos100-compose-seed.gradle"
    require(init.is_file() and not init.is_symlink() and digest_file(init) == COMPOSE_INIT_SHA256,
            "Gradle initialization differs from the reviewed Compose seed")
    verify_compose_seed(root.parent / "novaos100-compose-seed")
    env = {key: value for key, value in os.environ.items()
           if key not in {"GH_TOKEN", "GITHUB_TOKEN", "KEYSTORE_BASE64", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD"}
           and not key.startswith(("ORG_GRADLE_PROJECT_PRIVATE_GALLERY_", "PRIVATE_GALLERY_SIGNING_"))}
    for path, data in fixture_sources(repo).items():
        target = baseline / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
    subprocess.run(["bash", ".github/scripts/retry_gradle_plugin_resolution.sh", "--init-script", init],
                   cwd=baseline, env=env, check=True, timeout=1200)
    subprocess.run(["./gradlew", "--init-script", init, "assembleDebugAndroidTest", "--no-daemon",
                    "-Pkotlin.incremental=false", "--console=plain"], cwd=baseline, env=env, check=True, timeout=3600)
    original = compile_unsigned_release(source, init, env)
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
    from novaos_build104_receipts import artifact, latest_job, verified_run

    hosted_context(os.environ, authority)
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos106-intake" and not root.is_symlink()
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
    witness = {"schema": 1, "run": pin.run, "attempt": pin.attempt, "job": pin.job, "artifact": pin.artifact,
               "archive_sha256": pin.sha256, "prepared_manifest_sha256": sha256(data[MANIFEST]).hexdigest()}
    with (root / TRANSFER_WITNESS).open("x") as record:
        record.write(canonical(witness) + "\n")


def verify_collected(root, tools, authority):
    hosted_context(os.environ, authority)
    witness_file = root / TRANSFER_WITNESS
    directory, source = root / "transfer", root / "source"
    prepared_file = directory / MANIFEST
    require(witness_file.is_file() and not witness_file.is_symlink()
            and prepared_file.is_file() and not prepared_file.is_symlink()
            and not directory.is_symlink() and {p.name for p in directory.iterdir()} == ARCHIVE_MEMBERS,
            "Protected transfer or its authenticated manifest is missing")
    raw = prepared_file.read_bytes()
    witness = parse(witness_file.read_bytes())
    require(isinstance(witness, dict) and witness.keys() == {"schema", "run", "attempt", "job", "artifact",
                                                           "archive_sha256", "prepared_manifest_sha256"}
            and type(witness["schema"]) is int and witness["schema"] == 1
            and witness["run"] == authority["run_id"] and witness["attempt"] == 1
            and positive_int(witness["job"]) and positive_int(witness["artifact"])
            and str(witness["artifact"]) == os.environ.get("BUILD106_UNSIGNED_ARTIFACT")
            and is_sha(witness["archive_sha256"], 64)
            and witness["archive_sha256"] == os.environ.get("BUILD106_UNSIGNED_SHA256")
            and sha256(raw).hexdigest() == witness["prepared_manifest_sha256"],
            "Protected transfer differs from the collected signed-off run and manifest")
    trusted_worktree(source, authority["build_source"], authority["tree"])
    prepared = parse(raw)
    verify_prepared(directory, tools, authority, (source / RELEASE_BUILD).read_bytes(), prepared)
    return prepared


def measure_signed(root, tools, authority):
    prepared = verify_collected(root, tools, authority)
    candidate, instrumentation = root / "candidate.apk", root / "instrumentation.apk"
    require(all(path.is_file() and not path.is_symlink() for path in (candidate, instrumentation)),
            "Missing protected signed APKs")
    candidate_digest = inspect_candidate(candidate, tools)
    check_original_signature(tools, candidate)
    check_original_signature(tools, instrumentation)
    check_fixture_manifest(tools, instrumentation)
    verify_payload(root / "transfer" / UNSIGNED, candidate)
    verify_payload(root / "transfer" / COMPILED, instrumentation)
    return {"unsigned_apk_sha256": prepared["app_sha256"], "compiled_fixture_sha256": prepared["instrumentation_sha256"],
            "signed_apk_sha256": candidate_digest, "signed_fixture_sha256": digest_file(instrumentation)}


def transfer_absent(api, artifact_id, run_id):
    from novaos_build104_receipts import paged_items

    try:
        item = api.get(f"actions/artifacts/{artifact_id}")
    except HTTPError as error:
        if error.code != 404:
            raise
        with error:
            require(parse(error.read(4097)).get("message") == "Not Found", "Unexpected transfer response")
        rows = paged_items(api, f"actions/runs/{run_id}/artifacts", "artifacts")
        return not any(row.get("id") == artifact_id or row.get("name") == INPUT_ARTIFACT for row in rows)
    require(item.get("id") == artifact_id and item.get("name") == INPUT_ARTIFACT
            and item.get("workflow_run", {}).get("id") == run_id, "Temporary transfer identity changed")
    return False


def remove_transfer(api, env, artifact_id, digest):
    from novaos_build104_dispatch import owner
    from novaos_build104_receipts import verified_run

    head = env["GITHUB_SHA"]
    run_id = int(env["GITHUB_RUN_ID"])
    require(positive_int(run_id) and is_sha(head) and positive_int(artifact_id) and is_sha(digest, 64),
            "Missing exact temporary transfer identity")
    expected = {
        "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted", "GITHUB_EVENT_NAME": "push",
        "GITHUB_REPOSITORY": REPOSITORY, "GITHUB_REPOSITORY_ID": REPOSITORY_ID, "GITHUB_REF": REF,
        "GITHUB_RUN_ATTEMPT": "1", "GITHUB_JOB": "cleanup_transfer", "GITHUB_ACTOR": OWNER,
        "GITHUB_TRIGGERING_ACTOR": OWNER, "GITHUB_ACTOR_ID": "16270479", "GITHUB_WORKFLOW_SHA": head,
        "GITHUB_WORKFLOW_REF": f"{REPOSITORY}/{WORKFLOW}@{REF}",
    }
    require(all(env.get(key) == value for key, value in expected.items()), "Unexpected temporary transfer cleanup job")
    observed = api.get(f"actions/runs/{run_id}")
    tree = observed.get("head_commit", {}).get("tree_id")
    require(is_sha(tree), "Missing exact owner workflow tree")
    run = verified_run(api, run_id, None, WORKFLOW, head, tree, BRANCH, "push", running=True)
    require(run == observed and owner(run["actor"]) and owner(run["triggering_actor"]) and run["run_attempt"] == 1,
            "Temporary transfer belongs to a different run")
    metadata = api.get(f"actions/artifacts/{artifact_id}")
    provenance = metadata["workflow_run"]
    require(metadata["id"] == artifact_id and metadata["name"] == INPUT_ARTIFACT
            and metadata["digest"] == f"sha256:{digest}" and provenance["id"] == run_id
            and provenance["head_sha"] == head and provenance["head_branch"] == BRANCH
            and str(provenance["repository_id"]) == str(provenance["head_repository_id"]) == REPOSITORY_ID,
            "Refusing to remove a different run's artifact")
    try:
        subprocess.run(["gh", "api", "--method", "DELETE", f"repos/{REPOSITORY}/actions/artifacts/{artifact_id}"],
                       check=True, timeout=60)
    except (subprocess.TimeoutExpired, subprocess.CalledProcessError):
        # An ambiguous request may already have succeeded. Verify removal without replaying it.
        pass
    for delay in (0, 1, 2, 4, 8, 16):
        if delay:
            time.sleep(delay)
        try:
            if transfer_absent(api, artifact_id, run_id):
                return
        except HTTPError as error:
            with error:
                require(error.code in (429, 500, 502, 503, 504), "GitHub did not confirm transfer deletion")
        except (ConnectionError, TimeoutError):
            continue
        except URLError as error:
            if not isinstance(error.reason, (TimeoutError, ConnectionError)):
                raise
    raise ValueError("Temporary transfer removal could not be confirmed")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("build", "collect", "check", "signed", "delete"))
    parser.add_argument("root", type=Path)
    parser.add_argument("--artifact", type=int)
    parser.add_argument("--sha256")
    args = parser.parse_args()
    env = os.environ
    if args.mode == "delete":
        remove_transfer(GitHub(env["GH_TOKEN"]), env, args.artifact, args.sha256)
        return
    root = args.root.absolute()
    tools = Path(env["ANDROID_HOME"]).resolve() / "build-tools" / "36.0.0"
    intake = root / "intake.json"
    require(intake.is_file() and not intake.is_symlink(), "Missing regular authenticated rehearsal intake")
    authority = parse(intake.read_bytes())
    if args.mode == "build":
        build(Path.cwd(), root, tools, authority)
    elif args.mode == "collect":
        collect(GitHub(env["GH_TOKEN"]), root, tools, authority, args.artifact, args.sha256)
    elif args.mode == "check":
        verify_collected(root, tools, authority)
    else:
        result = measure_signed(root, tools, authority)
        with (root / "signed-inputs.json").open("x") as receipt:
            receipt.write(canonical(result) + "\n")


if __name__ == "__main__":
    main()
