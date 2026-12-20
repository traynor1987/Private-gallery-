"""Host-only synthetic contracts; these fixtures cannot approve distribution."""
import hashlib
import json
import os
from pathlib import Path
from zipfile import ZipFile
import tempfile
import unittest
from unittest.mock import patch

import verify_novaos107_private_owner_retention as gate
from verify_novaos107_owned_runtime import AAR_SHA256, NATIVE_PINS

SOURCE = "1"*40
PARENT = "2"*40
CERT = "3"*64
# Synthetic contents only; never a canonical or distribution-approved model.
FIXTURE_ASSETS = {"semantic-uint8.onnx": b"synthetic graph", "licenses/example.txt": b"synthetic notice"}
FIXTURE_NATIVE = {k: ("synthetic " + k).encode() for k in NATIVE_PINS}
FIXTURE_PINS = {k: (len(b), len(b), hashlib.sha256(b).hexdigest()) for k,b in FIXTURE_ASSETS.items()}
FIXTURE_NATIVE_PINS = {k: hashlib.sha256(b).hexdigest() for k,b in FIXTURE_NATIVE.items()}

class PrivateRetentionTest(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root=Path(self.temp.name)
    def record(self,admission,manifest_sha):
        return {
            "schema":1,"decision":"approved","approved_by":gate.OWNER,
            "scope":gate.SCOPE,"package":gate.PACKAGE,"version_code":107,
            "model_admission_sha256":manifest_sha,
            "candidate_source_commit":admission["approval"]["source_commit"],
            "reviewer":"synthetic reviewer","review_receipt":"synthetic receipt",
        }
    def fake_environment(self,private=True,actor=gate.OWNER):
        event_path=self.root/"event.json"
        event_path.write_text(json.dumps({
            "ref":gate.BRANCH,"after":SOURCE,"before":PARENT,
            "created":False,"deleted":False,"forced":False,
            "repository":{"full_name":gate.REPO,"private":private},
            "sender":{"login":actor},
        }))
        return {
            "GITHUB_REPOSITORY":gate.REPO,"RUNNER_ENVIRONMENT":"github-hosted",
            "GITHUB_ACTOR":actor,"GITHUB_TRIGGERING_ACTOR":actor,
            "GITHUB_EVENT_NAME":"push","GITHUB_RUN_ATTEMPT":"1",
            "GITHUB_REF":gate.BRANCH,"GITHUB_SHA":SOURCE,"GITHUB_EVENT_PATH":str(event_path),
            "ANDROID_HOME":str(self.root/"sdk"),"RUNNER_TEMP":str(self.root),
        }
    def test_pending_admission_refused_before_delivery_record(self):
        admission=self.root/"admission.json"
        admission.write_text('{"schema":1,"status":"pending","approval":null}')
        with patch.dict(os.environ,self.fake_environment(),clear=True), \
             patch.object(gate,"run_tool",side_effect=[SOURCE+" "+PARENT,""]), \
             patch.object(gate,"tracked_file",return_value=admission) as tracked:
            with self.assertRaisesRegex(ValueError,"distribution admission is not approved"):
                gate.verify_approval(self.root,PARENT,"4"*64)
            tracked.assert_called_once_with(self.root,gate.ADMISSION_PATH)

    def test_private_owner_event_required_before_admission(self):
        for private,actor in ((False,gate.OWNER),(True,"not-owner")):
            with patch.dict(os.environ,self.fake_environment(private,actor),clear=True), \
                 patch.object(gate,"admission_pins") as admission:
                with self.assertRaises(ValueError):
                    gate.verify_approval(self.root,PARENT,"4"*64)
                admission.assert_not_called()

    def test_disabled_digest_refused(self):
        with patch.dict(os.environ,self.fake_environment(),clear=True), \
             patch.object(gate,"admission_pins") as admission:
            with self.assertRaisesRegex(ValueError,"review digest missing"):
                gate.verify_approval(self.root,PARENT,"disabled")
            admission.assert_not_called()

    def test_replayed_owner_event_refused(self):
        env=self.fake_environment()
        env["GITHUB_RUN_ATTEMPT"]="2"
        with patch.dict(os.environ,env,clear=True),patch.object(gate,"run_tool") as tool:
            with self.assertRaisesRegex(ValueError,"fresh owner push"):
                gate.verify_approval(self.root,PARENT,"4"*64)
            tool.assert_not_called()

    def test_owned_runtime_pending_refuses_delivery_record(self):
        admission=self.root/"admission.json"
        admission.write_text('{"schema":1}')
        with patch.dict(os.environ,self.fake_environment(),clear=True), \
             patch.object(gate,"run_tool",side_effect=[SOURCE+" "+PARENT,""]), \
             patch.object(gate,"tracked_file",return_value=admission) as tracked, \
             patch.object(gate,"admission_pins"), \
             patch.object(gate,"owned_runtime_gate",create=True,side_effect=ValueError("owned runtime pending")):
            with self.assertRaisesRegex(ValueError,"owned runtime pending"):
                gate.verify_approval(self.root,PARENT,"4"*64)
            tracked.assert_called_once_with(self.root,gate.ADMISSION_PATH)

    def test_record_exact_digest_and_scope(self):
        # Explicitly mock the admission check only for this synthetic fixture;
        # pending admission rejection above exercises the real production guard.
        admission_file=self.root/"admission.json"
        admission={"approval":{"source_commit":SOURCE}}
        admission_file.write_text(json.dumps(admission))
        record_file=self.root/"record.json"
        record=self.record(admission,gate.digest(admission_file))
        record_file.write_text(json.dumps(record))
        with patch.dict(os.environ,self.fake_environment(),clear=True), \
             patch.object(gate,"run_tool",side_effect=[SOURCE+" "+PARENT,""]*2), \
             patch.object(gate,"admission_pins",return_value=FIXTURE_PINS) as admission_check, \
             patch.object(gate,"owned_runtime_gate",create=True), \
             patch.object(gate,"tracked_file",side_effect=[admission_file,record_file]*2):
            self.assertEqual(gate.verify_approval(self.root,PARENT,gate.digest(record_file)),(SOURCE,record,FIXTURE_PINS))
            with self.assertRaisesRegex(ValueError,"review digest mismatch"):
                gate.verify_approval(self.root,PARENT,"4"*64)
            self.assertEqual(admission_check.call_count,2)
        wrong=dict(record,scope="public")
        with self.assertRaisesRegex(ValueError,"scope mismatch"):
            gate.verify_record(wrong,admission,gate.digest(admission_file))
        wrong=dict(record,review_receipt="")
        with self.assertRaisesRegex(ValueError,"Missing independent delivery"):
            gate.verify_record(wrong,admission,gate.digest(admission_file))

    def fixture_journey(self):
        result=self.root/"nova107-private-journey.fixture"
        installer=result/"installer"; installer.mkdir(parents=True)
        journey=result/"journey"; journey.mkdir()
        apk=installer/gate.INSTALLER_NAME
        with ZipFile(apk,"w") as archive:
            for k,b in FIXTURE_ASSETS.items(): archive.writestr("assets/photointelligence/"+k,b)
            for k,b in FIXTURE_NATIVE.items(): archive.writestr("lib/"+k,b)
        tests=installer/"instrumentation.apk"; tests.write_bytes(b"synthetic tests")
        apk_sha=gate.digest(apk); tests_sha=gate.digest(tests)
        (installer/"source-sha.txt").write_text(SOURCE+"\n")
        (installer/"SHA256SUMS").write_text(f"{apk_sha}  {gate.INSTALLER_NAME}\n{tests_sha}  instrumentation.apk\n")
        receipt={"source_sha":SOURCE,"apk_sha256":apk_sha,"instrumentation_sha256":tests_sha,
                 "test_signer_sha256":CERT,"cases":list(gate.CASES),"decision":"PASS",
                 "scope":"Test Edition on disposable API37 only"}
        (journey/"receipt.json").write_text(json.dumps(receipt))
        packaged=json.dumps({
            "apk_sha256":apk_sha,"aar_sha256":AAR_SHA256,
            "assets":{k:{"sha256":hashlib.sha256(b).hexdigest(),"bytes":len(b)} for k,b in FIXTURE_ASSETS.items()},
            "native":{k:{"sha256":hashlib.sha256(b).hexdigest(),"bytes":len(b)} for k,b in FIXTURE_NATIVE.items()},
        })
        (journey/"packaged-models.json").write_text(packaged)
        (installer/"packaged-models.json").write_text(packaged)
        (journey/"installer-manifest.xml").write_text("fixture")
        for i,case in enumerate(gate.CASES,1):
            klass,method=case.split("#")
            fields=f"INSTRUMENTATION_STATUS: class={klass}\nINSTRUMENTATION_STATUS: test={method}\n"
            (journey/f"case-{i}.txt").write_text(fields+"INSTRUMENTATION_STATUS_CODE: 1\n"+fields+
                "INSTRUMENTATION_STATUS_CODE: 0\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n")
        return result,apk,receipt

    def assert_stage(self,result,output):
        with patch.dict(os.environ,self.fake_environment(),clear=True), \
             patch.object(gate,"run_tool",return_value=f"Number of signers: 1\nSigner #1 certificate SHA-256 digest: {CERT}\n"), \
             patch.object(gate,"check"), patch.object(gate,"NATIVE_PINS",FIXTURE_NATIVE_PINS):
            return gate.stage_owner(result,output,self.root,SOURCE,PARENT,"4"*64,FIXTURE_PINS)

    def test_exact_passing_journey_owner_only_copy(self):
        result,apk,receipt=self.fixture_journey()
        output=self.root/"owner"
        self.assertEqual(self.assert_stage(result,output),receipt["apk_sha256"])
        self.assertEqual(set(p.name for p in output.iterdir()),{gate.INSTALLER_NAME,"SHA256SUMS","delivery-receipt.json"})
        self.assertEqual((output/gate.INSTALLER_NAME).read_bytes(),apk.read_bytes())
        self.assertEqual(json.loads((output/"delivery-receipt.json").read_text())["complete_journey"],receipt)

    def test_failed_journey_cannot_create_owner_output(self):
        result,apk,receipt=self.fixture_journey()
        output=self.root/"owner"
        receipt["decision"]="FAIL"
        (result/"journey"/"receipt.json").write_text(json.dumps(receipt))
        with self.assertRaisesRegex(ValueError,"passing pair"):
            self.assert_stage(result,output)
        self.assertFalse(output.exists())

    def test_modified_apk_cannot_create_owner_output(self):
        result,apk,_=self.fixture_journey()
        output=self.root/"owner"
        apk.write_bytes(b"tampered")
        with self.assertRaisesRegex(ValueError,"SHA256SUMS mismatch"):
            self.assert_stage(result,output)
        self.assertFalse(output.exists())

    def test_wrong_runtime_receipt_refused(self):
        result,apk,_=self.fixture_journey()
        receipt_path=result/"journey"/"packaged-models.json"
        receipt=json.loads(receipt_path.read_text()); receipt["aar_sha256"]="0"*64
        receipt_path.write_text(json.dumps(receipt))
        output=self.root/"owner"
        with self.assertRaisesRegex(ValueError,"owned-runtime package receipt"):
            self.assert_stage(result,output)
        self.assertFalse(output.exists())

    def test_missing_model_receipt_refused_even_with_valid_apk_digest(self):
        result,apk,_=self.fixture_journey()
        receipt_path=result/"journey"/"packaged-models.json"
        receipt=json.loads(receipt_path.read_text())
        receipt["assets"].pop("licenses/example.txt")
        receipt_path.write_text(json.dumps(receipt))
        output=self.root/"owner"
        with self.assertRaisesRegex(ValueError,"Shared package receipt or APK changed"):
            self.assert_stage(result,output)
        self.assertFalse(output.exists())

    def test_builder_and_journey_package_receipts_must_match(self):
        result,apk,_=self.fixture_journey()
        receipt_path=result/"installer"/"packaged-models.json"
        receipt=json.loads(receipt_path.read_text())
        receipt["assets"]["semantic-uint8.onnx"]["bytes"]+=1
        receipt_path.write_text(json.dumps(receipt))
        output=self.root/"owner"
        with self.assertRaisesRegex(ValueError,"Builder and journey package receipts differ"):
            self.assert_stage(result,output)
        self.assertFalse(output.exists())

    def test_unadmitted_asset_refused_even_if_all_apk_hashes_and_receipts_updated(self):
        result,apk,receipt=self.fixture_journey()
        with ZipFile(apk,"a") as archive:
            archive.writestr("assets/photointelligence/unapproved.txt",b"unexpected")
        changed=gate.digest(apk)
        tests_sha=receipt["instrumentation_sha256"]
        receipt["apk_sha256"]=changed
        (result/"journey"/"receipt.json").write_text(json.dumps(receipt))
        (result/"installer"/"SHA256SUMS").write_text(f"{changed}  {gate.INSTALLER_NAME}\n{tests_sha}  instrumentation.apk\n")
        for folder in ("installer","journey"):
            path=result/folder/"packaged-models.json"
            packaged=json.loads(path.read_text())
            packaged["apk_sha256"]=changed
            path.write_text(json.dumps(packaged))
        output=self.root/"owner"
        with self.assertRaisesRegex(ValueError,"Staged APK photo asset inventory differs"):
            self.assert_stage(result,output)
        self.assertFalse(output.exists())

    def test_missing_actual_case_cannot_create_owner_output(self):
        result,apk,_=self.fixture_journey()
        output=self.root/"owner"
        (result/"journey"/"case-2.txt").unlink()
        with self.assertRaisesRegex(ValueError,"Missing or symlinked receipt"):
            self.assert_stage(result,output)
        self.assertFalse(output.exists())

if __name__=="__main__":
    unittest.main()
