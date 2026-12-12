"""Run the populated debug upgrade from separate controls against pinned app trees."""
import argparse
import os
import re
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

from collect_novaos_security_shards import BUILD103_PREVIEW_SHOTS, owner_run, preview
from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_admission import REPO_ID
from novaos_build100_intake import commit_tree, git, require
from novaos_build100_upgrade_receipts import BUILD103_WORKSPACE
from novaos_build101_debug_upgrade import RAW_REPORTS, debug_summary
from novaos_build101_release_assets import APK, CHECKSUM, METADATA, check_published_release
from novaos_release_dispatch import REPOSITORY, owner

WORKFLOW = ".github/workflows/novaos-build103-debug-upgrade.yml"
BRANCH = "review/novaos-build103-debug-upgrade"
SOURCE = "e2ce0371936d701f0aba4541b4b7210a1f7c918d"
TREE = "7ed3c6249d8fecab9ca2deda355fa8164bd71261"
PREVIEW_PIN = (49016463171, 150767672660, 16635211765, 'sha256:78ce9217224d9b8bb1c6929fa9597560ae6e382fcf100522d8d3461a11d126b1')
PUBLISHED_SOURCE = "2a1fc6bffb86ab89005394c9ab0db31e51b1e931"
BASELINE_TREE = "46f343e5d19ae574b7b2ae1f57eb32405cd9cdcd"
PUBLISHED_RELEASE = 479510827
TAG = "v2.2.0"
CODE = 102
PUBLISHED_ASSETS = {
    APK: (870288249, 153794647, "3830aa2755567f9492c539acdec4b75f761c72251ea44cda8bb40169c8689edb"),
    CHECKSUM: (870288519, 94, "aa79637ef991b1c41a7e79bfbc4bd5a761a5b4fa43d84b733f075a61c0f631e9"),
    METADATA: (870288563, 249, "51724969e3b8ba660cb42422a2eaed8f0a6619ddcb6f0176e280b0f7a0c5818d"),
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
        "NOVAOS_BUILD103_SOURCE": SOURCE, "NOVAOS_BUILD103_TREE": TREE,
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
                         ("Build103DebugLauncher.kt", "launcher/LauncherProcess70Test.kt")):
        source = Path("scripts/fixtures") if name.startswith("Build103") else fixtures
        (output / target).parent.mkdir(parents=True, exist_ok=True)
        (output / target).write_bytes((source / name).read_bytes())
    witness = output / "upgrade/Build100InstalledApkWitness.kt"
    replace_once(witness, '99L, "2.0.0"', '102L, "2.2.0"')
    replace_once(witness, '100L, "2.1.0"', '103L, "2.2.1-TEST-ONLY"')


def check_preview(record, source, tree):
    require(PREVIEW_PIN is not None, "Build 103 focused Android evidence not pinned")
    run, job, artifact, digest = PREVIEW_PIN
    require(all(type(value) is int and value > 0 for value in (run, job, artifact))
            and re.fullmatch(r"sha256:[a-f0-9]{64}", digest), "Invalid preview evidence pins")
    require(record == {"source": source, "tree": tree, "run_id": run, "job_id": job,
                       "artifact_id": artifact, "screenshots": sorted(BUILD103_PREVIEW_SHOTS),
                       "artifact_digest": digest},
            "Focused Android evidence differs")
    return record


def verify(files, controls, run):
    require(files.keys() == RAW_REPORTS, "Unexpected raw debug evidence")
    buffer = BytesIO()
    with ZipFile(buffer, "w") as archive:
        for key, value in files.items():
            archive.writestr(key, value)
    with ZipFile(buffer) as archive:
        summary = debug_summary(archive, SOURCE, TREE, run, BASELINE, 103, "2.2.1-TEST-ONLY",
                                BUILD103_WORKSPACE, check_preview)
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
        result = check_preview(preview(api, SOURCE, TREE, build=103), SOURCE, TREE)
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
