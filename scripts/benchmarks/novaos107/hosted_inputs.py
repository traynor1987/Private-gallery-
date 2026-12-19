"""Fail-closed, digest-bound historical input extraction for diagnostic preparation."""
from hashlib import sha256
from pathlib import Path, PurePosixPath
from stat import S_IFMT, S_IFDIR, S_IFREG
from zipfile import ZipFile
import shutil
from shard_benchmark import sha_file, read_json, require

def extract_indexed_archive(path, expected, destination):
    destination=Path(destination)
    require(not destination.exists(), "Destination must be new")
    require(sha_file(path)==expected, "Archive digest differs")
    with ZipFile(path) as archive:
        members=archive.infolist()
        names={member.filename for member in members}
        require(len(names)==len(members) and "receipt.json" in names, "Missing or duplicate ZIP entry")
        require(sum(member.file_size for member in members)<=1024**3, "Oversized archive")
        for member in members:
            name=PurePosixPath(member.filename)
            kind=S_IFMT(member.external_attr>>16)
            require(not name.is_absolute() and name.parts and ".." not in name.parts
                    and "\\" not in member.filename and member.filename==name.as_posix()+("/" if member.is_dir() else "")
                    and kind in (0,S_IFDIR if member.is_dir() else S_IFREG)
                    and not member.flag_bits&1, "Unsafe archive entry")
        require(archive.getinfo("receipt.json").file_size<=8*1024**2, "Oversized receipt")
        receipt=read_json(archive.read("receipt.json"))
        files=receipt.get("files")
        require(isinstance(files,dict) and set(files)=={m.filename for m in members if not m.is_dir()}-{"receipt.json"},
                "Incomplete file index")
        destination.mkdir(mode=0o700)
        try:
            for name,digest in files.items():
                target=destination/name
                target.parent.mkdir(parents=True,exist_ok=True)
                h=sha256()
                with archive.open(name) as source,target.open("xb") as out:
                    for block in iter(lambda:source.read(1024*1024),b""):
                        h.update(block);out.write(block)
                require(h.hexdigest()==digest, "Unexpected indexed input bytes: "+name)
            (destination/"receipt.json").write_bytes(archive.read("receipt.json"))
        except BaseException:
            shutil.rmtree(destination)
            raise
    return receipt
