#!/usr/bin/env python3
"""Make an untracked runner-local copy with one exact pre-key retention gate.

Caller authenticates original derivative/tree/script and complete exact prior
wrapper inputs, changes only one reviewed shell/Python receipt boundary, and
runs output in the original clean derivative worktree, without signer env.
No upload by this script. Outer unsigned-only job may explicitly retain only the APK if authorized. Outer job must dispose of all scratch, on success or failure.
"""
import hashlib
import os
from pathlib import Path
import subprocess
import sys

if len(sys.argv) != 2:
    raise SystemExit("usage: nova112-patch-runner.py OUTPUT_SCRIPT")
expected = "af88f8cd6459b833214143fe40486fbaf30a9ed9"
original = subprocess.check_output(["git", "show", "83df7588081270eef59d59833479049ccfd939bb:scripts/run_novaos107_unsigned_candidate.sh"])
blob = hashlib.sha1(b"blob " + str(len(original)).encode() + b"\0" + original).hexdigest()
if blob != expected:
    raise SystemExit("wrong original runner blob")
needle = b'''assert model["apk_sha256"] == identity["sha256"]
print(json.dumps({"status": "unsigned-candidate-verified-not-retained", "product_commit": product,'''
replacement = b'''assert model["apk_sha256"] == identity["sha256"]
# Only after the entire original compile/lint/package/manifest/model/no-signer/alignment chain.
import os, shutil, stat
assert identity["signed"] is False
assert identity["sha256"] == "85a81e3e0f708f871a43e7d175115ea1785e87bfc1b681faa7a73389e4077cc1"
assert identity["bytes"] == 224172320 and pathlib.Path(apk).stat().st_size == 224172320
assert identity["expected_manifest_sha256"] == "575ce2b6365d9490811d075cd94865c9504b902e3a948146095889ec455a7eff"
assert identity["merged_manifest_contract_sha256"] == "46308f11dc63d01c32af26389513946c509e6febdef748538b901cfdf726b156"
assert identity["source_manifest_declarations_checked"] == 77
assert model["aar_sha256"] == "8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e"
root = pathlib.Path(os.environ["RUNNER_TEMP"]).resolve(strict=True)
dest = pathlib.Path(os.environ["NOVAOS112_UNSIGNED_OUTPUT"])
assert dest.is_absolute() and dest.name == "unsigned-112.apk"
assert dest.parent == dest.parent.resolve(strict=True) and root in dest.parent.parents
info = dest.parent.stat()
assert stat.S_ISDIR(info.st_mode) and stat.S_IMODE(info.st_mode) == 0o700 and info.st_uid == os.getuid()
assert not dest.exists() and not dest.is_symlink()
try:
    fd = os.open(dest, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o400)
    with os.fdopen(fd, "wb") as output, pathlib.Path(apk).open("rb") as source:
        shutil.copyfileobj(source, output, 1024 * 1024)
        output.flush()
        os.fsync(output.fileno())
    with dest.open("rb") as retained:
        assert hashlib.file_digest(retained, "sha256").hexdigest() == identity["sha256"]
    assert dest.stat().st_size == identity["bytes"]
except BaseException:
    dest.unlink(missing_ok=True)
    raise
print(json.dumps({"status": "unsigned-candidate-verified-retained-runner-local-only", "product_commit": product,'''
if original.count(needle) != 1 or original.count(b'"apk_retained": False}') != 1:
    raise SystemExit("unexpected exact receipt boundary")
new = original.replace(needle, replacement).replace(b'"apk_retained": False}', b'"apk_retained": True}')
# End comment must not claim the retained copy will be disposed by inner trap.
end = b"# EXIT trap removes the sole local generated candidate and all scratch."
if new.count(end) != 1:
    raise SystemExit("unexpected original cleanup marker")
new = new.replace(end, b"# EXIT trap removes original candidate and all inner scratch; outer protected rehearsal owns the runner-local retained copy.")
output = Path(sys.argv[1])
assert output.is_absolute() and not output.exists() and not output.is_symlink()
fd = os.open(output, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o500)
with os.fdopen(fd, "wb") as f:
    f.write(new)
