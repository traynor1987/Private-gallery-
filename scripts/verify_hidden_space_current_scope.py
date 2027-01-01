"""Version-aware exact Hidden Space scope check; never grants release authority.

Historical Code69/Code81 checks remain in verify_sanctuary_browser_scope.py.
For current versions only, this guard carries forward the exact certified Build113
product boundary and admits only explicitly pinned Build114 source bytes.
It is stronger than a directory-level allowlist: main and packaged source variants,
manifest/resources, checked-in libraries, and Gradle build inputs are compared.
No network, signing credentials, or production actions are used.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import hashlib
import os
from pathlib import Path, PurePosixPath
import re
import stat
import subprocess

BASELINE = "13d4b78edb06244cdb654b8061a9ac16323f5fd9"
BASELINE_TREE = "29cda9f4fa685f9a3411fb7c51c04c6de0e3140f"
BASELINE_SCOPE_SHA256 = "1e470033ebe27015a524b29ae638cb981b9260976e2f8058865e1bc8615970f5"
BUILD113_GRADLE_BLOB = "07f45fa0abc85af039adb862d44fce90addc7aeb"
# These are exact draft source pins from 7f72a625f7a060356e190b2d3e8aeff4f02601ed,
# not a claim of final independent Build114 certification. A changed candidate
# must be re-reviewed and the exact pins updated, never approved by directory.
CORE_PREFIX = "app/src/main/java/uk/co/traynor/privategallery/core/"
DRAFT_SOURCE_PINS = {
    "companion/CompanionChat.kt": (
        '891717ef5afffe69a8eaabcb239eff094c84a9e5', "1c3dc270c249d929dfdb5b96cfd4380fb4403ef5",
        "fa907a11439800bc4f277fee87f915dacaba5b6680fe9e1207bb8f71fdd8a675",
    ),
    "companion/CompanionChatPanel.kt": (
        'ea888c2bcb93c4cfea35411aa7113b374e653023', "670caaa592eb0a68a8123bde234cc74df8640870",
        "f19f0de4edc8b761d4605e3827c5d8124618f1b15e6b461180b1bbf8880891eb",
    ),
    "companion/CompanionCloudConsentPolicy.kt": (
        "24a5349211d7aa85d74033e47e594b30ef93f695", "46d7756f983eedca83dd384956b877c4ae08f2e9",
        "c24ed421028ff0e8593464f090cb89af251219847729d65f6f6aaff98f7ae798",
    ),
    "companion/CompanionCloudConsentStore.kt": (
        '44c7fda67d958bde36d5cdd0ce442d37a8d32e83', "effcf281dae817a45cde4aa477247ac804c386a5",
        "5456525438bbddf8c5fc65c598739b7c37b08a04e3de38aca94f40f81ec391a8",
    ),
    "companion/CompanionConsentScope.java": (
        None, "9fa4dcbe83960f1839726693b4efcf52aac916d9",
        "ebc8cdd42a5300472144d3331ab5f1934dea8974a9406029a0131dec3a3be6d8",
    ),
    "companion/CompanionIncomingSignal.kt": (
        'a4bd0b7b8b21807b3e13a528c065f6b19c108c65', "026e5b0346e1159c83032cf94d525bb31c704771",
        "584b16a334bdc008ebc4c0ac5c4a21163fc6fbc071e4f5238980359b11c0a15d",
    ),
    "companion/CompanionIncomingSignalPolicy.java": (
        'a023e2f50f980dc3235145775f7a193544435027', "b5f2007fe19ef123ee77f28a1ca4207b6360cad7",
        "d48a62b301cd4968548905def9980b3b8fd46cb332200297630457eaab4a6323",
    ),
    "companion/CompanionLocalData.kt": (
        '36c49df44e86e0feb7f05c5de62ecfa751414836', "a95f3ed2fed170973542bd26fcd0cbbcad41a462",
        "9f1cc155e019c99065747bf6323353d4fc5f1b9cbef059e7393575a53536caeb",
    ),
    "companion/CompanionLocalQuery.kt": (
        'ea64fb2e48df9831f3868f0c9a39995ecd44408e', "717b6595781db39254e8e6853655fc29b9c1b323",
        "bb2dbc3287d9511f391fc4352621e4ce908021003e9d3f22d829764ed28f479c",
    ),
    "companion/CompanionMessageContextPayload.java": (
        None, "c7f543fc256fd2e20bb1fe4faf041dee882b50c5",
        "d6232629f676827a4e34dbfb4066ddace9b175268b7d76e6c9f464aa979e55f5",
    ),
    "guardian/GuardianCapture.kt": (
        'fdb1130c2e50473b49de60ca382d7315208f0d3e', "d33c17d2bc1ef078f80c2c2cd1e6b3304f79647c",
        "acc6305c97c70c8218cb3c79794cd866c9aaad91daae61f1dd271fbdcf0cbad2",
    ),
    "guardian/GuardianCaptureStore.kt": (
        '67ed5d123dddfb831a1b94a1d0cf3fa81c65297c', "409ece485c36f7fabde1bab179044169be69ff10",
        "68826a72e852c6214ca1f90ef39abfb7a4dbc6664fa40196545bbb3dc909cbb0",
    ),
    "companion/CompanionMessageTarget.java": (
        None, "71910875e4fa209fd576031d5901d613473507de",
        "a620b00c6ed9b23141098dd5fdc6bfa6e48c68ece2d6761120f716f2e35af2d0",
    ),
    "companion/CompanionOutsideService.kt": (
        '23932d72365a14b7c0cdd03deee4c40297c84d4c', "bdf841d12c62cb002eade760a6b9bf372a7d91e3",
        "9c91a5fe6b9fb1819b38112450241d341c6e421e1b2ce4e918d9459436e779ac",
    ),
    "companion/CompanionOverlayOrb.kt": (
        'a5c1fb0fdd7f8504f2f73607b706303d135112e7', "59d83c92ef3c7dfa1c5d88c8d9ae4dc7bc5b91ea",
        "fe1c95455fbeec6469cd6debef02caddbf548d44282be22cb074c298cb477e1f",
    ),
    "companion/CompanionPopupDetails.java": (
        None, "163d31426521a461071dd27b4df88529f52ed1eb",
        "2ecfb6de8120c753d0337f44694cc38e94c8d90d53ad169efb3c0893621724a8",
    ),
    "companion/CompanionPresentation.kt": (
        None, "4e0721c9c95bc6432d1a87e5ed2adf1259097cd6",
        "bc9734fedc0a5a16826f778f8dd873dbd44bc505c9e3e93dce75f7ecdfc36be7",
    ),
    "companion/CompanionDomainPayload.java": (
        None, "ca103a07b96b3e0c38a0c66fe441e7a6788b1ffb",
        "04fc6dcb51d9ec8efec678635de446178e07025c8285e7d6b974107a4b00ebc7",
    ),
    "companion/CompanionDomainIntent.java": (
        None, "3c3bdfc83025faace83d222e865e814bbddcb9fc",
        "7877796a9ebcf242aa612ee8b333197add4988e433d6f2c347712aa3de92ba51",
    ),
    "guardian/GuardianNotificationListener.kt": (
        '061b1e7df61ddd58d9ac1574219ea9790ece746f', "5c5477c5404989cb77323a18369e49e522ae8187",
        "f876ab8076c16b6551af7319473fb82c2a10aef901424f4cdcb722506df57bfc",
    ),
}

# Narrow reviewed presentation, memory and authenticated Primary integration paths; exact before and after bytes only.
EXACT_SURFACE_PINS = {
    "app/src/main/java/uk/co/traynor/privategallery/intelligence/ConversationMemory.kt": (
        '7a02830301d9deeb9f8c0da5ece6ae6813db0245', "71766229bf8c0fcc50ca9bc9722b22f715252e1d",
        "743aa540f220b1eed5f5a6f499c77e7e1b178bce08b37bde4229e90d3a36a8be",
    ),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/NovaCompanion.kt": (
        '01065821df6c706bb97984608be3ab2262576e34', "3842f91c1ba6aebb42dcbd74b74168f89cc7aa49",
        "16133d16669c90ed3a6aeb4faed3fbcdaa5c83349dedaedef2f413e3e4e00284",
    ),
    "app/src/main/java/uk/co/traynor/privategallery/home2/CompanionPrimaryDomainCloud.kt": (
        None, "92ae66982f38fdb50838dcf0541c504eaac179e3",
        "9f2a99c1c6a379b3913a096c96b5cd672aba29e0154302060cc3b3cbfe7e572b",
    ),
    "app/src/main/java/uk/co/traynor/privategallery/home2/CompanionPrimaryQuery.kt": (
        '00d51c67b2459cc36d2cb453a5c0707ec4fde432', "f50d200fbd220d86ea5094039283e7c7f28b7e2b",
        "136455346889915141ea2d9279f66892b4e0bdf6ee115be8e3f15d226cc85873",
    ),
    "app/src/main/res/raw/discover_roadmap.json": (
        'ca3e3cf488f3902306d824661efa5c3a54502a77', "29d4877bf5c881992be1f40169346ece61874356",
        "36df1226630a2a26df15e21296caadd20947a716113191413ee3b57bef793f6c",
    ),
}
HEX40 = re.compile(r"[0-9a-f]{40}")
HEX64 = re.compile(r"[0-9a-f]{64}")
SOURCE_DIR = "app/src/main"
GRADLE = "app/build.gradle.kts"
GUARDED_DIRS = (
    SOURCE_DIR, "app/src/debug", "app/src/release", "app/src/nativeMessaging",
    "app/src/rehearsalEdition", "app/libs", "gradle",
)
GUARDED_FILES = (GRADLE, "build.gradle.kts", "settings.gradle.kts", "gradle.properties",
                 "gradlew", "gradlew.bat")
GUARDED = (*GUARDED_DIRS, *GUARDED_FILES)
MODE = "100644"


@dataclass(frozen=True)
class Entry:
    mode: str
    blob: str


class ScopeError(ValueError):
    pass


def require(test: bool, message: str) -> None:
    if not test:
        raise ScopeError(message)


def git(repo: Path, *args: str) -> bytes:
    return subprocess.check_output(["git", "-C", str(repo), *args])


def git_blob(data: bytes) -> str:
    return hashlib.sha1(b"blob " + str(len(data)).encode("ascii") + b"\0" + data).hexdigest()


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def guarded(path: str) -> bool:
    return path in GUARDED_FILES or any(path.startswith(root + "/") for root in GUARDED_DIRS)


def safe_path(path: str) -> bool:
    return (bool(path) and not PurePosixPath(path).is_absolute() and
            ".." not in PurePosixPath(path).parts and
            str(PurePosixPath(path)) == path and guarded(path))


def inventory(raw: bytes) -> dict[str, Entry]:
    require(raw.endswith(b"\0"), "Missing or unterminated exact source inventory")
    entries = {}
    for record in raw[:-1].split(b"\0"):
        info, path = record.split(b"\t", 1)
        mode, kind, blob = info.decode("ascii").split()
        name = path.decode("utf-8")
        require(safe_path(name) and name not in entries, "Invalid or duplicate guarded path")
        require(kind == "blob" and mode in {"100644", "100755"} and bool(HEX40.fullmatch(blob)),
                f"Unexpected special file or invalid blob: {name}")
        entries[name] = Entry(mode, blob)
    require(set(GUARDED_FILES).issubset(entries) and SOURCE_DIR + "/AndroidManifest.xml" in entries,
            "Build configuration or manifest missing")
    require(all(any(path.startswith(root + "/") for path in entries) for root in GUARDED_DIRS),
            "Guarded source variant or build input directory missing")
    return entries


def version_bytes(baseline: bytes) -> bytes:
    code = b"val novaosVersionCode = 113\n"
    name = b'val novaosVersionName = "2.6.10"\n'
    require(baseline.count(code) == baseline.count(name) == 1,
            "Certified Build113 version declarations differ")
    return baseline.replace(code, b"val novaosVersionCode = 114\n", 1).replace(
        name, b'val novaosVersionName = "2.6.11"\n', 1)


def classify_version(baseline: bytes, actual: bytes, draft: bool) -> str:
    updated = version_bytes(baseline)
    if draft:
        require(actual == baseline, "Explicit draft mode requires unchanged Build113 Gradle bytes")
        return "114-draft-local-only"
    if actual == baseline:
        return "113"
    if actual == updated:
        return "114"
    raise ScopeError("Unsupported version or unexpected build configuration; exact review required")


def pinned_changes() -> dict[str, tuple[str | None, str, str]]:
    return {**{CORE_PREFIX + name: value for name, value in DRAFT_SOURCE_PINS.items()}, **EXACT_SURFACE_PINS}


def expected_inventory(baseline: dict[str, Entry], baseline_gradle: bytes,
                       version: str, pins: dict[str, tuple[str | None, str, str]]) -> dict[str, Entry]:
    require(version in {"113", "114", "114-draft-local-only"}, "Unsupported scope context")
    require(baseline.get(GRADLE) == Entry(MODE, git_blob(baseline_gradle)),
            "Certified build configuration does not match baseline tree")
    expected = baseline.copy()
    if version == "113":
        return expected
    for path, (old, new, new_sha256) in pins.items():
        require(safe_path(path) and (path.startswith(CORE_PREFIX) or path in EXACT_SURFACE_PINS) and
                path != GRADLE and bool(HEX40.fullmatch(new)) and bool(HEX64.fullmatch(new_sha256)),
                "Invalid exact Build114 source pin")
        require((old is None and path not in baseline) or
                (old is not None and bool(HEX40.fullmatch(old)) and baseline.get(path) == Entry(MODE, old)),
                f"Build114 before-pin differs from certified source: {path}")
        require(old != new, f"Unexpected unchanged Build114 pin: {path}")
        expected[path] = Entry(MODE, new)
    if version == "114":
        expected[GRADLE] = Entry(MODE, git_blob(version_bytes(baseline_gradle)))
    return expected


def compare_inventory(expected: dict[str, Entry], actual: dict[str, Entry], context: str) -> None:
    changed = sorted(p for p in expected.keys() | actual.keys() if expected.get(p) != actual.get(p))
    require(not changed, f"{context}: unexpected guarded paths (missing, extra or altered): {changed}")


def check_directory(path: Path) -> None:
    require(stat.S_ISDIR(path.lstat().st_mode), f"Guarded directory replaced: {path}")


def checked_bytes(path: Path) -> tuple[bytes, str]:
    require(stat.S_ISREG(path.lstat().st_mode), f"Guarded non-regular file: {path}")
    fd = os.open(path, os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0))
    with os.fdopen(fd, "rb") as stream:
        mode = os.fstat(stream.fileno()).st_mode
        require(stat.S_ISREG(mode), f"Guarded non-regular file: {path}")
        return stream.read(), "100755" if mode & stat.S_IXUSR else MODE


def worktree_inventory(repo: Path, pins: dict[str, tuple[str | None, str, str]]) -> dict[str, Entry]:
    # Do not use git diff alone: ignored/untracked files or a replaced symlink
    # in the compiled source tree must not escape the exact-source check.
    for directory in ("app", "app/src", *GUARDED_DIRS):
        check_directory(repo / directory)
    result = {}

    def add(path: Path) -> None:
        relative = path.relative_to(repo).as_posix()
        require(safe_path(relative) and relative not in result, "Unexpected guarded working-tree path")
        data, mode = checked_bytes(path)
        if relative in pins:
            require(sha256(data) == pins[relative][2], f"Build114 SHA-256 pin differs: {relative}")
        result[relative] = Entry(mode, git_blob(data))

    for path in GUARDED_FILES:
        add(repo / path)
    def walk_error(exc: OSError) -> None:
        raise ScopeError(f"Unreadable guarded source: {exc.filename}") from exc

    for root in GUARDED_DIRS:
        for directory, dirs, files in os.walk(repo / root, followlinks=False, onerror=walk_error):
            base = Path(directory)
            for name in dirs:
                check_directory(base / name)
            for name in files:
                add(base / name)
    return result


def verify(repo: Path, draft: bool = False) -> tuple[str, int]:
    repo = repo.resolve()
    require(Path(git(repo, "rev-parse", "--show-toplevel").decode().strip()) == repo,
            "Run in the exact repository worktree")
    require(git(repo, "rev-parse", f"{BASELINE}^{{tree}}").decode().strip() == BASELINE_TREE,
            "Certified Build113 tree identity differs")
    try:
        git(repo, "merge-base", "--is-ancestor", BASELINE, "HEAD")
    except subprocess.CalledProcessError as exc:
        raise ScopeError("Candidate does not descend from frozen Build113") from exc
    baseline = inventory(git(repo, "ls-tree", "-r", "-z", "--full-tree", BASELINE, "--", *GUARDED))
    observed = inventory(git(repo, "ls-tree", "-r", "-z", "--full-tree", "HEAD", "--", *GUARDED))
    baseline_gradle = git(repo, "show", f"{BASELINE}:{GRADLE}")
    require(git_blob(baseline_gradle) == BUILD113_GRADLE_BLOB,
            "Certified Build113 Gradle blob differs")
    actual_gradle = git(repo, "show", f"HEAD:{GRADLE}")
    version = classify_version(baseline_gradle, actual_gradle, draft)
    pins = pinned_changes()
    expected = expected_inventory(baseline, baseline_gradle, version, pins)
    compare_inventory(expected, observed, "Committed source scope failed")
    # Reject staged and worktree modifications separately (even if one
    # accidentally restores the expected bytes in the other).
    require(not git(repo, "diff", "--cached", "--name-only", "-z", "HEAD", "--", *GUARDED),
            "Staged changes in guarded source")
    compare_inventory(expected, worktree_inventory(repo, pins if version != "113" else {}),
                      "Working-tree source scope failed")
    return version, len(expected)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--draft", action="store_true",
                        help="Local-only Build114 draft verification before the version bump (never use in main CI)")
    args = parser.parse_args()
    if args.draft:
        require(os.environ.get("GITHUB_ACTIONS") != "true", "Draft mode is forbidden in GitHub Actions")
    version, paths = verify(Path(__file__).resolve().parents[1], args.draft)
    print(f"PASS: exact Build{version} Hidden Space source scope; {paths} guarded files; "
          f"certified baseline {BASELINE}; scope {BASELINE_SCOPE_SHA256}; "
          "static consistency only, not product certification or release authority")


if __name__ == "__main__":
    main()
