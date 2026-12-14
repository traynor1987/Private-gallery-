"""Prepare the pinned Build 103 instrumentation and verify 103-to-104 receipts."""

from novaos_build100_intake import commit_tree, is_sha, require
from novaos_build104_receipts import verify_upgrade as verify_populated_upgrade
from novaos_build101_upgrade import REPLACEMENTS, fixture_sources as archived_fixture_sources
from novaos_build102_upgrade import ADAPTATIONS
from novaos_build103_placement import PLACEMENT_ADAPTATIONS
from novaos_build103_upgrade import VERSION_ADAPTATIONS as BUILD103_ADAPTATIONS
from novaos_build104_release_assets import BASELINE_CODE, CODE, PUBLISHED_SOURCE, VERSION
from novaos_release_dispatch import PRODUCTION, REHEARSAL

BASELINE_TREE = "c436183f6b0e61e685e2b382d6bb9e15c32e972c"

# Keep the original fixture's layout, widget, encrypted data and downgrade checks.
VERSION_ADAPTATIONS = (
    (b"Build 102 to versionCode 103", b"Build 103 to versionCode 104", 1),
    (b"baselineCode == 102 && candidateCode == 103", b"baselineCode == 103 && candidateCode == 104", 1),
    (b"Build102", b"Build103", 3),
    (b"v2.2.1/", b"v2.3.0/", 1),
    (b"assertEquals(103L,available", b"assertEquals(104L,available", 1),
    (b'assertEquals("2.2.1",available', b'assertEquals("2.3.0",available', 1),
    (b"original=102 candidate=103", b"original=103 candidate=104", 1),
)


def fixture_sources(repo):
    require(commit_tree(repo, PUBLISHED_SOURCE) == BASELINE_TREE, "Published Build 103 fixture tree differs")
    return archived_fixture_sources(repo, baseline_source=PUBLISHED_SOURCE,
                                    version_replacements=(*REPLACEMENTS, *ADAPTATIONS, *BUILD103_ADAPTATIONS, *VERSION_ADAPTATIONS,
                                                          *PLACEMENT_ADAPTATIONS))


def verify_upgrade(receipt, authority):
    """Check receipt contents after its protected workflow and artifact have been authenticated."""
    source, run_id, stage = (authority.get(key) for key in ("build_source", "run_id", "stage"))
    require(is_sha(source) and type(run_id) is int and run_id > 0 and stage in {REHEARSAL, PRODUCTION}
            and authority.get("release_version") == VERSION and authority.get("version_code") == CODE
            and authority.get("previous_version_code") == BASELINE_CODE,
            "Expected exact Build 104 upgrade authority")
    apk = verify_populated_upgrade(receipt, authority, run_id=run_id, source=source, stage=stage)
    require(isinstance(authority.get("audit"), dict) and receipt["audit"] == authority["audit"]
            and "rehearsal" in authority and receipt["rehearsal"] == authority["rehearsal"]
            and (receipt["rehearsal"] is None if stage == REHEARSAL else bool(receipt["rehearsal"])),
            "Build 104 receipt differs from the authorized audit or protected rehearsal")
    return apk
