#!/usr/bin/env python3
"""Copy exact approved tracked notice inputs to a new local licenses directory.

No downloads, model copies, source delivery, binary build, signing or publication.
This helper must still be followed by stage_packaged_models.py and package gates.
"""
import argparse
import json
import os
from pathlib import Path
import shutil
import tempfile
from stage_packaged_models import admission_pins, copy_verified, NOTICE_NAMES

ROOT = Path(__file__).resolve().parents[2]
NOTICE_SOURCE = ROOT / "docs/novaos107/photo-model-attribution-review/v8-staged-notice-candidate/notices"


def stage_notices(source, destination, admission):
    # Approval is required before inspecting the input directory or making output.
    pins = admission_pins(admission)
    notice_pins = {name: pins["licenses/" + name] for name in NOTICE_NAMES}
    # Exact inventory, not a permissive subset. Every selected file is read/hashed
    # once by the same no-follow bounded copy primitive used in full asset staging.
    source, destination = Path(source), Path(destination)
    if source.is_symlink() or not source.is_dir() or {p.name for p in source.iterdir()} != NOTICE_NAMES:
        raise ValueError("Exact approved notice source inventory required")
    if destination.exists() or destination.is_symlink() or not destination.parent.is_dir() or destination.parent.is_symlink():
        raise ValueError("New notice destination and real parent required")
    temp = Path(tempfile.mkdtemp(prefix=".nova-photo-notices-", dir=destination.parent))
    try:
        for name, pin in sorted(notice_pins.items()):
            copy_verified(source / name, temp / name, pin)
        destination.mkdir(mode=0o700)
        try:
            # Rename only into our own empty reservation, never an existing user directory.
            os.rename(temp, destination)
        except BaseException:
            destination.rmdir()
            raise
    finally:
        if temp.exists():
            shutil.rmtree(temp)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("new_licenses_directory", type=Path)
    args = parser.parse_args()
    manifest = ROOT / "docs/novaos107/photo-model-release-admission.json"
    record = json.loads(manifest.read_text(encoding="utf-8"))
    # Notice bytes live in an explicit tracked review directory; no alternate paths,
    # candidate-only manifest, or unverified digest are accepted by this CLI.
    if NOTICE_SOURCE.resolve() != NOTICE_SOURCE:
        raise ValueError("Notice source must be a canonical local directory")
    stage_notices(NOTICE_SOURCE, args.new_licenses_directory, record)
    print("Exact approved notices copied locally; full staging and package gates still required")


if __name__ == "__main__":
    main()
