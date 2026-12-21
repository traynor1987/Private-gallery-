#!/usr/bin/env python3
"""Fail-closed identity checks for an isolated unsigned production-format APK."""
import argparse
import hashlib
import json
import pathlib
import re
import subprocess
import xml.etree.ElementTree as ET
import zipfile

PACKAGE = "uk.co.traynor.privategallery"
ANDROID = "{http://schemas.android.com/apk/res/android}"
ALLOWED_WEIGHTS = {"assets/photointelligence/semantic-uint8.onnx", "assets/photointelligence/sensitive.onnx"}
WEIGHT_SUFFIXES = {".safetensors", ".gguf", ".onnx", ".ckpt", ".pt", ".pth", ".mnn"}
MAGIC = b"APK Sig Block 42"


def require(condition, why):
    if not condition:
        raise ValueError(why)


def digest(path):
    with pathlib.Path(path).open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def canonical_node(node):
    return (node.tag, sorted(node.attrib.items()), (node.text or "").strip(),
            sorted((canonical_node(child) for child in node), key=repr))


def manifest_contract(actual, expected):
    a, b = ET.fromstring(actual), ET.fromstring(expected)
    require(a.tag == b.tag == "manifest" and a.get("package") == PACKAGE, "Manifest package mismatch")
    require(a.get(ANDROID + "versionCode") == "107" and a.get(ANDROID + "versionName") == "2.6.0",
            "Manifest version mismatch")
    app = a.find("application")
    require(app is not None and app.get(ANDROID + "debuggable", "false") == "false"
            and app.get(ANDROID + "testOnly", "false") == "false"
            and app.get(ANDROID + "allowBackup") == "false", "Unsafe application flags")
    require(canonical_node(a) == canonical_node(b), "Actual manifest differs from reviewed release contract")
    return hashlib.sha256(repr(canonical_node(a)).encode()).hexdigest()


def verify_generated_build_config(text):
    require(re.search(r"\bpackage\s+uk\.co\.traynor\.privategallery\s*;", text), "BuildConfig namespace mismatch")
    fields = re.findall(r"\bpublic\s+static\s+final\s+(?:boolean|int|String)\s+(\w+)\s*=\s*([^;]+);", text)
    actual = {key: value.strip() for key, value in fields}
    expected = {"DEBUG": "false", "APPLICATION_ID": '"uk.co.traynor.privategallery"',
                "BUILD_TYPE": '"unsignedProductionCandidate"', "VERSION_CODE": "107", "VERSION_NAME": '"2.6.0"',
                "NOVAOS_SOURCE_BUILD": "107", "HIDDEN_PROTOTYPE": "false", "HIDDEN_ENABLED": "true",
                "NOVAOS_TEST_EDITION": "false", "ACCEPTANCE_BROWSER_DIAGNOSTICS": "false"}
    if actual.get("DEBUG") == 'Boolean.parseBoolean("false")':
        actual["DEBUG"] = "false"
    require(len(fields) == len(actual) and actual == expected, "Unexpected generated production BuildConfig fields")


def verify_unsigned_zip(path):
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        require(len(names) == len(set(names)), "Duplicate APK ZIP members")
        require(archive.testzip() is None, "Corrupt APK member")
        for name in names:
            top = name.upper()
            require(not re.fullmatch(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)", top),
                    "JAR signature material in APK")
            require(pathlib.PurePosixPath(name).suffix.lower() not in WEIGHT_SUFFIXES or name in ALLOWED_WEIGHTS,
                    "Unapproved model payload")
            require(not name.endswith("/libprivate_gallery_ai.so"), "Retired native runtime")
        with pathlib.Path(path).open("rb") as stream:
            stream.seek(archive.start_dir - len(MAGIC))
            require(stream.read(len(MAGIC)) != MAGIC, "APK signing block present")
            # Reject any signing-block marker in the file, including malformed/misplaced signatures.
            stream.seek(0)
            tail = b""
            while chunk := stream.read(1 << 20):
                require(MAGIC not in tail + chunk, "APK signing block marker present")
                tail = chunk[-len(MAGIC):]
        require(set(name for name in names if pathlib.PurePosixPath(name).suffix.lower() in WEIGHT_SUFFIXES) == ALLOWED_WEIGHTS,
                "Exact admitted model paths absent")
        return sorted({name.split("/")[1] for name in names if re.fullmatch(r"lib/[^/]+/[^/]+\.so", name)})


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("apk", type=pathlib.Path)
    parser.add_argument("apkanalyzer", type=pathlib.Path)
    parser.add_argument("apksigner", type=pathlib.Path)
    parser.add_argument("expected_manifest", type=pathlib.Path)
    parser.add_argument("expected_manifest_sha256")
    parser.add_argument("generated_build_config", type=pathlib.Path)
    args = parser.parse_args()
    for path in [args.apk, args.expected_manifest]:
        require(path.is_file() and not path.is_symlink(), "Expected regular input")
    require(re.fullmatch(r"[0-9a-f]{64}", args.expected_manifest_sha256) and
            digest(args.expected_manifest) == args.expected_manifest_sha256, "Reviewed manifest digest mismatch")
    verify_generated_build_config(args.generated_build_config.read_text(encoding="utf-8"))
    before = digest(args.apk)
    abis = verify_unsigned_zip(args.apk)
    require(abis == ["arm64-v8a", "armeabi-v7a", "x86", "x86_64"], "Unexpected app native ABI inventory")
    actual = subprocess.run([str(args.apkanalyzer), "manifest", "print", str(args.apk)],
                            check=True, capture_output=True, text=True).stdout
    merged = manifest_contract(actual, args.expected_manifest.read_bytes())
    signer = subprocess.run([str(args.apksigner), "verify", "--verbose", "--print-certs", str(args.apk)],
                            capture_output=True, text=True)
    output = signer.stdout + signer.stderr
    require(signer.returncode != 0 and "DOES NOT VERIFY" in output and
            not re.search(r"Signer #\d+|Verified using .*: true", output, re.I), "Unexpected APK signer or verifier failure")
    require(digest(args.apk) == before, "APK changed during verification")
    print(json.dumps({"sha256": before, "bytes": args.apk.stat().st_size, "package": PACKAGE,
        "versionCode": 107, "versionName": "2.6.0", "merged_manifest_contract_sha256": merged,
        "expected_manifest_sha256": args.expected_manifest_sha256, "native_abis": abis, "signed": False},
        sort_keys=True))


if __name__ == "__main__":
    main()

