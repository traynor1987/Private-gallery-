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


if __name__ == "__main__":
    unittest.main()
