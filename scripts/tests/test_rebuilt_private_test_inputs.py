"""Synthetic negative tests only: no model retrieval or actual admission."""
import json
import os
import pathlib
import shutil
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "scripts/prepare_novaos107_rebuilt_private_test_inputs.sh"
PINS = {
    "semantic-uint8.onnx": (24775439, 24775439, "6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9"),
    "sensitive.onnx": (6637319,6637319,"8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507"),
    "tokenizer.json": (3642073,3642073,"6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35"),
}
class Preflight(unittest.TestCase):
    def run_fixture(self, mock_pins=None, runtime_hash=None, dirty=False, runtime_gate_reject=False):
        with tempfile.TemporaryDirectory() as tmp:
            base=pathlib.Path(tmp)
            repo=base/"repo"; repo.mkdir()
            scripts=repo/"scripts/photointelligence"; scripts.mkdir(parents=True)
            src=ROOT/"scripts/photointelligence"
            for name in ("stage_packaged_models.py","verify_packaged_models.py"):
                shutil.copyfile(src/name,scripts/name)
            shutil.copyfile(SCRIPT,repo/"scripts"/SCRIPT.name)
            manifest=repo/"docs/novaos107/photo-model-release-admission.json"
            manifest.parent.mkdir(parents=True)
            record={"schema":1,"status":"pending","approval":None,
                    "runtime":{"aar_sha256":runtime_hash}}
            manifest.write_text(json.dumps(record))
            if mock_pins is not None:
                # Test-only substitution confined to disposable synthetic repo.
                # Production staging code is never changed by these tests.
                with (scripts/"stage_packaged_models.py").open("a") as stream:
                    stream.write("\ndef admission_pins(_): return "+repr(mock_pins)+"\n")
            if runtime_hash is not None:
                with (scripts/"verify_packaged_models.py").open("a") as stream:
                    stream.write("\nAAR_SHA256 = "+repr(runtime_hash)+"\nAAR_SIZE = 20\n")
            # A synthetic subprocess gate only; no genuine runtime approval is created.
            owned_gate=repo/"scripts/verify_novaos107_owned_runtime.py"
            owned_gate.write_text("raise ValueError('synthetic owned runtime refusal')\n" if runtime_gate_reject else "pass\n")
            subprocess.run(["git","init","-q",str(repo)],check=True)
            subprocess.run(["git","-C",str(repo),"add","."],check=True)
            subprocess.run(["git","-C",str(repo),"-c","user.name=Fixture","-c","user.email=fixture@example.invalid","commit","-qm","fixture"],check=True)
            sha=subprocess.check_output(["git","-C",str(repo),"rev-parse","HEAD"],text=True).strip()
            if dirty: (repo/"dirty").touch()
            runner=base/"runner"; runner.mkdir()
            aar=runner/"wrong.aar"; aar.write_bytes(b"not reviewed runtime")
            out=runner/"out"
            bin_dir=base/"bin"; bin_dir.mkdir(); marker=base/"external"
            curl=bin_dir/"curl"; curl.write_text("#!/bin/sh\ntouch "+str(marker)+"\nexit 98\n"); curl.chmod(0o700)
            env={**os.environ,"PATH":str(bin_dir)+":"+os.environ["PATH"],
                "GITHUB_REPOSITORY":"traynor1987/Private-gallery-","RUNNER_ENVIRONMENT":"github-hosted",
                "GITHUB_SHA":sha,"RUNNER_TEMP":str(runner)}
            proc=subprocess.run(["bash","scripts/"+SCRIPT.name,str(out),str(aar)],cwd=repo,env=env,capture_output=True,text=True)
            self.assertNotEqual(proc.returncode,0)
            self.assertFalse(out.exists(),"failed preparation must not leave partial inputs")
            self.assertFalse(marker.exists(),"preflight failure must not start network acquisition")
            return proc.stderr

    def test_pending_actual_gate(self):
        self.assertIn("distribution admission is not approved",self.run_fixture())

    def test_dirty_source(self):
        self.run_fixture(dirty=True)

    def test_mismatched_selected_candidates(self):
        self.assertIn("has not selected these exact rebuilt model pins",self.run_fixture(mock_pins={}))

    def test_owned_runtime_refused_before_asset_access(self):
        self.assertIn("synthetic owned runtime refusal",self.run_fixture(mock_pins=PINS,runtime_hash="0"*64,runtime_gate_reject=True))

    def test_runtime_digest_mismatch(self):
        self.assertIn("Input digest/size mismatch",self.run_fixture(mock_pins=PINS,runtime_hash="0"*64))

if __name__ == "__main__":
    unittest.main()
