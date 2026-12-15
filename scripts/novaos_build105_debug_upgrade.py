"""Run the populated debug upgrade from separate controls against pinned app trees."""
import argparse
import os
import re
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

from collect_novaos_security_shards import artifact_for, authenticate_artifact, jobs, owner_run, pages, successful
from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_admission import REPO_ID
from novaos_build100_intake import commit_tree, git, require
from novaos_build100_upgrade_receipts import BUILD105_WORKSPACE
from novaos_build101_debug_upgrade import RAW_REPORTS, debug_summary
from novaos_build101_release_assets import APK, CHECKSUM, METADATA, check_published_release
from novaos_release_dispatch import REPOSITORY, owner

WORKFLOW = ".github/workflows/novaos-build105-debug-upgrade.yml"
BRANCH = "review/novaos-build105-debug-upgrade"
SOURCE = "c5ad56aa487650bb0aa2b27d5652637da00d10c3"
TREE = "517e07402fbbdd8497bee9f10784453fbef716be"
PREVIEW_CONTROLS = "88e2620e1da957cdf13fbb57194f3238855919b3"
PREVIEW_TREE = "94c5a0f1d24d72940efcbf6bc7ac7abf772a874d"
PREVIEW_BRANCH = "review/novaos-build105-corrected-role"
PREVIEW_WORKFLOW = ".github/workflows/novaos-build105-focused.yml"
PREVIEW_PIN = (49517698751, 152448623089, 16869036249, "sha256:cdf27cee50c120f6f31e29f475d338e940fd853702c2834c8bc7a716782afb90")
PUBLISHED_SOURCE = "07caeb91a8dc8b4a62eef982e9a80d48b7a84450"
BASELINE_TREE = "0f26326ede58a0b27bf1475c6ffbd1c46d142833"
PUBLISHED_RELEASE = 481350269
TAG = "v2.3.0"
CODE = 104
PUBLISHED_ASSETS = {
    APK: (878777118, 154351759, "5866c2e30a0fa4e682a59585d40eef1c211f32be112497b3644c0e2f3623e5db"),
    CHECKSUM: (878777526, 94, "7dd872a3337b9575ddf3322d96f9a7ad42886d2d954e152f4b29e670b823c498"),
    METADATA: (878777560, 249, "82c757428f4aa8310a9efc85a903f6a616562c0076983733894efc170ed07513"),
}
BASELINE = {"source": PUBLISHED_SOURCE, "tree": BASELINE_TREE, "tag": TAG,
            "release_id": PUBLISHED_RELEASE, "version_code": CODE}


def verify_baseline(api):
    check_published_release(api.get("releases/latest"), api.get(f"git/ref/tags/{TAG}"),
                            tag=TAG, source=PUBLISHED_SOURCE, release_id=PUBLISHED_RELEASE,
                            asset_pins=PUBLISHED_ASSETS, code=CODE)


def context(repo, env=os.environ):
    ref = f"refs/heads/{BRANCH}"
    controls = git(repo, "rev-parse", "HEAD").decode().strip()
    expected = {
        "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted", "GITHUB_EVENT_NAME": "push",
        "GITHUB_REPOSITORY": REPOSITORY, "GITHUB_REPOSITORY_ID": str(REPO_ID), "GITHUB_REF": ref,
        "GITHUB_WORKFLOW_REF": f"{REPOSITORY}/{WORKFLOW}@{ref}", "GITHUB_WORKFLOW_SHA": controls,
        "GITHUB_SHA": controls, "GITHUB_JOB": "debug_upgrade", "GITHUB_RUN_ATTEMPT": "1",
        "GITHUB_ACTOR_ID": "16270479", "GITHUB_TRIGGERING_ACTOR": "traynor1987",
        "NOVAOS_BUILD105_SOURCE": SOURCE, "NOVAOS_BUILD105_TREE": TREE,
    }
    require(all(env.get(k) == v for k, v in expected.items()), "Wrong debug upgrade provenance")
    require(commit_tree(repo, SOURCE) == TREE and commit_tree(repo, PUBLISHED_SOURCE) == BASELINE_TREE,
            "Wrong candidate or baseline")
    git(repo, "merge-base", "--is-ancestor", PUBLISHED_SOURCE, SOURCE)
    return controls, int(env["GITHUB_RUN_ID"])


def replace_once(path, old, new):
    text = path.read_text()
    require(text.count(old) == 1, f"Unexpected debug fixture anchor in {path.name}")
    path.write_text(text.replace(old, new))


def prepare_sources(work):
    # The candidate already has the correct version in its preview variant.
    build = work / "baseline/app/build.gradle.kts"
    replace_once(build, "output.versionCode.set(novaosBuild102Preview.map { if (it) novaosVersionCode else 71 })",
                 "output.versionCode.set(novaosVersionCode)")
    replace_once(build, 'if (it) "$novaosVersionName-TEST-ONLY" else "1.7.38.7-TEST-ONLY"', 'novaosVersionName')


def fixture(work):
    baseline = work / "baseline"
    fixtures = baseline / "scripts/fixtures"
    output = baseline / "app/src/androidTest/java/uk/co/traynor/privategallery"
    for name, target in (("Build100HiddenUpgrade94Test.kt", "core/hidden/HiddenUpgrade94Test.kt"),
                         ("Build100InstalledApkWitness.kt", "upgrade/Build100InstalledApkWitness.kt"),
                         ("Build104DebugLauncher.kt", "launcher/LauncherProcess70Test.kt")):
        source = Path("scripts/fixtures") if name.startswith("Build104") else fixtures
        (output / target).parent.mkdir(parents=True, exist_ok=True)
        (output / target).write_bytes((source / name).read_bytes())
    witness = output / "upgrade/Build100InstalledApkWitness.kt"
    replace_once(witness, '99L, "2.0.0"', '104L, "2.3.0"')
    replace_once(witness, '100L, "2.1.0"', '105L, "2.4.0-TEST-ONLY"')


def check_preview(record, source, tree):
    require(PREVIEW_PIN is not None, "Build 105 focused Android evidence not pinned")
    run, job, artifact, digest = PREVIEW_PIN
    require(all(type(value) is int and value > 0 for value in (run, job, artifact))
            and re.fullmatch(r"sha256:[a-f0-9]{64}", digest), "Invalid preview evidence pins")
    require(record == {"source": source, "tree": tree, "run_id": run, "job_id": job,
                       "artifact_id": artifact, "artifact_digest": digest},
            "Focused Android evidence differs")
    return record


def fetch_preview(api, repo):
    run_id, job_id, expected_artifact, digest = PREVIEW_PIN
    require(type(expected_artifact) is int and expected_artifact > 0 and isinstance(digest, str)
            and re.fullmatch(r"sha256:[a-f0-9]{64}", digest), "Corrected Android evidence must pass before binding the debug lane")
    require(commit_tree(repo, PREVIEW_CONTROLS) == PREVIEW_TREE
            and git(repo, "merge-base", SOURCE, PREVIEW_CONTROLS).decode().strip() == SOURCE
            and set(git(repo, "diff", "--name-only", SOURCE, PREVIEW_CONTROLS).decode().splitlines())
            == {PREVIEW_WORKFLOW, "scripts/run_novaos_build105_focused.sh"},
            "Focused controls do not bind the exact candidate")
    run = owner_run(api, run_id, PREVIEW_CONTROLS, PREVIEW_TREE, PREVIEW_BRANCH, PREVIEW_WORKFLOW, completed=True)
    require(run["workflow_id"] == 453677659 and run["run_attempt"] == 1
            and owner(run["actor"]) and owner(run["triggering_actor"]), "Wrong focused workflow attempt or actor")
    upload = "Retain focused verification and Android images"
    job = successful(jobs(api, run, 1)["jobs"], "preview", {
        "Verify exact corrected candidate checkout", "Build debug packages and run focused JVM tests",
        "Run Android regressions and capture fictional previews", upload,
    })
    name = "novaos-build105-focused-evidence"
    observed = artifact_for(pages(api, f"actions/runs/{run_id}/artifacts", "artifacts"), name)
    require(job["id"] == job_id and observed["id"] == expected_artifact and observed["digest"] == digest,
            "Focused Build 105 evidence does not match the accepted receipt")
    payload, pin = authenticate_artifact(api, run, job, observed, name, upload)
    with ZipFile(BytesIO(payload)) as archive:
        for log in ("instrumentation.log", "sms-role-before.log", "sms-role-held.log", "sms-role-after.log"):
            transcript = archive.read(f"build105-focused/{log}").decode()
            require([line for line in transcript.splitlines() if line.startswith("OK (")] == ["OK (1 test)"],
                    f"Missing passing focused Android result in {log}")
    return check_preview({"source": SOURCE, "tree": TREE, "run_id": run_id, "job_id": pin.job,
                          "artifact_id": pin.artifact, "artifact_digest": digest}, SOURCE, TREE)


def verify(files, controls, run):
    require(files.keys() == RAW_REPORTS, "Unexpected raw debug evidence")
    buffer = BytesIO()
    with ZipFile(buffer, "w") as archive:
        for key, value in files.items():
            archive.writestr(key, value)
    with ZipFile(buffer) as archive:
        summary = debug_summary(archive, SOURCE, TREE, run, BASELINE, 105, "2.4.0-TEST-ONLY",
                                BUILD105_WORKSPACE, check_preview)
    return {**summary, "controls": controls}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("context", "attest", "prepare-sources", "fixture", "verify"))
    parser.add_argument("directory", type=Path, nargs="?")
    args = parser.parse_args()
    controls, run = context(Path.cwd())
    folder = args.directory
    if args.mode == "attest":
        api = GitHub(os.environ.pop("GH_TOKEN"))
        current = owner_run(api, run, controls, commit_tree(Path.cwd(), controls), BRANCH, WORKFLOW, completed=False)
        require(owner(current["actor"]) and owner(current["triggering_actor"]), "Wrong debug actor")
        verify_baseline(api)
        result = fetch_preview(api, Path.cwd())
        folder.mkdir(parents=True, exist_ok=True)
        with (folder / "focused-preview.json").open("x") as output:
            output.write(canonical(result) + "\n")
    elif args.mode == "prepare-sources":
        prepare_sources(folder)
    elif args.mode == "fixture":
        fixture(folder)
    elif args.mode == "verify":
        receipt = verify({p.name: p.read_bytes() for p in folder.iterdir()}, controls, run)
        with (folder / "receipt.json").open("x") as output:
            output.write(canonical(receipt) + "\n")


if __name__ == "__main__":
    main()
