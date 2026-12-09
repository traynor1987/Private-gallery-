"""Prepare reviewed Build 99 ABI test inputs for the Build 100 rehearsal."""

import argparse
from hashlib import sha256
import json
from pathlib import Path
import subprocess

from novaos_build97_gate import FIXTURE, FIXTURE_DIGEST
from novaos_build99_rehearsal import fixture_replacements
from novaos_build100_baseline import BASELINE_SOURCE, verify_baseline_assets
from novaos_build100_intake import commit_tree, git, require
from novaos_build100_protected_evidence import SOURCE, TREE
from verify_compiled_upgrade1711 import transform


BUILD_PATH = "app/build.gradle.kts"
FIXTURE_PATH = "app/src/androidTest/java/uk/co/traynor/privategallery/upgrade/UpgradeFixtureTest.kt"
REHEARSAL_REPLACEMENTS = (
    (b"Build 97 to versionCode 99", b"Build 99 to versionCode 100", 1),
    (b"baselineCode == 97 && candidateCode == 99", b"baselineCode == 99 && candidateCode == 100", 1),
    (b"Build97", b"Build99", 3),
    (b"v2.0.0/", b"v2.1.0/", 1),
    (b"assertEquals(99L,available", b"assertEquals(100L,available", 1),
    (b'assertEquals("2.0.0",available', b'assertEquals("2.1.0",available', 1),
    (b"original=97 candidate=99", b"original=99 candidate=100", 1),
)


def prepare(repository, output):
    """Write only the two transformations for a private baseline test checkout."""
    require(commit_tree(repository, SOURCE) == TREE, "The frozen candidate Git tree differs")
    fixture = git(repository, "show", f"{SOURCE}:{FIXTURE}")
    require(sha256(fixture).hexdigest() == FIXTURE_DIGEST, "The archived original-key fixture changed")
    build = git(repository, "show", f"{BASELINE_SOURCE}:{BUILD_PATH}")
    for old, new, count in (*fixture_replacements(), *REHEARSAL_REPLACEMENTS):
        require(fixture.count(old) == count, f"Reviewed fixture anchor differs: {old!r}")
        fixture = fixture.replace(old, new)
    fixture, build = transform(fixture, build)
    output.mkdir(mode=0o700)
    inputs = {FIXTURE_PATH: fixture, BUILD_PATH: build}
    for name, data in inputs.items():
        path = output / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
    return {
        "decision": "prepared_fixture_sources_only", "baseline_source": BASELINE_SOURCE,
        "candidate": SOURCE, "candidate_tree": TREE,
        "files": {name: sha256(data).hexdigest() for name, data in inputs.items()},
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    subcommands = parser.add_subparsers(dest="command", required=True)
    fixture = subcommands.add_parser("fixture")
    fixture.add_argument("repository", type=Path)
    fixture.add_argument("output", type=Path)
    baseline = subcommands.add_parser("verify-baseline")
    baseline.add_argument("assets", type=Path)
    baseline.add_argument("build_tools", type=Path)
    args = parser.parse_args()
    try:
        if args.command == "fixture":
            result = prepare(args.repository, args.output)
        else:
            result = {"decision": "verified_public_baseline_only",
                      "apk_sha256": verify_baseline_assets(args.assets, args.build_tools)}
        print(json.dumps(result, sort_keys=True))
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        parser.exit(1, f"Build 100 rehearsal preparation failed: {error}\n")


if __name__ == "__main__":
    main()
