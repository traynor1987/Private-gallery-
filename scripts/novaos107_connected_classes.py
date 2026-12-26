"""Retain and safely restore genuine AGP instrumentation class inputs."""
from pathlib import Path, PurePosixPath
from stat import S_IFMT, S_IFREG
from zipfile import ZipFile, ZIP_DEFLATED
from shutil import copyfileobj
import sys

BUILD = Path("app/build")
ROOTS = BUILD / "full99/connected-class-roots.txt"
ARCHIVE = BUILD / "full99/connected-test-classes.zip"
LIMIT = 256 << 20


def require(ok, message):
    if not ok:
        raise ValueError(message)


def safe(name):
    p = PurePosixPath(name)
    require(not p.is_absolute() and p.as_posix() == name and ".." not in p.parts
            and "\\" not in name and p.parts[:2] == ("app", "build")
            and any("debugandroidtest" in part.lower() for part in p.parts[2:]),
            "Unsafe instrumentation class path: " + name)
    return Path(name)


def pack():
    roots = ROOTS.read_text().splitlines()
    require(roots and len(roots) == len(set(roots)), "Missing or duplicate AGP class roots")
    files = {}
    for name in roots:
        root = safe(name)
        require(root.exists() and not root.is_symlink(), "Missing genuine compiled class root")
        members = [root] if root.is_file() else list(root.rglob("*"))
        for p in members:
            require(not p.is_symlink(), "Symlink in compiled test roots")
            if p.is_file():
                safe(p.as_posix())
                require(p not in files, "Overlapping compiled test roots")
                files[p] = p.stat().st_size
    require(files and any(p.suffix in (".class", ".jar") for p in files)
            and 0 < sum(files.values()) <= LIMIT, "Missing or oversized compiled test inputs")
    with ZipFile(ARCHIVE, "x", compression=ZIP_DEFLATED, compresslevel=6) as z:
        for p in sorted(files):
            z.write(p, p.as_posix())


def restore(archive):
    with ZipFile(archive) as z:
        entries = z.infolist()
        require(entries and len(entries) == len({e.filename for e in entries})
                and 0 < sum(e.file_size for e in entries) <= LIMIT,
                "Missing, duplicate or oversized compiled test inputs")
        paths = []
        for e in entries:
            p = safe(e.filename)
            require(not e.is_dir() and not e.flag_bits & 1
                    and S_IFMT(e.external_attr >> 16) in (0, S_IFREG)
                    and not p.exists() and not p.is_symlink()
                    and not any(parent.is_symlink() for parent in p.parents),
                    "Unsafe or existing class destination: " + str(p))
            paths.append(p)
        require(any(p.suffix in (".class", ".jar") for p in paths), "No compiled test classes")
        for e, p in zip(entries, paths):
            p.parent.mkdir(parents=True, exist_ok=True)
            with z.open(e) as source, p.open("xb") as output:
                copyfileobj(source, output)


if __name__ == "__main__":
    require(sys.argv[1:] == ["pack"], "Unexpected class capture command")
    pack()
