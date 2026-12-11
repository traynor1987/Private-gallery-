"""Prepare release bytes without production credentials and verify the protected transfer."""

import argparse
from hashlib import sha256
import os
from pathlib import Path
import shutil
import subprocess
from urllib.error import HTTPError, URLError
from zipfile import ZipFile

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_admission import REPO_ID
from novaos_build100_baseline import digest_file
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import commit_tree, git, is_sha, require
from novaos_build102_receipts import artifact, latest_job, parse, verified_run
from novaos_build102_release_assets import CODE, VERSION, inspect_candidate
from novaos_build102_runtime import check_fixture_manifest, check_fixture_signature
from novaos_build102_dispatch import BRANCH, WORKFLOW
from rehearse_in_app_update85 import PACKAGE
from verify_signed_upgrade1711 import SIGNATURE, verify as verify_payload

BUILD_JOB = "Prepare unsigned Build 102 release and instrumentation"
BUILD = "Build unsigned release, lint and baseline instrumentation"
INPUT_ARTIFACT = "novaos-build102-unsigned-signer-inputs"
UPLOAD = "Transfer verified unsigned signing inputs"
CLEANUP_JOB = "Remove disposable unsigned signing inputs"
DELETE = "Delete and verify removal of the temporary unsigned transfer"
UNSIGNED = "app-unsigned.apk"
COMPILED = "compiled-instrumentation.apk"
MANIFEST = "prepared-inputs.json"
ARCHIVE_MEMBERS = {UNSIGNED, COMPILED, MANIFEST}
RELEASE_BUILD = "app/build.gradle.kts"
# This exact assertion is removed only in the ephemeral unsigned build checkout.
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


def unsigned_build_file(original):
    require(original.count(SIGNER_ASSERTION) == 1, "Frozen Gradle release signer assertion differs")
    return original.replace(SIGNER_ASSERTION, b"")


def unsigned_apk(path, tools):
    badging = subprocess.check_output([tools / "aapt", "dump", "badging", path], text=True, timeout=60).splitlines()
    package = f"package: name='{PACKAGE}' versionCode='{CODE}' versionName='{VERSION}'"
    require(any(line == package or line.startswith(package + " ") for line in badging)
            and {"sdkVersion:'37'", "targetSdkVersion:'37'"} <= set(badging)
            and not any(line.startswith("application-debuggable") for line in badging),
            "Unsigned app is not the isolated non-debuggable Build 102 release variant")
    with ZipFile(path) as apk, path.open("rb") as stream:
        names = apk.namelist()
        require(len(names) == len(set(names)) and "AndroidManifest.xml" in names and "classes.dex" in names
                and all(name == "META-INF/MANIFEST.MF" or not SIGNATURE.fullmatch(name) for name in names)
                and apk.start_dir >= 16, "Unsigned APK is invalid or already JAR-signed")
        stream.seek(apk.start_dir - 16)
        require(stream.read(16) != b"APK Sig Block 42", "Unsigned release already has an APK signing block")


def verify_checkout(root, authority):
    source = root / "source"
    require(git(source, "rev-parse", "HEAD").decode().strip() == authority["build_source"]
            and commit_tree(source, authority["build_source"]) == authority["tree"], "Prepared release Git objects differ")
    return source


def build_output(root, tools, authority):
    source = verify_checkout(root, authority)
    build = source / RELEASE_BUILD
    original = git(source, "show", f"HEAD:{RELEASE_BUILD}")
    require(build.read_bytes() == original and not git(source, "status", "--porcelain", "--untracked-files=no"),
            "Unsigned build needs the exact pristine candidate checkout")
    init = root.parent / "novaos100-compose-seed.gradle"
    require(init.is_file() and not init.is_symlink(), "Unsigned release compilation requires the verified Compose seed")
    transformed = unsigned_build_file(original)
    build.write_bytes(transformed)
    env = {key: value for key, value in os.environ.items() if key not in {
        "GH_TOKEN", "GITHUB_TOKEN", "KEYSTORE_BASE64", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD",
    } and not key.startswith("ORG_GRADLE_PROJECT_PRIVATE_GALLERY_")}
    try:
        subprocess.run(["bash", ".github/scripts/retry_gradle_plugin_resolution.sh", "--init-script", init],
                       cwd=source, env=env, timeout=1200, check=True)
        subprocess.run(["./gradlew", "--init-script", init, "lintRelease", "assembleRelease", "--stacktrace",
                        "--no-daemon", "--console=plain"],
                       cwd=source, env=env, timeout=3600, check=True)
        require(build.read_bytes() == transformed
                and git(source, "diff", "--name-only").decode().splitlines() == [RELEASE_BUILD],
                "Unsigned compilation modified the reviewed build input checkout")
    finally:
        build.write_bytes(original)
    fresh = root / "transfer"
    fresh.mkdir(mode=0o700)
    unsigned = source / "app/build/outputs/apk/release/app-release-unsigned.apk"
    unsigned_apk(unsigned, tools)
    subprocess.run([tools / "zipalign", "-f", "-P", "16", "4", unsigned, fresh / UNSIGNED], check=True, timeout=120)
    shutil.copyfile(root / COMPILED, fresh / COMPILED)
    payload = manifest(fresh, authority, original)
    verify_prepared(fresh, tools, authority, original, payload)
    (fresh / MANIFEST).write_text(canonical(payload) + "\n")


def manifest(directory, authority, original):
    fields = ("stage", "build_source", "tree", "controls", "controls_tree", "intent_sha256", "owner_commit", "owner_tree", "run_id")
    return {**{field: authority[field] for field in fields}, "schema": 1,
            "original_gradle_sha256": sha256(original).hexdigest(),
            "unsigned_gradle_sha256": sha256(unsigned_build_file(original)).hexdigest(),
            "app_sha256": digest_file(directory / UNSIGNED), "instrumentation_sha256": digest_file(directory / COMPILED)}


def verify_prepared(folder, tools, authority, original, prepared):
    require(prepared == manifest(folder, authority, original), "Prepared APKs, inputs or exact release Git objects differ")
    require(digest_file(folder / UNSIGNED) != digest_file(folder / COMPILED), "Unsigned app and instrumentation must have distinct bytes")
    unsigned_apk(folder / UNSIGNED, tools)
    subprocess.run([tools / "zipalign", "-c", "-P", "16", "4", folder / UNSIGNED], check=True, timeout=120)
    check_fixture_manifest(tools, folder / COMPILED)


def collect(api, root, tools, authority, artifact_id, expected_digest):
    require(positive_int(artifact_id) and is_sha(expected_digest, 64), "Missing exact unsigned signing artifact ID or digest")
    run = verified_run(api, authority["run_id"], authority["workflow_id"], WORKFLOW, authority["owner_commit"],
                       authority["owner_tree"], BRANCH, "push", running=True)
    job = latest_job(api, run, BUILD_JOB, {BUILD, UPLOAD})
    pin = ArtifactPin(run["id"], 1, job["id"], artifact_id, expected_digest)
    data = artifact(api, run, job, pin, INPUT_ARTIFACT, UPLOAD, ARCHIVE_MEMBERS, 256 << 20, exact_catalog=True)
    folder = root / "transfer"
    folder.mkdir(mode=0o700)
    for name, raw in data.items():
        (folder / name).write_bytes(raw)
    original = git(verify_checkout(root, authority), "show", f"HEAD:{RELEASE_BUILD}")
    verify_prepared(folder, tools, authority, original, parse(data[MANIFEST]))


def verify_signed(root, tools, authority):
    folder = root / "transfer"
    prepared = parse((folder / MANIFEST).read_bytes())
    original = git(verify_checkout(root, authority), "show", f"HEAD:{RELEASE_BUILD}")
    verify_prepared(folder, tools, authority, original, prepared)
    candidate, instrumentation = root / "candidate.apk", root / "instrumentation.apk"
    apk_hash = inspect_candidate(candidate, tools)
    subprocess.run([tools / "zipalign", "-c", "-P", "16", "4", candidate], check=True, timeout=120)
    verify_payload(folder / UNSIGNED, candidate)
    check_fixture_signature(tools, folder / COMPILED, instrumentation)
    result = {"unsigned_apk_sha256": prepared["app_sha256"], "compiled_fixture_sha256": prepared["instrumentation_sha256"],
              "signed_apk_sha256": apk_hash, "signed_fixture_sha256": digest_file(instrumentation)}
    return result


def absent(api, artifact_id, run_id):
    from novaos_build102_receipts import paged_items
    try:
        item = api.get(f"actions/artifacts/{artifact_id}")
    except HTTPError as error:
        if error.code != 404:
            raise
        with error:
            require(parse(error.read(4097)).get("message") == "Not Found", "Unexpected archive response")
        rows = paged_items(api, f"actions/runs/{run_id}/artifacts", "artifacts")
        return not any(row["id"] == artifact_id or row["name"] == INPUT_ARTIFACT for row in rows)
    require(item.get("id") == artifact_id and item.get("name") == INPUT_ARTIFACT
            and item.get("workflow_run", {}).get("id") == run_id, "Temporary artifact identity changed")
    return False


def removed(api, artifact_id, run_id, *, sleep=None):
    """Bound eventual consistency on both endpoints. Never replay the DELETE."""
    import time
    for delay in (0, 1, 2, 4, 8, 16):
        if delay:
            (sleep or time.sleep)(delay)
        try:
            if absent(api, artifact_id, run_id):
                return
        except HTTPError as error:
            with error:
                require(error.code in (429, 500, 502, 503, 504), "GitHub did not confirm deletion")
        except (ConnectionError, TimeoutError):
            continue
        except URLError as error:
            if not isinstance(error.reason, (TimeoutError, ConnectionError)):
                raise
    raise ValueError("Temporary signing-input archive removal unconfirmed")


def delete(api, run_id, controls, artifact_id, digest):
    require(positive_int(run_id) and is_sha(controls) and positive_int(artifact_id) and is_sha(digest, 64),
            "Missing exact temporary signing-input archive identity")
    metadata = api.get(f"actions/artifacts/{artifact_id}")
    owner = metadata["workflow_run"]
    require(metadata.get("id") == artifact_id and metadata.get("name") == INPUT_ARTIFACT
            and metadata.get("digest") == f"sha256:{digest}" and owner.get("id") == run_id
            and owner.get("head_sha") == controls and owner.get("head_branch") == BRANCH
            and owner.get("repository_id") == owner.get("head_repository_id") == REPO_ID,
            "Refusing to remove a different run's artifact")
    try:
        subprocess.run(["gh", "api", "--method", "DELETE", f"repos/{os.environ['GITHUB_REPOSITORY']}/actions/artifacts/{artifact_id}"],
                       check=True, timeout=60)
    except (subprocess.TimeoutExpired, subprocess.CalledProcessError):
        # An ambiguous write may already have committed. Only confirmed absence succeeds.
        pass
    removed(api, artifact_id, run_id)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("build", "collect", "signed", "delete"))
    parser.add_argument("root", type=Path)
    parser.add_argument("--artifact", type=int)
    parser.add_argument("--sha256")
    args = parser.parse_args()
    env = os.environ
    if args.mode == "delete":
        api = GitHub(env.get("GH_TOKEN", ""))
        delete(api, int(env["GITHUB_RUN_ID"]), env["GITHUB_SHA"], args.artifact, args.sha256)
        return
    tools = Path(env["ANDROID_HOME"]) / "build-tools/36.0.0"
    authority = parse((args.root / "intake.json").read_bytes())
    if args.mode == "build":
        build_output(args.root, tools, authority)
    elif args.mode == "collect":
        collect(GitHub(env.get("GH_TOKEN", "")), args.root, tools, authority, args.artifact, args.sha256)
    else:
        result = verify_signed(args.root, tools, authority)
        with (args.root / "signed-inputs.json").open("x") as receipt:
            receipt.write(canonical(result) + "\n")


if __name__ == "__main__":
    main()
