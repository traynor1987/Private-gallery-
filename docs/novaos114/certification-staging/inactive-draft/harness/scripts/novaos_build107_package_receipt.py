"""Independently verify the staged APK against admitted two-ABI runtime and model pins.

The prepare job must still run the full AAR-vs-APK check. Recipients do not need
to duplicate the AAR artifact: they independently verify all APK entries and
the complete receipt against the approved source's canonical exact pins.
"""
import json
from pathlib import Path
import re
from zipfile import ZipFile

# Same weight file families as the legacy distribution gate. Only canonical
# admitted photo asset paths may contain any of them.
WEIGHT_SUFFIXES = {".safetensors", ".gguf", ".onnx", ".ckpt", ".pt", ".pth", ".mnn"}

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
        allowed_weights = {checks.ASSETS + name for name in pins
                           if Path(name).suffix.lower() in WEIGHT_SUFFIXES}
        for entry in archive.infolist():
            name = entry.filename
            require(Path(name).suffix.lower() not in WEIGHT_SUFFIXES
                    or (not entry.is_dir() and name in allowed_weights),
                    "Unexpected unadmitted model in APK: " + name)
            require(name.rstrip("/").rsplit("/", 1)[-1] != "libprivate_gallery_ai.so",
                    "Retired native AI runtime is still shipped")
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

if __name__ == "__main__":
    import argparse
    from novaos_build100_intake import git
    import os
    if os.environ.get("GITHUB_REF") == "refs/heads/review/novaos-build114-certified-security-v1":
        from novaos_build114_scope import scope_pin
    elif os.environ.get("GITHUB_REF") == "refs/heads/review/novaos-build113-certified-security-v1":
        from novaos_build113_scope import scope_pin
    elif os.environ.get("GITHUB_REF") == "refs/heads/review/novaos-build112-certified-security-v1":
        from novaos_build112_scope import scope_pin
    elif os.environ.get("GITHUB_REF") == "refs/heads/review/novaos-build111-certified-security-v4":
        from novaos_build111_scope import scope_pin
    else:
        from novaos_build109_scope import scope_pin
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("receipt", type=Path)
    args = parser.parse_args()
    repo = Path.cwd()
    source, tree = git(repo, "rev-parse", "HEAD", "HEAD^{tree}").decode().splitlines()
    scope = scope_pin(repo, source, tree, authenticated_preview=repo / "app/build/full99/focused-preview.json")
    from_reviewed_checkout(repo, args.apk, args.receipt, scope)
    print("PASS: exact admitted model and native bytes; no unapproved model weights or retired runtime")

