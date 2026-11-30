"""Package the reviewed native inputs into the unchanged publisher AAR envelope."""
import copy
import hashlib
import json
import os
from pathlib import Path
import struct
import sys
import zipfile

ABIS = {"arm64-v8a": (2, 183), "armeabi-v7a": (1, 40), "x86_64": (2, 62), "x86": (1, 3)}
PUBLISHER_AAR = "28ff2bb6d4d42eabe57183dedd7a97fce77e8ce4b6f5af6fa03993b3ca054edd"
APPROVED_X86_64 = "6a31759d6ee8f8a1d727bd943ba4322d2bbd4cf31cf53eac0ed873e575d252bd"
PATCH = "178478c153d63ff084d22ffe2dd7e23d2a7e8b610dc0530ff8732b254e247f5b"


def sha(data):
    return hashlib.sha256(data).hexdigest()


def elf_alignment(data, abi):
    elf_class, expected_machine = ABIS[abi]
    assert data[:6] == b"\x7fELF" + bytes([elf_class, 1]), abi
    assert struct.unpack_from("<HH", data, 16) == (3, expected_machine), abi
    if elf_class == 2:
        offset = struct.unpack_from("<Q", data, 32)[0]
        size, count = struct.unpack_from("<HH", data, 54)
        fmt = "<IIQQQQQQ"
    else:
        offset = struct.unpack_from("<I", data, 28)[0]
        size, count = struct.unpack_from("<HH", data, 42)
        fmt = "<IIIIIIII"
    assert size == struct.calcsize(fmt)
    pages = []
    for index in range(count):
        fields = struct.unpack_from(fmt, data, offset + index * size)
        if fields[0] == 1:  # PT_LOAD
            pos, address = fields[2:4] if elf_class == 2 else fields[1:3]
            alignment = fields[-1]
            assert alignment >= (16384 if elf_class == 2 else 4096), (abi, alignment)
            assert alignment & (alignment - 1) == 0 and pos % alignment == address % alignment
            pages.append(alignment)
    assert pages
    return pages


def package(root, copy, publisher, destination):
    assert sha(publisher.read_bytes()) == PUBLISHER_AAR
    destination.mkdir(parents=True, exist_ok=True)
    aar = destination / "tor-android-build99.aar"
    natives = {}
    records = {}
    for abi in ABIS:
        evidence = root / f"build99-native-{copy}-{abi}"
        binary = (evidence / "libtor.so").read_bytes()
        digest = sha(binary)
        assert (evidence / "libtor.sha256").read_text().split() == [digest, "libtor.so"]
        if abi == "x86_64":
            assert digest == APPROVED_X86_64
        sources = (evidence / "verification-source.txt").read_text().splitlines()
        assert sources[0] == os.environ["GITHUB_SHA"]
        records[abi] = dict(sha256=digest, load_alignments=elf_alignment(binary, abi),
                            toolchain=(evidence / "toolchain.txt").read_text().splitlines(),
                            gitlinks=(evidence / "gitlinks.txt").read_text().splitlines(),
                            deadlines=(evidence / "deadline.txt").read_text().splitlines(),
                            jni_export=(evidence / "jni-export.txt").read_text().strip(),
                            source_tree=sources[1])
        natives[f"jni/{abi}/libtor.so"] = binary
    with zipfile.ZipFile(publisher) as source:
        entries = source.namelist()
        assert len(entries) == len(set(entries))
        assert set(n for n in entries if n.endswith("/libtor.so")) == set(natives)
        with zipfile.ZipFile(aar, "w") as output:
            for name in entries:
                data = natives[name] if name in natives else source.read(name)
                output.writestr(source.getinfo(name), data)
    with zipfile.ZipFile(publisher) as source, zipfile.ZipFile(aar) as candidate:
        assert source.namelist() == candidate.namelist()
        changed = {name for name in entries if source.read(name) != candidate.read(name)}
        assert changed == set(natives), changed
        for name, binary in natives.items():
            assert candidate.read(name) == binary
    data = aar.read_bytes()
    receipt = dict(aar_sha256=sha(data), native_sha256={abi: rec["sha256"] for abi, rec in records.items()},
                   git_blob_sha=hashlib.sha1(f"blob {len(data)}\0".encode() + data).hexdigest(),
                   publisher_aar_sha256=PUBLISHER_AAR, patch_sha256=PATCH,
                   upstream_android_commit="0340ba1609cb73e663e202a316d083803e399db4",
                   tor_source_commit="4a522a3ca491c6c04d4a44cb006b92101c42efc1",
                   publisher_commit="5fdb8dbcfe98d1b7e027e2f99bc086709870b005",
                   original_c_sha256="56b2ada79bc967114b4d4867153b42d742ee480bc9a771de277480a156bbeab0",
                   patched_c_sha256="6b082dbad4a46b5b7efb85db0147c09825d8414a635ccbab19b5920d7fb72050",
                   protected_service_sha256="dcf18efe3cdb4707e2aae2331e17e371d67b283d94172d13178b6294107a1dee",
                   source_commit=os.environ["GITHUB_SHA"], run_id=int(os.environ["GITHUB_RUN_ID"]),
                   run_attempt=int(os.environ["GITHUB_RUN_ATTEMPT"]), abis=records)
    (destination / "provenance.json").write_text(json.dumps(receipt, sort_keys=True, indent=2) + "\n")


def compare_receipts(assemblies, destination):
    records = {}
    canonical = []
    for name in ("first", "second"):
        receipt = assemblies / f"build99-assembly-{name}" / "provenance.json"
        record = json.loads(receipt.read_text())
        normalized = copy.deepcopy(record)
        for abi in normalized["abis"].values():
            # Git's decoration and the hosted image label describe the worker.
            # Both raw records are retained. Compare exact gitlinks, compiler, ABI,
            # source, deadline, and native hashes independently of those labels.
            abi["toolchain"] = [v for v in abi["toolchain"] if not v.startswith("runner=")]
            abi["gitlinks"] = [line.split()[:2] for line in abi["gitlinks"]]
        canonical.append(normalized)
        records[name] = record["abis"]
    assert canonical[0] == canonical[1], "Independent source or binary identities differ"
    combined = canonical[0]
    combined["independent_native_builds"] = records
    destination.write_text(json.dumps(combined, sort_keys=True, indent=2) + "\n")


if __name__ == "__main__":
    if sys.argv[1] == "--compare":
        compare_receipts(Path(sys.argv[2]), Path(sys.argv[3]))
    else:
        root, copy_label, publisher, destination = sys.argv[1:]
        package(Path(root), copy_label, Path(publisher), Path(destination))
