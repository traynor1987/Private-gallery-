import os
from pathlib import Path
import re
import subprocess
import textwrap
import unittest


WORKFLOWS = Path(__file__).resolve().parents[2] / ".github" / "workflows"
PROTECTED = "novaos-build100-protected.yml"
PUBLICATION = "novaos-build100-publication.yml"
REFUSALS = {
    "rehearsal": "Build 100 rehearsal is inactive.",
    "production_signing": "Build 100 production signing is inactive.",
    "stable_publisher": "Build 100 publication is inactive.",
}


def jobs(source):
    pairs = re.split(r"(?m)^  ([a-z][a-z_]*):\n", source.split("\njobs:\n", 1)[1])
    return dict(zip(pairs[1::2], pairs[2::2]))


def script(job):
    return textwrap.dedent(job.split("        run: |\n", 1)[1]).strip()


class InactiveBuild100WorkflowTest(unittest.TestCase):
    def setUp(self):
        self.sources = {
            name: (WORKFLOWS / name).read_text(encoding="utf-8")
            for name in (PROTECTED, PUBLICATION)
        }

    def test_only_inert_reusable_workflows_with_no_permissions(self):
        for name, source in self.sources.items():
            with self.subTest(workflow=name):
                self.assertEqual(
                    re.findall(r"(?m)^([a-z]+):", source),
                    ["name", "on", "permissions", "jobs"],
                )
                self.assertIn("\non:\n  workflow_call: {}\npermissions: {}\n", source)
                self.assertNotRegex(
                    source,
                    r"(?m)^ *(- +)?(?:uses|secrets|environment|needs|outputs|id-token|inputs):"
                    r"|^ +permissions:"
                    r"|\b(?:secrets\.|github\.token|GITHUB_TOKEN)\b|:\s*write(?:\s|$)",
                )
                for job in jobs(source).values():
                    self.assertEqual(
                        re.findall(r"(?m)^    if: (.*)$", job), ["${{ false }}"]
                    )
                    self.assertEqual(job.count("      - name: "), 1)
                    self.assertEqual(job.count("        run: |\n"), 1)

    def test_separate_release_stages_can_only_refuse(self):
        protected = jobs(self.sources[PROTECTED])
        publication = jobs(self.sources[PUBLICATION])
        self.assertEqual(set(protected), {"admission_preflight", "rehearsal", "production_signing"})
        self.assertEqual(set(publication), {"stable_publisher"})
        for job, message in REFUSALS.items():
            with self.subTest(job=job):
                body = script((protected | publication)[job])
                self.assertEqual(body, f"printf '%s\\n' '{message}' >&2\nexit 1")

    def test_preflight_stops_without_a_verified_owner_observations_pin(self):
        body = script(jobs(self.sources[PROTECTED])["admission_preflight"])
        self.assertIn("scripts/novaos_build100_admission.py", body)
        self.assertIn("--bundle-sha256", body)
        self.assertIn("--owner-observations-sha256", body)
        self.assertTrue(
            body.index("exit 1") < body.index("scripts/novaos_build100_admission.py")
        )
        completed = subprocess.run(
            ["bash", "-c", body],
            env={"PATH": os.defpath, "observations_sha256": "a" * 64, "bundle_sha256": "b" * 64},
            capture_output=True,
            check=False,
            text=True,
        )
        self.assertEqual(completed.returncode, 1)
        self.assertIn("independently verified owner observations", completed.stderr)


if __name__ == "__main__":
    unittest.main()
