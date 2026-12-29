"""Fail-closed comparison of original and newly built disposable debug APK payloads.

A successful comparison is not exact APK identity, a certificate exception, or
security certification. This script does not sign or modify either APK.
"""
from hashlib import file_digest
from pathlib import Path, PurePosixPath
from zipfile import ZipFile
import argparse, json, re, stat, subprocess

def require(ok, message):
    if not ok:
        raise ValueError(message)

def payload(path):
    # Original Build112 uses APK signing block v2, no v1 JAR signature files.
    # Require exact equality of *all* ZIP members, including META-INF contents.
    # No resource, class, native library, model or manifest exceptions.
    result = {}
    with ZipFile(path) as z:
        members = z.infolist()
        require(0 < len(members) <= 50000, "Unexpected APK member count")
        require(sum(i.file_size for i in members) <= 2 << 30, "Oversized APK")
        names = set()
        for i in members:
            p = PurePosixPath(i.filename)
            require(i.filename not in names and p.parts and not p.is_absolute()
                    and ".." not in p.parts and "\\" not in i.filename
                    and i.filename == p.as_posix() + ("/" if i.is_dir() else "")
                    and stat.S_IFMT(i.external_attr >> 16) in (0, stat.S_IFDIR if i.is_dir() else stat.S_IFREG)
                    and not i.flag_bits & 1, "Unsafe APK member")
            names.add(i.filename)
            with z.open(i) as f:
                result[i.filename] = (i.file_size, i.compress_type, file_digest(f, "sha256").hexdigest())
    require("AndroidManifest.xml" in result and "classes.dex" in result, "Not an APK payload")
    return result

def compare(original, candidate):
    old, new = payload(original), payload(candidate)
    require(old.keys() == new.keys(), "APK member inventory changed")
    mismatches = sorted(k for k in old if old[k] != new[k])
    require(not mismatches, "APK payload differs: " + ", ".join(mismatches[:20]))
    return len(old)

def compare_test(original, candidate):
    old, new = payload(original), payload(candidate)
    require(old.keys() == new.keys(), "Test APK member inventory changed")
    changed = {k for k in old if old[k] != new[k]}
    require(changed and all(re.fullmatch(r"classes(?:[1-9][0-9]*)?\.dex", k) for k in changed),
            "Test APK must differ only in actual DEX payload, not only signing or other resources")
    return sorted(changed)

def cert(apksigner, apk):
    result = subprocess.run([str(apksigner), "verify", "--print-certs", str(apk)],
                            check=True, stdout=subprocess.PIPE, text=True).stdout
    digests = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", result, re.M)
    subjects = re.findall(r"^Signer #\d+ certificate DN: (.+)$", result, re.M)
    require(len(digests) == len(subjects) == 1 and "CN=Android Debug" in subjects[0], "Not a single disposable debug signer")
    return digests[0]

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    for n in ("original_app","original_test","recovery_app","recovery_test","apksigner"):
        parser.add_argument(n,type=Path)
    a=parser.parse_args()
    def sha(path):
        with path.open("rb") as f: return file_digest(f,"sha256").hexdigest()
    require(sha(a.original_app)=="de2544df69374439a459f55a8898fe9336130b1fb98d7737a1d694efad1fde9c"
            and sha(a.original_test)=="3f500d68dff7e11125a328a3385ee64f84bae90f3cf34f67192483364cb9a886",
            "Original APK bytes changed")
    old_cert=cert(a.apksigner,a.original_app)
    require(old_cert==cert(a.apksigner,a.original_test),"Original pair signer mismatch")
    require(old_cert=="bd7caa38fe2492e83aceb0a1c67eefe54a791f1137a5a95914cf49b48d1669a1","Original signer changed")
    new_cert=cert(a.apksigner,a.recovery_app)
    require(new_cert==cert(a.apksigner,a.recovery_test),"Recovery pair signer mismatch")
    n=compare(a.original_app,a.recovery_app)
    changed_dex=compare_test(a.original_test,a.recovery_test)
    with a.original_test.open("rb") as f: old_test=file_digest(f,"sha256").hexdigest()
    with a.recovery_test.open("rb") as f: new_test=file_digest(f,"sha256").hexdigest()
    require(old_test != new_test,"No corrected instrumentation APK")
    print(json.dumps({"scope":"DEBUG_PAYLOAD_EQUIVALENCE_ONLY_NOT_CERTIFICATION","app_members":n,"changed_test_dex":changed_dex,
                      "original_debug_cert_sha256":old_cert,"recovery_debug_cert_sha256":new_cert,
                      "original_app_sha256":sha(a.original_app),"recovery_app_sha256":sha(a.recovery_app),
                      "original_test_sha256":old_test,"recovery_test_sha256":new_test},sort_keys=True))
if __name__ == "__main__":
    main()
