#!/usr/bin/env python3
"""Verify a candidate durable input bundle locally; never fetch, publish or admit it.

A matching byte inventory is not storage-origin or distribution approval.
The CLI uses the already-reviewed model, notice and native pins, and the
existing independent runtime gate. New storage needs separate admission.
"""
import argparse
import json
from pathlib import Path
import tempfile
from zipfile import ZipFile

from stage_packaged_models import admission_pins, copy_verified, stage
from verify_packaged_models import AAR_SHA256, AAR_SIZE, NATIVE_PINS, check_entry, inventory, ort_entries

RUNTIME_FILE = "runtime.aar"


def verify_bundle(root, pins, runtime_pin, native_pins):
    root = Path(root)
    if not root.is_dir() or root.is_symlink():
        raise ValueError("Bundle root must be a real directory")
    # A strict inventory prevents incidental files, private data or links from
    # being mistaken for a reviewed input. Never traverse a symlink.
    expected = {RUNTIME_FILE, *("photointelligence/" + name for name in pins)}
    expected_dirs = {str(parent) for name in expected for parent in Path(name).parents if str(parent) != "."}
    seen_files, seen_dirs = set(), set()
    pending = [root]
    while pending:
        directory = pending.pop()
        for path in directory.iterdir():
            name = path.relative_to(root).as_posix()
            if path.is_symlink():
                raise ValueError("Links are not permitted in an input bundle")
            if path.is_dir() and name in expected_dirs:
                seen_dirs.add(name)
                pending.append(path)
            elif path.is_file() and name in expected:
                seen_files.add(name)
            else:
                raise ValueError("Unexpected bundle entry")
    if seen_files != expected or seen_dirs != expected_dirs:
        raise ValueError("Incomplete input bundle")
    with tempfile.TemporaryDirectory(prefix="nova-model-verify-") as tmp:
        scratch = Path(tmp)
        stage(root, scratch / "assets", pins)
        # Work only with a newly verified private copy, not a second open of
        # untrusted input. Stage/copy enforce length and digest bounds.
        runtime = scratch / RUNTIME_FILE
        copy_verified(root / RUNTIME_FILE, runtime, runtime_pin)
        with ZipFile(runtime) as archive:
            libs = ort_entries(inventory(archive), "jni/")
            if libs.keys() != native_pins.keys():
                raise ValueError("Native runtime inventory mismatch")
            native = {name: check_entry(archive, libs[name], 1, 100_000_000, sha)
                      for name, sha in sorted(native_pins.items())}
        assets = {name: {"bytes": (scratch / "assets/photointelligence" / name).stat().st_size,
                         "sha256": pin[2]} for name, pin in sorted(pins.items())}
        return {"scope": "LOCAL_BYTE_INVENTORY_ONLY", "assets": assets,
                "runtime": {"bytes": runtime.stat().st_size, "sha256": runtime_pin[2]},
                "native": native, "storage_origin_admitted": False, "distribution_admitted": False}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("local_bundle", type=Path)
    args = parser.parse_args()
    repo = Path(__file__).resolve().parents[2]
    import sys
    sys.path.insert(0, str(repo / "scripts"))
    from verify_novaos107_owned_runtime import gate
    gate()
    pins = admission_pins(json.loads((repo / "docs/novaos107/photo-model-release-admission.json").read_text()))
    print(json.dumps(verify_bundle(args.local_bundle, pins, (AAR_SIZE, AAR_SIZE, AAR_SHA256), NATIVE_PINS),
                     indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
