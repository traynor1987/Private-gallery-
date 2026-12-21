#!/usr/bin/env python3
"""Review-only full equality proof for two public corresponding-source routes.

Reads only caller-provided files and a shallow bare Git repository. Never executes,
extracts, retains or transfers third-party source, or changes model admission.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import stat
import subprocess
import tarfile

COMMIT = "1d8b82b0740839c0de7f1242a3585e3390ff5f33"
TREE = "3de9ea2629ae2b4833ef3fb3844cd7a2e32f7020"
ARCHIVE_ROOT = "eigen-" + COMMIT
ARCHIVE_SHA256 = "c8adb6532fbfacd2ec1418c66404159b00c34d855bdc19cefa1f0db0e5e0aa5f"
ARCHIVE_SHA512 = "26a0d86ece9a28c93d64ee3e6ff96276b096a80e34fa2f3c474638824ffa2c56e582d9b2b9ffbb73b18a28b4828b827654b65a3471bc83505c48feab26fb836d"
ARCHIVE_BYTES = 2_894_190
FILES = 1_891
DIRECTORIES = 138
SOURCE_BYTES = 16_881_885
EXECUTABLES = 17
MAX_FILES = 2_500
MAX_UNCOMPRESSED = 32 * 1024 * 1024
MAX_MEMBER_BYTES = 2 * 1024 * 1024
MAX_COMPRESSED = 64 * 1024 * 1024


def require(condition, message):
    if not condition:
        raise ValueError(message)


def safe_path(path):
    require(isinstance(path, str) and path and '\\' not in path
            and not any(ord(ch) < 32 or ord(ch) == 127 for ch in path)
            and all(part not in ("", ".", "..") for part in path.split("/")),
            "Unsafe source member name")
    return path


def git(repo, *args):
    return subprocess.check_output(["git", "--git-dir", str(repo), *args], timeout=30)


def git_inventory(repo, commit, tree):
    require(git(repo, "rev-parse", commit + "^{commit}").decode().strip() == commit,
            "Fallback commit mismatch")
    require(git(repo, "rev-parse", commit + "^{tree}").decode().strip() == tree,
            "Fallback tree mismatch")
    files, directories = {}, set()
    inventory = git(repo, "ls-tree", "-r", "-t", "-z", "--full-tree", commit)
    require(len(inventory) < 1024 * 1024 and inventory.endswith(b"\0"),
            "Invalid Git tree inventory size or framing")
    for row in inventory[:-1].split(b"\0"):
        meta, raw_path = row.split(b"\t", 1)
        path = safe_path(raw_path.decode("utf-8"))
        mode, kind, oid = meta.decode("ascii").split(" ")
        require(path not in files and path not in directories,
                "Duplicate fallback tree member")
        require(re.fullmatch(r"[0-9a-f]{40}", oid) is not None, "Invalid Git object id")
        if mode == "040000" and kind == "tree":
            directories.add(path)
        else:
            require(mode in ("100644", "100755") and kind == "blob",
                    "Non-regular fallback Git source member")
            files[path] = (mode, oid)
        require(len(files) + len(directories) <= MAX_FILES, "Git inventory too large")
    return files, directories


def blob_hash(content):
    return hashlib.sha1(b"blob " + str(len(content)).encode("ascii") + b"\0" + content).hexdigest()


def archive_open(path):
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    try:
        info = os.fstat(fd)
        require(stat.S_ISREG(info.st_mode) and 0 < info.st_size <= MAX_COMPRESSED,
                "Unsafe archive type or size")
        return os.fdopen(fd, "rb")
    except BaseException:
        os.close(fd)
        raise


def archive_inventory(path, root, digest256, digest512, size):
    safe_path(root)
    require("/" not in root, "Invalid pinned root")
    files, directories, seen = {}, set(), set()
    total = 0
    with archive_open(path) as handle:
        require(os.fstat(handle.fileno()).st_size == size, "Archive compressed size mismatch")
        h256, h512 = hashlib.sha256(), hashlib.sha512()
        compressed = 0
        while block := handle.read(1024 * 1024):
            compressed += len(block)
            require(compressed <= size, "Archive exceeded pinned compressed size")
            h256.update(block)
            h512.update(block)
        require(compressed == size and h256.hexdigest() == digest256
                and h512.hexdigest() == digest512, "Archive exact digest mismatch")
        handle.seek(0)
        # Stream without extraction. Reject links, specials, duplicate paths and extra roots.
        with tarfile.open(fileobj=handle, mode="r|gz") as archive:
            for member in archive:
                name = safe_path(member.name.rstrip("/") if member.isdir() else member.name)
                require(name not in seen and (name == root or name.startswith(root + "/")),
                        "Duplicate member or wrong archive root")
                seen.add(name)
                require(len(seen) <= MAX_FILES + 1, "Archive member ceiling")
                if name == root:
                    require(member.isdir(), "Archive root is not a directory")
                    continue
                relative = safe_path(name[len(root) + 1:])
                if member.isdir():
                    directories.add(relative)
                    continue
                require(member.isfile() and 0 <= member.size <= MAX_MEMBER_BYTES,
                        "Invalid archive member type or size")
                total += member.size
                require(total <= MAX_UNCOMPRESSED, "Archive expanded size ceiling")
                stream = archive.extractfile(member)
                require(stream is not None, "Missing archive file stream")
                with stream:
                    content = stream.read(member.size + 1)
                require(len(content) == member.size, "Archive member size mismatch")
                mode = "100755" if member.mode & stat.S_IXUSR else "100644"
                files[relative] = (mode, blob_hash(content), hashlib.sha256(content).hexdigest())
    require(root in seen, "Missing expected archive root")
    return files, directories, total


def verify_fetched_objects(repo, files, expected_total):
    # Verify actual fetched Git object bytes, not just a remote commit's metadata or count.
    total = 0
    by_oid, fetched_sha256 = {}, {}
    for _, oid in files.values():
        by_oid[oid] = by_oid.get(oid, 0) + 1
    with subprocess.Popen(["git", "--git-dir", str(repo), "cat-file", "--batch"],
                          stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                          stderr=subprocess.DEVNULL) as proc:
        try:
            for oid, occurrences in sorted(by_oid.items()):
                proc.stdin.write(oid.encode("ascii") + b"\n")
                proc.stdin.flush()
                head = proc.stdout.readline(256).decode("ascii").strip().split(" ")
                require(len(head) == 3 and head[0] == oid and head[1] == "blob"
                        and head[2].isdigit(), "Missing or malformed fallback blob")
                count = int(head[2])
                require(0 <= count <= MAX_MEMBER_BYTES, "Fallback blob size ceiling")
                data = proc.stdout.read(count)
                require(len(data) == count and proc.stdout.read(1) == b"\n"
                        and blob_hash(data) == oid, "Fallback blob data mismatch")
                fetched_sha256[oid] = hashlib.sha256(data).hexdigest()
                total += count * occurrences
                require(total <= MAX_UNCOMPRESSED, "Fallback expanded size ceiling")
            proc.stdin.close()
            require(proc.wait(timeout=30) == 0, "Fallback Git object reader failed")
        except BaseException:
            proc.kill()
            proc.wait()
            raise
    require(total == expected_total, "Fallback source byte count mismatch")
    return {path: (mode, oid, fetched_sha256[oid]) for path, (mode, oid) in files.items()}, len(by_oid)


def verify(repo, archive, *, commit, tree, root, digest256, digest512, size,
           file_count, directory_count, source_bytes, executable_count):
    expected_files, expected_dirs = git_inventory(repo, commit, tree)
    require(len(expected_files) == file_count and len(expected_dirs) == directory_count,
            "Unexpected fallback source tree cardinality")
    require(sum(mode == "100755" for mode, _ in expected_files.values()) == executable_count,
            "Unexpected fallback executable mode count")
    actual_files, actual_dirs, actual_bytes = archive_inventory(
        archive, root, digest256, digest512, size)
    require(actual_dirs == expected_dirs and set(actual_files) == set(expected_files),
            "Public routes differ in file paths or directories")
    require(actual_bytes == source_bytes, "Primary source byte count mismatch")
    fetched_files, unique = verify_fetched_objects(repo, expected_files, source_bytes)
    require(actual_files == fetched_files,
            "Public routes differ in Git blob identities, per-file SHA-256 or executable modes")
    manifest = "\n".join(f"{mode} {oid} {sha256}\t{path}"
                         for path, (mode, oid, sha256) in sorted(fetched_files.items())) + "\n"
    return {"schema":2, "scope":"PUBLIC_CORRESPONDING_SOURCE_ROUTE_BYTE_EQUALITY_REVIEW_ONLY",
            "commit":commit, "tree":tree, "archive_sha256":digest256, "archive_sha512":digest512,
            "archive_bytes":size, "files":file_count, "directories":directory_count,
            "regular_source_bytes":source_bytes, "executable_files":executable_count,
            "unique_fetched_blob_objects":unique,
            "per_file_sha256_verified":file_count,
            "exact_manifest_sha256":hashlib.sha256(manifest.encode("utf-8")).hexdigest(),
            "both_public_route_bytes_equal":True, "source_bundle_retained":False,
            "release_admitted":False, "redistribution_obligations_approved":False,
            "end_recipient_access_established":False}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--archive", type=Path, required=True)
    parser.add_argument("--fallback-git-dir", type=Path, required=True)
    args = parser.parse_args()
    result = verify(args.fallback_git_dir, args.archive, commit=COMMIT, tree=TREE,
                    root=ARCHIVE_ROOT, digest256=ARCHIVE_SHA256, digest512=ARCHIVE_SHA512,
                    size=ARCHIVE_BYTES, file_count=FILES, directory_count=DIRECTORIES,
                    source_bytes=SOURCE_BYTES, executable_count=EXECUTABLES)
    print(json.dumps(result, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
