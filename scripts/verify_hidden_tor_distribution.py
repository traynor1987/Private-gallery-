#!/usr/bin/env python3
"""Verify the approved patched Tor dependency and each native library in the built APK."""
import hashlib
import json
from pathlib import Path
import sys
import zipfile


ROOT = Path(__file__).resolve().parents[1]
ABIS = {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}
PATCH = "178478c153d63ff084d22ffe2dd7e23d2a7e8b610dc0530ff8732b254e247f5b"
SERVICE = "dcf18efe3cdb4707e2aae2331e17e371d67b283d94172d13178b6294107a1dee"
PROVENANCE = "c9f19d4e9c4f26bdf7495812dd60899610c50891d0340969aa296dc59d3a1643"
SOURCE_IDENTITY = {
    "source_commit": "f9fef499fb1274d8b3e5325853469b899422532b",
    "upstream_android_commit": "0340ba1609cb73e663e202a316d083803e399db4",
    "tor_source_commit": "4a522a3ca491c6c04d4a44cb006b92101c42efc1",
    "publisher_commit": "5fdb8dbcfe98d1b7e027e2f99bc086709870b005",
    "publisher_aar_sha256": "28ff2bb6d4d42eabe57183dedd7a97fce77e8ce4b6f5af6fa03993b3ca054edd",
    "original_c_sha256": "56b2ada79bc967114b4d4867153b42d742ee480bc9a771de277480a156bbeab0",
    "patched_c_sha256": "6b082dbad4a46b5b7efb85db0147c09825d8414a635ccbab19b5920d7fb72050",
    "protected_service_sha256": SERVICE,
    "patch_sha256": PATCH,
}
VERIFIED_X86_64 = "6a31759d6ee8f8a1d727bd943ba4322d2bbd4cf31cf53eac0ed873e575d252bd"


def digest(data):
    return hashlib.sha256(data).hexdigest()


def require(condition, message):
    if not condition:
        raise ValueError(message)


def native_hashes(archive, prefix):
    names = [name for name in archive.namelist() if name.rsplit("/", 1)[-1] == "libtor.so"]
    expected = {f"{prefix}/{abi}/libtor.so" for abi in ABIS}
    require(set(names) == expected and len(names) == len(expected), "Unexpected, duplicate or missing Tor ABI")
    return {name: digest(archive.read(name)) for name in sorted(names)}


def verify(apk, output):
    artifact = ROOT / "app/libs/tor-android-0.4.9.14-nova99.aar"
    raw = (ROOT / "docs/novaos2/review/tor-release-provenance.json").read_bytes()
    require(digest(raw) == PROVENANCE, "Tor release provenance digest mismatch")
    evidence = json.loads(raw)
    patch = ROOT / "docs/novaos2/review/tor-control-connect-deadline.patch"
    service = ROOT / "app/src/main/java/uk/co/traynor/privategallery/core/browser/hidden/HiddenTorService.kt"
    require(digest(patch.read_bytes()) == PATCH, "Tor patch identity mismatch")
    require(digest(service.read_bytes()) == SERVICE, "Protected Tor service identity mismatch")
    for field, expected in SOURCE_IDENTITY.items():
        require(evidence.get(field) == expected, f"Tor source provenance mismatch for {field}")
    data = artifact.read_bytes()
    aar_sha = digest(data)
    blob_sha = hashlib.sha1(f"blob {len(data)}\0".encode() + data).hexdigest()
    require(blob_sha == evidence["git_blob_sha"], "Tor AAR Git object mismatch")
    require(evidence["native_sha256"]["x86_64"] == VERIFIED_X86_64, "Reviewed x86_64 binary mismatch")
    require(aar_sha == evidence["aar_sha256"], "Tor AAR digest mismatch")
    require(set(evidence["native_sha256"]) == ABIS, "Incomplete Tor build provenance")

    builds = evidence["independent_native_builds"]
    require(set(builds) == {"first", "second"}, "Missing independent Tor builder")
    for label, records in builds.items():
        require(set(records) == ABIS, f"Incomplete ABI set in {label} build")
        for abi, record in records.items():
            require(record["sha256"] == evidence["native_sha256"][abi],
                    f"Independent native build mismatch for {abi}")
            require("ndk=30.0.16248370" in record["toolchain"] and f"abi={abi}" in record["toolchain"],
                    f"Unexpected native build toolchain for {abi}")

    with zipfile.ZipFile(artifact) as source, zipfile.ZipFile(apk) as package:
        native = native_hashes(source, "jni")
        packaged = native_hashes(package, "lib")
        for abi, expected in evidence["native_sha256"].items():
            require(native[f"jni/{abi}/libtor.so"] == packaged[f"lib/{abi}/libtor.so"] == expected,
                    f"Tor native identity mismatch for {abi}")
        require(not any("privoxy" in n.lower() or "iptables" in n.lower() for n in package.namelist()),
                "Unexpected historical proxy/firewall binary")
        notices = package.read("assets/third_party_notices.txt").decode()
        for component in ("tor", "openssl", "libevent", "zlib", "zstd"):
            require("Native Tor dependency: " + component in notices, f"Missing notice for {component}")
        require("jtorctl0.4.5.7" in notices, "Missing jtorctl notice")
        metadata = source.read("META-INF/com/android/build/gradle/aar-metadata.properties").decode()

    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps({
        "coordinate": artifact.name, "patch_sha256": PATCH, "service_sha256": SERVICE,
        "source_commit": evidence["upstream_android_commit"],
        "publisher_repository_commit": evidence["publisher_commit"],
        "build_commit": evidence["source_commit"], "build_run_id": evidence["run_id"],
        "build_attempt": evidence["run_attempt"], "patched_c_sha256": evidence["patched_c_sha256"],
        "aar_sha256": aar_sha, "aar_metadata": metadata,
        "source_native_sha256": native, "apk_native_sha256": packaged,
    }, indent=2) + "\n")
    print("PASS: approved Tor patch, protected service, release AAR, four APK native hashes and notices")


if __name__ == "__main__":
    verify(Path(sys.argv[1]), Path(sys.argv[2]))
