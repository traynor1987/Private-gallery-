"""Offline model byte check for diagnostic qualification, never release admission."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import stat

def verify_bytes(data, size, sha256):
    if type(size) is not int or size <= 0 or not re.fullmatch(r"[0-9a-f]{64}", sha256):
        raise ValueError("Invalid candidate pin")
    if len(data) != size or hashlib.sha256(data).hexdigest() != sha256:
        raise ValueError("Model bytes differ from candidate pin")
    return sha256

def verify_path(path, size, sha256):
    # Model-only local input; no symlink follow, bound read even if file changes.
    if type(size) is not int or not 0 < size <= 500_000_000:
        raise ValueError("Invalid candidate size")
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK) if not Path(path).is_symlink() else None
    if fd is None:
        raise ValueError("Model path is a symlink")
    with os.fdopen(fd,"rb") as stream:
        info=os.fstat(stream.fileno())
        if not stat.S_ISREG(info.st_mode) or info.st_size != size:
            raise ValueError("Model is not an exact-size regular file")
        return verify_bytes(stream.read(size+1),size,sha256)

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("manifest",type=Path)
    p.add_argument("--semantic",required=True,type=Path)
    p.add_argument("--sensitive",required=True,type=Path)
    args=p.parse_args()
    manifest=json.loads(args.manifest.read_text())
    if manifest["status"] != "qualification-required":
        raise ValueError("This diagnostic does not admit release models")
    paths={"semantic-review":args.semantic,"sensitive-review":args.sensitive}
    entries=manifest["models"]
    if len(entries) != 2 or {e["purpose"] for e in entries} != set(paths):
        raise ValueError("Expected exact two candidate roles")
    result=[]
    for item in entries:
        digest=verify_path(paths[item["purpose"]],item["size_bytes"],item["sha256"])
        result.append({"purpose":item["purpose"],"sha256":digest,"size_bytes":item["size_bytes"]})
    print(json.dumps({"status":"byte-match-only","models":result,"release_admitted":False},indent=2))

if __name__=="__main__":main()
