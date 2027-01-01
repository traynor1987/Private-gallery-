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
    require(a.get(ANDROID + "versionCode") == "114" and a.get(ANDROID + "versionName") == "2.6.11",
            "Manifest version mismatch")
    app = a.find("application")
    require(app is not None and app.get(ANDROID + "debuggable", "false") == "false"
            and app.get(ANDROID + "testOnly", "false") == "false"
            and app.get(ANDROID + "allowBackup") == "false", "Unsafe application flags")
    require(canonical_node(a) == canonical_node(b), "Actual manifest differs from reviewed release contract")
    return hashlib.sha256(repr(canonical_node(a)).encode()).hexdigest()


def verify_source_declarations(merged, sources):
    """Separate source minimum check; the exact independently reviewed full merge is still required."""
    actual = ET.fromstring(merged)
    app = actual.find("application")
    require(app is not None, "Missing application")
    tools = "{http://schemas.android.com/tools}"
    component_tags = {"activity", "activity-alias", "service", "receiver", "provider"}
    critical_app = {"allowBackup", "fullBackupContent", "debuggable", "testOnly"}
    def normalize(name, value, tag):
        value = value.replace("${applicationId}", PACKAGE)
        # apkanalyzer renders these Android manifest enum/flag fields numerically.
        # Only exact reviewed, attribute-specific symbolic values are equivalent;
        # the full decoded manifest contract is still compared without normalization.
        equivalents = {
            (ANDROID + "foregroundServiceType", "specialUse"): "0x40000000",
            (ANDROID + "configChanges", "orientation|screenSize|smallestScreenSize|screenLayout|keyboardHidden|density"): "0x1da0",
            (ANDROID + "launchMode", "singleTask"): "2",
        }
        value = equivalents.get((name, value), value)
        if tag in component_tags and name in {ANDROID + "name", ANDROID + "targetActivity"}:
            if value.startswith("."):
                value = PACKAGE + value
            elif "." not in value:
                value = PACKAGE + "." + value
        return value
    def attrs(node, *, app_only=False):
        return {key: normalize(key, value, node.tag) for key, value in node.attrib.items()
                if not key.startswith(tools) and (not app_only or key.removeprefix(ANDROID) in critical_app)
                and not value.startswith("@")}
    def contains(candidate, declaration):
        return candidate.tag == declaration.tag and all(attrs(candidate).get(k) == v
            for k, v in attrs(declaration).items()) and all(
                any(contains(item, child) for item in candidate) for child in declaration)
    checks = 0
    for raw in sources:
        expected = ET.fromstring(raw)
        require(expected.tag == "manifest", "Invalid source manifest")
        for declared in expected:
            if declared.tag != "application":
                require(any(contains(candidate, declared) for candidate in actual),
                        "Missing or altered source manifest declaration: " + declared.tag)
                checks += 1
                continue
            require(all(attrs(app, app_only=True).get(k) == v for k, v in attrs(declared, app_only=True).items()),
                    "Source application security flags differ")
            for child in declared:
                if child.get(tools + "node") == "remove":
                    require(not any(candidate.tag == child.tag and
                        attrs(candidate).get(ANDROID + "name") == attrs(child).get(ANDROID + "name") for candidate in app),
                        "Source-removed component is present")
                else:
                    matches = [node for node in app if node.tag == child.tag and
                               attrs(node).get(ANDROID + "name") == attrs(child).get(ANDROID + "name")]
                    require(len(matches) == 1 and contains(matches[0], child),
                            "Missing or altered source application member")
                checks += 1
    return checks


def verify_generated_build_config(text):
    require(re.search(r"\bpackage\s+uk\.co\.traynor\.privategallery\s*;", text), "BuildConfig namespace mismatch")
    fields = re.findall(r"\bpublic\s+static\s+final\s+(?:boolean|int|String)\s+(\w+)\s*=\s*([^;]+);", text)
    actual = {key: value.strip() for key, value in fields}
    expected = {"DEBUG": "false", "APPLICATION_ID": '"uk.co.traynor.privategallery"',
                "BUILD_TYPE": '"unsignedProductionCandidate"', "VERSION_CODE": "114", "VERSION_NAME": '"2.6.11"',
                "NOVAOS_SOURCE_BUILD": "114", "HIDDEN_PROTOTYPE": "false", "HIDDEN_ENABLED": "true",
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
    repo = pathlib.Path(__file__).resolve().parents[1]
    sources = [(repo / f"app/src/{variant}/AndroidManifest.xml").read_bytes() for variant in ("main", "release")]
    source_checks = verify_source_declarations(actual, sources)
    signer = subprocess.run([str(args.apksigner), "verify", "--verbose", "--print-certs", str(args.apk)],
                            capture_output=True, text=True)
    output = signer.stdout + signer.stderr
    require(signer.returncode != 0 and "DOES NOT VERIFY" in output and
            not re.search(r"Signer #\d+|Verified using .*: true", output, re.I), "Unexpected APK signer or verifier failure")
    require(digest(args.apk) == before, "APK changed during verification")
    print(json.dumps({"sha256": before, "bytes": args.apk.stat().st_size, "package": PACKAGE,
        "versionCode": 114, "versionName": "2.6.11", "merged_manifest_contract_sha256": merged,
        "expected_manifest_sha256": args.expected_manifest_sha256, "source_manifest_declarations_checked": source_checks,
        "native_abis": abis, "signed": False},
        sort_keys=True))


if __name__ == "__main__":
    main()

