from pathlib import Path
import unittest

from novaos_build101_upgrade import FIXTURE_PATH
from novaos_build103_placement import PLACEMENT_ADAPTATIONS
from novaos_build103_upgrade import (
    ADAPTATIONS, PUBLISHED_SOURCE, REPLACEMENTS, VERSION_ADAPTATIONS, archived_fixture_sources, fixture_sources,
)

ROOT = Path(__file__).resolve().parents[2]


class ProtectedPlacementTests(unittest.TestCase):
    def test_sparse_pages_and_widget_sizes_are_read_back_across_restarts(self):
        fixture = fixture_sources(ROOT)[FIXTURE_PATH]
        layout = fixture.split(b"private fun launcherLayouts(seed: Boolean)", 1)[1]
        seed, check = layout.split(b"if (seed)", 1)[1].split(b"val actual = store.read()", 1)
        for variable, target in ((b"coverCells", b"actual.cover.pageCells"), (b"innerCells", b"actual.inner.pageCells")):
            self.assertIn(b"pageCells = " + variable, seed)
            self.assertIn(variable + b", " + target, check)
        for bounds in (b"coverBounds", b"innerBounds"):
            self.assertIn(b"footprint = " + bounds, seed)
        self.assertIn(b"listOf(coverBounds, innerBounds),\n            actual.widgets.map { it.footprint }", check)
        self.assertEqual(1, fixture.count(b"launcherLayouts(seed = true)"))
        self.assertEqual(2, fixture.count(b"launcherLayouts(seed = false)"))

    def test_placement_changes_are_confined_to_launcher_and_imports(self):
        legacy = archived_fixture_sources(ROOT, baseline_source=PUBLISHED_SOURCE,
                                         version_replacements=(*REPLACEMENTS, *ADAPTATIONS, *VERSION_ADAPTATIONS))
        actual = fixture_sources(ROOT)
        fixture = actual[FIXTURE_PATH]
        for old, new, count in reversed(PLACEMENT_ADAPTATIONS):
            self.assertEqual(count, fixture.count(new))
            self.assertTrue(new.startswith(b"import ") or new in fixture.split(
                b"private fun launcherLayouts(seed: Boolean)", 1)[1].split(b"\n    }", 1)[0])
            fixture = fixture.replace(new, old)
        self.assertEqual(legacy, {**actual, FIXTURE_PATH: fixture})
