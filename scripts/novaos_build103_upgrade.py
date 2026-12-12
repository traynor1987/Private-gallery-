"""Prepare the pinned Build 102 instrumentation and verify 102-to-103 receipts."""

from novaos_build100_intake import commit_tree, is_sha, require
from novaos_build103_receipts import verify_upgrade as verify_populated_upgrade
from novaos_build101_upgrade import REPLACEMENTS, fixture_sources as archived_fixture_sources
from novaos_build102_upgrade import ADAPTATIONS
from novaos_build103_placement import PLACEMENT_ADAPTATIONS
from novaos_build103_release_assets import BASELINE_CODE, CODE, PUBLISHED_SOURCE, VERSION
from novaos_release_dispatch import PRODUCTION, REHEARSAL

BASELINE_TREE = "46f343e5d19ae574b7b2ae1f57eb32405cd9cdcd"

# Keep the original fixture's layout, widget, encrypted data and downgrade checks.
VERSION_ADAPTATIONS = (
    (b"Build 101 to versionCode 102", b"Build 102 to versionCode 103", 1),
    (b"baselineCode == 101 && candidateCode == 102", b"baselineCode == 102 && candidateCode == 103", 1),
    (b"Build101", b"Build102", 3),
    (b"v2.2.0/", b"v2.2.1/", 1),
    (b"assertEquals(102L,available", b"assertEquals(103L,available", 1),
    (b'assertEquals("2.2.0",available', b'assertEquals("2.2.1",available', 1),
    (b"original=101 candidate=102", b"original=102 candidate=103", 1),
)


def fixture_sources(repo):
    require(commit_tree(repo, PUBLISHED_SOURCE) == BASELINE_TREE, "Published Build 102 fixture tree differs")
    return archived_fixture_sources(repo, baseline_source=PUBLISHED_SOURCE,
                                    version_replacements=(*REPLACEMENTS, *ADAPTATIONS, *VERSION_ADAPTATIONS,
                                                          *PLACEMENT_ADAPTATIONS))


def verify_upgrade(receipt, authority):
    """Check receipt contents after its protected workflow and artifact have been authenticated."""
    source, run_id, stage = (authority.get(key) for key in ("build_source", "run_id", "stage"))
    require(is_sha(source) and type(run_id) is int and run_id > 0 and stage in {REHEARSAL, PRODUCTION}
            and authority.get("release_version") == VERSION and authority.get("version_code") == CODE
            and authority.get("previous_version_code") == BASELINE_CODE,
            "Expected exact Build 103 upgrade authority")
    apk = verify_populated_upgrade(receipt, authority, run_id=run_id, source=source, stage=stage)
    require(isinstance(authority.get("audit"), dict) and receipt["audit"] == authority["audit"]
            and "rehearsal" in authority and receipt["rehearsal"] == authority["rehearsal"]
            and (receipt["rehearsal"] is None if stage == REHEARSAL else bool(receipt["rehearsal"])),
            "Build 103 receipt differs from the authorized audit or protected rehearsal")
    return apk
