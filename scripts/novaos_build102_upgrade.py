"""Prepare Build 101 instrumentation and verify 101-to-102 upgrade receipts offline."""

from novaos_build100_intake import commit_tree, is_sha, require
from novaos_build101_receipts import verify_populated_upgrade
from novaos_build101_release_assets import CODE as BASELINE_CODE, PUBLISHED_SHA256, PUBLISHED_SOURCE
from novaos_build101_upgrade import REPLACEMENTS, fixture_sources as archived_fixture_sources
from novaos_release_dispatch import PRODUCTION, REHEARSAL

BASELINE_TREE = "4584ee4183cbfcdf736f861363b0eb9766e46f0d"
CODE = 102
VERSION = "2.2.0"

# Build 102 adds parameters to the layout and widget constructors. Use the old
# constructors to seed on Build 101 only, and compare stable getters on both.
COVER_LAYOUT = b"""        val cover = LauncherLayout(
            pages = listOf(listOf(settings), listOf(LauncherItem.Folder("Cover folder", listOf(settings.component, browser.component)))),
            dock = listOf(LauncherItem.Workspace, browser),
            favourites = setOf(settings.component),
        )"""
INNER_LAYOUT = b"""        val inner = LauncherLayout(
            pages = listOf(listOf(browser, settings), template, listOf(browser)),
            dock = listOf(settings, LauncherItem.Workspace),
            favourites = setOf(browser.component),
        )"""
LAYOUT_ASSERTIONS = b"""        assertEquals("Preserve the original cover pages, dock and favourites", cover, actual.cover)
        assertEquals("Preserve the original unfolded layout", inner, actual.inner)"""
WIDGET_ASSERTION = b"""        assertEquals("Preserve widget placements on both layouts", listOf(
            uk.co.traynor.privategallery.launcher.LauncherWidget(741, "com.android.settings/.Settings", false, 1),
            uk.co.traynor.privategallery.launcher.LauncherWidget(742, "com.android.settings/.Settings", true, 2)), actual.widgets)"""

ADAPTATIONS = (
    (b"Build 100 to versionCode 101", b"Build 101 to versionCode 102", 1),
    (b"baselineCode == 100 && candidateCode == 101", b"baselineCode == 101 && candidateCode == 102", 1),
    (b"Build100", b"Build101", 3),
    (b"v2.1.1/", b"v2.2.0/", 1),
    (b"assertEquals(101L,available", b"assertEquals(102L,available", 1),
    (b'assertEquals("2.1.1",available', b'assertEquals("2.2.0",available', 1),
    (b"original=100 candidate=101", b"original=101 candidate=102", 1),
    (COVER_LAYOUT, b"""        val coverPages = listOf(listOf(settings), listOf(LauncherItem.Folder("Cover folder", listOf(settings.component, browser.component))))
        val coverDock = listOf(LauncherItem.Workspace, browser)
        val coverFavourites = setOf(settings.component)""", 1),
    (INNER_LAYOUT, b"""        val innerPages = listOf(listOf(browser, settings), template, listOf(browser))
        val innerDock = listOf(settings, LauncherItem.Workspace)
        val innerFavourites = setOf(browser.component)""", 1),
    (b"        if (seed) {\n            val widgets = listOf(",
     b"""        if (seed) {
            val cover = LauncherLayout(pages = coverPages, dock = coverDock, favourites = coverFavourites)
            val inner = LauncherLayout(pages = innerPages, dock = innerDock, favourites = innerFavourites)
            val widgets = listOf(""", 1),
    (LAYOUT_ASSERTIONS, b"""        assertEquals("Preserve the original cover pages and folders", coverPages, actual.cover.pages)
        assertEquals("Preserve the original cover dock", coverDock, actual.cover.dock)
        assertEquals("Preserve the original cover favourites", coverFavourites, actual.cover.favourites)
        assertEquals("Preserve the original unfolded pages and folders", innerPages, actual.inner.pages)
        assertEquals("Preserve the original unfolded dock", innerDock, actual.inner.dock)
        assertEquals("Preserve the original unfolded favourites", innerFavourites, actual.inner.favourites)""", 1),
    (WIDGET_ASSERTION, b"""        assertEquals("Preserve widget placements on both layouts", listOf(
            listOf(741, "com.android.settings/.Settings", false, 1),
            listOf(742, "com.android.settings/.Settings", true, 2)),
            actual.widgets.map { listOf(it.id, it.provider, it.wide, it.page) })""", 1),
)


def fixture_sources(repo):
    require(commit_tree(repo, PUBLISHED_SOURCE) == BASELINE_TREE, "Published Build 101 fixture tree differs")
    return archived_fixture_sources(repo, baseline_source=PUBLISHED_SOURCE,
                                    version_replacements=(*REPLACEMENTS, *ADAPTATIONS))


def verify_upgrade(receipt, authority):
    """Check receipt contents after its protected workflow and artifact have been authenticated."""
    source, run_id, stage = (authority.get(key) for key in ("build_source", "run_id", "stage"))
    require(is_sha(source) and type(run_id) is int and run_id > 0 and stage in {REHEARSAL, PRODUCTION}
            and authority.get("release_version") == VERSION and authority.get("version_code") == CODE
            and authority.get("previous_version_code") == BASELINE_CODE,
            "Expected exact Build 102 upgrade authority")
    apk = verify_populated_upgrade(receipt, authority, run_id=run_id, source=source, stage=stage,
                                   baseline_code=BASELINE_CODE, baseline_sha256=PUBLISHED_SHA256, candidate_code=CODE)
    require(isinstance(authority.get("audit"), dict) and receipt["audit"] == authority["audit"]
            and "rehearsal" in authority and receipt["rehearsal"] == authority["rehearsal"]
            and (receipt["rehearsal"] is None if stage == REHEARSAL else bool(receipt["rehearsal"])),
            "Build 102 receipt differs from the authorized audit or protected rehearsal")
    return apk
