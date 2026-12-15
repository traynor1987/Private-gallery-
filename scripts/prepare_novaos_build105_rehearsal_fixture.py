"""Materialize original-key rehearsal sources without keys, signing, or device access."""

import argparse
import ast
from hashlib import sha256
import json
from pathlib import Path

from novaos_build100_intake import commit_tree, git, require
from novaos_build97_gate import FIXTURE, FIXTURE_DIGEST
from novaos_build99_rehearsal import fixture_replacements
from verify_compiled_upgrade1711 import transform

CANDIDATE = "c5ad56aa487650bb0aa2b27d5652637da00d10c3"
CANDIDATE_TREE = "517e07402fbbdd8497bee9f10784453fbef716be"
BASELINE = "07caeb91a8dc8b4a62eef982e9a80d48b7a84450"
BASELINE_TREE = "0f26326ede58a0b27bf1475c6ffbd1c46d142833"
BASELINE_APK_SHA256 = "5866c2e30a0fa4e682a59585d40eef1c211f32be112497b3644c0e2f3623e5db"
CERTIFICATE = "94f2bfc6567f26d067d29077111cfd0ce86d38263c642ad115e43365f05b0d17"
PRIOR_CONTROLS = "41091a11ab820715d584229031d0e814221b2a1d"
PRIOR_TREE = "2ac776602a24baa4955c8c208352fbc1e9915c63"
PRIOR_RUNTIME_PATH = "scripts/novaos_build104_runtime.py"
PRIOR_RUNTIME_SHA256 = "3f468559086d54bee7db042ad4e6efd6e2fee936fdf6e10ac3066a544ee7a777"
PRIOR_INSTALLER_PATH = "scripts/rehearse_in_app_update85.py"
PRIOR_INSTALLER_SHA256 = "dd689c89711ae009ef70f5e473bdc7cfe0a40a84b615275be7a05b01170359d7"
BUILD_PATH = "app/build.gradle.kts"
FIXTURE_PATH = "app/src/androidTest/java/uk/co/traynor/privategallery/upgrade/UpgradeFixtureTest.kt"

PRIOR_ADAPTATIONS = {
    "novaos_build101_upgrade.py": "REPLACEMENTS",
    "novaos_build102_upgrade.py": "ADAPTATIONS",
    "novaos_build103_upgrade.py": "VERSION_ADAPTATIONS",
    "novaos_build104_upgrade.py": "VERSION_ADAPTATIONS",
    "novaos_build103_placement.py": "PLACEMENT_ADAPTATIONS",
}
VERSION_ADAPTATIONS = (
    (b"Build 103 to versionCode 104", b"Build 104 to versionCode 105", 1),
    (b"baselineCode == 103 && candidateCode == 104", b"baselineCode == 104 && candidateCode == 105", 1),
    (b"Build103", b"Build104", 3),
    (b"v2.3.0/", b"v2.4.0/", 1),
    (b"assertEquals(104L,available", b"assertEquals(105L,available", 1),
    (b'assertEquals("2.3.0",available', b'assertEquals("2.4.0",available', 1),
    (b"original=103 candidate=104", b"original=104 candidate=105", 1),
    (b"        val store=uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore(context)\n",
     b"        val store = if (seed) {\n"
     b"            uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore(context)\n"
     b"        } else {\n"
     b"            val provider = Class.forName(\"uk.co.traynor.privategallery.core.brain.AssistantProvider\")\n"
     b"            uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore::class.java\n"
     b"                .getDeclaredConstructor(android.content.Context::class.java, provider)\n"
     b"                .newInstance(context, null)\n"
     b"        }\n", 1),
)


def historical_adaptations(repo):
    """Read only constant values from the pinned historical controls."""
    def evaluate(node, constants):
        if isinstance(node, ast.Name):
            return constants[node.id]
        if isinstance(node, ast.Tuple):
            return tuple(evaluate(member, constants) for member in node.elts)
        return ast.literal_eval(node)

    for filename, symbol in PRIOR_ADAPTATIONS.items():
        raw = git(repo, "show", f"{PRIOR_CONTROLS}:scripts/{filename}")
        constants = {}
        for node in ast.parse(raw).body:
            if isinstance(node, ast.Assign) and len(node.targets) == 1 and isinstance(node.targets[0], ast.Name):
                name = node.targets[0].id
                if name in {"COVER_LAYOUT", "INNER_LAYOUT", "LAYOUT_ASSERTIONS", "WIDGET_ASSERTION", symbol}:
                    constants[name] = evaluate(node.value, constants)
        yield from constants[symbol]


def adapted(source, replacements):
    for previous, current, count in replacements:
        require(source.count(previous) == count, f"Protected fixture adaptation differs: {previous!r}")
        source = source.replace(previous, current)
    return source


def fixture_sources(repo):
    for source, tree in ((CANDIDATE, CANDIDATE_TREE), (BASELINE, BASELINE_TREE), (PRIOR_CONTROLS, PRIOR_TREE)):
        require(commit_tree(repo, source) == tree, "Exact fixture Git source differs")
    git(repo, "merge-base", "--is-ancestor", BASELINE, CANDIDATE)
    for filename in ("novaos_build97_gate.py", "novaos_build99_rehearsal.py", "verify_compiled_upgrade1711.py"):
        require((repo / "scripts" / filename).read_bytes() == git(repo, "show", f"{PRIOR_CONTROLS}:scripts/{filename}"),
                f"Historical protected fixture helper differs: {filename}")
    original = git(repo, "show", f"{BASELINE}:{FIXTURE}")
    require(sha256(original).hexdigest() == FIXTURE_DIGEST, "Archived original-key fixture differs")
    build = git(repo, "show", f"{BASELINE}:{BUILD_PATH}")
    prior = adapted(original, (*fixture_replacements(), *historical_adaptations(repo)))
    return dict(zip((FIXTURE_PATH, BUILD_PATH), transform(adapted(prior, VERSION_ADAPTATIONS), build), strict=True))


def installer_sources(repo):
    """Retain the prior installer and downgrade checks as inert review inputs."""
    driver = git(repo, "show", f"{PRIOR_CONTROLS}:{PRIOR_INSTALLER_PATH}")
    runtime = git(repo, "show", f"{PRIOR_CONTROLS}:{PRIOR_RUNTIME_PATH}")
    require(sha256(driver).hexdigest() == PRIOR_INSTALLER_SHA256
            and sha256(runtime).hexdigest() == PRIOR_RUNTIME_SHA256, "Archived installer or downgrade driver differs")
    driver = adapted(driver, ((b'104: (103, "2.3.0")}', b'104: (103, "2.3.0"), 105: (104, "2.4.0")}', 1),))
    ast.parse(driver)
    return {
        "review/installer-driver.py.template": driver,
        "review/build104-runtime.py.reference": runtime,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    repo = args.repo.resolve()
    files = fixture_sources(repo) | installer_sources(repo)
    args.output.mkdir(parents=True)
    for path, content in files.items():
        target = args.output / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(content)
    metadata = {
        "schema": 1, "stage": "offline_fixture_source_preflight", "baseline": BASELINE,
        "baseline_tree": BASELINE_TREE, "baseline_version_code": 104, "baseline_apk_sha256": BASELINE_APK_SHA256,
        "source": CANDIDATE, "tree": CANDIDATE_TREE, "candidate_version_code": 105,
        "certificate_sha256": CERTIFICATE, "prior_controls": PRIOR_CONTROLS, "prior_controls_tree": PRIOR_TREE,
        "sha256": {path: sha256(content).hexdigest() for path, content in files.items()},
    }
    (args.output / "fixture-source-inputs.json").write_text(json.dumps(metadata, indent=2, sort_keys=True) + "\n")


if __name__ == "__main__":
    main()
