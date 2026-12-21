#!/usr/bin/env python3
"""Stage only local, already verified model/notice inputs. Never downloads.
The canonical admission file is version-controlled; pending status fails closed.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import stat
import tempfile

MODEL_PINS = {
    "semantic-uint8.onnx": (24775439, 24775439, "6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9"),
    "sensitive.onnx": (6637319, 6637319, "8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507"),
    "tokenizer.json": (3642073, 3642073, "6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35"),
}
NOTICE_NAMES = frozenset({
    "CLIP-tokenizer-MIT.txt",
    "CoFiPruning-MIT-observed.txt",
    "Eigen-COPYING.APACHE.txt",
    "Eigen-COPYING.BSD.txt",
    "Eigen-COPYING.MINPACK.txt",
    "Eigen-COPYING.MPL2.txt",
    "Eigen-COPYING.README.txt",
    "Eigen-Source-Availability.txt",
    "KleidiAI-ARM64-attribution.txt",
    "KleidiAI-v1.4.0-Apache-2.0.txt",
    "Marqo-Apache-2.0.txt",
    "Model-Provenance.txt",
    "Model-export-tool-attribution.txt",
    "NDK-r28-LLVM-prebuilt-NOTICE.txt",
    "NDK-r28-NOTICE.toolchain.txt",
    "NDK-r28-root-NOTICE.txt",
    "NDK-r28-sysroot-NOTICE.txt",
    "ONNXRuntime-LICENSE.txt",
    "ONNXRuntime-ThirdPartyNotices.txt",
    "OpenCLIP-MIT-observed.txt",
    "Owned-ORT-vcpkg-target-copyrights.txt",
    "TinyCLIP-MIT.txt",
    "cxxopts-LICENSE.txt",
    "fp16-LICENSE.txt",
    "fxdiv-LICENSE.txt",
    "ms-gsl-LICENSE.txt",
    "optional-lite-LICENSE.txt",
    "psimd-LICENSE.txt",
    "pthreadpool-observed-later-LICENSE.txt",
    "utf8-range-LICENSE.txt",
})


def valid_sha(value):
    return isinstance(value, str) and len(value) == 64 and all(c in "0123456789abcdef" for c in value)


def admission_pins(admission):
    if admission.get("schema") != 1 or admission.get("status") != "approved":
        raise ValueError("Photo model distribution admission is not approved")
    approval = admission.get("approval")
    if not isinstance(approval, dict) or not all(isinstance(approval.get(k), str) and approval[k].strip()
                                                    for k in ("reviewer", "review_receipt", "source_commit")):
        raise ValueError("Missing exact distribution review receipt")
    if len(approval["source_commit"])!=40 or any(c not in "0123456789abcdef" for c in approval["source_commit"]):
        raise ValueError("Invalid reviewed source commit")
    sources = admission.get("model_sources")
    if not isinstance(sources, dict) or set(sources) != {"semantic", "sensitive", "tokenizer"}:
        raise ValueError("Invalid source manifest")
    semantic_identity = {
        "revision": "a2a8c6eaa2549ad66eb7c31b85022bf58273a26c",
        "license": "MIT",
        "export": "NovaOS reproducible source export v2",
        "source_checkpoint_sha256": "9339ee3d736344d0ddcaa6c03edc9f89688f08caaea5401220885233da726fcc",
        "source_config_sha256": "c586d856dbd5589b67525db9e791ee0917402405672c7773aead373efb7d7bca",
        "export_recipe_commit": "380d0f6263940f1d00e42f401ef714fb71b46ad0",
        "export_recipe_path": ".github/scripts/novaos107_tinyclip_source_export_v2.py",
        "size_bytes": 24775439,
        "sha256": "6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9",
    }
    if any(sources["semantic"].get(key) != value for key, value in semantic_identity.items()):
        raise ValueError("Semantic self-export source identity mismatch")
    sensitive_identity = {
        "revision": "0c26ec22111b83f106d72a55f611ec35962bcb65",
        "upstream_revision": "0c26ec22111b83f106d72a55f611ec35962bcb65",
        "license": "Apache-2.0",
        "export": "NovaOS reproducible sensitive source export v1",
        "source_checkpoint_sha256": "6bf2e0f64a1d20169736c2836e3a787b12379fdc08ba87f7d94a7a3d58eeefce",
        "source_config_sha256": "ae848d1dca0aeccd38f2ebb4b1bb47219cdc7f34e3ddc50c8d6430abe74d79b4",
        "export_recipe_commit": "566c30d28cbc60806fbbafe78fc6c1eb6d0e490d",
        "export_recipe_path": ".github/scripts/novaos107_sensitive_source_export.py",
        "size_bytes": 6637319,
        "sha256": "8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507",
    }
    if any(sources["sensitive"].get(key) != value for key, value in sensitive_identity.items()):
        raise ValueError("Sensitive self-export source identity mismatch")
    if sources["tokenizer"].get("revision")!="9463a9c508a344c837ffefe9d724f3827bf2dc79":
        raise ValueError("Tokenizer revision mismatch")
    for source in sources.values():
        asset = source.get("asset")
        if asset not in MODEL_PINS or source.get("sha256") != MODEL_PINS[asset][2]:
            raise ValueError("Model source admission does not match verified bytes")
    if {s["asset"] for s in sources.values()} != set(MODEL_PINS):
        raise ValueError("Incomplete model source manifest")
    notices = admission.get("required_notices")
    if not isinstance(notices, dict) or set(notices) != NOTICE_NAMES or not all(valid_sha(x) for x in notices.values()):
        raise ValueError("Every distribution notice needs an approved digest")
    return {**MODEL_PINS, **{"licenses/" + name: (1, 5_000_000, digest)
                            for name, digest in notices.items()}}


def copy_verified(source, destination, pin):
    lo, hi, expected = pin
    # Open the actual file once; no hash/second-open race. Parent paths may not be symlinks.
    flags = os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0)
    fd = os.open(source, flags)
    with os.fdopen(fd, "rb") as src:
        meta = os.fstat(src.fileno())
        if not stat.S_ISREG(meta.st_mode) or not lo <= meta.st_size <= hi:
            raise ValueError("Invalid input type or size: " + source.name)
        digest = hashlib.sha256()
        count = 0
        with destination.open("xb") as target:
            while True:
                data = src.read(65536)
                if not data:
                    break
                count += len(data)
                if count > hi:
                    raise ValueError("Input exceeded bound")
                digest.update(data)
                target.write(data)
        if not lo <= count <= hi or digest.hexdigest() != expected:
            raise ValueError("Input digest/size mismatch: " + source.name)


def stage(source, destination, pins):
    source, destination = Path(source), Path(destination)
    if source.is_symlink() or not source.is_dir() or destination.exists() or destination.is_symlink():
        raise ValueError("Use a real input directory and new output directory")
    model_dir = source / "photointelligence"
    notice_dir = model_dir / "licenses"
    if model_dir.is_symlink() or not model_dir.is_dir() or notice_dir.is_symlink() or not notice_dir.is_dir():
        raise ValueError("Model and notice directories must be real")
    if not destination.parent.is_dir() or destination.parent.is_symlink():
        raise ValueError("Output parent must be a real directory")
    # Destination is unique, caller-controlled, and unpublished until all checks pass.
    temp = Path(tempfile.mkdtemp(prefix=".nova-photo-stage-", dir=destination.parent))
    try:
        out = temp / "photointelligence"
        (out / "licenses").mkdir(parents=True)
        for rel, pin in pins.items():
            copy_verified(model_dir / rel, out / rel, pin)
        # mkdir is an atomic no-clobber reservation; never replace an existing path.
        destination.mkdir(mode=0o700)
        try:
            os.rename(out, destination/"photointelligence")
        except BaseException:
            destination.rmdir()
            raise
    finally:
        if temp.exists():
            shutil.rmtree(temp)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("local_verified_input", type=Path)
    parser.add_argument("new_assets_output", type=Path)
    args = parser.parse_args()
    manifest = Path(__file__).resolve().parents[2] / "docs/novaos107/photo-model-release-admission.json"
    pins = admission_pins(json.loads(manifest.read_text(encoding="utf-8")))
    stage(args.local_verified_input, args.new_assets_output, pins)
    print("Approved local model assets staged; no signing or publication performed")


if __name__ == "__main__":
    main()
