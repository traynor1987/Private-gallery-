from pathlib import Path
import unittest
from unittest.mock import patch
import os
import yaml
from novaos108_shard2_recovery import OVERLAY, verify_overlay, verify_receipt, PLAN_SHA, SOURCE, TREE, ORIGINAL_RUN
from novaos_security_shard_evidence import BINDINGS

class Shard2RecoveryTests(unittest.TestCase):
    def test_only_reviewed_recovery_overlay(self):
        verify_overlay(sorted(OVERLAY))
        for paths in (OVERLAY | {"app/src/main/AndroidManifest.xml"}, OVERLAY - {"scripts/novaos108_shard2_recovery.py"}):
            with self.assertRaisesRegex(ValueError, "overlay"):
                verify_overlay(list(paths))
    def test_recovery_cannot_be_relabelled_as_original(self):
        plan = dict.fromkeys(BINDINGS, "x")
        plan.update(source=SOURCE, tree=TREE, run_id=ORIGINAL_RUN,
                    shards=[{"work": [{"cases": [f"C#{n}"]}]} for n in range(1, 9)])
        current = {"run_id": 19, "source": "b"*40, "tree": "c"*40, "attempt": 1}
        receipt = {**{k:plan[k] for k in BINDINGS}, "schema": 1, "decision":"PASS", "shard":2,
                   "attempt":1, "plan_sha256":PLAN_SHA, "android_cases":["C#2"], "recovery_execution":current}
        self.assertEqual(verify_receipt(receipt, plan, 2, 1, current), 1)
        for mutation in ({"recovery_execution":None}, {"run_id":19}, {"android_cases":[]},
                         {"decision":"failure"}, {"instrumentation_sha256":"changed"}):
            with self.subTest(mutation=mutation), self.assertRaises(ValueError):
                verify_receipt({**receipt, **mutation},plan,2,1,current)
        with self.assertRaises(ValueError):
            verify_receipt(receipt,plan,2,1)
    def test_guard_rejects_wrong_owner_job_or_pin_before_fixture_authority(self):
        import novaos108_shard2_recovery as r
        env = {
            "GITHUB_JOB":"shard", "GITHUB_ACTIONS":"true", "RUNNER_ENVIRONMENT":"github-hosted",
            "GITHUB_REPOSITORY":r.REPO, "GITHUB_REPOSITORY_ID":"1374324372",
            "GITHUB_EVENT_NAME":"push", "GITHUB_REF":r.REF,
            "GITHUB_WORKFLOW_REF":f"{r.REPO}/{r.WORKFLOW}@{r.REF}", "GITHUB_RUN_ATTEMPT":"1",
            "GITHUB_ACTOR_ID":"16270479", "GITHUB_TRIGGERING_ACTOR":"traynor1987",
            "NOVAOS_SECURITY_SHARD":"2", "GITHUB_RUN_ID":"19", "GITHUB_SHA":"b"*40,
            "GITHUB_WORKFLOW_SHA":"b"*40, "NOVAOS108_SHARD2_RECOVERY_V2_SOURCE":"b"*40,
            "NOVAOS_BUILD108_SOURCE":SOURCE, "NOVAOS_BUILD108_TREE":TREE,
            "GITHUB_EVENT_PATH":"/unused",
        }
        def local_git(repo,*args):
            if args[-1]=="HEAD^@": return (SOURCE+"\n").encode()
            if args[0]=="diff": return ("\0".join(sorted(OVERLAY))+"\0").encode()
            return (("c"*40 if args[-1]=="HEAD^{tree}" else "b"*40)+"\n").encode()
        event={"sender":{"id":16270479,"login":"traynor1987","type":"User"},
               "repository":{"id":1374324372,"full_name":r.REPO}, "ref":r.REF,"after":"b"*40,
               "forced":False,"deleted":False,"before":SOURCE,"created":False}
        with patch.object(r,"git",side_effect=local_git), patch.object(r.runtime,"read_json",return_value=event), \
             patch("novaos_build108_scope.readiness"), patch("novaos_build108_scope.verify_clean_checkout"):
            with patch.dict(os.environ,env,clear=True):
                self.assertEqual(r.guard("shard",bootstrap=True)["run_id"],19)
            for key,value in (("GITHUB_ACTOR_ID","1"),("GITHUB_REF","refs/heads/main"),
                              ("GITHUB_RUN_ATTEMPT","2"),("NOVAOS_SECURITY_SHARD","7"),
                              ("NOVAOS108_SHARD2_RECOVERY_V2_SOURCE","a"*40),
                              ("NOVAOS_BUILD108_TREE","d"*40),("GITHUB_WORKFLOW_SHA","d"*40)):
                with self.subTest(key=key), patch.dict(os.environ,{**env,key:value},clear=True):
                    with self.assertRaises(ValueError):r.guard("shard",bootstrap=True)
    def test_recovery_uses_exact_normal_emulator_and_only_shard2(self):
        original = yaml.safe_load(Path(".github/workflows/novaos-security-shards.yml").read_text())
        recovery = yaml.safe_load(Path(".github/workflows/novaos108-shard2-recovery.yml").read_text())
        self.assertEqual(set(recovery["jobs"]), {"shard","aggregate"})
        self.assertEqual(recovery["env"]["NOVAOS_SECURITY_SHARD"], "2")
        pick=lambda job:next(s for s in job["steps"] if s.get("name")=="Run Android security shard")
        self.assertEqual(pick(original["jobs"]["shard"]),pick(recovery["jobs"]["shard"]))
        self.assertNotIn("strategy",recovery["jobs"]["shard"])
        self.assertEqual(recovery["permissions"],{"contents":"read","actions":"read"})
        for job in recovery["jobs"].values():
            self.assertIn("github.sha == vars.NOVAOS108_SHARD2_RECOVERY_V2_SOURCE",job["if"])
            self.assertIn("github.actor_id == '16270479'",job["if"])
        self.assertEqual(recovery["jobs"]["aggregate"]["needs"], "shard")


    def test_skipped_companion_rows_are_not_executions(self):
        import novaos_security_shard_evidence as e
        run={"id":1,"head_sha":SOURCE,"head_branch":e.BUILD108_BRANCH,"run_attempt":2}
        first=[]
        for n in range(1,9):
            first.append(dict(id=n,run_id=1,run_attempt=1,head_sha=SOURCE,head_branch=e.BUILD108_BRANCH,
                              name=e.job_name(n),status="completed",conclusion="failure" if n==2 else "success",
                              started_at="2026-12-24T19:57:40Z",completed_at="2026-12-24T20:09:48Z",steps=[]))
        skipped=dict(id=19,run_id=1,run_attempt=1,head_sha=SOURCE,head_branch=e.BUILD108_BRANCH,
                     name="Build 101 prepared API 37 comparison",status="completed",conclusion="skipped",
                     started_at="2026-12-24T19:49:55Z",completed_at="2026-12-24T19:49:54Z",
                     steps=[],runner_id=None,runner_name=None,runner_group_name=None)
        first.append(skipped)
        second=[dict(row,id=row["id"]+100,run_attempt=2) for row in first]
        second[1].update(started_at="2026-12-24T20:47:46Z",completed_at="2026-12-24T21:00:21Z")
        second[-1]["started_at"]="2026-12-24T20:47:49Z"
        attempts={1:{"jobs":first,"total_count":len(first)},2:{"jobs":second,"total_count":len(second)}}
        self.assertEqual(e.latest_jobs(run,attempts)[e.job_name(2)],(2,second[1]))
        self.assertEqual(e.latest_jobs(run,attempts)[e.job_name(1)],(1,first[0]))
        for change in ({"steps":[{"name":"unexpected"}]},{"runner_id":100},{"conclusion":"success"}):
            with self.subTest(change=change), self.assertRaisesRegex(ValueError,"unexpectedly executed"):
                old=second[-1]
                second[-1]=dict(old,**change)
                try: e.latest_jobs(run,attempts)
                finally: second[-1]=old
        second[0]["started_at"]="2026-12-24T20:00:00Z"
        with self.assertRaisesRegex(ValueError,"overlapping executions"):
            e.latest_jobs(run,attempts)

    def test_isolated_ui_partition_preserves_every_case(self):
        from novaos_security_shard_runtime import recovery_parts, ISOLATED_UI_CASES
        from novaos_security_shards import expand
        extra = ISOLATED_UI_CASES[0].split("#")[0] + "#another"
        cases = list(ISOLATED_UI_CASES) + [extra, "Other#one"]
        selection = ",".join([ISOLATED_UI_CASES[0].split("#")[0], *ISOLATED_UI_CASES[1:], "Other"])
        task = {"cases":cases,"selections":[selection]}
        plan = {"shards":[{"work":[]},{"work":[task]}]}
        parts = recovery_parts(plan, selection)
        self.assertEqual(parts[:3],list(ISOLATED_UI_CASES))
        self.assertEqual(parts[3],extra+",Other")
        with self.assertRaises(ValueError):
            recovery_parts(plan,"Unknown")
        with self.assertRaises(ValueError):
            recovery_parts({"shards":[{"work":[]},{"work":[{"cases":cases,"selections":[ISOLATED_UI_CASES[0]]}]}]},ISOLATED_UI_CASES[0])
