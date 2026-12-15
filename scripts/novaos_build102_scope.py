"""Render or verify the exact Wave B changes requiring protected-scope review."""

from hashlib import sha256
import json
from pathlib import Path

from novaos_build100_admission import same_repository
from novaos_build100_evidence import unique_receipt_object
from novaos_build100_intake import git, require
from novaos_release_dispatch import owner

BUILD101_SOURCE = "c0c0cabe9f19f43da94cccd93d8e228ac738597e"
BUILD102_SOURCE = "2a1fc6bffb86ab89005394c9ab0db31e51b1e931"
BUILD103_SOURCE = "1aff12f455dd05a3a678491ac2ead9ec12f04141"
BUILD104_SOURCE = "07caeb91a8dc8b4a62eef982e9a80d48b7a84450"
BUILD105_ACCEPTED = "1faeb829909ff4bf0b7f2efa913974633f9bc980"
BUILD105_TREE = "6bc4ac9111fe49b517516fcfab15896e77e0e22b"
BUILD105_CANDIDATE = "448ce1aa9e84b2e7e0991463cf2ea8c9511355be"
BUILD105_CANDIDATE_TREE = "3f4dbfb5e4244a50510deee9c436333f2b0f2c83"
BUILD105_TEST_SOURCE = "27496f6cca421645bf856b8e9163336e9110f7e1"
BUILD105_TEST_TREE = "d0cff9f7684519d92b758cc21ce7d3eda630e415"
BUILD105_TEST_ONLY = {
    "app/src/androidTest/java/uk/co/traynor/privategallery/Pre33Recents1751Test.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/core/messaging/WhatsUpSmsComposerTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/intelligence/IntelligenceLauncherUiTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/NovaWaveAIntegrationTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/WaveBNavigationTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/working/WorkingModeUiTest.kt",
}
ANDROID_BUILD_INPUTS = ("app", "gradle", "gradlew", "gradlew.bat", "gradle.properties", "*.gradle.kts")
BASELINES = {102: BUILD101_SOURCE, 103: BUILD102_SOURCE, 104: BUILD103_SOURCE, 105: BUILD104_SOURCE}
CORE = "app/src/main/java/uk/co/traynor/privategallery/core"
MANIFEST = Path("docs/novaos2/review/build102-protected-scope.json")
PROTECTED = (CORE, "app/build.gradle.kts", "app/src/main/AndroidManifest.xml", "build.gradle.kts",
             "settings.gradle.kts", "gradle/libs.versions.toml", "gradle/wrapper")


def protected_paths(build):
    return PROTECTED + ("app/src/debug/AndroidManifest.xml",) if build == 105 else PROTECTED


def verify_build105_product(repo):
    require(git(repo, "rev-parse", BUILD105_ACCEPTED + "^{tree}").decode().strip() == BUILD105_TREE,
            "Build 105 owner-accepted source differs")
    require(git(repo, "rev-parse", BUILD105_CANDIDATE + "^{tree}").decode().strip() == BUILD105_CANDIDATE_TREE
            and git(repo, "merge-base", BUILD105_ACCEPTED, BUILD105_CANDIDATE).decode().strip() == BUILD105_ACCEPTED,
            "Build 105 authentication correction is outside the accepted source history")
    require(git(repo, "rev-parse", BUILD105_TEST_SOURCE + "^{tree}").decode().strip() == BUILD105_TEST_TREE
            and git(repo, "merge-base", BUILD105_CANDIDATE, BUILD105_TEST_SOURCE).decode().strip() == BUILD105_CANDIDATE,
            "Build 105 companion fixtures are outside the corrected source history")
    fixture_changes = git(repo, "diff", "--name-only", BUILD105_CANDIDATE, BUILD105_TEST_SOURCE,
                          "--", *ANDROID_BUILD_INPUTS).decode().splitlines()
    require(set(fixture_changes) == BUILD105_TEST_ONLY,
            "Build 105 companion fixture repair changes inputs outside the pinned Android tests")
    require(not git(repo, "diff", "--name-only", BUILD105_TEST_SOURCE, "HEAD", "--", *ANDROID_BUILD_INPUTS),
            "Build 105 certification changes the corrected product or Android test source")


def changes(repo, *, build=102):
    names = git(repo, "diff", "--no-renames", "--name-only", "-z", BASELINES[build], "HEAD", "--", *protected_paths(build))
    result = {}
    for name in names.decode().split("\0"):
        if not name:
            continue
        entry = git(repo, "ls-tree", "HEAD", "--", name).decode().split()
        path = repo / name
        require(len(entry) >= 4 and entry[0] in ("100644", "100755") and entry[1] == "blob"
                and path.is_file() and not path.is_symlink(), f"Unsupported protected file change: {name}")
        raw = git(repo, "show", f"HEAD:{name}")
        require(path.read_bytes() == raw, f"Protected worktree differs from the candidate: {name}")
        result[name] = sha256(raw).hexdigest()
    return {"schema": 1, "baseline": BASELINES[build], "files": result}


def scope_record(repo, *, build=102):
    manifest = MANIFEST.with_name(f"build{build}-protected-scope.json")
    raw = git(repo, "show", f"HEAD:{manifest}")
    require((repo / manifest).read_bytes() == raw and len(raw) <= 32 << 10,
            "Wave B protected scope differs from the committed record")
    record = json.loads(raw, object_pairs_hook=unique_receipt_object)
    require(isinstance(record, dict) and record.keys() == {"schema", "baseline", "files"}
            and type(record["schema"]) is int and record["schema"] == 1
            and record["baseline"] == BASELINES[build] and isinstance(record["files"], dict),
            "Invalid Wave B protected scope ledger")
    return record, sha256(raw).hexdigest()


def verified_scope(repo, *, build=102):
    if build == 105:
        verify_build105_product(repo)
    record, _ = scope_record(repo, build=build)
    require(not git(repo, "diff", "--name-only", "HEAD", "--", *protected_paths(build)), "Dirty Wave B protected worktree")
    require(record == changes(repo, build=build),
            "Reviewed scope does not cover the exact Wave B protected changes")
    return record


def authenticate_scope(api, repo, security_run, source, tree, event, *, build=102):
    require(owner(security_run.get("actor")) and owner(security_run.get("triggering_actor"))
            and owner(event.get("sender")) and same_repository(event.get("repository"))
            and event.get("ref") == f"refs/heads/review/novaos-build{build}-security" and event.get("after") == source,
            "Wave B security requires the authenticated owner push and owner retries")
    candidate = api.get(f"git/commits/{source}")
    require(candidate.get("sha") == source and candidate.get("tree", {}).get("sha") == tree,
            "Hosted Wave B source tree differs from the exact checkout")
    _, digest = scope_record(repo, build=build)
    return {"sha256": digest, "source": source, "tree": tree}


if __name__ == "__main__":
    print(json.dumps(changes(Path.cwd()), indent=2, sort_keys=True))
