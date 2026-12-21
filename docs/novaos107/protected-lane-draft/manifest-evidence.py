#!/usr/bin/env python3
"""Bounded exact static manifest preflight metadata; never reads/applies an APK."""
from hashlib import sha256
import json
import re
import sys
from pathlib import Path
from xml.etree import ElementTree as ET

PRODUCT = "45bfd6d3bd332e8a409dfa043df01da1d93296b7"
CANDIDATE = "6c79863dc3030acebaa8dfea7eef59c6aedfd91a"
WRAPPER = "d04d5c2846b8ac7db449eb4fb055a0ab7903c2b1"
NAMES = ("manifest-input-receipt.json", "candidate-merge-receipt.json", "candidate-merged-manifest.xml")
ANDROID = "{http://schemas.android.com/apk/res/android}"

def require(condition, message):
    if not condition:
        raise ValueError(message)

def unique(pairs):
    out = {}
    for key, value in pairs:
        require(key not in out, "Duplicate JSON key")
        out[key] = value
    return out

def read(path, maximum=1_000_000):
    require(path.is_file() and not path.is_symlink() and 0 < path.stat().st_size <= maximum,
            "Expected bounded regular static metadata")
    return path.read_bytes()

def digest(raw):
    return sha256(raw).hexdigest()

def is_sha(value):
    return isinstance(value, str) and re.fullmatch("[0-9a-f]{64}", value) is not None

def exact(row, keys):
    require(type(row) is dict and set(row) == set(keys.split()), "Unexpected manifest evidence schema")

def amount(value):
    require(type(value) is int and 0 < value <= 2_000_000_000, "Invalid evidence byte count")

def safe_name(value):
    require(isinstance(value, str) and re.fullmatch(r"[A-Za-z0-9_.$:@+() ,=-]{1,350}", value)
            is not None, "Unsafe or private path-bearing artifact name")

def artifact(row, keys):
    exact(row, keys)
    for k in ("file", "id", "aar_file"):
        if k in row:
            safe_name(row[k])
    for k in ("sha256", "aar_sha256"):
        if k in row:
            require(is_sha(row[k]), "Invalid digest")
    amount(row["bytes"])

def validate_release(raw):
    release = json.loads(raw, object_pairs_hook=unique)
    exact(release, "schema status product_commit agp gradle source overlays properties ordered_dependency_manifests runtime_artifacts merger_toolchain_artifacts")
    require(release["schema"] == 1 and release["status"] == "ordered-inputs-only-not-merged"
            and release["product_commit"] == PRODUCT and release["agp"] == "9.3.3"
            and release["gradle"] == "9.5.0", "Wrong preflight source/toolchain")
    exact(release["source"], "file sha256 bytes")
    artifact(release["source"], "file sha256 bytes")
    require(release["source"]["file"] == "source-main.xml" and release["source"]["sha256"] == "88716c62f104493642cea87013cf62f49526e45d97d6735f4439413f29b3cefe", "Unexpected source manifest")
    require(type(release["overlays"]) is list and len(release["overlays"]) == 1,
            "Unexpected overlay count")
    artifact(release["overlays"][0], "file sha256 bytes")
    require(release["overlays"][0]["file"] == "overlay-0000.xml" and release["overlays"][0]["sha256"] == "0417de3c236c8518a0abc62cb38fee1ab0e400fe4e72972e8e7506da24395053", "Unexpected overlay")
    props = release["properties"]
    exact(props, "applicationId namespace packageOverride versionCode versionName minSdkVersion targetSdkVersion compileSdk maxSdkVersion profileable testOnly extractNativeLibs warningsAsErrors optionalFeatures disallowSdkVersionsInUsesSdkInManifest placeholders")
    require(all(props[k] == "uk.co.traynor.privategallery" for k in
                ("applicationId", "namespace", "packageOverride"))
            and props["versionCode"] == 107 and props["versionName"] == "2.6.0"
            and props["minSdkVersion"] == props["targetSdkVersion"] == "37"
            and props["compileSdk"] == 37 and props["maxSdkVersion"] is None
            and props["profileable"] is False and props["testOnly"] is False, "Wrong release identity")
    require(all(type(props[k]) is bool for k in ("extractNativeLibs", "warningsAsErrors", "disallowSdkVersionsInUsesSdkInManifest")), "Invalid merge flags")
    require(type(props["optionalFeatures"]) is list and len(props["optionalFeatures"]) <= 50, "Invalid merge features")
    for value in props["optionalFeatures"]:
        safe_name(value)
    require(type(props["placeholders"]) is dict and all(k in {"applicationId", "packageName"} and
            v == "uk.co.traynor.privategallery" for k, v in props["placeholders"].items()), "Unreviewable placeholder")
    manifests = release["ordered_dependency_manifests"]
    require(type(manifests) is list and 0 < len(manifests) <= 500, "Invalid ordered dependency inventory")
    for i, row in enumerate(manifests):
        artifact(row, "file sha256 bytes priority id aar_sha256 aar_file")
        require(row["priority"] == i and row["file"] == f"dependency-{i:04d}.xml"
                and row["aar_file"].endswith(".aar"), "Invalid dependency order or AAR")
    for name in ("runtime_artifacts", "merger_toolchain_artifacts"):
        rows = release[name]
        require(type(rows) is list and 0 < len(rows) <= 1000, "Invalid runtime/toolchain inventory")
        for row in rows:
            artifact(row, "id file sha256 bytes")
    # Recheck the same unique raw AAR binding at the independent metadata boundary.
    raw = [(row["id"], row["file"], row["sha256"]) for row in release["runtime_artifacts"] if row["file"].endswith(".aar")]
    actual = [(row["id"],row["aar_file"],row["aar_sha256"]) for row in manifests]
    require(len(raw) == len(set(raw)) and len(actual) == len(set(actual)) and sorted(raw) == sorted(actual),
            "Raw AAR inventory does not match ordered manifest bindings")
    return release

def validate(blobs):
    require(set(blobs) == set(NAMES), "Wrong manifest evidence inventory")
    validate_release(blobs[NAMES[0]])
    candidate = json.loads(blobs[NAMES[1]], object_pairs_hook=unique)
    exact(candidate, "schema status product_commit candidate_commit release_input_receipt_sha256 merged_manifest_sha256 manifest_bytes apk_generated")
    require(candidate == {"schema":1,"status":"manifest-only-review-required-not-packaged",
        "product_commit":PRODUCT,"candidate_commit":CANDIDATE,"release_input_receipt_sha256":digest(blobs[NAMES[0]]),
        "merged_manifest_sha256":digest(blobs[NAMES[2]]),"manifest_bytes":len(blobs[NAMES[2]]),
        "apk_generated":False}, "Preflight identity or digest mismatch")
    xml = blobs[NAMES[2]]
    require(b"<!DOCTYPE" not in xml.upper() and b"<!ENTITY" not in xml.upper() and
            b"PRIVATE_GALLERY_STORE_" not in xml and b"PRIVATE_GALLERY_KEY_PASSWORD" not in xml,
            "Unexpected XML declaration or signing configuration")
    doc = ET.fromstring(xml)
    app = doc.find("application")
    require(doc.tag == "manifest" and doc.get("package") == "uk.co.traynor.privategallery"
            and doc.get(ANDROID+"versionCode") == "107" and doc.get(ANDROID+"versionName") == "2.6.0"
            and app is not None and app.get(ANDROID+"allowBackup") == "false"
            and app.get(ANDROID+"debuggable","false") == "false" and app.get(ANDROID+"testOnly","false") == "false",
            "Unsafe or unexpected merged manifest")
    return {name:digest(raw) for name,raw in blobs.items()}

def export(proof, destination):
    blobs = {NAMES[0]:read(proof/"release-inputs"/NAMES[0]),
        **{name:read(proof/"candidate-manifest"/name) for name in NAMES[1:]}}
    pins = validate(blobs)
    require(destination.is_dir() and not destination.is_symlink() and
            not any((destination/n).exists() for n in NAMES), "Destination may not overwrite evidence")
    for name, raw in blobs.items():
        with (destination/name).open("xb") as f:
            f.write(raw)
    print(json.dumps({"status":"manifest-only-review-required", "sha256":pins},sort_keys=True))

if __name__ == "__main__":
    if len(sys.argv) == 4 and sys.argv[1] == "--release-only":
        raw = read(Path(sys.argv[2]))
        validate_release(raw)
        destination = Path(sys.argv[3])
        require(destination.parent.is_dir() and not destination.parent.is_symlink() and not destination.exists(),
                "Destination may not overwrite evidence")
        with destination.open("xb") as f:
            f.write(raw)
        print(json.dumps({"status":"ordered-inputs-only-not-merged", "sha256":digest(raw)},sort_keys=True))
        sys.exit(0)
    if len(sys.argv) != 3:
        raise SystemExit("Usage: manifest-evidence.py PROTECTED_PROOF_DIR EXISTING_EVIDENCE_DIR")
    export(Path(sys.argv[1]),Path(sys.argv[2]))
