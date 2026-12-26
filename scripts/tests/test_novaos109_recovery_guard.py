import copy
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import novaos109_recovery_guard as g


class RecoveryGuard(unittest.TestCase):
    def setUp(self):
        sha = "a" * 40
        self.env = {"GITHUB_SHA":sha,"GITHUB_WORKFLOW_SHA":sha,"GITHUB_ACTIONS":"true",
          "RUNNER_ENVIRONMENT":"github-hosted","GITHUB_REPOSITORY":g.REPO,
          "GITHUB_REPOSITORY_ID":str(g.REPO_ID),"GITHUB_ACTOR_ID":str(g.OWNER),
          "GITHUB_EVENT_NAME":"push","GITHUB_REF":g.BRANCH,
          "GITHUB_WORKFLOW_REF":f"{g.REPO}/{g.WORKFLOW}@{g.BRANCH}","GITHUB_JOB":"shard",
          "GITHUB_RUN_ATTEMPT":"1","NOVAOS_SECURITY_SHARD":"2","NOVAOS99_ORIGIN_RECEIPTS":"true",
          "GITHUB_RUN_ID":"123456789"}
        self.event={"created":True,"deleted":False,"forced":False,"before":"0"*40,
          "after":sha,"ref":g.BRANCH,"sender":{"id":g.OWNER},
          "repository":{"id":g.REPO_ID,"full_name":g.REPO}}

    def test_one_time_owner_execution(self):
        self.assertEqual(g.identity(self.env,self.event),{"controller_sha":"a"*40,"run_id":123456789,
          "attempt":1,"origin_run_id":g.ORIGIN,"decision":"SHARD_ONLY_NOT_CERTIFICATION"})

    def test_wrong_identity_never_admitted(self):
        for k,v in {"GITHUB_ACTOR_ID":"1","GITHUB_RUN_ID":str(g.ORIGIN),"GITHUB_REF":"refs/heads/main",
          "GITHUB_WORKFLOW_SHA":"b"*40,"GITHUB_JOB":"aggregate","NOVAOS_SECURITY_SHARD":"3",
          "GITHUB_RUN_ATTEMPT":"2","GITHUB_WORKFLOW_REF":"different"}.items():
            with self.subTest(k=k),self.assertRaises(ValueError):
                g.identity(dict(self.env,**{k:v}),self.event)
        for k,v in {"created":False,"forced":True,"deleted":True,"before":"b"*40,"sender":{"id":1}}.items():
            with self.subTest(k=k),self.assertRaises(ValueError):
                g.identity(self.env,dict(self.event,**{k:v}))

    def test_exact_input_mutation_rejected(self):
        exe=g.identity(self.env,self.event)
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            mapping={g.STAGE/"plan.json":"PLAN",Path("app/build/outputs/apk/debug/app-debug.apk"):"APK",
              Path("app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"):"TEST",
              Path("app/build/full99/toolchain.json"):"TOOLCHAIN",g.MODEL_CACHE:"OCR_MODEL"}
            pins={}
            for path,name in mapping.items():
                full=root/path; full.parent.mkdir(parents=True,exist_ok=True);full.write_bytes(name.encode())
                pins[name]=hashlib.sha256(name.encode()).hexdigest()
            pins["OCR_BYTES"]=len(b"OCR_MODEL")
            (root/g.ADMISSION).write_text(json.dumps({"recovery":exe,"origin_plan_sha256":pins["PLAN"],
                "validated_original_shards":[1,3,4,5,6,7,8]}))
            with patch.multiple(g,**pins):
                g.admit_inputs(root,exe)
                for path,name in mapping.items():
                    full=root/path;full.write_bytes(b"wrong")
                    with self.subTest(path=path),self.assertRaises(ValueError):g.admit_inputs(root,exe)
                    full.write_bytes(name.encode())
                with self.assertRaises(ValueError):g.admit_inputs(root,dict(exe,run_id=2))

    def test_fixture_evidence_is_frozen_and_rejects_symlink(self):
        with tempfile.TemporaryDirectory() as tmp:
            frozen=Path(tmp)/"frozen"
            frozen.mkdir()
            expected=frozen/"app/build/hidden-vpn1762"
            self.assertEqual(g.fixture_evidence_path(frozen),expected)
            expected.parent.mkdir(parents=True)
            expected.symlink_to(Path(tmp)/"elsewhere",target_is_directory=True)
            with self.assertRaises(ValueError):g.fixture_evidence_path(frozen)


if __name__=="__main__":unittest.main()
