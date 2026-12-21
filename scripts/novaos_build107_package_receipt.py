"""Independently verify the staged APK against admitted two-ABI runtime and model pins.

The prepare job must still run the full AAR-vs-APK check. Recipients do not need
to duplicate the AAR artifact: they independently verify all APK entries and
the complete receipt against the approved source's canonical exact pins.
"""
import json
from pathlib import Path
import re
from zipfile import ZipFile

ABI_LIBRARIES = {abi + "/" + lib for abi in ("arm64-v8a", "x86_64")
                 for lib in ("libonnxruntime.so", "libonnxruntime4j_jni.so")}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def unique(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, "Duplicate receipt key")
        result[key] = value
    return result


def verify_receipt(apk_path, receipt_raw, expected_aar, pins, native_pins, checks):
    require(re.fullmatch(r"[0-9a-f]{64}", expected_aar) is not None,
            "No independently approved exact runtime digest")
    require(set(native_pins) == ABI_LIBRARIES, "Not the exact reviewed two-ABI native inventory")
    require(pins and all(re.fullmatch(r"[0-9a-f]{64}", digest) for digest in native_pins.values()),
            "Missing canonical package pins")
    apk_sha = checks.file_digest(apk_path)
    receipt = json.loads(receipt_raw, object_pairs_hook=unique)
    with ZipFile(apk_path) as archive:
        entries = checks.inventory(archive)
        actual_assets = {name[len(checks.ASSETS):]: entry for name, entry in entries.items()
                         if name.startswith(checks.ASSETS)}
        require(set(actual_assets) == set(pins), "Staged APK photo asset inventory differs")
        assets = {name: checks.check_entry(archive, actual_assets[name], *pin)
                  for name, pin in sorted(pins.items())}
        natives = checks.ort_entries(entries, "lib/")
        require(set(natives) == ABI_LIBRARIES, "Staged APK native inventory differs")
        native = {name: checks.check_entry(archive, entry, 1, 100_000_000, native_pins[name])
                  for name, entry in sorted(natives.items())}
    expected = {"apk_sha256": apk_sha, "aar_sha256": expected_aar, "assets": assets, "native": native}
    require(receipt == expected and checks.file_digest(apk_path) == apk_sha,
            "Shared package receipt or APK changed")
    return expected


def from_reviewed_checkout(repo, apk_path, receipt_path, scope):
    # Canonical verifier is a product script reviewed and frozen with the product;
    # it cannot be modified in a certification overlay without changing that
    # accepted product. No diagnostic/default publisher override is permitted.
    import sys
    sys.path.insert(0, str(repo / "scripts/photointelligence"))
    try:
        import verify_packaged_models as checks
        from stage_packaged_models import admission_pins
    finally:
        sys.path.pop(0)
    admission = repo / "docs/novaos107/photo-model-release-admission.json"
    require(checks.file_digest(admission) == scope["model_admission_sha256"],
            "Canonical admission differs from reviewed scope")
    pins = admission_pins(json.loads(admission.read_bytes(), object_pairs_hook=unique))
    require(scope["runtime_aar_sha256"] == checks.AAR_SHA256,
            "Canonical AAR pin differs from reviewed runtime")
    return verify_receipt(apk_path, receipt_path.read_bytes(), checks.AAR_SHA256, pins, checks.NATIVE_PINS, checks)
