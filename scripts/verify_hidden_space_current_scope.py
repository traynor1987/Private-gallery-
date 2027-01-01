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
# Isolated next-build preview based on 6499369; version metadata deliberately remains 114 until integration.
# Never admit this preview as the certified Build114 release. Exact source pins,
# not a claim of final independent Build114 certification. A changed candidate
# must be re-reviewed and the exact pins updated, never approved by directory.
CORE_PREFIX = "app/src/main/java/uk/co/traynor/privategallery/core/"
DRAFT_SOURCE_PINS = {
    "companion/CompanionChat.kt": (
        '891717ef5afffe69a8eaabcb239eff094c84a9e5', "2bf522a415b0272ae86bee7b2fc944ed9eebd339",
        "9babe61c0721b836241e2275457101169c7b752b19aec9be544c4fc8030daaf6",
    ),
    "companion/CompanionChatPanel.kt": (
        'ea888c2bcb93c4cfea35411aa7113b374e653023', "bd4dc34432f92b8ffa020edf5ad13e1d6df62740",
        "d51cfe69bb49dfb11659761d455a0eb57dca2e258f747165b079238fdd4284ec",
    ),
    "companion/CompanionCloudConsentPolicy.kt": (
        "24a5349211d7aa85d74033e47e594b30ef93f695", "46d7756f983eedca83dd384956b877c4ae08f2e9",
        "c24ed421028ff0e8593464f090cb89af251219847729d65f6f6aaff98f7ae798",
    ),
    "companion/CompanionCloudConsentStore.kt": (
        "44c7fda67d958bde36d5cdd0ce442d37a8d32e83", "236b3ab74d95926c8e398ca142242a8b419217f8",
        "6a6289e5ed15e428180229ecf39d4dd2b8ef18b6bdda8639de291847cb3fbf05",
    ),
    "companion/CompanionConsentScope.java": (
        None, "19f9cb58c403ec08e0a2451c2521d336f8cc3874",
        "a9521c978c35b40415137151d0ff3ce47b34907715e1326a2953b1c28b1a38b2",
    ),
    "companion/CompanionIncomingSignal.kt": (
        'a4bd0b7b8b21807b3e13a528c065f6b19c108c65', "b1b361796eeab4b7159fffcda2f239f85737914d",
        "0a7efd8ca7036eaadf7e5d0d52ed692e3827b641c5122a3308af0676b9545d77",
    ),
    "companion/CompanionIncomingSignalPolicy.java": (
        "a023e2f50f980dc3235145775f7a193544435027", "36e1414800094f3bdd41a23b072febff22ab9552",
        "c2e1cef40f68509514c2de79b8dd2be0ef18c1c3b264e6a2f976c088c7d3be77",
    ),
    "companion/CompanionLocalData.kt": (
        '36c49df44e86e0feb7f05c5de62ecfa751414836', "352cec7fc5b33304257cff49abc430209869fb54",
        "ed780e78ce91c2611e76cedcdb19562dd38bf6aacb75290e4d4a75c575fd3e89",
    ),
    "companion/CompanionLocalQuery.kt": (
        'ea64fb2e48df9831f3868f0c9a39995ecd44408e', "8ace213f928ac6bb0591b7d9df92b76417c7aef9",
        "af8c6dab2284f4c9192c23027c8f584d09ee1927576510e2cef8f97aec4f5fea",
    ),
    "companion/CompanionMessageContextPayload.java": (
        None, "c7f543fc256fd2e20bb1fe4faf041dee882b50c5",
        "d6232629f676827a4e34dbfb4066ddace9b175268b7d76e6c9f464aa979e55f5",
    ),
    "guardian/GuardianCapture.kt": (
        "fdb1130c2e50473b49de60ca382d7315208f0d3e", "b5129464d7c79fa1314d18fdddfbd74d6d66eb36",
        "cf58b5db2c546febc2b649b8587b9b213b06703f16c998d3c3d046fa72708454",
    ),
    "guardian/GuardianCaptureStore.kt": (
        '67ed5d123dddfb831a1b94a1d0cf3fa81c65297c', "770923fc1a91e2b58e65ba7d3115bd8f925b1b4c",
        "f8daea134d03d15fdcb38142fb6e7416b09f3bed0ecc9df0b5880ea7092b5a6f",
    ),
    "companion/CompanionMessageTarget.java": (
        None, "55da27f85818f4d7b9c2552ad489550d3c15132b",
        "5a4a8c9a21259bcecbb77de0acb68b6d4b012d6f2f4df78123d887bd0471b969",
    ),
    "companion/CompanionOutsideService.kt": (
        '23932d72365a14b7c0cdd03deee4c40297c84d4c', "c8c7bfee0aaa12dd270cebce31ba68311e61f6ec",
        "40923d6de17bd47194775ccabc60f2370fee5d4def80c437b64fcdda40eb4cf7",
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
    "ui/NovaBundledComponents.java": (
        None, "512605e89703c29e5e21c6abdb9d318343a49efe",
        "9887ccfc601c72b36d15f3d98b1b23eb9c2f5e5c958358e314e973714d3746e5",
    ),
    "update/UpdateArchiveSettings.kt": (
        '0a2be67ebf96ae10aa9105db6364a0c73fa64ce0', "8149f73cade36c5f708dd9b5c08ca4820ac62fb3",
        "51868ea3bdfb8adcaa14babc1ea6fa5c44936a5977920172401ee14acda0cee2",
    ),
}

# Narrow reviewed presentation/memory and isolated next-build About changes; exact before and after bytes only.
EXACT_SURFACE_PINS = {
    "app/src/main/java/uk/co/traynor/privategallery/intelligence/ConversationMemory.kt": (
        '7a02830301d9deeb9f8c0da5ece6ae6813db0245', "71766229bf8c0fcc50ca9bc9722b22f715252e1d",
        "743aa540f220b1eed5f5a6f499c77e7e1b178bce08b37bde4229e90d3a36a8be",
    ),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/NovaCompanion.kt": (
        '01065821df6c706bb97984608be3ab2262576e34', "7106260d883d2b3b6528df7041307134a8ccb384",
        "185007e745ffd4e3de088f8cb221678bba75d3df27305c18fa1da9fcbaf05f39",
    ),
    "app/src/main/java/uk/co/traynor/privategallery/MainActivity.kt": (
        'f3a4eee390804ba1c4d58a3b7c0f3a950203055c', "dbad1155112ef2ca08436fb23fddc66fbf7813f8",
        "e6d39f8384e4d0a45fe2dd7e3639d31393951a9da4388b97a4bdc6e3d7f6079e",
    ),
    "app/src/main/java/uk/co/traynor/privategallery/ui/NovaUpdatesAboutHub.kt": (
        None, "e0264e0856c15acfe664660e292980d99c620644",
        "d7bd3c517f3fbd2b5817ebc0cf37fc804a97e9de0bf440ddb8090d70474a7b24",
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
