import hashlib
import io
import json
import struct
import unittest
import zipfile

import owned_aar_inventory as merge


def archive(entries, timestamp=(2024, 1, 1, 0, 0, 0), compression=zipfile.ZIP_DEFLATED):
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w") as z:
        for name, data in entries.items() if isinstance(entries, dict) else entries:
            info = zipfile.ZipInfo(name, timestamp)
            info.compress_type = compression
            z.writestr(info, data)
    return out.getvalue()


def elf(abi, alignment=16384):
    machine = {"x86_64": 62, "arm64-v8a": 183}[abi]
    ident = b"\x7fELF" + bytes([2, 1, 1]) + bytes(9)
    header = struct.pack("<16sHHIQQQIHHHHHH", ident, 3, machine, 1, 0, 64, 0, 0,
                         64, 56, 1, 0, 0, 0)
    program = struct.pack("<IIQQQQQQ", 1, 5, 0, 0, 0, 120, 120, alignment)
    return header + program


def sha(raw):
    return hashlib.sha256(raw).hexdigest()


def inventory(raw):
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        return {info.filename: {"sha256": sha(z.read(info)), "size": info.file_size}
                for info in z.infolist() if not info.is_dir()}


def local_aar(abi, common=b"manifest", classes=None, extra=None, timestamp=(2024, 1, 1, 0, 0, 0),
              native_abi=None, alignment=16384):
    classes = classes if classes is not None else {"ai/onnxruntime/OrtEnvironment.class": b"fixture bytecode"}
    entries = {
        "AndroidManifest.xml": common,
        "classes.jar": archive(classes, timestamp=timestamp),
        f"jni/{abi}/libonnxruntime.so": elf(native_abi or abi, alignment),
        f"jni/{abi}/libonnxruntime4j_jni.so": elf(native_abi or abi, alignment),
        "R.txt": b""
    }
    entries.update(extra or {})
    return archive(entries, timestamp=timestamp)


def evidence(abi, aar, change=None):
    with zipfile.ZipFile(io.BytesIO(aar)) as z:
        jar = z.read("classes.jar")
    prov = {
        "scope": "ORIGINAL_SOURCE_DIAGNOSTIC_ONLY",
        "release_admitted": "false",
        "abi": abi,
        "source": merge.ORT_COMMIT,
        "vcpkg_tool": merge.VCPKG_COMMIT,
        "registry": merge.REGISTRY,
        "ndk": merge.NDK_VERSION,
        "wrapper": merge.V5_WRAPPER,
        "run": str(merge.V5_RUN),
    }
    prov.update(change or {})
    return archive({
        "provenance.txt": "".join(f"{k}={v}\n" for k, v in prov.items()).encode(),
        "build-outcome.txt": b"build_outcome=success\n",
        "owned-aar-entry-inventory.json": json.dumps(inventory(aar)).encode(),
        "owned-java-entry-inventory.json": json.dumps(inventory(jar)).encode(),
        "local-release-aar-sha256.txt": f"{sha(aar)}  fixture.aar\n".encode(),
    })


class OwnedAARFixtures(unittest.TestCase):
    def setup(self, arm=None, x86=None, arm_meta=None, x86_meta=None, prefab=None):
        arm = arm if arm is not None else local_aar("arm64-v8a")
        x86 = x86 if x86 is not None else local_aar("x86_64")
        arm_meta = arm_meta if arm_meta is not None else evidence("arm64-v8a", arm)
        x86_meta = x86_meta if x86_meta is not None else evidence("x86_64", x86)
        return merge.inspect_pair(
            arm, x86, arm_meta, x86_meta, sha(arm_meta), sha(x86_meta), prefab or set())

    def test_exact_common_entries_and_native_hashes(self):
        report = self.setup()
        self.assertEqual(report["scope"], "OWNED_SOURCE_AAR_MERGE_DIAGNOSTIC_ONLY")
        self.assertFalse(report["release_admitted"])
        self.assertFalse(report["binary_retained"])
        self.assertEqual(len(report["merged_entry_inventory"]), 7)
        self.assertEqual(report["merged_entry_inventory"]["jni/arm64-v8a/libonnxruntime.so"]["sha256"],
                         sha(elf("arm64-v8a")))

    def test_different_outer_and_jar_zip_timestamps_canonical_same(self):
        original = self.setup()
        arm = local_aar("arm64-v8a", timestamp=(2025, 1, 1, 0, 0, 0))
        x86 = local_aar("x86_64", timestamp=(2026, 1, 1, 0, 0, 0))
        rebuilt = self.setup(arm, x86,
            evidence("arm64-v8a", local_aar("arm64-v8a")),
            evidence("x86_64", local_aar("x86_64")))
        self.assertEqual(original["hypothetical_canonical_aar_sha256"], rebuilt["hypothetical_canonical_aar_sha256"])
        self.assertFalse(rebuilt["inputs"]["arm64-v8a"]["raw_aar_matches_v5"])

    def test_changed_manifest_against_reviewed_inventory_rejected(self):
        arm = local_aar("arm64-v8a", common=b"changed")
        with self.assertRaisesRegex(ValueError, "V5 AAR entry inventory mismatch"):
            self.setup(arm=arm, arm_meta=evidence("arm64-v8a", local_aar("arm64-v8a")))

    def test_common_bytes_disagree_across_abis_rejected(self):
        with self.assertRaisesRegex(ValueError, "common AAR entry differs"):
            self.setup(arm=local_aar("arm64-v8a", common=b"different"))

    def test_classes_disagree_across_abis_rejected(self):
        with self.assertRaisesRegex(ValueError, "Java entries differ"):
            self.setup(arm=local_aar("arm64-v8a", classes={"A.class": b"other"}))

    def test_java_entry_changed_against_reviewed_inventory_rejected(self):
        arm = local_aar("arm64-v8a", classes={"A.class": b"changed"})
        with self.assertRaisesRegex(ValueError, "V5 Java entry inventory mismatch"):
            self.setup(arm=arm, arm_meta=evidence("arm64-v8a", local_aar("arm64-v8a")))

    def test_unexpected_jni_library_rejected(self):
        with self.assertRaisesRegex(ValueError, "JNI inventory"):
            self.setup(arm=local_aar("arm64-v8a", extra={"jni/arm64-v8a/libsurprise.so": elf("arm64-v8a")}))

    def test_wrong_elf_machine_rejected(self):
        with self.assertRaisesRegex(ValueError, "ELF identity"):
            self.setup(arm=local_aar("arm64-v8a", native_abi="x86_64"))

    def test_4k_alignment_rejected(self):
        with self.assertRaisesRegex(ValueError, "16 KiB"):
            self.setup(arm=local_aar("arm64-v8a", alignment=4096))

    def test_prefab_explicit_allowlist_only(self):
        arm_path="prefab/modules/onnxruntime/libs/android.arm64-v8a/abi.json"
        x86_path="prefab/modules/onnxruntime/libs/android.x86_64/abi.json"
        arm=local_aar("arm64-v8a",extra={arm_path:b"arm","prefab/prefab.json":b"common"})
        x86=local_aar("x86_64",extra={x86_path:b"x86","prefab/prefab.json":b"common"})
        with self.assertRaisesRegex(ValueError, "prefab ABI entry not allowlisted"):
            self.setup(arm,x86)
        report=self.setup(arm,x86,prefab={arm_path,x86_path})
        self.assertIn(arm_path,report["merged_entry_inventory"])
        self.assertIn(x86_path,report["merged_entry_inventory"])

    def test_bad_allowlist_missing_entry_rejected(self):
        with self.assertRaisesRegex(ValueError, "unused prefab allowlist"):
            self.setup(prefab={"prefab/modules/onnxruntime/libs/android.arm64-v8a/abi.json"})

    def test_unexpected_other_abi_prefab_rejected(self):
        p="prefab/modules/onnxruntime/libs/android.x86_64/abi.json"
        with self.assertRaisesRegex(ValueError, "prefab ABI"):
            self.setup(arm=local_aar("arm64-v8a",extra={p:b"wrong"}),prefab={p})

    def test_evidence_wrong_run_rejected(self):
        arm=local_aar("arm64-v8a")
        with self.assertRaisesRegex(ValueError, "V5 provenance"):
            self.setup(arm=arm,arm_meta=evidence("arm64-v8a",arm,{"run":"wrong"}))

    def test_wrong_evidence_digest_rejected(self):
        arm=local_aar("arm64-v8a"); x86=local_aar("x86_64")
        am=evidence("arm64-v8a",arm); xm=evidence("x86_64",x86)
        with self.assertRaisesRegex(ValueError, "artifact SHA"):
            merge.inspect_pair(arm,x86,am,xm,"0"*64,sha(xm),set())

    def test_duplicate_zip_entry_rejected(self):
        with self.assertWarns(UserWarning):
            raw=archive([("same",b"a"),("same",b"b")])
        with self.assertRaisesRegex(ValueError,"duplicate ZIP path"):
            merge.read_entries(raw)

    def test_path_traversal_rejected(self):
        with self.assertRaisesRegex(ValueError,"unsafe ZIP path"):
            merge.read_entries(archive({"../escape":b"x"}))

    def test_symlink_rejected(self):
        out=io.BytesIO()
        with zipfile.ZipFile(out,"w") as z:
            info=zipfile.ZipInfo("evil"); info.create_system=3
            info.external_attr=0o120777<<16
            z.writestr(info,b"/etc/passwd")
        with self.assertRaisesRegex(ValueError,"non-regular"):
            merge.read_entries(out.getvalue())

    def test_casefold_parent_alias_rejected(self):
        with self.assertRaisesRegex(ValueError,"case-fold ZIP parent collision"):
            merge.read_entries(archive({"Parent/a":b"x","parent/b":b"y"}))

    def test_signed_jar_metadata_rejected(self):
        with self.assertRaisesRegex(ValueError,"signature metadata"):
            self.setup(arm=local_aar("arm64-v8a",classes={"A.class":b"fixture","META-INF/TEST.SF":b"invalid"}))

    def test_file_directory_collision_rejected(self):
        with self.assertRaisesRegex(ValueError,"file.directory collision"):
            merge.read_entries(archive({"a":b"x","a/b":b"y"}))


if __name__=="__main__":
    unittest.main()
