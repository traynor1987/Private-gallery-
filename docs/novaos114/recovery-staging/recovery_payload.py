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
    # Original Build114 uses APK signing block v2, no v1 JAR signature files.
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
    require(sha(a.original_app)=="b952204a11ffc23b047db38bf92529c07fa6740dbe138dde4d569dfaf65f9918"
            and sha(a.original_test)=="ce764735cd06fd78fdf580173afc571274ed74974d6dbdf305543c11fe756d55",
            "Original APK bytes changed")
    old_cert=cert(a.apksigner,a.original_app)
    require(old_cert==cert(a.apksigner,a.original_test),"Original pair signer mismatch")
    # The exact original APK hash already fixes the signing block and certificate.
    new_cert=cert(a.apksigner,a.recovery_app)
    require(new_cert==cert(a.apksigner,a.recovery_test),"Recovery pair signer mismatch")
    require(new_cert != old_cert,"Recovery must use a fresh disposable debug signer")
    n=compare(a.original_app,a.recovery_app)
    with a.original_test.open("rb") as f: old_test=file_digest(f,"sha256").hexdigest()
    with a.recovery_test.open("rb") as f: new_test=file_digest(f,"sha256").hexdigest()
    require(old_test != new_test,"No corrected instrumentation APK")
    print(json.dumps({"scope":"DEBUG_PAYLOAD_EQUIVALENCE_ONLY_NOT_CERTIFICATION","app_members":n,
                      "original_debug_cert_sha256":old_cert,"recovery_debug_cert_sha256":new_cert,
                      "original_app_sha256":sha(a.original_app),"recovery_app_sha256":sha(a.recovery_app),
                      "original_test_sha256":old_test,"recovery_test_sha256":new_test},sort_keys=True))
if __name__ == "__main__":
    main()

