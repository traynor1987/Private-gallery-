#!/usr/bin/env python3
"""Offline local verification of the exact previously reviewed Build 112 inputs.

Does not retrieve, upload, approve storage or activate qualification. The pinned
original producer metadata and outer artifact are mandatory; the input files must
already have been obtained through the approved temporary qualification route.
"""
import argparse
import json
from pathlib import Path

import qualification_input_bundle as bundle
from qualification_producer_receipt import verify_metadata as verify_original_metadata

PIN_SHA256 = "7a8d1a1c2a635034b9ac3a0b0af04f10a4f0ab6c7348688a4274b6882d37c4f6"
ROOT = Path(__file__).resolve().parents[1]


def verify(metadata, outer, output=None):
    raw_pin = bundle.read_regular(ROOT / "docs/novaos113/build112-model-producer-pin.json", 100_000)
    bundle.need(bundle.sha(raw_pin) == PIN_SHA256, "Original reviewed pin differs")
    pin = json.loads(raw_pin, object_pairs_hook=bundle.unique)
    bundle.need(pin["status"] == "INDEPENDENTLY_REVIEWED_EXACT_PRODUCER", "Missing original producer review")
    meta = bundle.read_regular(metadata, pin["metadata_size"])
    verify_original_metadata(meta, pin)
    payload = bundle.read_regular(outer, pin["bundle_artifact_size"])
    bundle.need(len(payload) == pin["bundle_artifact_size"], "Wrong exact artifact size")
    pins, native = bundle.canonical_pins(ROOT)
    inner = bundle.unwrap_authenticated_artifact(payload, pin["bundle_artifact_sha256"],
                                                  pin["bundle_sha256"], pins, native)
    bundle.need(len(inner) == pin["bundle_size"], "Wrong exact inner archive size")
    if output is not None:
        output = Path(output)
        bundle.need(output.parent.is_dir() and not output.parent.is_symlink(), "Use a real local output parent")
        with output.open("xb") as stream:
            stream.write(inner)
    return {
        "scope": "LOCAL_TEMPORARY_QUALIFICATION_VERIFICATION_ONLY",
        "producer_run": 52520375183, "producer_job": pin["job_id"],
        "metadata_artifact": pin["metadata_id"], "bundle_artifact": pin["bundle_artifact_id"],
        "metadata_sha256": bundle.sha(meta), "outer_sha256": bundle.sha(payload),
        "inner_sha256": bundle.sha(inner), "inner_bytes": len(inner), "entries": len(pins),
        "native_libraries": len(native), "storage_origin_admitted": False,
        "permanent_distribution_admitted": False, "production_admitted": False,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("metadata", type=Path)
    parser.add_argument("outer", type=Path)
    parser.add_argument("--new-private-local-output", type=Path)
    args = parser.parse_args()
    print(json.dumps(verify(args.metadata, args.outer, args.new_private_local_output), sort_keys=True))


if __name__ == "__main__":
    main()
