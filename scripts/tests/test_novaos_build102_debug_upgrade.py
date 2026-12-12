import unittest
from pathlib import Path
import tempfile

from novaos_build100_intake import git
from novaos_build102_debug_upgrade import (
    BUILD102_PREVIEW_SHOTS, BUILD102_WORKSPACE, PUBLISHED_SOURCE, SOURCE, TREE, fixture, prepare_sources, verify,
)
from test_novaos_build101_debug_upgrade import encoded, raw_fixture, synthetic_debug_phase_reports

ROOT = Path(__file__).resolve().parents[2]


def reports():
    files = raw_fixture()
    files.update({k: v.encode() for k, v in synthetic_debug_phase_reports(SOURCE, TREE, BUILD102_WORKSPACE).items()})
    files["baseline-badging.txt"] = files["candidate-badging.txt"]
    for key in ("candidate-badging.txt", "installed-version.txt", "after-downgrade.json"):
        files[key] = files[key].replace(b"101", b"102", 1).replace(b"2.1.1", b"2.2.0-TEST-ONLY")
    files["focused-preview.json"] = encoded({
        "source": SOURCE, "tree": TREE, "run_id": 48874687693, "job_id": 150300352894,
        "artifact_id": 16571010069, "screenshots": sorted(BUILD102_PREVIEW_SHOTS),
        "artifact_digest": "sha256:40c9b2bbfc1c393dc1f7e1c19ac756ec2e1e8a38d3bb76317fcbf7596971aaa0",
    })
    return files


class Upgrade102(unittest.TestCase):
    def test_exact_101_to_102(self):
        result = verify(reports(), "b" * 40, 82)
        self.assertEqual((101, 102), (result["baseline"]["version_code"], result["version_code"]))

    def test_wrong_version_source_and_evidence_refused(self):
        files = reports()
        for key in ("after-downgrade.json", "installed-version.txt", "launcher-restart.txt",
                    "focused-preview.json", "phase-receipts.json", "candidate-badging.txt"):
            with self.subTest(key=key), self.assertRaises(ValueError):
                verify({**files, key: raw_fixture()[key]}, "b" * 40, 82)

    def test_original_fixture_and_baseline_version(self):
        with tempfile.TemporaryDirectory() as d:
            work = Path(d)
            for name in ("app/build.gradle.kts", "scripts/fixtures/Build100HiddenUpgrade94Test.kt",
                         "scripts/fixtures/Build100InstalledApkWitness.kt"):
                target = work / "baseline" / name
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(git(ROOT, "show", f"{PUBLISHED_SOURCE}:{name}"))
            prepare_sources(work)
            fixture(work)
            self.assertIn("output.versionCode.set(101)", (work / "baseline/app/build.gradle.kts").read_text())
            self.assertIn('102L, "2.2.0-TEST-ONLY"', next(work.rglob("upgrade/Build100InstalledApkWitness.kt")).read_text())
