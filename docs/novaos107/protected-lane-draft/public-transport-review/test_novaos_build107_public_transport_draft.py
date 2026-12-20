import hashlib
import json
import unittest
from unittest.mock import patch

import novaos_build107_public_transport_draft as gate


def raw(value):
    return json.dumps(value, sort_keys=True).encode()


def digest(value):
    return hashlib.sha256(value).hexdigest()


class PublicTransportDraftTests(unittest.TestCase):
    def fixture(self):
        # Synthetic status record only: these tests do NOT establish model
        # admission or bypass actual canonical staging/runtime qualification.
        admission = raw({"status":"approved","approval":{"reviewer":"synthetic"}})
        scope = {"product_source":"a"*40,"product_tree":"b"*40,"sha256":"c"*64,
                 "model_admission_sha256":digest(admission),"runtime_aar_sha256":"d"*64}
        record = {"schema":1,"decision":"approved","scope":"public-ci-diagnostic-debug-inputs-only",
                  "repository":gate.REPO,"repository_id":gate.REPOSITORY_ID,"approved_by_id":gate.OWNER_ID,
                  "branch":gate.BRANCH,"product_source":scope["product_source"],
                  "product_tree":scope["product_tree"],"scope_sha256":scope["sha256"],
                  "model_admission_sha256":scope["model_admission_sha256"],
                  "runtime_aar_sha256":scope["runtime_aar_sha256"],
                  "artifact_name":gate.ARTIFACT_NAME,"retention_days":14,
                  "public_download_acknowledged":True,"production_signing_allowed":False,
                  "production_publication_allowed":False,"test_edition_delivery_allowed":False,
                  "owner_approval_receipt":"synthetic","independent_review_receipt":"synthetic"}
        return record, scope, admission

    def validate(self, record, scope, admission):
        data = raw(record)
        return gate.validate_record(data, digest(data), scope, admission)

    def test_inactive_gate_cannot_authorize(self):
        with self.assertRaisesRegex(ValueError,"unbound"):
            gate.inactive_entrypoint()
        with patch.object(gate,"REVIEW_SHA256","a"*64), patch.dict("os.environ",{},clear=True):
            with self.assertRaisesRegex(ValueError,"External owner approval"):
                gate.inactive_entrypoint()
        with patch.object(gate,"REVIEW_SHA256","a"*64), patch.dict("os.environ",{
            "NOVAOS_BUILD107_PUBLIC_INPUT_APPROVAL_SHA256":"a"*64},clear=True):
            with self.assertRaisesRegex(ValueError,"wiring not yet reviewed"):
                gate.inactive_entrypoint()

    def test_synthetic_exact_record_validates_but_never_activates(self):
        record,scope,admission=self.fixture()
        self.assertEqual(self.validate(record,scope,admission)["artifact_name"],gate.ARTIFACT_NAME)
        with self.assertRaises(ValueError):
            gate.inactive_entrypoint()

    def test_pending_actual_admission_refuses(self):
        record,scope,admission=self.fixture()
        admission=raw({"status":"pending","approval":None})
        scope["model_admission_sha256"]=record["model_admission_sha256"]=digest(admission)
        with self.assertRaisesRegex(ValueError,"remains pending"):
            self.validate(record,scope,admission)

    def test_wrong_scope_and_receipt_digest_refuse(self):
        record,scope,admission=self.fixture()
        with self.assertRaisesRegex(ValueError,"digest mismatch"):
            gate.validate_record(raw(record),"f"*64,scope,admission)
        with self.assertRaisesRegex(ValueError,"changed from"):
            self.validate(record,scope,admission+b" ")
        for k in ("product_source","product_tree","sha256","runtime_aar_sha256"):
            record,scope,admission=self.fixture()
            scope[k]="e"*len(scope[k])
            with self.subTest(field=k), self.assertRaises(ValueError):
                self.validate(record,scope,admission)

    def test_public_consent_and_production_denials_strict(self):
        for field,value in (
            ("public_download_acknowledged",False),("public_download_acknowledged",1),
            ("production_publication_allowed",True),("production_signing_allowed",True),
            ("test_edition_delivery_allowed",True),("decision","pending"),
            ("artifact_name","production.apk"),("retention_days",90),("schema",True),
            ("approved_by_id",1),("owner_approval_receipt",""),("independent_review_receipt","")):
            record,scope,admission=self.fixture()
            record[field]=value
            with self.subTest(field=field), self.assertRaises(ValueError):
                self.validate(record,scope,admission)

    def test_duplicate_and_unexpected_fields_refused(self):
        record,scope,admission=self.fixture()
        record["new_authority"]="yes"
        with self.assertRaises(ValueError):
            self.validate(record,scope,admission)
        record.pop("new_authority")
        data=raw(record).replace(b'{"',b'{"schema":1,"',1)
        with self.assertRaisesRegex(ValueError,"Duplicate"):
            gate.validate_record(data,digest(data),scope,admission)

    def event(self):
        source,tree="e"*40,"f"*40
        event={"repository":{"full_name":gate.REPO,"id":gate.REPOSITORY_ID,"private":False},
               "sender":{"id":gate.OWNER_ID},"ref":gate.BRANCH,"after":source,
               "created":False,"deleted":False,"forced":False}
        env={"GITHUB_ACTIONS":"true","RUNNER_ENVIRONMENT":"github-hosted",
             "GITHUB_REPOSITORY":gate.REPO,"GITHUB_REPOSITORY_ID":str(gate.REPOSITORY_ID),
             "GITHUB_ACTOR_ID":str(gate.OWNER_ID),"GITHUB_EVENT_NAME":"push",
             "GITHUB_REF":gate.BRANCH,"GITHUB_RUN_ATTEMPT":"1","GITHUB_SHA":source,
             "GITHUB_WORKFLOW_SHA":source,"NOVAOS_BUILD107_SOURCE":source,"NOVAOS_BUILD107_TREE":tree}
        return event,env,source,tree

    def test_only_exact_public_first_owner_preparation(self):
        gate.check_public_owner_event(*self.event())
        for field,value in (("GITHUB_ACTOR_ID","9"),("GITHUB_RUN_ATTEMPT","2"),
                            ("GITHUB_WORKFLOW_SHA","a"*40),("NOVAOS_BUILD107_TREE","a"*40),
                            ("GITHUB_EVENT_NAME","pull_request"),("GITHUB_REPOSITORY_ID","9")):
            event,env,source,tree=self.event()
            env[field]=value
            with self.subTest(field=field), self.assertRaises(ValueError):
                gate.check_public_owner_event(event,env,source,tree)
        for field in ("created","deleted","forced"):
            event,env,source,tree=self.event()
            event[field]=True
            with self.subTest(field=field), self.assertRaises(ValueError):
                gate.check_public_owner_event(event,env,source,tree)
        event,env,source,tree=self.event()
        event["repository"]["private"]=True
        with self.assertRaises(ValueError):
            gate.check_public_owner_event(event,env,source,tree)
        event,env,source,tree=self.event()
        event["sender"]["id"]=9
        with self.assertRaises(ValueError):
            gate.check_public_owner_event(event,env,source,tree)


if __name__=="__main__":
    unittest.main()
