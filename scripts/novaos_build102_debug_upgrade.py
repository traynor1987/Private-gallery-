"""Run the populated debug upgrade from separate controls against pinned app trees."""
import argparse
import os
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

from collect_novaos_security_shards import BUILD102_PREVIEW_SHOTS, owner_run, preview
from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_admission import REPO_ID
from novaos_build100_intake import commit_tree, git, require
from novaos_build100_upgrade_receipts import BUILD102_WORKSPACE
from novaos_build101_debug_upgrade import RAW_REPORTS, debug_summary
from novaos_build101_release_assets import CODE, PUBLISHED_RELEASE, PUBLISHED_SOURCE, TAG
from novaos_build102_certification import verify_baseline
from novaos_build102_upgrade import BASELINE_TREE
from novaos_release_dispatch import REPOSITORY, owner

WORKFLOW = ".github/workflows/novaos-build102-debug-upgrade.yml"
BRANCH = "review/novaos-build102-debug-upgrade"
SOURCE = "9ee89eb72977bff505d14207b77bc3727393e725"
TREE = "46f343e5d19ae574b7b2ae1f57eb32405cd9cdcd"
BASELINE = {"source": PUBLISHED_SOURCE, "tree": BASELINE_TREE, "tag": TAG,
            "release_id": PUBLISHED_RELEASE, "version_code": CODE}


def context(repo, env=os.environ):
    ref = f"refs/heads/{BRANCH}"
    controls = git(repo, "rev-parse", "HEAD").decode().strip()
    expected = {
        "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted", "GITHUB_EVENT_NAME": "push",
        "GITHUB_REPOSITORY": REPOSITORY, "GITHUB_REPOSITORY_ID": str(REPO_ID), "GITHUB_REF": ref,
        "GITHUB_WORKFLOW_REF": f"{REPOSITORY}/{WORKFLOW}@{ref}", "GITHUB_WORKFLOW_SHA": controls,
        "GITHUB_SHA": controls, "GITHUB_JOB": "debug_upgrade", "GITHUB_RUN_ATTEMPT": "1",
        "GITHUB_ACTOR_ID": "16270479", "GITHUB_TRIGGERING_ACTOR": "traynor1987",
        "NOVAOS_BUILD102_SOURCE": SOURCE, "NOVAOS_BUILD102_TREE": TREE,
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
    replace_once(build, "output.versionCode.set(71)", "output.versionCode.set(101)")
    replace_once(build, 'output.versionName.set("1.7.38.7-TEST-ONLY")', 'output.versionName.set("2.1.1")')


def fixture(work):
    baseline = work / "baseline"
    fixtures = baseline / "scripts/fixtures"
    output = baseline / "app/src/androidTest/java/uk/co/traynor/privategallery"
    for name, target in (("Build100HiddenUpgrade94Test.kt", "core/hidden/HiddenUpgrade94Test.kt"),
                         ("Build100InstalledApkWitness.kt", "upgrade/Build100InstalledApkWitness.kt"),
                         ("Build102DebugLauncher.kt", "launcher/LauncherProcess70Test.kt")):
        source = Path("scripts/fixtures") if name.startswith("Build102") else fixtures
        (output / target).parent.mkdir(parents=True, exist_ok=True)
        (output / target).write_bytes((source / name).read_bytes())
    witness = output / "upgrade/Build100InstalledApkWitness.kt"
    replace_once(witness, '99L, "2.0.0"', '101L, "2.1.1"')
    replace_once(witness, '100L, "2.1.0"', '102L, "2.2.0-TEST-ONLY"')


def check_preview(record, source, tree):
    require(record == {"source": source, "tree": tree, "run_id": 48874687693, "job_id": 150300352894,
                       "artifact_id": 16571010069, "screenshots": sorted(BUILD102_PREVIEW_SHOTS),
                       "artifact_digest": "sha256:40c9b2bbfc1c393dc1f7e1c19ac756ec2e1e8a38d3bb76317fcbf7596971aaa0"},
            "Focused Android evidence differs")
    return record


def verify(files, controls, run):
    require(files.keys() == RAW_REPORTS, "Unexpected raw debug evidence")
    buffer = BytesIO()
    with ZipFile(buffer, "w") as archive:
        for key, value in files.items():
            archive.writestr(key, value)
    with ZipFile(buffer) as archive:
        summary = debug_summary(archive, SOURCE, TREE, run, BASELINE, 102, "2.2.0-TEST-ONLY",
                                BUILD102_WORKSPACE, check_preview)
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
        result = check_preview(preview(api, SOURCE, TREE, build=102), SOURCE, TREE)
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
