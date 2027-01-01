#!/usr/bin/env python3
"""Exact reviewed unsigned runner adaptation: ciphertext only, never a raw APK upload."""
import hashlib,os,subprocess,sys
from pathlib import Path
if len(sys.argv)!=2: raise SystemExit("Expected runner output path")
original=subprocess.check_output(["git","show","f9ce03fcc14274cf4a629aae33635d1566b0d175:scripts/run_novaos107_unsigned_candidate.sh"])
def blob(raw):return hashlib.sha1(b"blob "+str(len(raw)).encode()+b"\0"+raw).hexdigest()
if blob(original)!="af88f8cd6459b833214143fe40486fbaf30a9ed9":raise SystemExit("Wrong exact reviewed runner")
needle=b'''assert model["apk_sha256"] == identity["sha256"]
print(json.dumps({"status": "unsigned-candidate-verified-not-retained", "product_commit": product,'''
replacement=b'''assert model["apk_sha256"] == identity["sha256"]
# Only after every original verification; encrypt from the runner-local original.
import os, stat, subprocess
assert identity["signed"] is False
assert identity["sha256"] == "ce6d9b7ea3477c48c0c5c095fb91bbd4a58fefdfe76dbccc3fe3df2c01da71db"
assert identity["bytes"] == 224598308 and pathlib.Path(apk).stat().st_size == identity["bytes"]
assert identity["expected_manifest_sha256"] == "8a589eaabc9ff4bc971395d53d6e5d49cd68eb548e6de1dcca2aa5b0628baca5"
assert identity["merged_manifest_contract_sha256"] == "74f1961ab0770e1226bdb7b6fcfe7ed999ce4bd093c3d6418e6ee6176560b115"
assert identity["source_manifest_declarations_checked"] == 77
assert model["aar_sha256"] == "8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e"
root=pathlib.Path(os.environ["RUNNER_TEMP"]).resolve(strict=True)
dest=pathlib.Path(os.environ["NOVAOS114_UNSIGNED_CIPHERTEXT"])
cert=pathlib.Path(os.environ["NOVAOS114_UNSIGNED_RECIPIENT"])
assert dest.is_absolute() and dest.name=="unsigned-114.cms" and dest.parent==dest.parent.resolve(strict=True) and root in dest.parent.parents
info=dest.parent.stat()
assert stat.S_IMODE(info.st_mode)==0o700 and info.st_uid==os.getuid() and not dest.exists() and not dest.is_symlink()
assert cert.is_file() and not cert.is_symlink() and root in cert.resolve().parents
fingerprint=hashlib.sha256(subprocess.check_output(["openssl","x509","-in",str(cert),"-outform","DER"])).hexdigest()
assert fingerprint=="91f41c08a52604cdfc449f608410f3ab463a4c1b0b604bc84816233492d09839"
try:
    # Write CMS from the authenticated verified APK, never render the raw file into artifact staging.
    subprocess.run(["openssl","cms","-encrypt","-binary","-aes-256-gcm","-in",str(apk),"-outform","DER","-recip",str(cert),"-keyopt","rsa_padding_mode:oaep","-keyopt","rsa_oaep_md:sha256","-keyopt","rsa_mgf1_md:sha256","-out",str(dest)],check=True)
    os.chmod(dest,0o400)
    subprocess.run(["openssl","cms","-cmsout","-inform","DER","-in",str(dest),"-noout"],check=True)
    with dest.open("rb") as ciphertext:
        encrypted_sha=hashlib.file_digest(ciphertext,"sha256").hexdigest()
    assert dest.stat().st_size>identity["bytes"]
    manifest={"scope":"EXACT_UNSIGNED_CIPHERTEXT_ONLY_NO_SIGNING_OR_PUBLICATION","product":product,"derivative":derivative,"recipient_sha256":fingerprint,"plaintext_sha256":identity["sha256"],"plaintext_bytes":identity["bytes"],"ciphertext_sha256":encrypted_sha,"ciphertext_bytes":dest.stat().st_size}
    proof=dest.parent/"encrypted-transfer.json"
    fd=os.open(proof,os.O_WRONLY|os.O_CREAT|os.O_EXCL|os.O_NOFOLLOW,0o400)
    with os.fdopen(fd,"w") as f: f.write(json.dumps(manifest,sort_keys=True)+"\\n")
except BaseException:
    dest.unlink(missing_ok=True)
    raise
print(json.dumps({"status": "unsigned-candidate-verified-encrypted-transfer-only", "product_commit": product,'''
if original.count(needle)!=1:raise SystemExit("Wrong exact verification boundary")
new=original.replace(needle,replacement)
output=Path(sys.argv[1])
assert output.is_absolute() and not output.exists() and not output.is_symlink()
fd=os.open(output,os.O_WRONLY|os.O_CREAT|os.O_EXCL|os.O_NOFOLLOW,0o500)
with os.fdopen(fd,"wb") as f:f.write(new)
