#!/usr/bin/env python3
"""Post-package byte verification for either Build 107 edition.

No approval is inferred from the contents of an APK. The canonical admission
must already pass the same strict staging gate; the exact runtime AAR is required.
This does not replace signature, identity, alignment, or Android acceptance.
"""
import argparse
import hashlib
import json
import sys
from pathlib import Path
from zipfile import ZipFile
from stage_packaged_models import admission_pins

AAR_SHA256 = "8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e"
AAR_SIZE = 41165668
NATIVE_PINS = {
    "arm64-v8a/libonnxruntime.so": "51e1f8b84883a44a49f8e1df06b9b0056fbcfad724b6a6b8013d855774026cab",
    "arm64-v8a/libonnxruntime4j_jni.so": "d6fbd689a40b315c6748b6e7e2b359479df08fefc0be2530a36145b6c52cd7a2",
    "x86_64/libonnxruntime.so": "53086f5b2bc50838cebe064af8a7ce826b7d579bcf1f18c942dba99ce2723501",
    "x86_64/libonnxruntime4j_jni.so": "0f56c31438a06aa16450667ddf4a883032fd1a7e0d9e440c60c232a6dfc9f708",
}
ASSETS = "assets/photointelligence/"
ORT_LIBRARIES = {"libonnxruntime.so", "libonnxruntime4j_jni.so"}

def file_digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream,"sha256").hexdigest()

def inventory(archive):
    files = {}
    seen = set()
    for entry in archive.infolist():
        path = entry.filename
        if entry.orig_filename != path or any(ord(ch) < 32 or ord(ch) == 127 for ch in entry.orig_filename):
            raise ValueError("ZIP path contains hidden/control characters")
        if path.rstrip("/") in seen or path.startswith("/") or "\\" in path or any(part in ("..",".","") for part in path.rstrip("/").split("/")):
            raise ValueError("Ambiguous ZIP entry: " + path)
        seen.add(path.rstrip("/"))
        if not entry.is_dir():
            files[path] = entry
    for path in seen:
        parts = path.split("/")
        if any("/".join(parts[:i]) in files for i in range(1,len(parts))):
            raise ValueError("ZIP entry has file as parent: " + path)
    return files

def check_entry(archive, entry, minimum, maximum, expected):
    if not minimum <= entry.file_size <= maximum:
        raise ValueError("Package entry size mismatch: " + entry.filename)
    digest = hashlib.sha256()
    count = 0
    with archive.open(entry) as stream:
        while chunk := stream.read(65536):
            count += len(chunk)
            if count > maximum:
                raise ValueError("Package entry exceeds bound: " + entry.filename)
            digest.update(chunk)
    actual = digest.hexdigest()
    if count != entry.file_size or actual != expected:
        raise ValueError("Package entry digest mismatch: " + entry.filename)
    return {"bytes":count,"sha256":actual}

def ort_entries(entries,prefix):
    result = {}
    for name, entry in entries.items():
        if name.rsplit("/",1)[-1] not in ORT_LIBRARIES:
            continue
        if not name.startswith(prefix) or len(name.split("/")) != 3:
            raise ValueError("Unexpected ORT library path: " + name)
        result[name[len(prefix):]] = entry
    return result

def verify_zip_contents(apk_path, aar_path, pins, native_pins):
    with ZipFile(apk_path) as apk, ZipFile(aar_path) as aar:
        apks, aars = inventory(apk), inventory(aar)
        actual_assets = {n[len(ASSETS):]:e for n,e in apks.items() if n.startswith(ASSETS)}
        if set(actual_assets) != set(pins):
            raise ValueError("APK photo asset inventory mismatch")
        assets = {n:check_entry(apk,actual_assets[n],*pin) for n,pin in sorted(pins.items())}
        native_aars, native_apks = ort_entries(aars,"jni/"), ort_entries(apks,"lib/")
        if native_pins.keys() != native_aars.keys() or native_apks.keys() != native_aars.keys():
            raise ValueError("APK/AAR ORT library inventory mismatch")
        native = {}
        for name, source in sorted(native_aars.items()):
            # The complete AAR is pinned before this function is called.
            # Reject every extra ABI; the exact complete inventory is pinned.
            if source.file_size > 100_000_000:
                raise ValueError("Unreasonable native library size")
            with aar.open(source) as stream:
                expected = hashlib.file_digest(stream,"sha256").hexdigest()
            if native_pins[name] != expected:
                raise ValueError("AAR differs from diagnostic native receipt: " + name)
            native[name] = check_entry(apk,native_apks[name],source.file_size,source.file_size,expected)
        return {"assets":assets,"native":native}

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("apk",type=Path)
    parser.add_argument("exact_ort_aar",type=Path)
    args = parser.parse_args()
    manifest = Path(__file__).resolve().parents[2]/"docs/novaos107/photo-model-release-admission.json"
    pins = admission_pins(json.loads(manifest.read_text(encoding="utf-8")))
    # The reviewed producer gate also checks canonical admission, exact V6
    # provenance, receipt digest, and the still-required independent approval.
    sys.path.insert(0, str(manifest.parents[2] / "scripts"))
    from verify_novaos107_owned_runtime import gate
    gate()
    if (args.exact_ort_aar.is_symlink() or not args.exact_ort_aar.is_file()
            or args.exact_ort_aar.stat().st_size != AAR_SIZE
            or file_digest(args.exact_ort_aar) != AAR_SHA256):
        raise ValueError("Runtime AAR digest differs from approved diagnostic")
    apk_sha = file_digest(args.apk)
    receipt = verify_zip_contents(args.apk,args.exact_ort_aar,pins,NATIVE_PINS)
    if file_digest(args.apk) != apk_sha or file_digest(args.exact_ort_aar) != AAR_SHA256:
        raise ValueError("Input changed during package verification")
    print(json.dumps({"apk_sha256":apk_sha,"aar_sha256":AAR_SHA256,**receipt},sort_keys=True,indent=2))

if __name__=="__main__":
    main()
