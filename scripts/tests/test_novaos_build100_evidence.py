import copy
from dataclasses import replace
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
import sys
import unittest
from xml.etree import ElementTree as ET
from zipfile import ZIP_DEFLATED, ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import novaos_build100_evidence as gate
from test_novaos_build100_upgrade_receipts import synthetic_debug_phase_reports


SOURCE = "1" * 40
TREE = "2" * 40
DIGEST = "3" * 64
SDK = json.dumps({"api_level": 37, "preview": False})
CAPTURE = "2026-12-06T01:06:00Z"


def instrument(count=1, groups=(), marker=""):
    classes = "\n".join(f"INSTRUMENTATION_STATUS: class={gate.PACKAGE}.{group}" for group in sorted(groups))
    noun = "tests" if count != 1 else "test"
    return f"{classes}\n{marker}\nOK ({count} {noun})\nINSTRUMENTATION_CODE: -1\n"


def names(group, count):
    return {f"{gate.PACKAGE}.{group}#case{number}" for number in range(count)}


def junit(cases, skipped=0, *, wrapped=False):
    suite = ET.Element("testsuite", tests=str(len(cases)), failures="0", errors="0", skipped=str(skipped))
    for identity in sorted(cases):
        classname, method = identity.split("#")
        ET.SubElement(suite, "testcase", classname=classname, name=method)
    if wrapped:
        document = ET.Element("testsuites", tests=str(len(cases)), failures="0", errors="0", skipped="0")
        document.append(suite)
        return ET.tostring(document)
    return ET.tostring(suite)


def files_for_focused():
    files = {"novaos2/source.txt": f"{SOURCE}\n{TREE}\n", "novaos2/sdk.txt": "37\n",
             "novaos2/android17-sdk.json": SDK,
             "novaos2/instrumentation.txt": instrument(44, gate.FOCUSED_GROUPS),
             "test-results/testDebugUnitTest/TEST-Jvm.xml": junit(names("Jvm", 809)),
             "home2-evidence/launcher-process-70/receipt.txt":
                 f"source={SOURCE}\napi=37\nold_pid=10\nnew_pid=11\nresult=PASS\n",
             "novaos2/wave-b-restart/receipt.txt":
                 f"source={SOURCE}\napi=37\nseed_pid=20\nverify_pid=21\nrecords_sha256={DIGEST}\nresult=PASS\n"}
    for folder in gate.GUARDIAN_REPORTS.values():
        files[f"home2-evidence/{folder}/result.txt"] = "1/1 PASS\n"
    for phase, pid in (("seed", 20), ("verify", 21)):
        files[f"novaos2/wave-b-restart/{phase}.txt"] = instrument(
            marker=f"INSTRUMENTATION_STATUS: waveBMarker={pid}:{DIGEST}")
    return files


def files_for_full():
    required = gate.WAVE_B_CASES | gate.TOR_CONTROL_CASES | gate.REFUSALS | gate.TOR_ORIGINS.keys()
    broad = required | names("Broad", 1171 - len(required))
    vpn = {f"{gate.VPN_CLASSES[0]}#case1", f"{gate.VPN_CLASSES[0]}#case2", f"{gate.VPN_CLASSES[1]}#case1"}
    tor = {f"{gate.TOR_CLASS}#case1", f"{gate.TOR_CLASS}#case2"}
    owned = names("Owned", 153)
    guardian = {f"{classname}#test" for classname in gate.GUARDIAN_REPORTS}
    inventory = broad | vpn | tor | owned | guardian | gate.LAUNCHER_CASES | gate.BACKUP_CASES
    discovery = []
    for identity in sorted(inventory):
        classname, method = identity.split("#")
        discovery.extend((f"INSTRUMENTATION_STATUS: class={classname}", f"INSTRUMENTATION_STATUS: test={method}",
                          "INSTRUMENTATION_STATUS_CODE: 1"))
    discovery.append(instrument(len(inventory)))
    files = {"full99/source-sha.txt": SOURCE, "full99/source-tree.txt": TREE, "full99/sdk.txt": "37",
             "full99/android17-sdk.json": SDK, "full99/runtime-exit-status.txt": "0",
             "full99/debug-apk-badging.txt": badging(71, "1.7.38.7-TEST-ONLY"),
             "full99/discovery.txt": "\n".join(discovery),
             "full99/broad-results/batch-1/TEST-broad.xml": junit(broad, wrapped=True),
             "hidden-space/routes/vpn/TEST-vpn.xml": junit(vpn), "hidden-space/routes/tor/TEST-tor.xml": junit(tor),
             "evidence179/android-results/TEST-owned.xml": junit(owned),
             "test-results/testDebugUnitTest/TEST-Jvm.xml": junit(names("Jvm", 809))}
    for classname, folder in gate.GUARDIAN_REPORTS.items():
        files[f"home2-evidence/{folder}/reports/TEST-guardian.xml"] = junit({f"{classname}#test"})
    files["full99/receipt.json"] = json.dumps({
        "source_sha": SOURCE, "source_tree": TREE, "api_level": 37, "decision": "PASS", "version_name": "2.1.0",
        "version_code": 100, "debug_apk_version_name": "1.7.38.7-TEST-ONLY", "debug_apk_version_code": 71,
        "android_cases": len(inventory), "broad_cases": len(broad), "owned_route_cases": len(owned), "jvm_cases": 809,
        "wave_b_cases": sorted(gate.WAVE_B_CASES), "backup_restart_boundaries": 8, "guardian_checkpoints": 2,
        "tor_refusal_cases": sorted(gate.REFUSALS), "tor_origin_completed_gets": dict.fromkeys(gate.TOR_ORIGINS, 1),
    })
    return files


def badging(code, version):
    return f"package: name='{gate.DEBUG_PACKAGE}' versionCode='{code}' versionName='{version}'\n"


def files_for_debug():
    files = {"receipt.txt": f"source={SOURCE}\ntree={TREE}\nbaseline_source={gate.BASELINE}\n"
             "transport=disposable-debug-package-replacement\napi=37\nresult=PASS\n",
             "baseline-badging.txt": badging(99, "2.0.0"), "candidate-badging.txt": badging(100, "2.1.0"),
             "android17-sdk.json": SDK,
             "installed-version.txt": "  versionCode=100 minSdk=37 targetSdk=37\n  versionName=2.1.0\n",
             "downgrade.txt": "Failure [INSTALL_FAILED_VERSION_DOWNGRADE]\n"}
    return files | synthetic_debug_phase_reports(SOURCE, TREE)


def job_record(run, attempt, job, name, steps, minute=2, seconds=(1, 3)):
    start, end = (f"2026-12-06T01:{minute:02d}:{second:02d}Z" for second in seconds)
    return {"run_id": run, "run_attempt": attempt, "id": job, "head_sha": SOURCE, "head_branch": gate.BRANCH, "name": name,
            "status": "completed", "conclusion": "success", "started_at": start, "completed_at": end,
            "steps": [{"name": step, "status": "completed", "conclusion": "success",
                       "started_at": start, "completed_at": end}
                      for step in sorted(steps)]}


def run_record(run, attempt, path, conclusion="success"):
    repo = {"id": gate.REPO_ID, "full_name": gate.REPO}
    completed = 29 if path == gate.FULL_PATH and attempt == 1 else 4
    return {"id": run, "run_number": run, "run_attempt": attempt, "head_sha": SOURCE, "head_commit": {"tree_id": TREE},
            "head_branch": gate.BRANCH, "event": "push", "head_repository": repo, "repository": repo,
            "workflow_id": gate.WORKFLOW_IDS[path], "path": path, "status": "completed", "conclusion": conclusion,
            "created_at": "2026-12-06T01:00:00Z", "run_started_at": f"2026-12-06T01:{attempt + 1:02d}:00Z",
            "updated_at": f"2026-12-06T01:{attempt + 1:02d}:{completed:02d}Z"}


def evidence(files, run, attempt, job, artifact, path, job_name, steps, artifact_name, conclusion="success"):
    stream = BytesIO()
    with ZipFile(stream, "w", compression=ZIP_DEFLATED) as archive:
        for name, value in files.items():
            archive.writestr(name, value)
    data = stream.getvalue()
    digest = sha256(data).hexdigest()
    pin = gate.ArtifactPin(run, attempt, job, artifact, digest)
    minute = attempt + 1
    seconds = (12, 15) if job_name == gate.DEBUG_JOB else (1, 3)
    completed = seconds[1]
    uploaded = f"2026-12-06T01:{minute:02d}:{completed:02d}Z"
    log = f"2026-12-06T01:{minute:02d}:{completed - 1:02d}.9462741Z SHA256 digest of uploaded artifact zip is {digest}\n"
    log += (f"2026-12-06T01:{minute:02d}:{completed:02d}.4106266Z Artifact {artifact_name} has been successfully uploaded! "
            f"Final size is {len(data)} bytes. Artifact ID is {artifact}\n")
    log += (f"2026-12-06T01:{minute:02d}:{completed:02d}.4111131Z Artifact download URL: "
            f"https://github.com/{gate.REPO}/actions/runs/{run}/artifacts/{artifact}\n")
    return gate.ArtifactEvidence(
        pin, run_record(run, attempt, path, conclusion),
        job_record(run, attempt, job, job_name, steps, minute, seconds),
        {"id": artifact, "name": artifact_name, "expired": False, "digest": "sha256:" + digest,
         "size_in_bytes": len(data), "created_at": uploaded, "updated_at": uploaded,
         "workflow_run": {"id": run, "head_sha": SOURCE, "head_branch": gate.BRANCH,
                          "repository_id": gate.REPO_ID, "head_repository_id": gate.REPO_ID}}, log, data,
    )


def focused_evidence(files=None):
    return evidence(files if files is not None else files_for_focused(), 101, 1, 11, 21, gate.FOCUSED_PATH,
                    gate.FOCUSED_JOB, gate.DEVELOPMENT_STEPS, "novaos2-api37-evidence")


def full_evidence(files=None):
    return evidence(files if files is not None else files_for_full(), 102, 4, 12, 22, gate.FULL_PATH,
                    gate.FULL_JOB, gate.FULL_STEPS, "novaos-wave-b-full-security-evidence")


def debug_evidence(files=None):
    return evidence(files if files is not None else files_for_debug(), 102, 1, 13, 23, gate.FULL_PATH,
                    gate.DEBUG_JOB, gate.DEBUG_STEPS, "novaos-wave-b-debug-upgrade-evidence")


def prerequisite_log(pin, stamp="2026-12-06T01:02:07.9462741Z"):
    record = {"source": SOURCE, "tree": TREE, "run": pin.run, "attempt": pin.attempt, "artifact": pin.artifact,
              "digest": "sha256:" + pin.sha256, "decision": "PASS"}
    return "\n".join(f"{stamp} {line}" for line in json.dumps(record, indent=2).splitlines())


def attempt_entry(run, jobs, outcomes=(), *, paginate=False):
    groups = (jobs[:2], jobs[2:]) if paginate else (jobs,)
    return {"run": run, "job_pages": [{"total_count": len(jobs), "jobs": group} for group in groups],
            "outcomes": list(outcomes)}


def lane_inventory(workflow, runs, prior=(), *, page_size=1):
    return {"scope": gate.run_inventory_scope(workflow, SOURCE, TREE, CAPTURE, page_size),
            "pages": [{"page": page + 1, "total_count": len(runs), "workflow_runs": runs[start:start + page_size]}
                      for page, start in enumerate(range(0, len(runs), page_size))],
            "prior_attempts": list(prior)}


def focused_artifacts(focused):
    return {"url": f"https://api.github.com/repos/{gate.REPO}/actions/runs/{focused.pin.run}/artifacts",
            "per_page": 100, "total_count": 1, "artifacts": [focused.artifact]}


def failure_log(*lines):
    return "".join(f"2026-12-06T01:02:02.123Z {line}\n" for line in lines)


def earlier_full_attempts(debug):
    history = []
    for attempt in range(1, 4):
        jobs = [job_record(102, attempt, 30 + attempt, gate.PREREQUISITE_JOB, {gate.PREREQUISITE_STEP}, seconds=(5, 8)),
                dict(debug.job, id=40 + attempt, run_attempt=attempt) if attempt != 1 else debug.job,
                job_record(102, attempt, 50 + attempt, gate.REPRODUCTION_JOB, (), seconds=(10, 16)),
                job_record(102, attempt, 60 + attempt, gate.COMPARISON_JOB, (), seconds=(17, 21)),
                job_record(102, attempt, 70 + attempt, gate.FULL_JOB, (), seconds=(22, 26))]
        run = debug.run if attempt == 1 else run_record(102, attempt, gate.FULL_PATH)
        history.append(attempt_entry(run, jobs))
    return history


class Build100EvidenceTest(unittest.TestCase):
    def setUp(self):
        full = full_evidence()
        focused = focused_evidence()
        debug = debug_evidence()
        jobs = [full.job, job_record(102, 4, 14, gate.PREREQUISITE_JOB, {gate.PREREQUISITE_STEP}, seconds=(5, 8)),
                dict(debug.job, id=15, run_attempt=4),
                job_record(102, 4, 74, gate.REPRODUCTION_JOB, (), seconds=(10, 16)),
                job_record(102, 4, 75, gate.COMPARISON_JOB, (), seconds=(17, 21))]
        history = {"focused": [attempt_entry(focused.run, [focused.job])],
                   "full": earlier_full_attempts(debug) + [attempt_entry(full.run, jobs, paginate=True)]}
        older = run_record(100, 1, gate.FULL_PATH) | {"created_at": "2026-12-05T23:00:00Z"}
        older_jobs = [job_record(100, 1, 80, gate.PREREQUISITE_JOB, {gate.PREREQUISITE_STEP}, seconds=(5, 8)),
                      job_record(100, 1, 81, gate.DEBUG_JOB, gate.DEBUG_STEPS, seconds=(12, 15)),
                      job_record(100, 1, 82, gate.REPRODUCTION_JOB, (), seconds=(10, 16)),
                      job_record(100, 1, 83, gate.COMPARISON_JOB, (), seconds=(17, 21)),
                      job_record(100, 1, 84, gate.FULL_JOB, {"Run complete Android 17 security regression"},
                                 seconds=(22, 26))]
        inventory = {"captured_at": CAPTURE, "focused": lane_inventory(gate.FOCUSED_PATH, [focused.run]),
                     "full": lane_inventory(gate.FULL_PATH, [full.run, older],
                                            [{"run_id": older["id"], "attempts": [attempt_entry(older, older_jobs)]}])}
        self.inputs = {"focused": focused, "full": full, "debug": debug, "latest_focused": focused.run,
                       "latest_full": full.run, "attempt_history": history,
                       "run_inventory": inventory, "focused_artifact_inventory": focused_artifacts(focused),
                       "effective_jobs": {"total_count": len(jobs), "jobs": jobs},
                       "prerequisite_job_id": 14, "effective_debug_job_id": 15,
                       "prerequisite_log": prerequisite_log(focused.pin), "effective_debug_upload_log": debug.upload_log}

    def verify(self, **changes):
        return gate.verify_candidate_evidence(SOURCE, TREE, **(self.inputs | changes))

    def test_passes_with_complete_successful_history_and_original_debug_job(self):
        result = self.verify()
        self.assertEqual(result["focused"], {"android_cases": 44, "jvm_cases": 809})
        self.assertEqual(result["full"]["android_cases"], 1335)
        debug = result["debug"]
        self.assertEqual((debug["baseline_code"], debug["candidate_code"], debug["debug_only"]), (99, 100, True))
        self.assertEqual(debug["phase_binding"], "verified")

    def test_complete_inventory_with_a_second_eligible_focused_run_is_rejected(self):
        chosen = self.inputs["latest_focused"]
        older = run_record(99, 1, gate.FOCUSED_PATH) | {"created_at": "2026-12-05T23:00:00Z"}
        older_jobs = [job_record(99, 1, 9, gate.FOCUSED_JOB, gate.DEVELOPMENT_STEPS)]
        focused = lane_inventory(gate.FOCUSED_PATH, [chosen, older],
                                 [{"run_id": older["id"], "attempts": [attempt_entry(older, older_jobs)]}])
        inventory = self.inputs["run_inventory"] | {"focused": focused}
        with self.assertRaisesRegex(ValueError, "exactly one eligible focused run"):
            self.verify(run_inventory=inventory)

    def test_complete_focused_artifact_listing_must_contain_only_the_pinned_record(self):
        listing = self.inputs["focused_artifact_inventory"]
        [selected] = listing["artifacts"]
        extra = dict(selected, id=99, name="another-artifact", expired=True)
        for total, records in ((0, []), (2, [selected]), (2, [selected, extra]), (1, [selected, extra]),
                               (True, [selected])):
            with self.subTest(total=total, count=len(records)), self.assertRaisesRegex(ValueError, "exactly one artifact"):
                self.verify(focused_artifact_inventory=dict(listing, total_count=total, artifacts=records))
        with self.assertRaisesRegex(ValueError, "sole focused artifact record differs"):
            self.verify(focused_artifact_inventory=dict(listing, artifacts=[extra]))
        for url in (listing["url"] + "?name=novaos2-api37-evidence", listing["url"].replace("runs/101/", "runs/99/")):
            with self.subTest(url=url), self.assertRaisesRegex(ValueError, "unfiltered artifact inventory"):
                self.verify(focused_artifact_inventory=dict(listing, url=url))

    def test_prerequisite_must_follow_focused_completion_and_artifact_availability(self):
        focused = self.inputs["focused"]
        jobs = self.inputs["effective_jobs"]["jobs"]
        job = copy.deepcopy(jobs[1])
        job["started_at"] = job["steps"][0]["started_at"] = "2026-12-06T01:02:04Z"
        for edits, stamp in (
            ({"run": dict(focused.run, updated_at="2026-12-06T01:02:04.123456Z")},
             "2026-12-06T01:02:04.123456999Z"),
            ({"artifact": dict(focused.artifact, created_at="2026-12-06T01:02:08Z")},
             "2026-12-06T01:02:07.9462741Z"),
        ):
            with self.subTest(stamp=stamp), self.assertRaisesRegex(ValueError, "predates the focused run completion or artifact"):
                gate.check_focused_prerequisite(job, prerequisite_log(focused.pin, stamp), replace(focused, **edits),
                                               SOURCE, TREE, jobs)

    def test_prerequisite_readiness_uses_the_exact_focused_upload_witness(self):
        focused = self.inputs["focused"]
        later_job = copy.deepcopy(focused.job)
        later_job["completed_at"] = "2026-12-06T01:02:09Z"
        upload = next(step for step in later_job["steps"] if step["name"] == gate.UPLOAD)
        upload["completed_at"] = later_job["completed_at"]
        late = replace(focused, job=later_job, upload_log=focused.upload_log.replace("01:02:03.", "01:02:09."))
        jobs = self.inputs["effective_jobs"]["jobs"]
        with self.assertRaisesRegex(ValueError, "predates the focused run completion or artifact"):
            gate.check_focused_prerequisite(jobs[1], self.inputs["prerequisite_log"], late, SOURCE, TREE, jobs)

    def test_prerequisite_receipt_cannot_move_outside_its_step_or_hide_duplicate_json(self):
        focused = self.inputs["focused"]
        log = self.inputs["prerequisite_log"]
        for stamp in ("2026-12-06T01:02:04.999999999Z", "2026-12-06T01:02:09Z"):
            with self.subTest(stamp=stamp), self.assertRaisesRegex(ValueError, "inside its successful step and job"):
                self.verify(prerequisite_log=prerequisite_log(focused.pin, stamp))
        duplicate = log.replace('  "decision": "PASS"', '  "decision": "BLOCK", "decision": "PASS"')
        with self.assertRaisesRegex(ValueError, "Duplicate key in the prerequisite PASS receipt"):
            self.verify(prerequisite_log=duplicate)
        spliced = log.replace("{\n", '{\n2026-12-06T01:02:03Z   "unexpected": true,\n', 1)
        with self.assertRaisesRegex(ValueError, "crosses noncontiguous timestamped log lines"):
            self.verify(prerequisite_log=spliced)

    def test_same_second_prerequisite_receipt_is_bounded_by_runner_cleanup(self):
        job = copy.deepcopy(self.inputs["effective_jobs"]["jobs"][1])
        log = prerequisite_log(self.inputs["focused"].pin, "2026-12-06T01:02:08.9462741Z")
        with self.assertRaisesRegex(ValueError, "ambiguous or after its runner step ended"):
            gate.prerequisite_receipt(job, log)
        job["steps"].append(dict(job["steps"][0], name="Post Run actions/checkout@v4",
                                 started_at=job["steps"][0]["completed_at"]))
        with self.assertRaisesRegex(ValueError, "ambiguous or after its runner step ended"):
            gate.prerequisite_receipt(job, log)
        with self.assertRaisesRegex(ValueError, "ambiguous or after its runner step ended"):
            gate.prerequisite_receipt(job, "2026-12-06T01:02:08.9462740Z Post job cleanup.\n" + log)
        receipt, _, _ = gate.prerequisite_receipt(job, log + "\n2026-12-06T01:02:08.9462742Z Post job cleanup.")
        self.assertEqual(receipt["decision"], "PASS")

    def test_effective_jobs_must_follow_precise_prerequisite_and_reviewed_job_edges(self):
        focused = self.inputs["focused"]
        for name, start in ((gate.DEBUG_JOB, "2026-12-06T01:02:07.946274Z"),
                            (gate.COMPARISON_JOB, "2026-12-06T01:02:15Z"),
                            (gate.FULL_JOB, "2026-12-06T01:02:20Z")):
            jobs = copy.deepcopy(self.inputs["effective_jobs"]["jobs"])
            next(job for job in jobs if job["name"] == name)["started_at"] = start
            with self.subTest(name=name), self.assertRaisesRegex(ValueError, "does not provably follow its reviewed prerequisite"):
                gate.check_focused_prerequisite(jobs[1], self.inputs["prerequisite_log"], focused, SOURCE, TREE, jobs)

    def test_effective_job_edges_reject_same_second_completion_and_start(self):
        for earlier, later in ((gate.PREREQUISITE_JOB, gate.DEBUG_JOB), (gate.PREREQUISITE_JOB, gate.REPRODUCTION_JOB),
                               (gate.REPRODUCTION_JOB, gate.COMPARISON_JOB), (gate.COMPARISON_JOB, gate.FULL_JOB)):
            jobs = copy.deepcopy(self.inputs["effective_jobs"]["jobs"])
            by_name = {job["name"]: job for job in jobs}
            by_name[later]["started_at"] = by_name[earlier]["completed_at"]
            with self.subTest(earlier=earlier, later=later), self.assertRaisesRegex(
                    ValueError, "does not provably follow its reviewed prerequisite"):
                gate.check_focused_prerequisite(by_name[gate.PREREQUISITE_JOB], self.inputs["prerequisite_log"],
                                               self.inputs["focused"], SOURCE, TREE, jobs)

    def test_effective_job_edges_accept_touching_fractional_precision_bounds(self):
        jobs = copy.deepcopy(self.inputs["effective_jobs"]["jobs"])
        by_name = {job["name"]: job for job in jobs}
        by_name[gate.REPRODUCTION_JOB]["completed_at"] = "2026-12-06T01:02:16.123456Z"
        comparison = by_name[gate.COMPARISON_JOB]
        comparison["started_at"] = "2026-12-06T01:02:16.123456999Z"
        args = (by_name[gate.PREREQUISITE_JOB], self.inputs["prerequisite_log"], self.inputs["focused"], SOURCE, TREE, jobs)
        with self.assertRaisesRegex(ValueError, "does not provably follow its reviewed prerequisite"):
            gate.check_focused_prerequisite(*args)
        comparison["started_at"] = "2026-12-06T01:02:16.123457Z"
        gate.check_focused_prerequisite(*args)

    def test_rejects_newer_failed_attempt_and_stale_prerequisite(self):
        with self.assertRaisesRegex(ValueError, "attempt 4"):
            self.verify(latest_full=dict(self.inputs["latest_full"], run_attempt=5, conclusion="failure"))
        with self.assertRaisesRegex(ValueError, "attempt 1"):
            self.verify(latest_focused=dict(self.inputs["latest_focused"], run_attempt=2, conclusion="failure"))
        page = copy.deepcopy(self.inputs["effective_jobs"])
        page["jobs"][1]["run_attempt"] = 1
        with self.assertRaisesRegex(ValueError, "focused prerequisite job"):
            self.verify(effective_jobs=page)

    def test_rejects_missing_reordered_and_incomplete_attempt_history(self):
        for corruption, error in (("missing", "Incomplete ordered attempt history"),
                                  ("reordered", "Wrong source, workflow or conclusion"),
                                  ("lost page", "Incomplete attempt job inventory"),
                                  ("duplicate page", "Duplicate attempt job"),
                                  ("reused job id", "repeats a job ID across attempts")):
            with self.subTest(corruption=corruption), self.assertRaisesRegex(ValueError, error):
                ledger = copy.deepcopy(self.inputs["attempt_history"])
                full = ledger["full"]
                if corruption == "missing":
                    full.pop(0)
                elif corruption == "reordered":
                    full[0], full[1] = full[1], full[0]
                elif corruption == "lost page":
                    full[-1]["job_pages"].pop()
                elif corruption == "duplicate page":
                    full[-1]["job_pages"].append(full[-1]["job_pages"][0])
                else:
                    full[2]["job_pages"][0]["jobs"][0]["id"] = full[0]["job_pages"][0]["jobs"][0]["id"]
                self.verify(attempt_history=ledger)

    def history_with_prior_failure(self, job_name, step, classification, *messages):
        history = copy.deepcopy(self.inputs["attempt_history"])
        row = history["full"][0]
        job = next(job for page in row["job_pages"] for job in page["jobs"] if job["name"] == job_name)
        row["run"]["conclusion"] = job["conclusion"] = "failure"
        started_at = job["started_at"]
        job["steps"] = [{"name": step, "status": "completed", "conclusion": "failure",
                         "started_at": started_at, "completed_at": job["completed_at"]}]
        row["outcomes"].append({"job": job["id"], "step": step, "classification": classification,
                                "log": "".join(f"{started_at} {message}\n" for message in messages)})
        return history

    def test_rejects_missing_prior_failure_dispositions(self):
        history = self.history_with_prior_failure(gate.COMPARISON_JOB, "Prepare SDK and build", "unresolved")
        history["full"][0]["outcomes"].clear()
        with self.assertRaisesRegex(ValueError, "attempt is unaccounted for"):
            self.verify(attempt_history=history)

    def test_no_cancellation_passes_through_a_label_or_generic_runner_log(self):
        for jobs, outcomes, error in (
            ([], [], "attempt is unaccounted for"),
            ([], [{"job": None, "step": None, "classification": "cancelled", "log": ""}],
             "no verified causal evidence"),
            ([job_record(102, 2, 79, gate.FULL_JOB, ()) | {"conclusion": "cancelled"}],
             [{"job": 79, "step": None, "classification": "cancelled",
               "log": failure_log("##[error]The operation was canceled.")}], "no verified causal evidence"),
        ):
            with self.subTest(outcomes=outcomes), self.assertRaisesRegex(ValueError, error):
                ledger = copy.deepcopy(self.inputs["attempt_history"])
                ledger["full"][1] = attempt_entry(run_record(102, 2, gate.FULL_PATH, "cancelled"), jobs, outcomes)
                self.verify(attempt_history=ledger)

    def test_run_inventory_rejects_extra_filters_and_partial_or_duplicate_pages(self):
        cases = {"hidden lower bound": "scope differs", "wrong scope": "scope differs",
                 "partial pages": "Incomplete or extra", "duplicate runs": "Duplicate run ID",
                 "changed total": "page count changed", "search cap": "filtered search cap"}
        for defect, error in cases.items():
            with self.subTest(defect=defect), self.assertRaisesRegex(ValueError, error):
                inventory = copy.deepcopy(self.inputs["run_inventory"])
                full = inventory["full"]
                if defect == "hidden lower bound":
                    full["scope"]["created"] = "2026-12-06T00:59:59Z.." + CAPTURE
                elif defect == "wrong scope":
                    full["scope"]["status"] = "success"
                elif defect == "partial pages":
                    full["pages"].pop()
                elif defect == "duplicate runs":
                    full["pages"][1]["workflow_runs"][0] = full["pages"][0]["workflow_runs"][0]
                elif defect == "changed total":
                    full["pages"][1]["total_count"] = 1
                else:
                    full["pages"][0]["total_count"] = gate.FILTERED_RUN_LIMIT
                self.verify(run_inventory=inventory)

    def test_run_inventory_reconciles_every_prior_run_and_blocks_actual_prior_assertion(self):
        inventory = copy.deepcopy(self.inputs["run_inventory"])
        full = inventory["full"]
        prior = full["prior_attempts"].pop()
        with self.assertRaisesRegex(ValueError, "prior same-source run is missing"):
            self.verify(run_inventory=inventory)
        full["prior_attempts"].append(prior)
        row = prior["attempts"][0]
        job = row["job_pages"][0]["jobs"][-1]
        [step] = job["steps"]
        step["conclusion"] = job["conclusion"] = row["run"]["conclusion"] = "failure"
        row["outcomes"].append({"job": job["id"], "step": step["name"], "classification": "semantic_assertion",
                                "log": f"{job['started_at']} java.lang.AssertionError: launcher not restored\n"})
        with self.assertRaisesRegex(ValueError, "authenticated independent disposition"):
            self.verify(run_inventory=inventory)

    def test_run_inventory_rejects_later_run_even_when_selected_run_still_passes(self):
        chosen = self.inputs["latest_full"]
        for conclusion in ("success", "failure", "cancelled"):
            with self.subTest(conclusion=conclusion), self.assertRaisesRegex(ValueError, "later same-source workflow run"):
                later = run_record(103, 1, gate.FULL_PATH, conclusion)
                inventory = self.inputs["run_inventory"] | {"full": lane_inventory(gate.FULL_PATH, [later, chosen])}
                self.verify(run_inventory=inventory)

    def test_run_inventory_rejects_changed_run_state_and_out_of_bounds_time(self):
        with self.assertRaisesRegex(ValueError, "Run state differs"):
            self.verify(latest_focused=dict(self.inputs["latest_focused"], updated_at="2026-12-06T01:02:05Z"))
        inventory = copy.deepcopy(self.inputs["run_inventory"])
        inventory["focused"]["pages"][0]["workflow_runs"][0]["updated_at"] = "2026-12-06T01:06:00.000001Z"
        with self.assertRaisesRegex(ValueError, "timestamps are out of order or after inventory capture"):
            self.verify(run_inventory=inventory)

    def test_run_inventory_rejects_started_job_after_its_observed_attempt_ended(self):
        history = copy.deepcopy(self.inputs["attempt_history"])
        history["focused"][0]["job_pages"][0]["jobs"][0]["completed_at"] = "2026-12-06T01:02:05Z"
        with self.assertRaisesRegex(ValueError, "Job timestamps are outside its run history"):
            self.verify(attempt_history=history)

    def test_selecting_a_reused_job_as_the_original_uploader_fails_closed(self):
        full = self.inputs["full"]
        carried = copy.deepcopy(full.job)
        carried["started_at"] = "2026-12-06T01:04:59Z"
        history = copy.deepcopy(self.inputs["attempt_history"])
        history["full"][-1]["job_pages"][0]["jobs"][0] = carried
        effective = copy.deepcopy(self.inputs["effective_jobs"])
        effective["jobs"][0] = carried
        with self.assertRaisesRegex(ValueError, "Artifact timestamps are outside"):
            self.verify(full=replace(full, job=carried), attempt_history=history, effective_jobs=effective)

    def test_prior_test_assertion_cannot_be_hidden_or_overridden_by_green_rerun(self):
        for label in ("maven_rate_limit", "semantic_assertion", "independent approval claimed by caller"):
            with self.subTest(label=label), self.assertRaisesRegex(ValueError, "authenticated independent disposition"):
                history = self.history_with_prior_failure(gate.COMPARISON_JOB, "Run feature tests", label,
                                                          "java.lang.AssertionError: document never loaded")
                self.verify(attempt_history=history)

    def test_partial_maven_and_tor_logs_are_never_a_resolved_attempt(self):
        # Each fragment resembles the end of a previous accepted log, with no
        # evidence for what occurred before the first line that was retained.
        cases = (
            (gate.COMPARISON_JOB, "Prepare SDK and build", "maven_rate_limit",
             "FAILURE: Build failed with an exception.", "* What went wrong:",
             "  > Could not get resource 'https://repo.maven.apache.org/maven2/test'.",
             "  > Could not GET https://repo.maven.apache.org/maven2/test. Received status code 429",
             "* Try:", "BUILD FAILED in 6s"),
            (gate.FULL_JOB, "Start disposable security fixtures", "tor_fixture_timeout",
             "Traceback (most recent call last):", "  scripts/ci_onion_probe.py", "TimeoutError: timed out"),
        )
        for job, step, label, *fragment in cases:
            for prefix in ((), ("##[group]Run the complete step", "Original job output before the failure")):
                with self.subTest(label=label, retained_prefix=bool(prefix)), self.assertRaisesRegex(
                        ValueError, "requires an authenticated independent disposition covering the complete failed step"):
                    history = self.history_with_prior_failure(job, step, label, *prefix, *fragment,
                                                              "##[error]Process completed with exit code 1.")
                    self.verify(attempt_history=history)

    def test_failed_step_requires_its_own_raw_log_even_while_admission_is_blocked(self):
        history = self.history_with_prior_failure(gate.FULL_JOB, "Start disposable security fixtures", "unresolved")
        failure = history["full"][0]["outcomes"][0]
        for log in ("", "TimeoutError: timed out", "2026-12-06T01:59:00Z TimeoutError: timed out\n"):
            with self.subTest(log=log), self.assertRaisesRegex(ValueError, "Missing raw failed-job log"):
                failure["log"] = log
                self.verify(attempt_history=history)

    def test_nominal_success_cannot_hide_failed_cancelled_or_unknown_steps(self):
        for conclusion in ("failure", "cancelled", "neutral"):
            with self.subTest(conclusion=conclusion), self.assertRaisesRegex(
                    ValueError, "non-passing job or step|unknown completed attempt step"):
                ledger = copy.deepcopy(self.inputs["attempt_history"])
                comparison = ledger["full"][-1]["job_pages"][-1]["jobs"][-1]
                comparison["steps"] = [{"name": "Run same isolated cases", "status": "completed", "conclusion": conclusion}]
                self.verify(attempt_history=ledger)

    def test_only_exact_final_and_original_job_payloads_can_supply_artifacts(self):
        effective = copy.deepcopy(self.inputs["effective_jobs"])
        effective["jobs"][-1]["id"] = 999
        with self.assertRaisesRegex(ValueError, "Effective full jobs differ"):
            self.verify(effective_jobs=effective)
        debug = self.inputs["debug"]
        with self.assertRaisesRegex(ValueError, "Originating artifact job 13 differs"):
            self.verify(debug=replace(debug, job=dict(debug.job, runner_name="other-runner")))

    def test_linked_records_reject_numeric_type_aliases(self):
        focus = self.inputs["focused"]
        for metadata in (
            dict(focus.artifact, id=float(focus.pin.artifact)),
            dict(focus.artifact, size_in_bytes=float(len(focus.archive))),
            dict(focus.artifact, workflow_run=dict(focus.artifact["workflow_run"], repository_id=float(gate.REPO_ID))),
        ):
            with self.subTest(metadata=metadata), self.assertRaisesRegex(ValueError, "artifact metadata"):
                changed = replace(focus, artifact=metadata)
                self.verify(focused=changed, focused_artifact_inventory=focused_artifacts(changed))
        with self.assertRaisesRegex(ValueError, "Run state differs"):
            self.verify(latest_focused=dict(focus.run, run_number=float(focus.run["run_number"])))
        effective = copy.deepcopy(self.inputs["effective_jobs"])
        effective["jobs"][-1]["id"] = float(effective["jobs"][-1]["id"])
        with self.assertRaisesRegex(ValueError, "Effective full jobs differ"):
            self.verify(effective_jobs=effective)

    def test_rejects_skipped_effective_prerequisite_step(self):
        page = copy.deepcopy(self.inputs["effective_jobs"])
        page["jobs"][1]["steps"][0]["conclusion"] = "skipped"
        with self.assertRaisesRegex(ValueError, "focused prerequisite step"):
            self.verify(effective_jobs=page)

    def test_requires_archive_bytes_and_original_upload_log(self):
        debug = self.inputs["debug"]
        with self.assertRaisesRegex(ValueError, "Archive SHA-256 mismatch"):
            self.verify(debug=replace(debug, archive=b"!" + debug.archive[1:]))
        with self.assertRaisesRegex(ValueError, "job upload witness.*job 13"):
            self.verify(debug=replace(debug, upload_log=debug.upload_log.replace("artifacts/23", "artifacts/24")))
        with self.assertRaisesRegex(ValueError, "job upload witness.*job 13"):
            self.verify(debug=replace(debug, upload_log=debug.upload_log.replace("01:02:15.", "01:02:16.")))
        with self.assertRaisesRegex(ValueError, "artifact metadata"):
            self.verify(debug=replace(debug, artifact=dict(debug.artifact, id=24)))
        with self.assertRaisesRegex(ValueError, "debug upgrade job 13 on attempt 1"):
            self.verify(debug=replace(debug, job=self.inputs["effective_jobs"]["jobs"][2]))

    def test_rejects_swapped_passing_focused_and_debug_evidence(self):
        focused = evidence(files_for_focused(), 103, 1, 16, 24, gate.FOCUSED_PATH, gate.FOCUSED_JOB,
                           gate.DEVELOPMENT_STEPS, "novaos2-api37-evidence")
        history = self.inputs["attempt_history"] | {"focused": [attempt_entry(focused.run, [focused.job])]}
        inventory = self.inputs["run_inventory"] | {"focused": lane_inventory(gate.FOCUSED_PATH, [focused.run])}
        with self.assertRaisesRegex(ValueError, "did not consume the pinned focused evidence"):
            self.verify(focused=focused, latest_focused=focused.run, attempt_history=history, run_inventory=inventory,
                        focused_artifact_inventory=focused_artifacts(focused))
        debug = evidence(files_for_debug(), 102, 2, 17, 25, gate.FULL_PATH, gate.DEBUG_JOB,
                         gate.DEBUG_STEPS, "novaos-wave-b-debug-upgrade-evidence")
        with self.assertRaisesRegex(ValueError, "job upload witness.*job 15"):
            self.verify(debug=debug)
        with self.assertRaisesRegex(ValueError, "job upload witness.*job 15"):
            self.verify(effective_debug_upload_log="")

    def test_rejects_wrong_event_branch_path_and_tree(self):
        focused = self.inputs["focused"]
        for edits in ({"event": "pull_request"}, {"head_branch": "main"}, {"path": gate.FULL_PATH},
                      {"head_commit": {"tree_id": "0" * 40}},
                      {"path": gate.FOCUSED_PATH + "@refs/heads/main"},
                      {"workflow_id": gate.WORKFLOW_IDS[gate.FULL_PATH]},
                      {"repository": {"id": 123, "full_name": gate.REPO}},
                      {"head_repository": {"id": 123, "full_name": gate.REPO}}):
            with self.subTest(edits=edits), self.assertRaisesRegex(ValueError, "Wrong source, workflow or conclusion"):
                self.verify(focused=replace(focused, run=focused.run | edits))

    def test_rejects_artifact_from_other_repository_with_same_name_and_digest(self):
        focused = self.inputs["focused"]
        for key in ("repository_id", "head_repository_id"):
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "Wrong or expired.*artifact metadata"):
                artifact = copy.deepcopy(focused.artifact)
                artifact["workflow_run"][key] = 123
                changed = replace(focused, artifact=artifact)
                self.verify(focused=changed, focused_artifact_inventory=focused_artifacts(changed))

    def test_rejects_debug_archive_with_wrong_candidate_version(self):
        files = files_for_debug() | {"candidate-badging.txt": badging(99, "2.0.0")}
        debug = debug_evidence(files)
        with self.assertRaisesRegex(ValueError, "Unexpected debug package identity"):
            self.verify(debug=debug, effective_debug_upload_log=debug.upload_log)

    def test_rejects_skipped_raw_tests_and_false_full_counts(self):
        files = files_for_focused() | {"test-results/testDebugUnitTest/TEST-Jvm.xml": junit(names("Jvm", 809), skipped=1)}
        focused = focused_evidence(files)
        with self.assertRaisesRegex(ValueError, "skipped or miscounted JUnit"):
            self.verify(focused=focused, focused_artifact_inventory=focused_artifacts(focused),
                        prerequisite_log=prerequisite_log(focused.pin))
        files = files_for_full() | {"hidden-space/routes/vpn/TEST-vpn.xml": junit(names("Vpn", 2), skipped=1, wrapped=True)}
        with self.assertRaisesRegex(ValueError, "skipped or miscounted JUnit"):
            self.verify(full=full_evidence(files))
        files = files_for_full()
        receipt = json.loads(files["full99/receipt.json"])
        files["full99/receipt.json"] = json.dumps(dict(receipt, android_cases=1336))
        with self.assertRaisesRegex(ValueError, "Full coverage does not match"):
            self.verify(full=full_evidence(files))


if __name__ == "__main__":
    unittest.main()
