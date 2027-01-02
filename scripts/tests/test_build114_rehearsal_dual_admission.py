import json,unittest
from copy import deepcopy
from hashlib import sha256
from unittest.mock import Mock,patch
import novaos_build114_dual_admission as a
from novaos_build114_dual_admission import *
class DualAdmission(unittest.TestCase):
    def setUp(self):
        self.p={"run":101,"workflow":102,"job":103,"source":"a"*40,"tree":"b"*40,"parent":FORMAL_PARENT,
            "artifact":104,"archive_size":5000,"archive_sha256":"a"*64,"receipt_sha256":"b"*64,
            "toolchain_sha256":"c"*64,"recovery_plan_sha256":"d"*64,
            "recovery":{"status":"INDEPENDENTLY_REVIEWED_RECOVERY_EVIDENCE",
                "run":RECOVERY_RUN,"source":RECOVERY_SOURCE,"tree":RECOVERY_TREE,"workflow":RECOVERY_WORKFLOW,"job":RECOVERY_JOB,
                "shared":{"artifact_id":105,"size":1000,"sha256":"e"*64},"shard":{"artifact_id":106,"size":2000,"sha256":"f"*64},
                "review_sha256":"1"*64}}
        rows=[]
        for n,(count,job) in SEVEN.items():
            attempt,aid,digest=SHARDS[n]
            rows.append({"shard":n,"attempt":attempt,"job_id":job,"artifact_id":aid,"sha256":digest,"android_cases":count})
        self.r={"schema":1,"decision":"DUAL_PROVENANCE_CERTIFICATION_PROOF_NOT_RELEASE_AUTHORIZATION",
            "product_source":CANDIDATE,"product_tree":CANDIDATE_TREE,"original_plan_sha256":PLAN_SHA256,
            "recovery_plan_sha256":self.p["recovery_plan_sha256"],"original_debug_app_sha256":ORIGINAL_APP,
            "original_test_sha256":ORIGINAL_TEST,"recovery_debug_app_sha256":"2"*64,"recovery_test_sha256":"3"*64,
            "invariant_pins":{**FIXED,"toolchain_sha256":self.p["toolchain_sha256"]},"recovery":deepcopy(self.p["recovery"]),
            "app_members":100,"historical":{"scope":"HISTORICAL_ONLY_NOT_CERTIFICATION","run":ORIGINAL_RUN,
                "record_sha256":ORIGINAL_RECORD,"plan_sha256":PLAN_SHA256,"retained":rows,
                "android_cases":1547,"jvm_cases":1404,"missing_shard":4,"missing_android_cases":196},
            "combined":{"scope":"DUAL_PROVENANCE_LOCAL_PROOF_NOT_AUTHORITY","original_run":ORIGINAL_RUN,
                "recovery_run":RECOVERY_RUN,"original_source":ORIGINAL_SOURCE,"recovery_source":RECOVERY_SOURCE,
                "android_cases":1743,"jvm_cases":1404,"original_android":1547,"recovered_android":196,
                "full_fixture_checks":{"android_cases":1743,"jvm_cases":1404}}}
    def verify(self,r):
        raw=json.dumps(r).encode();p={**self.p,"receipt_sha256":sha256(raw).hexdigest()}
        return verify_proof(raw,p)
    def test_proof_shape_only(self):self.assertEqual(self.verify(self.r),self.r)
    def test_pending_cannot_admit(self):
        with self.assertRaises(ValueError):check_pins(None)
    def test_substitution_fail_closed(self):
        for section,key,value in [("historical","scope","PASS"),("historical","missing_android_cases",0),
                ("combined","original_run",RECOVERY_RUN),("combined","recovered_android",61),
                ("combined","jvm_cases",1403),("invariant_pins","model_admission_sha256","9"*64)]:
            r=deepcopy(self.r);r[section][key]=value
            with self.subTest(section=section,key=key),self.assertRaises(ValueError):self.verify(r)
        r=deepcopy(self.r);r["historical"]["retained"][0]["artifact_id"]=999
        with self.assertRaises(ValueError):self.verify(r)
        r=deepcopy(self.r);r["recovery"]["shard"]["artifact_id"]=999
        with self.assertRaises(ValueError):self.verify(r)
    def test_raw_digest_binding(self):
        with self.assertRaises(ValueError):verify_proof(json.dumps(self.r).encode(),self.p)
    def test_artifact_identity_cannot_be_reused(self):
        p=deepcopy(self.p);p["recovery"]["shard"]["artifact_id"]=SHARDS[1][1]
        with self.assertRaises(ValueError):check_pins(p)
    def test_hosted_path_rejects_expired_original_even_with_authentic_formal_proof(self):
        raw=json.dumps(self.r).encode();p={**self.p,"receipt_sha256":sha256(raw).hexdigest()}
        api=Mock()
        formal={"id":p["run"],"run_attempt":1,"actor":{},"triggering_actor":{}}
        recovered={"id":RECOVERY_RUN,"run_attempt":1,"actor":{},"triggering_actor":{}}
        repo={"id":1374324372,"full_name":"traynor1987/Private-gallery-"}
        historical={"id":ORIGINAL_RUN,"head_sha":ORIGINAL_SOURCE,"workflow_id":447771784,
            "run_attempt":3,"head_commit":{"tree_id":ORIGINAL_TREE},"head_branch":ORIGINAL_BRANCH,
            "path":ORIGINAL_WORKFLOW,"event":"push","repository":repo,"head_repository":repo,
            "actor":{},"triggering_actor":{},"status":"completed","conclusion":"failure"}
        values={f"git/commits/{p['source']}":{"sha":p["source"],"tree":{"sha":p["tree"]},"parents":[{"sha":p["parent"]}]},
                f"compare/{p['parent']}...{p['source']}":{"ahead_by":1,"total_commits":1,"behind_by":0,"files":[
                    {"filename":"docs/novaos114/recovery-staging/"+f,"status":"added"} for f in
                    ("recovery-pins.json","recovery-artifact-review.json")]},
                f"actions/jobs/{p['job']}":{"id":p["job"]},
                f"actions/artifacts/{p['artifact']}":{"size_in_bytes":p["archive_size"]},
                f"actions/runs/{ORIGINAL_RUN}":historical,f"actions/jobs/{RECOVERY_JOB}":{"id":RECOVERY_JOB},
                "actions/artifacts/18427023097":{"id":18427023097,"name":"novaos-security-inputs-attempt-1",
                    "digest":"sha256:"+a.PREPARED,"expired":True,"size_in_bytes":128390822,
                    "workflow_run":{"id":ORIGINAL_RUN,"head_sha":ORIGINAL_SOURCE,"head_branch":ORIGINAL_BRANCH,
                        "repository_id":1374324372,"head_repository_id":1374324372}}}
        api.get.side_effect=lambda path,**kw:values[path]
        with patch.object(a,"verified_run",side_effect=[formal,recovered]),patch.object(a,"owner",return_value=True),             patch.object(a,"same_repository",return_value=True),patch.object(a,"check_job",side_effect=lambda row,*args:row),             patch.object(a,"attempt_jobs",side_effect=[{1:[{"id":p["job"]}]},{1:[{"id":RECOVERY_JOB}]}]),             patch.object(a,"artifact",return_value={"receipt.json":raw}),patch.object(a,"historical_jobs",return_value={}):
            with self.assertRaisesRegex(ValueError,"Evidence no longer available"):
                a.authenticate_formal(api,p)
if __name__=="__main__":unittest.main()
