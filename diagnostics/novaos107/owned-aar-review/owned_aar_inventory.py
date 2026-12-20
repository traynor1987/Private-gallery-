#!/usr/bin/env python3
"""Diagnostic-only prospective two-ABI owned ONNX Runtime AAR inventory.

No AAR is written, uploaded, signed or admitted. Verify the independently retained
V5 evidence archive SHA and normalized entry identities for each *freshly rebuilt*
source-owned AAR. If both inputs agree on all common entries, calculate a deterministic
hypothetical merged ZIP digest in memory, with strictly allowlisted native entries.
The resulting metadata is not a release receipt or proof of model/runtime accuracy.
"""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import os
import pathlib
import re
import stat
import struct
import unicodedata
import zipfile

ORT_COMMIT = "f217402897f40ebba457e2421bc0a4702771968e"
VCPKG_COMMIT = "b02e341c927f16d991edbd915d8ea43eac52096c"
REGISTRY = "a29711cc86340a43c054cd37b8bd2871332a01e9"
NDK_VERSION = "28.0.13004108"
V5_WRAPPER = "cdb62a7fa3d71eee5eadaa67f8997c8a6433ec87"
V5_RUN = 50626463420
ABIS = ("arm64-v8a", "x86_64")
NAMES = ("libonnxruntime.so", "libonnxruntime4j_jni.so")
MAX_ZIP = 256 * 1024 * 1024
MAX_ENTRY = 128 * 1024 * 1024
MAX_EXPANDED = 256 * 1024 * 1024
MAX_ENTRIES = 30_000
FIXED_DATE = (1980, 1, 1, 0, 0, 0)
PREFAB_ABI = re.compile(
    r"prefab/modules/([A-Za-z0-9_.+-]+)/libs/android\.([A-Za-z0-9_.+-]+)/([^/]+)$"
)
SIGNATURE = re.compile(r"^META-INF/(?:[^/]*\.(?:SF|RSA|DSA|EC)|SIG-[^/]*)$", re.I)


def need(condition, reason):
    if not condition:
        raise ValueError(reason)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def valid_sha(value):
    return isinstance(value, str) and re.fullmatch(r"[0-9a-f]{64}", value) is not None


def path_ok(name, is_dir=False):
    if not isinstance(name, str) or unicodedata.normalize("NFC", name) != name:
        return False
    if is_dir:
        if not name.endswith("/"):
            return False
        name = name[:-1]
    if (not name or name.startswith("/") or name.endswith("/") or
            any(c in name for c in "\\:\x00") or any(ord(c) < 32 or ord(c) == 127 for c in name)):
        return False
    return all(part not in ("", ".", "..") for part in name.split("/"))


def read_entries(raw, max_entry=MAX_ENTRY, max_expanded=MAX_EXPANDED):
    need(isinstance(raw, bytes) and 0 < len(raw) <= MAX_ZIP, "ZIP size limit")
    try:
        with zipfile.ZipFile(io.BytesIO(raw)) as z:
            need(len(z.infolist()) <= MAX_ENTRIES, "ZIP entry limit")
            entries, seen, filepaths, dirs, casing = {}, set(), set(), set(), {}
            expanded = 0
            for info in z.infolist():
                name, is_dir = info.filename, info.is_dir()
                # ZipInfo may truncate embedded NUL in filename; check original too.
                need(name == info.orig_filename and path_ok(name, is_dir), "unsafe ZIP path: " + name)
                canonical = name.removesuffix("/")
                folded = canonical.casefold()
                need(folded not in seen, "duplicate ZIP path: " + name)
                seen.add(folded)
                # Check case-folded namespace collisions, including implicit parents.
                parts = canonical.split("/")
                for i in range(1, len(parts) + 1):
                    prefix = "/".join(parts[:i])
                    old = casing.setdefault(prefix.casefold(), prefix)
                    need(old == prefix, "case-fold ZIP parent collision: " + name)
                parents = {"/".join(folded.split("/")[:i]) for i in range(1, len(folded.split("/")))}
                need(not (parents & filepaths) and not (not is_dir and folded in dirs),
                     "file/directory collision: " + name)
                dirs.update(parents)
                mode = stat.S_IFMT(info.external_attr >> 16) if info.create_system == 3 else 0
                need(mode in ((0, stat.S_IFDIR) if is_dir else (0, stat.S_IFREG)), "non-regular ZIP entry: " + name)
                need(not (info.flag_bits & 1), "encrypted ZIP entry: " + name)
                need(info.compress_type in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED), "unsupported ZIP method")
                if is_dir:
                    need(info.file_size == 0, "nonempty ZIP directory")
                    dirs.add(folded)
                    continue
                filepaths.add(folded)
                need(info.file_size <= max_entry, "ZIP entry size limit")
                expanded += info.file_size
                need(expanded <= max_expanded, "expanded ZIP size limit")
                data = z.read(info)
                need(len(data) == info.file_size, "ZIP size mismatch")
                entries[name] = data
            return entries
    except zipfile.BadZipFile as e:
        raise ValueError("invalid ZIP: " + str(e)) from e


def no_signatures(entries):
    for name in entries:
        need(not SIGNATURE.fullmatch(name), "signature metadata present: " + name)
        # Do not repack archives with a signed-entry digest manifest, even if the
        # signature block is missing. Normal unsigned manifest headers are intact.
        if name.upper() == "META-INF/MANIFEST.MF":
            need(not re.search(rb"(?im)^[-\w]+-Digest(?:[-\w]*):", entries[name]),
                 "signature metadata in manifest")


def canonical_zip(entries):
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w", compression=zipfile.ZIP_STORED, allowZip64=False) as z:
        for name in sorted(entries):
            info = zipfile.ZipInfo(name, FIXED_DATE)
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            info.compress_type = zipfile.ZIP_STORED
            z.writestr(info, entries[name])
    return out.getvalue()


def inventory(entries):
    return {name: {"sha256": digest(data), "size": len(data)}
            for name, data in sorted(entries.items())}


def parse_json(raw):
    def unique(pairs):
        result = {}
        for k, v in pairs:
            need(k not in result, "duplicate JSON key: " + k)
            result[k] = v
        return result
    try:
        return json.loads(raw, object_pairs_hook=unique)
    except (UnicodeError, json.JSONDecodeError) as e:
        raise ValueError("invalid evidence JSON") from e


def read_inventory(raw):
    parsed = parse_json(raw)
    need(isinstance(parsed, dict) and parsed, "empty evidence inventory")
    for k, v in parsed.items():
        need(path_ok(k) and isinstance(v, dict) and set(v) == {"sha256", "size"} and
             valid_sha(v["sha256"]) and type(v["size"]) is int and 0 <= v["size"] <= MAX_ENTRY,
             "invalid evidence inventory row")
    return parsed


def read_v5_evidence(raw, expected_sha, abi):
    need(valid_sha(expected_sha) and digest(raw) == expected_sha, "V5 artifact SHA mismatch")
    evidence = read_entries(raw)
    required = {
        "scope": "ORIGINAL_SOURCE_DIAGNOSTIC_ONLY", "release_admitted": "false",
        "abi": abi, "source": ORT_COMMIT, "vcpkg_tool": VCPKG_COMMIT,
        "registry": REGISTRY, "ndk": NDK_VERSION, "wrapper": V5_WRAPPER, "run": str(V5_RUN),
    }
    must = ("provenance.txt", "build-outcome.txt", "owned-aar-entry-inventory.json",
            "owned-java-entry-inventory.json", "local-release-aar-sha256.txt")
    need(set(must) <= set(evidence), "missing V5 metadata")
    try:
        provenance = {}
        for line in evidence["provenance.txt"].decode("utf-8").splitlines():
            key, sep, val = line.partition("=")
            need(bool(sep) and key not in provenance, "V5 provenance malformed")
            provenance[key] = val
        need(provenance == required and evidence["build-outcome.txt"] == b"build_outcome=success\n",
             "V5 provenance mismatch or unsuccessful build")
        sha_line = evidence["local-release-aar-sha256.txt"].decode("ascii").splitlines()
        need(len(sha_line) == 1, "invalid V5 AAR hash line")
        old_sha, sep, _ = sha_line[0].partition("  ")
        need(bool(sep) and valid_sha(old_sha), "invalid V5 AAR hash")
    except UnicodeError as e:
        raise ValueError("V5 provenance encoding") from e
    aar = read_inventory(evidence["owned-aar-entry-inventory.json"])
    java = read_inventory(evidence["owned-java-entry-inventory.json"])
    need("classes.jar" in aar, "missing V5 classes.jar inventory")
    return aar, java, old_sha


def assert_elf(raw, abi, name):
    """Basic ABI + load segment alignment only; not complete ELF/linkage verification."""
    machine = {"x86_64": 62, "arm64-v8a": 183}[abi]
    need(len(raw) >= 64, "ELF identity too short: " + name)
    ident, kind, arch, version, _, phoff, _, _, ehsize, phsize, phnum, _, _, _ = struct.unpack_from(
        "<16sHHIQQQIHHHHHH", raw)
    need(ident[:7] == b"\x7fELF\x02\x01\x01" and kind == 3 and arch == machine and version == 1
         and ehsize == 64 and phsize == 56 and 0 < phnum <= 512 and phoff >= 64 and
         phoff + phsize * phnum <= len(raw), "ELF identity mismatch: " + name)
    loads = 0
    for i in range(phnum):
        typ, _, offset, va, _, filesz, memsz, alignment = struct.unpack_from(
            "<IIQQQQQQ", raw, phoff + phsize * i)
        if typ != 1:
            continue
        loads += 1
        need(filesz <= memsz and offset + filesz <= len(raw), "ELF segment bounds: " + name)
        need(alignment >= 16384 and not alignment & (alignment - 1) and
             offset % alignment == va % alignment, "ELF 16 KiB LOAD alignment mismatch: " + name)
    need(loads > 0, "ELF contains no LOAD segment: " + name)


def split_inputs(entries, abi, prefab_allowlist):
    expected = {f"jni/{abi}/{n}" for n in NAMES}
    actual = {n for n in entries if n.startswith("jni/")}
    need(actual == expected, f"JNI inventory mismatch ({abi})")
    common, native, prefab_used = {}, {}, set()
    for n, data in entries.items():
        if n in expected:
            assert_elf(data, abi, n)
            native[n] = data
            continue
        match = PREFAB_ABI.fullmatch(n)
        if n.startswith("prefab/") and (match or "libs" in n.split("/")):
            need(match is not None and match.group(2) == abi, "prefab ABI path mismatch: " + n)
            need(n in prefab_allowlist, "prefab ABI entry not allowlisted: " + n)
            # Never assume arbitrary files inside ABI-dependent prefab directories are safe.
            need(match.group(3) == "abi.json" or match.group(3).endswith((".so", ".a")),
                 "unsupported prefab ABI entry: " + n)
            if n.endswith(".so"):
                assert_elf(data, abi, n)
            if n.endswith(".a"):
                need(data.startswith(b"!<arch>\n"), "prefab static library signature mismatch")
            native[n] = data
            prefab_used.add(n)
            continue
        need(not n.endswith((".so", ".a", ".dll", ".dylib")) and
             not n.lower().startswith("jni/"), "unexpected native AAR entry: " + n)
        common[n] = data
    return common, native, prefab_used


def verify_input(abi, raw, meta, meta_sha, prefab_allowlist):
    expected, expected_java, old_sha = read_v5_evidence(meta, meta_sha, abi)
    entries = read_entries(raw)
    no_signatures(entries)
    need("classes.jar" in entries and "AndroidManifest.xml" in entries, "missing required AAR entries")
    observed = inventory(entries)
    # ZIP timestamps and compression may differ; permit classes.jar raw digest/size
    # differences only after independently verifying *every* nested entry.
    need({k: v for k, v in observed.items() if k != "classes.jar"} ==
         {k: v for k, v in expected.items() if k != "classes.jar"},
         "V5 AAR entry inventory mismatch (" + abi + ")")
    jar = read_entries(entries["classes.jar"])
    no_signatures(jar)
    need(inventory(jar) == expected_java, "V5 Java entry inventory mismatch (" + abi + ")")
    need(any(n.endswith(".class") for n in jar), "classes.jar contains no classes")
    common, native, prefab_used = split_inputs(entries, abi, prefab_allowlist)
    common.pop("classes.jar")
    return common, native, jar, prefab_used, {
        "v5_artifact_sha256": meta_sha,
        "v5_raw_aar_sha256": old_sha,
        "input_aar_sha256": digest(raw),
        "raw_aar_matches_v5": digest(raw) == old_sha,
        "input_classes_jar_sha256": observed["classes.jar"]["sha256"],
        "raw_classes_jar_matches_v5": observed["classes.jar"] == expected["classes.jar"],
        "normalized_java_entry_count": len(jar),
        "native_entry_inventory": inventory(native),
    }


def inspect_pair(arm64_aar, x86_64_aar, arm64_evidence, x86_64_evidence,
                 arm64_evidence_sha256, x86_64_evidence_sha256, prefab_allowlist):
    need(isinstance(prefab_allowlist, set) and all(
        path_ok(n) and (m := PREFAB_ABI.fullmatch(n)) and m.group(2) in ABIS
        for n in prefab_allowlist), "invalid prefab allowlist")
    arm = verify_input(ABIS[0], arm64_aar, arm64_evidence, arm64_evidence_sha256, prefab_allowlist)
    x86 = verify_input(ABIS[1], x86_64_aar, x86_64_evidence, x86_64_evidence_sha256, prefab_allowlist)
    ac, an, aj, ap, ai = arm
    xc, xn, xj, xp, xi = x86
    need(set(ac) == set(xc), "common AAR entry names differ")
    for name in ac:
        need(ac[name] == xc[name], "common AAR entry differs: " + name)
    need(aj == xj, "Java entries differ across ABIs")
    need(ap | xp == prefab_allowlist, "unused prefab allowlist entries")
    need(not (set(ac) & (set(an) | set(xn))) and not (set(an) & set(xn)), "merge entry collision")
    common = dict(ac)
    common["classes.jar"] = canonical_zip(aj)
    merged = {**common, **an, **xn}
    need(len(merged) <= MAX_ENTRIES and sum(map(len, merged.values())) <= MAX_EXPANDED,
         "merged AAR size limit")
    # In-memory hypothetical hash only. No file is created or returned, and no
    # artifact is uploaded. ZIP_STORED and a fixed timestamp avoid compressor/
    # timestamp differences when evaluating deterministic packaging candidates.
    hypothetical = canonical_zip(merged)
    return {
        "schema": 1,
        "scope": "OWNED_SOURCE_AAR_MERGE_DIAGNOSTIC_ONLY",
        "release_admitted": False,
        "binary_retained": False,
        "v5_run": V5_RUN,
        "v5_wrapper": V5_WRAPPER,
        "ort_source_commit": ORT_COMMIT,
        "prefab_allowlist": sorted(prefab_allowlist),
        "canonical_archive_method": "sorted unsigned entries; fixed DOS timestamp; UNIX mode 100644; ZIP_STORED; classes.jar normalized identically",
        "hypothetical_canonical_aar_sha256": digest(hypothetical),
        "hypothetical_canonical_aar_size": len(hypothetical),
        "merged_entry_inventory": inventory(merged),
        "canonical_java_entry_inventory": inventory(aj),
        "inputs": {ABIS[0]: ai, ABIS[1]: xi},
        "limitations": [
            "No binary emitted; no distribution admission or signing.",
            "Original publisher binary equivalence not implied.",
            "Metadata match is not independent legal or source attestation.",
            "Only exact common entries and approved-name candidate ABI paths were merged; POM and dependency review remain separate.",
            "Basic ELF identity and LOAD alignment are not APK or Android runtime qualification.",
        ],
    }


def bounded_file(path):
    # Read exactly once from a regular nonsymlink final entry, with an explicit bound.
    flags = os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0)
    fd = os.open(path, flags)
    with os.fdopen(fd, "rb") as f:
        st = os.fstat(f.fileno())
        need(stat.S_ISREG(st.st_mode) and 0 < st.st_size <= MAX_ZIP, "nonregular or oversized input")
        raw = f.read(MAX_ZIP + 1)
        need(len(raw) == st.st_size and len(raw) <= MAX_ZIP, "input changed or exceeds size limit")
        return raw


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for prefix in ("arm64", "x86-64"):
        parser.add_argument(f"--{prefix}-aar", required=True, type=pathlib.Path)
        parser.add_argument(f"--{prefix}-evidence", required=True, type=pathlib.Path)
        parser.add_argument(f"--{prefix}-evidence-sha256", required=True)
    parser.add_argument("--prefab-entry", action="append", default=[],
                        help="Explicit, reviewed-candidate ABI-specific prefab entry; no wildcard")
    a = parser.parse_args()
    need(len(set(a.prefab_entry)) == len(a.prefab_entry), "duplicate prefab allowlist entry")
    report = inspect_pair(bounded_file(a.arm64_aar), bounded_file(a.x86_64_aar),
                          bounded_file(a.arm64_evidence), bounded_file(a.x86_64_evidence),
                          a.arm64_evidence_sha256, a.x86_64_evidence_sha256, set(a.prefab_entry))
    print(json.dumps(report, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
