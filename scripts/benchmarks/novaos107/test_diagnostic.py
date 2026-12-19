import copy
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from diagnostic_overlay import NAMES,build_manifest,apply,transform,CONTROL
from diagnostic_collect import job_inventory

HIST=Path(os.environ.get("BENCHMARK_HISTORICAL_DIR","../historical"))
class HarnessTests(unittest.TestCase):
    def test_known_overlay_and_syntax(self):
        manifest=json.loads((CONTROL/"diagnostic_overlay_manifest.json").read_text())
        self.assertEqual(build_manifest(HIST),manifest)
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);(root/"scripts").mkdir()
            for name in NAMES:shutil.copyfile(HIST/"scripts"/name,root/"scripts"/name)
            apply(root,manifest)
            for path in (root/"scripts").iterdir():
                if path.suffix==".sh":subprocess.run(["bash","-n",path],check=True)
                else:compile(path.read_text(),str(path),"exec")
            self.assertNotEqual((root/"scripts/run_evidence179.sh").read_text(),(HIST/"scripts/run_evidence179.sh").read_text())
            with self.assertRaises(ValueError):apply(root,manifest)
    def test_historical_anchor_tampering(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);(root/"scripts").mkdir()
            for name in NAMES:shutil.copyfile(HIST/"scripts"/name,root/"scripts"/name)
            p=root/"scripts/run_novaos_security_connected.sh"
            p.write_text(p.read_text()+"# changed\n")
            manifest=json.loads((CONTROL/"diagnostic_overlay_manifest.json").read_text())
            with self.assertRaises(ValueError):apply(root,manifest)
    def test_original_security_guard_not_overlaid(self):
        self.assertNotIn("verify_novaos_security_context.sh",NAMES)
        self.assertNotIn("verify_novaos_fixture_context.sh",NAMES)
        s=transform("run_novaos_security_connected.sh",(HIST/"scripts/run_novaos_security_connected.sh").read_text())
        self.assertEqual(s.count('sha256sum --check "$out/debug-inputs.sha256"'),2)
        self.assertIn("-x :app:packageDebug -x :app:packageDebugAndroidTest",s)
    def test_cleanup_admission_refuses_before_mutation(self):
        for name in ("cleanup_hidden_vpn_fixture1762.sh","cleanup_evidence179_routes.sh"):
            with self.subTest(name=name), tempfile.TemporaryDirectory() as tmp:
                root=Path(tmp);target=root/name
                target.write_text(transform(name,(HIST/"scripts"/name).read_text()))
                # Test guard explicitly refuses; cleanup must stop without touching any fixture.
                guard=root/".diagnostic/scripts/benchmarks/novaos107/diagnostic_guard.sh"
                guard.parent.mkdir(parents=True);guard.write_text("exit 9\n")
                result=subprocess.run(["bash",target],cwd=root,capture_output=True)
                self.assertEqual(result.returncode,1)
                self.assertEqual({p.name for p in root.iterdir()},{".diagnostic",name})
    def test_metadata_missing_failed_wrong_attempt_refused(self):
        steps=["Verify historical toolchain","Start disposable security fixtures","Run Android benchmark shard","Remove disposable security fixtures","Verify benchmark shard results","Retain benchmark evidence"]
        names=["Benchmark preflight","Benchmark aggregate"]+[f"Benchmark shard {i}" for i in range(1,17)]
        page={"total_count":18,"jobs":[dict(name=n,id=i+1,run_id=11,run_attempt=1,head_sha="a"*40,head_branch="diagnostic/novaos107-shard-benchmark-once",status="completed",conclusion="success",steps=[dict(name=s,status="completed",conclusion="success") for s in steps]) for i,n in enumerate(names)]}
        self.assertEqual(len(job_inventory(page,11,"a"*40)),18)
        for change in ("wrong","missing","fail","step"):
            bad=copy.deepcopy(page)
            if change=="wrong":bad["jobs"][3]["run_attempt"]=2
            elif change=="missing":bad["jobs"].pop()
            elif change=="fail":bad["jobs"][3]["conclusion"]="failure"
            else:bad["jobs"][3]["steps"][2]["conclusion"]="skipped"
            with self.assertRaises(ValueError):job_inventory(bad,11,"a"*40)

if __name__=="__main__":unittest.main()
