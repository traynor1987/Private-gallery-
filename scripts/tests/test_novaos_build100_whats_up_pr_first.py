from copy import deepcopy
from datetime import datetime
from hashlib import sha256
import json
import os
import unittest

from collect_novaos_whats_up_pr_first import CONTROL_PATHS
from novaos_build100_admission import API
from novaos_build100_evidence import ArtifactPin, upload_success_message
from novaos_build100_whats_up_pr_first import (
    ARTIFACTS, BASE, CI_BRANCH, CI_REF, COMPARE, COMPOSE_SEED_ARTIFACT, DEBUG, FOCUSED_PATH, FULL, FULL_PATH,
    PR_BRANCH, PREREQUISITE, PREREQUISITE_STEP, REPRODUCE, WORKFLOWS, verify_packet, verify_source,
)

REPO = dict(id=1374324372, full_name="traynor1987/Private-gallery-")


def at(second):
    return f"2026-12-07T17:00:{second:02}Z"


def page(name, rows):
    return {"total_count": len(rows), name: rows}


def run(number, path, source, tree, end):
    return dict(id=number, workflow_id=WORKFLOWS[path], path=path, run_attempt=1, event="push",
                head_sha=source, head_commit={"tree_id": tree}, head_branch=CI_BRANCH,
                repository=REPO.copy(), head_repository=REPO.copy(),
                status="completed", conclusion="success", created_at=at(4),
                run_started_at=at(5), updated_at=at(end))


def job(number, name, run_id, source, started, completed, step=None):
    steps = []
    if step:
        steps.append(dict(name=step, status="completed", conclusion="success",
                          started_at=at(started + 1), completed_at=at(completed - 1)))
    return dict(id=number, name=name, run_id=run_id, head_sha=source, run_attempt=1,
                head_branch=CI_BRANCH, status="completed", conclusion="success", steps=steps,
                started_at=at(started), completed_at=at(completed))


def pr(source, merge):
    return dict(id=701, number=502, url=f"{API}/pulls/502", state="open", merged=False,
                closed_at=None, merged_at=None, merged_by=None, created_at=at(1),
                head=dict(repo=REPO.copy(), ref=PR_BRANCH, sha=source),
                base=dict(repo=REPO.copy(), ref="main", sha=merge))


def fixture(source, tree, merge):
    focus_run = run(901, FOCUSED_PATH, source, tree, 16)
    full_run = run(902, FULL_PATH, source, tree, 50)
    focused_jobs = [job(911, "verify", 901, source, 6, 15, ARTIFACTS["focused"][2])]
    full_jobs = [job(912, PREREQUISITE, 902, source, 6, 22, PREREQUISITE_STEP),
                 job(913, REPRODUCE, 902, source, 24, 30),
                 job(914, COMPARE, 902, source, 32, 36),
                 job(915, FULL, 902, source, 38, 48, ARTIFACTS["full"][2]),
                 job(916, DEBUG, 902, source, 24, 38, ARTIFACTS["debug"][2])]
    workflows = {}
    rows = {FOCUSED_PATH: [], FULL_PATH: [{"id": 971, "name": "build99-final-four-verified"},
                                          {"id": 972, "name": "build99-comparison-candidate-prepared"},
                                          {"id": 973, "name": COMPOSE_SEED_ARTIFACT}]}
    for path, record, jobs in ((FOCUSED_PATH, focus_run, focused_jobs), (FULL_PATH, full_run, full_jobs)):
        workflows[path] = dict(registration={"id": WORKFLOWS[path], "path": path, "state": "active"},
                               runs=page("workflow_runs", [record]), attempt_one=deepcopy(record),
                               jobs=page("jobs", jobs))
    artifacts, pins = {}, {}
    for number, (label, (path, owner, _, name)) in enumerate(ARTIFACTS.items(), start=950):
        run_row = workflows[path]["attempt_one"]
        job_row = next(item for item in workflows[path]["jobs"]["jobs"] if item["name"] == owner)
        archive = ("synthetic fixture for " + label).encode()
        digest = sha256(archive).hexdigest()
        pin = ArtifactPin(run_row["id"], 1, job_row["id"], number, digest)
        seconds = int(job_row["completed_at"][-3:-1]) - 2
        metadata = dict(id=number, name=name, expired=False, digest="sha256:" + digest,
                        created_at=at(seconds), size_in_bytes=len(archive),
                        workflow_run=dict(id=pin.run, head_sha=source, head_branch=CI_BRANCH,
                                          repository_id=REPO["id"], head_repository_id=REPO["id"]))
        log = "".join(f"{at(seconds)} {line}\n" for line in (
            "SHA256 digest of uploaded artifact zip is " + digest,
            upload_success_message(name, pin, len(archive)),
            f"Artifact download URL: https://github.com/{REPO['full_name']}/actions/runs/{pin.run}/artifacts/{number}",
        ))
        pins[label] = pin
        artifacts[label] = dict(metadata=metadata, archive=archive, upload_log=log)
        rows[path].append(deepcopy(metadata))
    for path, items in rows.items():
        workflows[path]["artifacts"] = page("artifacts", items)
    focused_pin = pins["focused"]
    body = json.dumps(dict(source=source, tree=tree, run=focused_pin.run, attempt=1, job=focused_pin.job,
                           artifact=focused_pin.artifact, digest="sha256:" + focused_pin.sha256),
                      sort_keys=True, separators=(",", ":"))
    packet = dict(opening_pr=pr(source, merge), live_pr=pr(source, merge), opening_observed_at=at(2),
                  ci_ref=dict(ref=CI_REF, sha=source), main_ref=dict(ref="refs/heads/main", sha=merge),
                  workflows=workflows, artifacts=artifacts,
                  prerequisite_log=f"{at(19)} NOVAOS_FOCUSED_PREREQUISITE {body}\n", captured_at=at(54))
    return packet, pins


class AdmissionRehearsal(unittest.TestCase):
    def setUp(self):
        self.source = os.environ.get("REHEARSAL_SOURCE", "a" * 40)
        self.tree = os.environ.get("REHEARSAL_TREE", "b" * 40)
        self.merge = os.environ.get("REHEARSAL_MERGE", "c" * 40)
        self.packet, self.pins = fixture(self.source, self.tree, self.merge)

    def verify(self):
        return verify_packet(self.packet, source=self.source, tree=self.tree, merge=self.merge,
                             pr_number=502, pr_id=701, approved=self.pins,
                             audit_completed=datetime.fromisoformat(at(57)))

    def edit_run(self, path, key, value):
        lane = self.packet["workflows"][path]
        lane["runs"]["workflow_runs"][0][key] = value
        lane["attempt_one"][key] = value

    def test_ordered_full_binding(self):
        self.assertEqual(self.verify(), self.pins)

    def test_rejects_pre_pr_and_same_second_execution_without_passing_audit(self):
        for second in (0, 1, 2):
            with self.subTest(second=second):
                self.edit_run(FOCUSED_PATH, "created_at", at(second))
                with self.assertRaisesRegex(ValueError, "opening and CI creation"):
                    self.verify()

    def test_rejects_retired_intake_v5_v6_v7_v8_v9_and_diagnostic_runs_even_with_rewritten_metadata(self):
        for run_id in (47819734677, 47953459281, 47953459368, 47985205297, 48026030170,
                       48048315769, 48048315887, 48061428993, 48061429116,
                       48134115878, 48134115871, 48145252235, 48145252340):
            with self.subTest(run_id=run_id):
                self.edit_run(FOCUSED_PATH, "id", run_id)
                with self.assertRaisesRegex(ValueError, "PR-first workflow execution"):
                    self.verify()

    def test_rejects_rerun_and_wrong_workflow(self):
        self.edit_run(FOCUSED_PATH, "run_attempt", 2)
        with self.assertRaisesRegex(ValueError, "PR-first workflow execution"):
            self.verify()
        self.edit_run(FOCUSED_PATH, "run_attempt", 1)
        self.edit_run(FOCUSED_PATH, "workflow_id", WORKFLOWS[FULL_PATH])
        with self.assertRaisesRegex(ValueError, "PR-first workflow execution"):
            self.verify()

    def test_rejects_wrong_job_attempt(self):
        self.packet["workflows"][FULL_PATH]["jobs"]["jobs"][1]["run_attempt"] = 2
        with self.assertRaisesRegex(ValueError, "Wrong job attempt"):
            self.verify()

    def test_rejects_moved_pr_or_ci_ref(self):
        self.packet["live_pr"]["head"]["sha"] = BASE
        with self.assertRaisesRegex(ValueError, "wrong head repository, branch or SHA"):
            self.verify()
        self.packet["live_pr"]["head"]["sha"] = self.source
        self.packet["ci_ref"]["sha"] = BASE
        with self.assertRaisesRegex(ValueError, "Moved PR/refs"):
            self.verify()

    def test_rejects_competing_run_or_omitted_inventory_page(self):
        row = self.packet["workflows"][FOCUSED_PATH]["runs"]
        row["total_count"] = 2
        with self.assertRaisesRegex(ValueError, "workflow_runs inventory"):
            self.verify()

    def test_full_inventory_requires_the_verified_seed_artifact(self):
        inventory = self.packet["workflows"][FULL_PATH]["artifacts"]
        seed = next(item for item in inventory["artifacts"] if item["name"] == COMPOSE_SEED_ARTIFACT)
        seed["name"] = "unrelated-upload"
        with self.assertRaisesRegex(ValueError, "competing artifact"):
            self.verify()

    def test_rejects_substituted_artifact_bytes_or_omitted_job_log(self):
        original = self.packet["artifacts"]["debug"]["archive"]
        self.packet["artifacts"]["debug"]["archive"] = b"old evidence"
        with self.assertRaisesRegex(ValueError, "altered debug artifact"):
            self.verify()
        self.packet["artifacts"]["debug"]["archive"] = original
        self.packet["artifacts"]["debug"]["upload_log"] = ""
        with self.assertRaisesRegex(ValueError, "Missing job upload witness"):
            self.verify()

    def test_rejects_swapped_pin(self):
        self.pins["debug"] = self.pins["full"]
        with self.assertRaisesRegex(ValueError, "altered debug artifact"):
            self.verify()

    def test_rejects_prerequisite_receipt_from_other_archive(self):
        self.packet["prerequisite_log"] = self.packet["prerequisite_log"].replace('"artifact":950', '"artifact":951')
        with self.assertRaisesRegex(ValueError, "pinned focused archive"):
            self.verify()

    def test_rejects_prerequisite_earlier_than_focused_completion(self):
        self.packet["prerequisite_log"] = self.packet["prerequisite_log"].replace(at(19), at(15))
        with self.assertRaisesRegex(ValueError, "predates focused"):
            self.verify()

    def test_rejects_precedence_ambiguity_between_dependent_jobs(self):
        self.packet["workflows"][FULL_PATH]["jobs"]["jobs"][1]["started_at"] = at(22)
        with self.assertRaisesRegex(ValueError, "chronological order"):
            self.verify()

    @unittest.skipUnless("REHEARSAL_SOURCE" in os.environ, "Requires the real local object rehearsal")
    def test_exact_local_objects_and_mutations(self):
        pins = dict(controls=os.environ["REHEARSAL_CONTROL"], merge=self.merge,
                    controls_tree=os.environ["REHEARSAL_CONTROL_TREE"], source=self.source, tree=self.tree,
                    controls_paths=CONTROL_PATHS)
        verify_source(".", **pins)
        for override in ({"source": BASE}, {"tree": pins["controls_tree"]},
                         {"source": "77b15036f8accdf1059f39c5ea9cc19e4a1021f3"},
                         {"source": "7450dd0c4f20fa658fdbc0e34cde73dad8dabd63"},
                         {"source": "26b45bb7b37c56d6e4672a30e11ec1b2116f8383"},
                         {"source": "da80a4f037d30d0d93c7e2008cc3883afd05af0c"},
                         {"source": "dda07dbcc76c5db1571c6a285b72d8b9f3bed9c7"},
                         {"controls_paths": pins["controls_paths"] | {"app/build.gradle.kts"}}):
            with self.subTest(override=override), self.assertRaises(ValueError):
                verify_source(".", **dict(pins, **override))


if __name__ == "__main__":
    unittest.main()
