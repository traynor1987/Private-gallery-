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


SOURCE = "1" * 40
TREE = "2" * 40
DIGEST = "3" * 64
SDK = json.dumps({"api_level": 37, "preview": False})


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
             "android17-sdk.json": SDK, "debug-signers.txt": f"{DIGEST}\n" * 3,
             "installed-version.txt": "  versionCode=100 minSdk=37 targetSdk=37\n  versionName=2.1.0\n",
             "downgrade.txt": "Failure [INSTALL_FAILED_VERSION_DOWNGRADE]\n"}
    for phase in ("hidden-seed", "launcher-seed", "hidden-verify", "hidden-restart", "launcher-restart"):
        files[phase + ".txt"] = instrument()
    return files


def job_record(run, attempt, job, name, steps):
    return {"run_id": run, "run_attempt": attempt, "id": job, "head_sha": SOURCE, "head_branch": gate.BRANCH, "name": name,
            "status": "completed", "conclusion": "success",
            "steps": [{"name": step, "status": "completed", "conclusion": "success",
                       "started_at": "2026-12-06T01:02:01Z", "completed_at": "2026-12-06T01:02:03Z"}
                      for step in sorted(steps)]}


def evidence(files, run, attempt, job, artifact, path, job_name, steps, artifact_name, conclusion="success"):
    stream = BytesIO()
    with ZipFile(stream, "w", compression=ZIP_DEFLATED) as archive:
        for name, value in files.items():
            archive.writestr(name, value)
    data = stream.getvalue()
    digest = sha256(data).hexdigest()
    pin = gate.ArtifactPin(run, attempt, job, artifact, digest)
    log = f"2026-12-06T01:02:02.9462741Z SHA256 digest of uploaded artifact zip is {digest}\n"
    log += (f"2026-12-06T01:02:03.4106266Z Artifact {artifact_name} has been successfully uploaded! "
            f"Final size is {len(data)} bytes. Artifact ID is {artifact}\n")
    log += (f"2026-12-06T01:02:03.4111131Z Artifact download URL: "
            f"https://github.com/{gate.REPO}/actions/runs/{run}/artifacts/{artifact}\n")
    return gate.ArtifactEvidence(
        pin, {"id": run, "run_attempt": attempt, "head_sha": SOURCE, "head_commit": {"tree_id": TREE},
              "head_branch": gate.BRANCH, "event": "push", "head_repository": {"full_name": gate.REPO},
              "path": path, "status": "completed", "conclusion": conclusion},
        job_record(run, attempt, job, job_name, steps),
        {"id": artifact, "name": artifact_name, "expired": False, "digest": "sha256:" + digest,
         "size_in_bytes": len(data),
         "workflow_run": {"id": run, "head_sha": SOURCE, "head_branch": gate.BRANCH}}, log, data,
    )


def focused_evidence(files=None):
    return evidence(files if files is not None else files_for_focused(), 101, 1, 11, 21, gate.FOCUSED_PATH,
                    gate.FOCUSED_JOB, gate.DEVELOPMENT_STEPS, "novaos2-api37-evidence")


def full_evidence(files=None):
    return evidence(files if files is not None else files_for_full(), 102, 4, 12, 22, gate.FULL_PATH,
                    gate.FULL_JOB, gate.FULL_STEPS, "novaos-wave-b-full-security-evidence")


def debug_evidence(files=None):
    return evidence(files if files is not None else files_for_debug(), 102, 1, 13, 23, gate.FULL_PATH,
                    gate.DEBUG_JOB, gate.DEBUG_STEPS, "novaos-wave-b-debug-upgrade-evidence", conclusion="failure")


def prerequisite_log(pin):
    record = {"source": SOURCE, "tree": TREE, "run": pin.run, "attempt": pin.attempt, "artifact": pin.artifact,
              "digest": "sha256:" + pin.sha256, "decision": "PASS"}
    return "\n".join(f"2026-12-06T01:02:02.9462741Z {line}" for line in json.dumps(record, indent=2).splitlines())


class Build100EvidenceTest(unittest.TestCase):
    def setUp(self):
        full = full_evidence()
        focused = focused_evidence()
        debug = debug_evidence()
        self.inputs = {"focused": focused, "full": full, "debug": debug,
                       "latest_full": full.run, "effective_jobs": {"total_count": 3, "jobs": [full.job,
                           job_record(102, 4, 14, gate.PREREQUISITE_JOB, {gate.PREREQUISITE_STEP}),
                           job_record(102, 4, 15, gate.DEBUG_JOB, gate.DEBUG_STEPS)]},
                       "prerequisite_job_id": 14, "effective_debug_job_id": 15,
                       "prerequisite_log": prerequisite_log(focused.pin), "effective_debug_upload_log": debug.upload_log}

    def verify(self, **changes):
        return gate.verify_candidate_evidence(SOURCE, TREE, **(self.inputs | changes))

    def test_passes_with_original_debug_job_on_failed_attempt(self):
        result = self.verify()
        self.assertEqual(result["focused"], {"android_cases": 44, "jvm_cases": 809})
        self.assertEqual(result["full"]["android_cases"], 1335)
        self.assertEqual(result["debug"], {"baseline_code": 99, "candidate_code": 100, "debug_only": True})

    def test_rejects_newer_failed_attempt_and_stale_prerequisite(self):
        with self.assertRaisesRegex(ValueError, "attempt 4"):
            self.verify(latest_full=dict(self.inputs["latest_full"], run_attempt=5, conclusion="failure"))
        page = copy.deepcopy(self.inputs["effective_jobs"])
        page["jobs"][1]["run_attempt"] = 1
        with self.assertRaisesRegex(ValueError, "focused prerequisite job"):
            self.verify(effective_jobs=page)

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
            self.verify(debug=replace(debug, upload_log=debug.upload_log.replace("01:02:03.", "01:02:04.")))
        with self.assertRaisesRegex(ValueError, "artifact metadata"):
            self.verify(debug=replace(debug, artifact=dict(debug.artifact, id=24)))
        with self.assertRaisesRegex(ValueError, "debug upgrade job 13 on attempt 1"):
            self.verify(debug=replace(debug, job=self.inputs["effective_jobs"]["jobs"][2]))

    def test_rejects_swapped_passing_focused_and_debug_evidence(self):
        focused = evidence(files_for_focused(), 103, 1, 16, 24, gate.FOCUSED_PATH, gate.FOCUSED_JOB,
                           gate.DEVELOPMENT_STEPS, "novaos2-api37-evidence")
        with self.assertRaisesRegex(ValueError, "did not consume the pinned focused evidence"):
            self.verify(focused=focused)
        debug = evidence(files_for_debug(), 102, 2, 17, 25, gate.FULL_PATH, gate.DEBUG_JOB,
                         gate.DEBUG_STEPS, "novaos-wave-b-debug-upgrade-evidence")
        with self.assertRaisesRegex(ValueError, "job upload witness.*job 15"):
            self.verify(debug=debug)
        with self.assertRaisesRegex(ValueError, "job upload witness.*job 15"):
            self.verify(effective_debug_upload_log="")

    def test_rejects_wrong_event_branch_path_and_tree(self):
        focused = self.inputs["focused"]
        for edits in ({"event": "pull_request"}, {"head_branch": "main"}, {"path": gate.FULL_PATH},
                      {"head_commit": {"tree_id": "0" * 40}}):
            with self.subTest(edits=edits), self.assertRaisesRegex(ValueError, "Wrong source, workflow or conclusion"):
                self.verify(focused=replace(focused, run=focused.run | edits))

    def test_rejects_debug_archive_with_wrong_candidate_version(self):
        files = files_for_debug() | {"candidate-badging.txt": badging(99, "2.0.0")}
        debug = debug_evidence(files)
        with self.assertRaisesRegex(ValueError, "Unexpected debug package identity"):
            self.verify(debug=debug, effective_debug_upload_log=debug.upload_log)

    def test_rejects_skipped_raw_tests_and_false_full_counts(self):
        files = files_for_focused() | {"test-results/testDebugUnitTest/TEST-Jvm.xml": junit(names("Jvm", 809), skipped=1)}
        focused = focused_evidence(files)
        with self.assertRaisesRegex(ValueError, "skipped or miscounted JUnit"):
            self.verify(focused=focused, prerequisite_log=prerequisite_log(focused.pin))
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
