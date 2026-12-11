from unittest import TestCase
from unittest.mock import Mock, patch
from types import SimpleNamespace

import novaos_build102_unsigned as gate


class CompanionEvidence(TestCase):
    def collect(self, **overrides):
        api = Mock()
        run = {"id": 42}
        api.get.return_value = run
        aggregate = {k: "a" * 64 for k in (*gate.BINDINGS, "plan_sha256")}
        aggregate["run_id"] = 42
        jobs = {label: {"run_attempt": 1 if key == "focused_api37" else 2, "id": i}
                for i, (key, label) in enumerate(gate.JOBS.items(), 10)}
        catalog = [{"name": f"novaos-build101-{gate.LANE[k].replace('_', '-')}-attempt-{jobs[v]['run_attempt']}"}
                   for k, v in gate.JOBS.items()]

        def archive(payload, metadata, lane, *, build):
            self.assertEqual(build, 102)
            self.assertIn(lane.replace("_", "-"), metadata["name"])
            return {**aggregate, "attempt": 1 if lane == "focused_companion" else 2, **overrides}

        with patch.object(gate, "attempt_jobs"), patch.object(gate, "paged_items", return_value=catalog), \
                patch.object(gate, "latest_job", side_effect=lambda a, r, name, *args, **kw: jobs[name]), \
                patch.object(gate, "authenticate_artifact", return_value=(b"bytes", SimpleNamespace(artifact=5, sha256="f"*64))), \
                patch.object(gate, "verify_archive", side_effect=archive):
            return gate.companions(api, run, aggregate)

    def test_reuse_original_successful_companion(self):
        result = self.collect()
        self.assertEqual({k: v["attempt"] for k, v in result.items()},
                         {"final_four": 2, "focused_companion": 1, "focused_comparison": 2})

    def test_divergent_companion_inputs_rejected(self):
        for field in (*gate.BINDINGS, "plan_sha256", "attempt"):
            with self.subTest(field=field), self.assertRaisesRegex(ValueError, "differs from the security aggregate"):
                self.collect(**{field: "wrong"})
