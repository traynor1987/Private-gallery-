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
        "891717ef5afffe69a8eaabcb239eff094c84a9e5", "000afbef5475b299636fff4f16a8ae57bc6a4fa5",
        "9203607845471abcfbf383643c7e6ac37b163f0e57e461ed86dc70c2fd9981b4",
    ),
    "companion/CompanionChatPanel.kt": (
        "ea888c2bcb93c4cfea35411aa7113b374e653023", "530b29cd31d43ba60d41b81ad6af2d89652790d1",
        "16bd016b76e5320c57eaccca31a1f24200d61f3da41d3176e793d6a806f0132d",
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
        None, "b62b5e30a89cde0989eeb222b1d77c87a9d95d81",
        "0ccc2b785c37deb34f9c289ac97ef5ce20e855062cbefa2f9e08f0488e5ed2ca",
    ),
    "companion/CompanionIncomingSignal.kt": (
        "a4bd0b7b8b21807b3e13a528c065f6b19c108c65", "da3cd268b27a9617abd959f76e9b42b0f295c3e6",
        "5b3f7c02dca7926579d56681130a9cb3a0e0daa8161756d9f98c7a6b531f2f9c",
    ),
    "companion/CompanionIncomingSignalPolicy.java": (
        "a023e2f50f980dc3235145775f7a193544435027", "36e1414800094f3bdd41a23b072febff22ab9552",
        "c2e1cef40f68509514c2de79b8dd2be0ef18c1c3b264e6a2f976c088c7d3be77",
    ),
    "companion/CompanionLocalData.kt": (
        "36c49df44e86e0feb7f05c5de62ecfa751414836", "9929677f1f724271d0c235cd9088e9d13c0162c5",
        "4c5369c18893e6ed6d1f5152b1995231a0c858efcea9d3c337768d165af59cd4",
    ),
    "companion/CompanionLocalQuery.kt": (
        "ea64fb2e48df9831f3868f0c9a39995ecd44408e", "28edc4182b615cf1d80e13c213c29d6289332608",
        "c9f53c7e2a0df1008f87c30e28718dedee0b9065898d05f0fa83c025e34265dd",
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
        "67ed5d123dddfb831a1b94a1d0cf3fa81c65297c", "a0f8ec7a9c56767f987ea6faf357cbafbe5a38a1",
        "e88c6d7712da7d85936e1a33604c53906563da4ac9ec8801f2ca8af822bc0122",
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
    return {CORE_PREFIX + name: value for name, value in DRAFT_SOURCE_PINS.items()}


def expected_inventory(baseline: dict[str, Entry], baseline_gradle: bytes,
                       version: str, pins: dict[str, tuple[str | None, str, str]]) -> dict[str, Entry]:
    require(version in {"113", "114", "114-draft-local-only"}, "Unsupported scope context")
    require(baseline.get(GRADLE) == Entry(MODE, git_blob(baseline_gradle)),
            "Certified build configuration does not match baseline tree")
    expected = baseline.copy()
    if version == "113":
        return expected
    for path, (old, new, new_sha256) in pins.items():
        require(safe_path(path) and path.startswith(CORE_PREFIX) and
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
