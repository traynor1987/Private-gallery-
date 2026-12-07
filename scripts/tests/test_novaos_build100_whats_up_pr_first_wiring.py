from copy import deepcopy
from datetime import datetime
from hashlib import sha256
from pathlib import Path
from urllib.error import HTTPError
import unittest
from unittest.mock import patch

import yaml
from collect_novaos_whats_up_pr_first import GitHub, canonical, opened_record, opening_snapshot, verify_open_run, verify_run_identity
from novaos_build100_admission import API
from novaos_build100_whats_up_pr_first import (
    CI_BRANCH, CI_REF, FOCUSED_PATH, FULL_PATH, PR_BRANCH, WORKFLOWS, verify_packet, verify_run,
)
from test_novaos_build100_whats_up_pr_first import REPO, at, fixture, run
from verify_novaos_whats_up_prerequisite import REQUIRED, wait


def ref_record(branch, sha):
    return dict(ref="refs/heads/" + branch, url=API + "/git/refs/heads/" + branch,
                object=dict(type="commit", sha=sha, url=f"{API}/git/commits/{sha}"))


class RecordedGitHub:
    """Closed fixture for exact GET requests and token-free artifact data."""
    def __init__(self, requested, downloads):
        self.requested = requested
        self.downloads = downloads

    def get(self, path, **query):
        expected, arguments, value = self.requested.pop(0)
        if (path, query) != (expected, arguments):
            raise AssertionError(f"Wrong GET {(path, query)!r}; expected {(expected, arguments)!r}")
        return deepcopy(value)

    def download(self, path, *, limit):
        data = self.downloads.pop(path)
        if len(data) > limit:
            raise AssertionError("download limit")
        return data


class WiringRehearsal(unittest.TestCase):
    def setUp(self):
        self.source, self.tree, self.main = ("a" * 40, "b" * 40, "c" * 40)
        self.packet, self.pins = fixture(self.source, self.tree, self.main)

    def opening_reads(self):
        return [
            ("", {}, REPO),
            ("pulls/502", {}, self.packet["opening_pr"]),
            ("git/ref/heads/" + PR_BRANCH, {}, ref_record(PR_BRANCH, self.source)),
            ("git/ref/heads/main", {}, ref_record("main", self.main)),
            ("git/commits/" + self.source, {}, dict(sha=self.source, tree=dict(sha=self.tree),
                                                    parents=[dict(sha=self.main)])),
        ]

    def opening(self):
        reader = RecordedGitHub(self.opening_reads(), {})
        opened = opening_snapshot(reader, number=502, identity=701, source=self.source, tree=self.tree,
                                  main=self.main, clock=lambda: at(2))
        self.assertFalse(reader.requested)
        raw = canonical(opened)
        return opened_record(raw, sha256(raw.encode()).hexdigest())

    def preflight_reads(self, path):
        lane = self.packet["workflows"][path]
        run = dict(lane["attempt_one"], status="in_progress", conclusion=None)
        job = dict(lane["jobs"]["jobs"][0], status="in_progress", conclusion=None)
        return self.opening_reads() + [
            ("git/ref/heads/" + CI_BRANCH, {}, ref_record(CI_BRANCH, self.source)),
            (f"actions/workflows/{WORKFLOWS[path]}", {}, lane["registration"]),
            (f"actions/runs/{run['id']}", {}, run),
            (f"actions/runs/{run['id']}/attempts/1/jobs", {"per_page": 100},
             {"total_count": 1, "jobs": [job]}),
        ]

    def preflight(self, api, path, opened):
        run_id = self.packet["workflows"][path]["attempt_one"]["id"]
        return verify_open_run(api, opened=opened, source=self.source, tree=self.tree,
                               main=self.main, workflow=path, run_id=run_id, clock=lambda: at(10))

    def focused_reads(self):
        lane = self.packet["workflows"][FOCUSED_PATH]
        focused = self.packet["artifacts"]["focused"]
        job_page = deepcopy(lane["jobs"])
        row = job_page["jobs"][0]
        row["steps"].extend(dict(name=name, conclusion="success", status="completed")
                            for name in (REQUIRED | {"Authenticate PR-first verification source"})
                            - {step["name"] for step in row["steps"]})
        workflow_id = WORKFLOWS[FOCUSED_PATH]
        return [
            ("actions/workflows/novaos100-whats-up-focused.yml", {}, lane["registration"]),
            (f"actions/workflows/{workflow_id}/runs",
             dict(head_sha=self.source, branch=CI_BRANCH, event="push", per_page=100), lane["runs"]),
            ("actions/runs/901/attempts/1/jobs", {"per_page": 100}, job_page),
            ("actions/runs/901/artifacts", {"per_page": 100}, lane["artifacts"]),
            ("actions/runs/901/attempts/1", {}, lane["attempt_one"]),
            ("actions/artifacts/950", {}, focused["metadata"]),
        ]

    def downloads(self):
        focused = self.packet["artifacts"]["focused"]
        return {"actions/artifacts/950/zip": focused["archive"],
                "actions/jobs/911/logs": focused["upload_log"].encode()}

    def test_open_pr_then_both_preflights_focused_download_and_terminal_receipts(self):
        opened = self.opening()
        for path in WORKFLOWS:
            api = RecordedGitHub(self.preflight_reads(path), {})
            self.assertIn(self.preflight(api, path, opened)["job"], (911, 912))
            self.assertFalse(api.requested)
        api = RecordedGitHub(self.focused_reads(), self.downloads())
        focused = wait(self.source, self.tree, WORKFLOWS[FOCUSED_PATH], github=api, opened=opened)
        self.assertEqual(focused["job"], 911)
        self.assertFalse(api.requested or api.downloads)
        body = canonical(focused)
        self.packet["prerequisite_log"] = at(19) + " NOVAOS_FOCUSED_PREREQUISITE " + body + "\n"
        self.assertEqual(verify_packet(self.packet, source=self.source, tree=self.tree, merge=self.main,
                                      pr_number=502, pr_id=701, approved=self.pins,
                                      audit_completed=datetime.fromisoformat(at(57))), self.pins)

    def test_moved_pr_base_or_identity_fails_before_live_run_check(self):
        for field, value in (("base", {"repo": REPO, "ref": "main", "sha": self.source}), ("id", 799)):
            with self.subTest(field=field):
                reads = self.preflight_reads(FULL_PATH)
                path, query, snapshot = reads[1]
                reads[1] = (path, query, dict(snapshot, **{field: value}))
                with self.assertRaisesRegex(ValueError, "production PR|Production PR"):
                    self.preflight(RecordedGitHub(reads, {}), FULL_PATH, self.opening())

    def test_pre_pr_and_same_second_run_fail_with_authentic_shaped_records(self):
        for second in (0, 1, 2):
            with self.subTest(second=second):
                reads = self.preflight_reads(FULL_PATH)
                path, query, run = reads[-2]
                reads[-2] = path, query, dict(run, created_at=at(second))
                with self.assertRaisesRegex(ValueError, "opening and run creation"):
                    self.preflight(RecordedGitHub(reads, {}), FULL_PATH, self.opening())

    def test_wrong_current_job_attempt_and_wrong_workflow_registration_fail(self):
        reads = self.preflight_reads(FULL_PATH)
        reads[-1][2]["jobs"][0]["run_attempt"] = 2
        with self.assertRaisesRegex(ValueError, "Wrong job"):
            self.preflight(RecordedGitHub(reads, {}), FULL_PATH, self.opening())
        reads = self.preflight_reads(FULL_PATH)
        path, query, registered = reads[-3]
        reads[-3] = path, query, dict(registered, id=1)
        with self.assertRaisesRegex(ValueError, "registration"):
            self.preflight(RecordedGitHub(reads, {}), FULL_PATH, self.opening())

    def test_wrong_opening_hash_is_blocking(self):
        raw = canonical(self.opening())
        with self.assertRaisesRegex(ValueError, "altered independently pinned"):
            opened_record(raw, "0" * 64)

    def test_terminal_focused_bytes_and_direct_artifact_metadata_are_rechecked(self):
        data = self.downloads()
        data["actions/artifacts/950/zip"] += b"changed"
        with self.assertRaisesRegex(ValueError, "altered focused artifact"):
            wait(self.source, self.tree, WORKFLOWS[FOCUSED_PATH],
                 github=RecordedGitHub(self.focused_reads(), data), opened=self.opening())
        reads = self.focused_reads()
        path, query, artifact = reads[-1]
        reads[-1] = path, query, dict(artifact, expired=True)
        with self.assertRaisesRegex(ValueError, "artifact changed"):
            wait(self.source, self.tree, WORKFLOWS[FOCUSED_PATH],
                 github=RecordedGitHub(reads, self.downloads()), opened=self.opening())

    def test_signed_redirect_is_credential_free_and_wrong_host_is_refused(self):
        api = GitHub("synthetic-token")
        path = "actions/artifacts/950/zip"
        approved = "https://evidence.blob.core.windows.net/path?fixture=only"
        redirect = HTTPError(API + "/" + path, 302, "Found", {"Location": approved}, None)
        with patch.object(api, "request", side_effect=[redirect, b"bytes"]) as request:
            self.assertEqual(api.download(path, limit=20), b"bytes")
            self.assertEqual(request.call_args_list[1].kwargs, {"api": False})
        refused = HTTPError(API + "/" + path, 302, "Found", {"Location": "https://example.invalid/"}, None)
        with patch.object(api, "request", side_effect=refused) as request:
            with self.assertRaisesRegex(ValueError, "download destination"):
                api.download(path, limit=20)
            self.assertEqual(request.call_count, 1)

    def test_exact_branch_qualified_paths_are_equivalent(self):
        source, tree = self.source, self.tree
        for path in (FOCUSED_PATH, FULL_PATH):
            row = run(100, path, source, tree, 30)
            for actual in (path, path + "@" + CI_REF):
                row["path"] = actual
                verify_run(row, path, source, tree)
                verify_run_identity(row, workflow=path, source=source, tree=tree)
            row["path"] = path + "@refs/heads/main"
            with self.assertRaises(ValueError):
                verify_run(row, path, source, tree)
            with self.assertRaises(ValueError):
                verify_run_identity(row, workflow=path, source=source, tree=tree)

    def test_preflight_binds_required_job_even_with_known_dependencies_visible(self):
        reads = self.preflight_reads(FULL_PATH)
        inventory = self.packet["workflows"][FULL_PATH]["jobs"]
        main_job = reads[-1][2]["jobs"][0]
        extra = dict(inventory["jobs"][1], status="queued", conclusion=None)
        reads[-1][2].update(total_count=2, jobs=[extra, main_job])
        inventory_observation = reads[-1]
        api = RecordedGitHub(reads, {})
        self.assertEqual(self.preflight(api, FULL_PATH, self.opening())["job"], main_job["id"])
        extra["run_attempt"] = 2
        api = RecordedGitHub(self.preflight_reads(FULL_PATH)[:-1] + [inventory_observation], {})
        with self.assertRaisesRegex(ValueError, "Wrong job inventory"):
            self.preflight(api, FULL_PATH, self.opening())

    def test_preflight_refuses_duplicate_or_missing_required_job(self):
        reads = self.preflight_reads(FULL_PATH)
        inventory = reads[-1][2]
        inventory.update(total_count=2, jobs=inventory["jobs"] * 2)
        with self.assertRaisesRegex(ValueError, "Wrong job inventory"):
            self.preflight(RecordedGitHub(reads, {}), FULL_PATH, self.opening())


    def test_yaml_triggers_are_exact_and_no_write_or_protected_context_is_present(self):
        for path in WORKFLOWS:
            body = Path(path).read_text()
            workflow = yaml.load(body, Loader=yaml.BaseLoader)
            self.assertEqual(workflow["on"], {"push": {"branches": [CI_BRANCH]}})
            self.assertNotIn("secrets.", body)
            self.assertNotIn("secrets:", body)
            self.assertNotIn("environment:", body)
            for definition in (workflow, *workflow["jobs"].values()):
                self.assertTrue(all(value == "read" for value in definition.get("permissions", {}).values()))
            for definition in workflow["jobs"].values():
                self.assertIn("github.run_attempt == '1'", definition["if"])
                self.assertIn("refs/heads/" + CI_BRANCH, definition["if"])
                self.assertNotIn(PR_BRANCH, definition["if"])
        for name in ("novaos-build100-protected.yml", "novaos-build100-publication.yml"):
            workflow = yaml.load((Path(".github/workflows") / name).read_text(), Loader=yaml.BaseLoader)
            self.assertTrue(all(job["if"] == "${{ false }}" for job in workflow["jobs"].values()))
