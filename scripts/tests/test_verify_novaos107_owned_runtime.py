"""Synthetic merge/activation negatives; never download or build actual native code."""
import copy
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/"scripts"))
sys.path.insert(0,str(ROOT/"diagnostics/novaos107/owned-aar-review"))
import verify_novaos107_owned_runtime as runtime
import test_owned_aar_inventory as fixture

class RuntimeFixtures(unittest.TestCase):
    def setUp(self):
        tmp=tempfile.TemporaryDirectory(); self.addCleanup(tmp.cleanup)
        self.base=Path(tmp.name)
        self.evidence=self.base/"evidence"; self.evidence.mkdir()
        self.work=self.base/"work"; self.work.mkdir()
        self.output=self.base/"synthetic.aar"
        self.aar={abi:fixture.local_aar(abi) for abi in runtime.owned.ABIS}
        self.v5raw={abi:fixture.evidence(abi,self.aar[abi]) for abi in runtime.owned.ABIS}
        self.v5={abi:{"id":i+1,"sha256":fixture.sha(self.v5raw[abi])} for i,abi in enumerate(runtime.owned.ABIS)}
        for abi in runtime.owned.ABIS:
            (self.evidence/f"{abi}-v5.zip").write_bytes(self.v5raw[abi])
            (self.work/f"{abi}.aar").write_bytes(self.aar[abi])
        self.report=runtime.owned.inspect_pair(self.aar["arm64-v8a"],self.aar["x86_64"],
            self.v5raw["arm64-v8a"],self.v5raw["x86_64"],
            self.v5["arm64-v8a"]["sha256"],self.v5["x86_64"]["sha256"],set())
        self.rep={abi:{"abi":abi,"verified_input":self.report["inputs"][abi],
                       "evidence_checks":{k:{"current_sha256":"1"*64,"v5_sha256":"1"*64,"exact":True} for k in runtime.CHECKS}}
                  for abi in runtime.owned.ABIS}
        self.p={"aar_sha256":self.report["hypothetical_canonical_aar_sha256"],
                "aar_size":self.report["hypothetical_canonical_aar_size"],
                "canonical_classes_jar":self.report["merged_entry_inventory"]["classes.jar"],
                "native_sha256":{n.removeprefix("jni/"):r["sha256"] for n,r in self.report["merged_entry_inventory"].items() if n.startswith("jni/")}}
        self.write_v6()
        self.addCleanup(patch.stopall)
        patch.object(runtime,"V5",self.v5).start()
        patch.object(runtime,"AAR_SHA256",self.p["aar_sha256"]).start()
        patch.object(runtime,"NATIVE_PINS",self.p["native_sha256"]).start()

    def write_v6(self):
        raw=json.dumps(self.report).encode()
        prov=f"scope=OWNED_RUNTIME_SOURCE_REPEAT_DIAGNOSTIC_ONLY\nrelease_admitted=false\nrun={runtime.V6_RUN}\nwrapper={runtime.V6_WRAPPER}\nbase={runtime.V6_BASE}\nV5_run={runtime.owned.V5_RUN}\n".encode()
        z=fixture.archive({"provenance.txt":prov,"owned-aar-merge-report.json":raw,
            **{f"{abi}-repeat-comparison.json":json.dumps(rep).encode() for abi,rep in self.rep.items()}})
        (self.evidence/"v6.zip").write_bytes(z)
        self.p.update(v6_merge_report_sha256=fixture.sha(raw),v6_artifact_sha256=fixture.sha(z))

    def test_actual_pending_gate_even_with_no_record(self):
        manifest=self.base/"docs/novaos107/photo-model-release-admission.json"; manifest.parent.mkdir(parents=True)
        manifest.write_text('{"schema":1,"status":"pending","approval":null}')
        with patch.object(runtime,"ROOT",self.base):
            with self.assertRaisesRegex(ValueError,"distribution admission is not approved"):
                runtime.gate()

    def test_v6_candidate_identity_is_exact_and_remains_pending(self):
        candidate=json.loads((ROOT/"docs/novaos107/owned-runtime-production-pins.template.json").read_text())
        self.assertEqual(candidate["status"],"pending")
        self.assertFalse((ROOT/"docs/novaos107/owned-runtime-production-pins.json").exists())
        self.assertTrue(hasattr(runtime,"verify_v6_identity"),"Missing exact V6 evidence identity gate")
        runtime.verify_v6_identity(candidate)
        for name,value in (("v6_artifact_id",123),("v6_artifact_sha256","a"*64),
                           ("v6_merge_report_sha256","b"*64),("aar_size",1),("aar_sha256","c"*64),
                           ("native_sha256",{}),("canonical_classes_jar",{})):
            modified=copy.deepcopy(candidate); modified[name]=value
            with self.assertRaisesRegex(ValueError,"V6 exact diagnostic identity"):
                runtime.verify_v6_identity(modified)

    def test_synthetic_approved_does_not_relabel_publisher(self):
        # Only in-memory synthetic gate override; canonical repo approval is untouched.
        manifest=self.base/"docs/novaos107/photo-model-release-admission.json"; manifest.parent.mkdir(parents=True)
        manifest.write_text('{"runtime":{}}')
        with patch.object(runtime,"ROOT",self.base),patch.object(runtime,"admission_pins",lambda _: {}):
            with self.assertRaisesRegex(ValueError,"has not selected"):
                runtime.gate()

    def test_synthetic_exact_local_merge(self):
        runtime.emit(self.p,self.evidence,self.work,self.output)
        self.assertEqual(fixture.sha(self.output.read_bytes()),self.p["aar_sha256"])
        self.assertEqual(self.output.stat().st_mode & 0o777,0o600)

    def test_synthetic_changed_runtime_refused(self):
        (self.work/"arm64-v8a.aar").write_bytes(fixture.local_aar("arm64-v8a",common=b"changed"))
        with self.assertRaisesRegex(ValueError,"V5 AAR entry inventory mismatch"):
            runtime.emit(self.p,self.evidence,self.work,self.output)
        self.assertFalse(self.output.exists())

    def test_synthetic_wrong_v6_artifact_refused(self):
        self.p["v6_artifact_sha256"]="0"*64
        with self.assertRaisesRegex(ValueError,"V6 artifact SHA mismatch"):
            runtime.emit(self.p,self.evidence,self.work,self.output)
        self.assertFalse(self.output.exists())

    def test_synthetic_v6_evidence_false_refused(self):
        self.rep["arm64-v8a"]["evidence_checks"]["vcpkg-status.txt"]["exact"]=False
        self.write_v6()
        with self.assertRaisesRegex(ValueError,"source/linker/tool evidence mismatch"):
            runtime.emit(self.p,self.evidence,self.work,self.output)
        self.assertFalse(self.output.exists())

    def test_synthetic_wrong_merged_pin_refused(self):
        self.p["aar_sha256"]="0"*64
        with self.assertRaisesRegex(ValueError,"prospective merged AAR"):
            runtime.emit(self.p,self.evidence,self.work,self.output)
        self.assertFalse(self.output.exists())

    def test_synthetic_wrong_canonical_classes_jar_refused(self):
        self.p["canonical_classes_jar"]={"sha256":"0"*64,"size":1}
        with self.assertRaisesRegex(ValueError,"V6 canonical classes.jar mismatch"):
            runtime.emit(self.p,self.evidence,self.work,self.output)
        self.assertFalse(self.output.exists())

    def test_synthetic_no_overwrite(self):
        self.output.write_bytes(b"existing")
        with self.assertRaises(FileExistsError):
            runtime.emit(self.p,self.evidence,self.work,self.output)
        self.assertEqual(self.output.read_bytes(),b"existing")

if __name__=="__main__":
    unittest.main()
