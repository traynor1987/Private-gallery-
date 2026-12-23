from pathlib import Path
import unittest
from unittest.mock import patch
import os
import yaml
from novaos107_shard8_recovery import OVERLAY, verify_overlay, verify_receipt, PLAN_SHA, SOURCE, TREE, ORIGINAL_RUN
from novaos_security_shard_evidence import BINDINGS

class Shard8RecoveryTests(unittest.TestCase):
    def test_only_reviewed_recovery_overlay(self):
        verify_overlay(sorted(OVERLAY))
        for paths in (OVERLAY | {"app/src/main/AndroidManifest.xml"}, OVERLAY - {"scripts/novaos107_shard8_recovery.py"}):
            with self.assertRaisesRegex(ValueError, "overlay"):
                verify_overlay(list(paths))
    def test_recovery_cannot_be_relabelled_as_original(self):
        plan = dict.fromkeys(BINDINGS, "x")
        plan.update(source=SOURCE, tree=TREE, run_id=ORIGINAL_RUN,
                    shards=[{"work": [{"cases": [f"C#{n}"]}]} for n in range(1, 9)])
        current = {"run_id": 19, "source": "b"*40, "tree": "c"*40, "attempt": 1}
        receipt = {**{k:plan[k] for k in BINDINGS}, "schema": 1, "decision":"PASS", "shard":8,
                   "attempt":1, "plan_sha256":PLAN_SHA, "android_cases":["C#8"], "recovery_execution":current}
        self.assertEqual(verify_receipt(receipt, plan, 8, 1, current), 1)
        for mutation in ({"recovery_execution":None}, {"run_id":19}, {"android_cases":[]},
                         {"decision":"failure"}, {"instrumentation_sha256":"changed"}):
            with self.subTest(mutation=mutation), self.assertRaises(ValueError):
                verify_receipt({**receipt, **mutation},plan,8,1,current)
        with self.assertRaises(ValueError):
            verify_receipt(receipt,plan,8,1)
    def test_guard_rejects_wrong_owner_job_or_pin_before_fixture_authority(self):
        import novaos107_shard8_recovery as r
        env = {
            "GITHUB_JOB":"shard", "GITHUB_ACTIONS":"true", "RUNNER_ENVIRONMENT":"github-hosted",
            "GITHUB_REPOSITORY":r.REPO, "GITHUB_REPOSITORY_ID":"1374324372",
            "GITHUB_EVENT_NAME":"push", "GITHUB_REF":r.REF,
            "GITHUB_WORKFLOW_REF":f"{r.REPO}/{r.WORKFLOW}@{r.REF}", "GITHUB_RUN_ATTEMPT":"1",
            "GITHUB_ACTOR_ID":"16270479", "GITHUB_TRIGGERING_ACTOR":"traynor1987",
            "NOVAOS_SECURITY_SHARD":"8", "GITHUB_RUN_ID":"19", "GITHUB_SHA":"b"*40,
            "GITHUB_WORKFLOW_SHA":"b"*40, "NOVAOS107_SHARD8_RECOVERY_SOURCE":"b"*40,
            "NOVAOS_BUILD107_SOURCE":SOURCE, "NOVAOS_BUILD107_TREE":TREE,
            "GITHUB_EVENT_PATH":"/unused",
        }
        def local_git(repo,*args):
            if args[0]=="merge-base": return (SOURCE+"\n").encode()
            if args[0]=="diff": return ("\0".join(sorted(OVERLAY))+"\0").encode()
            return (("c"*40 if args[-1]=="HEAD^{tree}" else "b"*40)+"\n").encode()
        event={"sender":{"id":16270479,"login":"traynor1987","type":"User"},
               "repository":{"id":1374324372,"full_name":r.REPO}, "ref":r.REF,"after":"b"*40,
               "forced":False,"deleted":False}
        with patch.object(r,"git",side_effect=local_git), patch.object(r.runtime,"read_json",return_value=event), \
             patch("novaos_build107_scope.readiness"), patch("novaos_build107_scope.verify_clean_checkout"):
            with patch.dict(os.environ,env,clear=True):
                self.assertEqual(r.guard("shard",bootstrap=True)["run_id"],19)
            for key,value in (("GITHUB_ACTOR_ID","1"),("GITHUB_REF","refs/heads/main"),
                              ("GITHUB_RUN_ATTEMPT","2"),("NOVAOS_SECURITY_SHARD","7"),
                              ("NOVAOS107_SHARD8_RECOVERY_SOURCE","a"*40),
                              ("NOVAOS_BUILD107_TREE","d"*40),("GITHUB_WORKFLOW_SHA","d"*40)):
                with self.subTest(key=key), patch.dict(os.environ,{**env,key:value},clear=True):
                    with self.assertRaises(ValueError):r.guard("shard",bootstrap=True)
    def test_recovery_uses_exact_normal_emulator_and_only_shard8(self):
        original = yaml.safe_load(Path(".github/workflows/novaos-security-shards.yml").read_text())
        recovery = yaml.safe_load(Path(".github/workflows/novaos107-shard8-recovery.yml").read_text())
        self.assertEqual(set(recovery["jobs"]), {"shard","aggregate"})
        self.assertEqual(recovery["env"]["NOVAOS_SECURITY_SHARD"], "8")
        pick=lambda job:next(s for s in job["steps"] if s.get("name")=="Run Android security shard")
        self.assertEqual(pick(original["jobs"]["shard"]),pick(recovery["jobs"]["shard"]))
        self.assertNotIn("strategy",recovery["jobs"]["shard"])
        self.assertEqual(recovery["permissions"],{"contents":"read","actions":"read"})
        for job in recovery["jobs"].values():
            self.assertIn("github.sha == vars.NOVAOS107_SHARD8_RECOVERY_SOURCE",job["if"])
            self.assertIn("github.actor_id == '16270479'",job["if"])
        self.assertEqual(recovery["jobs"]["aggregate"]["needs"], "shard")


    def test_recovery_isolates_guardian_without_removing_or_duplicating_cases(self):
        from novaos_security_shard_runtime import broad_selections, GUARDIAN_LOCAL_FOCUS
        klass = GUARDIAN_LOCAL_FOCUS.split("#")[0]
        other = klass + "#another"
        work = {"fixture": "", "cases": [GUARDIAN_LOCAL_FOCUS, other, "C#x", "D#y"],
                "selections": ["C," + klass, "D#y"]}
        plan = {"shards": [{"work": [work]} for _ in range(8)]}
        self.assertEqual(broad_selections(plan,8), work["selections"])
        self.assertEqual(broad_selections(plan,8,isolated_recovery=True),
                         [GUARDIAN_LOCAL_FOCUS, "C," + other, "D#y"])
        with self.assertRaises(ValueError):
            broad_selections(plan,7,isolated_recovery=True)
        work["cases"].remove(GUARDIAN_LOCAL_FOCUS)
        with self.assertRaises(ValueError):
            broad_selections(plan,8,isolated_recovery=True)
