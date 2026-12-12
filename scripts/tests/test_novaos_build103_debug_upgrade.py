import unittest
from unittest.mock import patch
from pathlib import Path
import tempfile

from novaos_build100_intake import git
from novaos_build103_debug_upgrade import (
    BUILD103_PREVIEW_SHOTS, BUILD103_WORKSPACE, PUBLISHED_SOURCE, SOURCE, TREE, fixture, prepare_sources, verify,
)
from test_novaos_build101_debug_upgrade import encoded, raw_fixture, synthetic_debug_phase_reports

ROOT = Path(__file__).resolve().parents[2]


def reports():
    files = raw_fixture()
    files.update({k: v.encode() for k, v in synthetic_debug_phase_reports(SOURCE, TREE, BUILD103_WORKSPACE).items()})
    files["baseline-badging.txt"] = files["candidate-badging.txt"].replace(b"101", b"102").replace(b"2.1.1", b"2.2.0")
    for key in ("candidate-badging.txt", "installed-version.txt", "after-downgrade.json"):
        files[key] = files[key].replace(b"101", b"103", 1).replace(b"2.1.1", b"2.2.1-TEST-ONLY")
    files["focused-preview.json"] = encoded({
        "source": SOURCE, "tree": TREE, "run_id": 11, "job_id": 12,
        "artifact_id": 13, "screenshots": sorted(BUILD103_PREVIEW_SHOTS),
        "artifact_digest": "sha256:" + "c" * 64,
    })
    return files


@patch("novaos_build103_debug_upgrade.PREVIEW_PIN", (11, 12, 13, "sha256:" + "c" * 64))
class Upgrade103(unittest.TestCase):
    def test_exact_102_to_103(self):
        result = verify(reports(), "b" * 40, 82)
        self.assertEqual((102, 103), (result["baseline"]["version_code"], result["version_code"]))

    def test_wrong_version_source_and_evidence_refused(self):
        files = reports()
        for key in ("after-downgrade.json", "installed-version.txt", "launcher-restart.txt",
                    "focused-preview.json", "phase-receipts.json", "candidate-badging.txt"):
            with self.subTest(key=key), self.assertRaises(ValueError):
                verify({**files, key: raw_fixture()[key]}, "b" * 40, 82)

    def test_missing_evidence_refused(self):
        with patch("novaos_build103_debug_upgrade.PREVIEW_PIN", None), self.assertRaises(ValueError):
            verify(reports(), "b" * 40, 82)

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
            self.assertIn("output.versionCode.set(novaosVersionCode)", (work / "baseline/app/build.gradle.kts").read_text())
            self.assertIn('103L, "2.2.1-TEST-ONLY"', next(work.rglob("upgrade/Build100InstalledApkWitness.kt")).read_text())
