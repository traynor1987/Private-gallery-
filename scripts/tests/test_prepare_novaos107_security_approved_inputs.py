"""Host-only negative tests. No downloads, Gradle, Android, or signing."""
from pathlib import Path
import json
import os
import shutil
import subprocess
from tempfile import TemporaryDirectory
import unittest

ROOT = Path(__file__).resolve().parents[2]


class PendingInputs(unittest.TestCase):
    def test_pending_check_and_prepare_refuse_before_any_producer(self):
        with TemporaryDirectory() as scratch:
            repo = Path(scratch) / "repo"
            repo.mkdir()
            subprocess.run(["git", "init", "-q", str(repo)], check=True)
            for name in ("scripts/prepare_novaos107_security_approved_inputs.sh",
                         "scripts/photointelligence/stage_packaged_models.py"):
                destination = repo / name
                destination.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(ROOT / name, destination)
            # A future approved checkout can still test the negative case while
            # preserving all checked-in admission source/model fields.
            record = json.loads((ROOT / "docs/novaos107/photo-model-release-admission.json").read_bytes())
            record.update(status="pending", approval=None)
            path = repo / "docs/novaos107/photo-model-release-admission.json"
            path.parent.mkdir(parents=True)
            path.write_text(json.dumps(record))
            for name in ("verify_novaos107_owned_runtime.py", "novaos_build107_scope.py"):
                (repo / "scripts" / name).write_text("raise SystemExit('UNEXPECTED PRODUCER OR SCOPE ENTRY')\n")
            sentinel = Path(scratch) / "env"
            env = {**os.environ, "GITHUB_ENV": str(sentinel), "RUNNER_TEMP": str(Path(scratch) / "nonexistent")}
            for mode in ("check", "prepare"):
                result = subprocess.run(
                    ["bash", "scripts/prepare_novaos107_security_approved_inputs.sh", mode],
                    cwd=repo, env=env, text=True, capture_output=True)
                self.assertNotEqual(result.returncode,0)
                self.assertIn("Photo model distribution admission is not approved",result.stderr)
                self.assertNotIn("UNEXPECTED",result.stderr)
                self.assertFalse(sentinel.exists())
                self.assertFalse(Path(env["RUNNER_TEMP"]).exists())

    def test_rebuilt_producer_dependency_refuses_pending_before_network_or_output(self):
        # The wrapper depends on this existing exact producer even while inactive.
        producer = "scripts/prepare_novaos107_rebuilt_private_test_inputs.sh"
        self.assertTrue((ROOT / producer).is_file())
        subprocess.run(["bash", "-n", str(ROOT / producer)], check=True)
        with TemporaryDirectory() as scratch:
            base = Path(scratch)
            repo = base / "repo"
            repo.mkdir()
            subprocess.run(["git", "init", "-q", str(repo)], check=True)
            for name in (producer, "scripts/photointelligence/stage_packaged_models.py",
                         "scripts/photointelligence/verify_packaged_models.py"):
                destination = repo / name
                destination.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(ROOT / name, destination)
            record = json.loads((ROOT / "docs/novaos107/photo-model-release-admission.json").read_bytes())
            record.update(status="pending", approval=None)
            path = repo / "docs/novaos107/photo-model-release-admission.json"
            path.parent.mkdir(parents=True)
            path.write_text(json.dumps(record))
            (repo / "scripts/verify_novaos107_owned_runtime.py").write_text(
                "raise SystemExit('UNEXPECTED RUNTIME GATE ENTRY')\n")
            subprocess.run(["git", "add", "."], cwd=repo, check=True)
            subprocess.run(["git", "-c", "user.name=Host tests", "-c",
                            "user.email=host-test@example.invalid", "commit", "-qm", "fixture"],
                           cwd=repo, check=True)
            head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip()
            run_temp = base / "runner"
            run_temp.mkdir()
            tools_dir = base / "bin"
            tools_dir.mkdir()
            curl = tools_dir / "curl"
            curl.write_text('#!/bin/sh\nprintf called > "$RUNNER_TEMP/curl-sentinel"\nexit 99\n')
            curl.chmod(0o700)
            env = {**os.environ, "GITHUB_REPOSITORY": "traynor1987/Private-gallery-",
                   "RUNNER_ENVIRONMENT": "github-hosted", "GITHUB_SHA": head,
                   "RUNNER_TEMP": str(run_temp), "PATH": str(tools_dir) + os.pathsep + os.environ["PATH"]}
            result = subprocess.run(
                ["bash", producer, str(run_temp / "new-output"), str(run_temp / "missing.aar")],
                cwd=repo, env=env, text=True, capture_output=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("Photo model distribution admission is not approved", result.stderr)
            self.assertNotIn("UNEXPECTED", result.stderr)
            self.assertEqual(list(run_temp.iterdir()), [])


if __name__ == "__main__":
    unittest.main()
