from contextlib import chdir
from copy import deepcopy
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import warnings
import zipfile

import novaos_build99_rehearsal as gate


class Build99RehearsalTests(unittest.TestCase):
    def setUp(self):
        self.head, self.parent, self.source, self.tree = (digit * 40 for digit in "1234")
        self.evidence = {
            "development": {"run": 11, "attempt": 1, "artifact": 12, "sha256": "a" * 64},
            "full_security": {"run": 21, "attempt": 1, "artifact": 22, "sha256": "b" * 64},
        }
        self.env = {
            "GITHUB_REPOSITORY": gate.REPO, "GITHUB_REF": "refs/heads/main", "GITHUB_EVENT_NAME": "push",
            "GITHUB_RUN_ATTEMPT": "1", "GITHUB_ACTOR_ID": str(gate.OWNER),
            "GITHUB_TRIGGERING_ACTOR": "traynor1987", "GITHUB_SHA": self.head,
        }
        self.event = {"before": self.parent, "after": self.head, "sender": {"id": gate.OWNER},
                      "forced": False, "created": False}
        self.common, self.control_tree = "5" * 40, "6" * 40
        checksums = patch.object(gate, "checksums", return_value={gate.WORKFLOW: "7" * 64})
        checksums.start()
        self.addCleanup(checksums.stop)
        self.git_responses = {
            ("rev-parse", "HEAD"): self.head,
            ("rev-list", "--parents", "-n", "1", self.head): f"{self.head} {self.parent}",
            ("diff", "--name-only", self.parent, self.head): gate.MARKER,
            ("rev-parse", self.source + "^{tree}"): self.tree,
            ("merge-base", self.parent, self.source): self.common,
            ("rev-parse", self.common + "^{tree}"): self.control_tree,
            ("rev-parse", self.parent + "^{tree}"): self.control_tree,
            ("merge-base", self.common, gate.CONTROL_BASE): gate.CONTROL_BASE,
            ("diff", "--name-only", gate.CONTROL_BASE, self.parent): "\n".join(gate.CONTROL_CHANGES),
            ("diff", "--name-only", self.parent, self.source, "--", *sorted(gate.TRUSTED_INPUTS)): "",
        }
        with patch.object(gate, "git", side_effect=self.git_request):
            self.approval = gate.marker_for(self.parent, self.source, self.evidence)

    def git_request(self, *args):
        return self.git_responses[args]

    def authorize(self, env, event, approval):
        with patch.object(gate, "git", side_effect=self.git_request), \
                patch.object(gate, "api", return_value={"object": {"sha": self.head}}):
            return gate.verify_authority(env, event, approval)

    def test_only_owner_marker_for_exact_reviewed_inputs_is_admitted(self):
        self.assertEqual(self.authorize(self.env, self.event, self.approval), self.head)
        for key, value in (("GITHUB_ACTOR_ID", "1"), ("GITHUB_TRIGGERING_ACTOR", "other"),
                           ("GITHUB_RUN_ATTEMPT", "2"), ("GITHUB_EVENT_NAME", "workflow_dispatch"),
                           ("GITHUB_REF", f"refs/heads/{gate.BRANCH}")):
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "authenticated owner main push"):
                self.authorize(dict(self.env, **{key: value}), self.event, self.approval)
        for key, value in (("forced", True), ("sender", {"id": 1}), ("created", True)):
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "marker-only"):
                self.authorize(self.env, dict(self.event, **{key: value}), self.approval)
        for key, value in (("candidate_tree", "9" * 40), ("inputs_sha256", {}), ("version_code", 98)):
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "bind the exact candidate"):
                self.authorize(self.env, self.event, dict(self.approval, **{key: value}))

    def test_candidate_cannot_change_a_trusted_control_or_skip_its_reviewed_parent(self):
        key = ("diff", "--name-only", self.parent, self.source, "--", *sorted(gate.TRUSTED_INPUTS))
        self.git_responses[key] = "scripts/run_build99_upgrade.sh"
        with self.assertRaisesRegex(ValueError, "changes a trusted release control"):
            self.authorize(self.env, self.event, self.approval)
        self.git_responses[key] = ""
        self.git_responses[("rev-parse", self.common + "^{tree}")] = "0" * 40
        with self.assertRaisesRegex(ValueError, "moved outside"):
            self.authorize(self.env, self.event, self.approval)

    def test_release_controls_cannot_add_an_unrelated_application_change(self):
        self.git_responses[("diff", "--name-only", gate.CONTROL_BASE, self.parent)] += "\napp/build.gradle.kts"
        with self.assertRaisesRegex(ValueError, "outside the reviewed release controls"):
            self.authorize(self.env, self.event, self.approval)

    def test_signing_build_admits_only_the_pinned_dependency_and_reviewed_gradle_change(self):
        baseline_build = gate.regular_blob(gate.BASELINE, "app/build.gradle.kts")
        with tempfile.TemporaryDirectory() as directory, chdir(directory):
            gate.git("init", "-q")
            gate.git("config", "user.name", "Build 99 control test")
            gate.git("config", "user.email", "release-test@example.invalid")
            build = Path("app/build.gradle.kts")
            build.parent.mkdir()
            build.write_bytes(baseline_build)
            gate.git("add", ".")
            gate.git("commit", "-qm", "baseline")
            base = gate.git("rev-parse", "HEAD")
            build.write_bytes(baseline_build.replace(b"versionCode = 97", b"versionCode = 99")
                              .replace(b'"1.7.51"', b'"2.0.0"').replace(gate.TOR_PUBLISHER, gate.TOR_DEPENDENCIES))
            aar, proof = Path(gate.TOR_AAR), Path(gate.TOR_PROVENANCE)
            for path in (aar, proof):
                path.parent.mkdir(parents=True)
                path.write_text(path.name)
            gate.git("add", ".")
            gate.git("commit", "-qm", "reviewed dependencies")
            good = gate.git("rev-parse", "HEAD")
            with patch.object(gate, "BASELINE", base), patch.object(gate, "TOR_AAR_SHA256", gate.digest(aar)), \
                    patch.object(gate, "TOR_PROVENANCE_SHA256", gate.digest(proof)):
                gate.verify_build_inputs(good)
                for path, error in (
                    (aar, "independently reviewed"), (proof, "independently reviewed"),
                    (build, "configuration differs"), (Path("app/libs/new.aar"), "Gradle controls"),
                    (Path("other/new.AAR"), "Gradle controls"), (Path("buildSrc/src/Loader.java"), "Gradle controls"),
                    (Path("scripts/prepare_evidence179_model.sh"), "Gradle controls"),
                    (Path("app/.gitattributes"), "Gradle controls"),
                    (Path("app/src/main/assets/newlink"), "symlink or gitlink"),
                ):
                    with self.subTest(path=path):
                        path.parent.mkdir(parents=True, exist_ok=True)
                        if path.name == "newlink":
                            path.symlink_to("/outside")
                        else:
                            path.write_bytes(b"different")
                        gate.git("add", "-f", str(path))
                        gate.git("commit", "-qm", "unexpected change")
                        with self.assertRaisesRegex(ValueError, error):
                            gate.verify_build_inputs(gate.git("rev-parse", "HEAD"))
                        gate.git("reset", "--hard", good)

    def test_signed_tor_distribution_requires_every_reviewed_binary_once(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            aar, proof, apk = root / gate.TOR_AAR, root / gate.TOR_PROVENANCE, root / "release.apk"
            aar.parent.mkdir(parents=True)
            proof.parent.mkdir(parents=True)
            hashes = {abi: hashlib.sha256(abi.encode()).hexdigest() for abi in gate.TOR_ABIS}
            proof.write_text(json.dumps({"native_sha256": hashes}))
            with zipfile.ZipFile(aar, "w") as archive:
                for abi in hashes:
                    archive.writestr(f"jni/{abi}/libtor.so", abi.encode())
            with patch.object(gate, "TOR_AAR_SHA256", gate.digest(aar)), \
                    patch.object(gate, "TOR_PROVENANCE_SHA256", gate.digest(proof)):
                for scenario in ("good", "missing", "duplicate", "extra", "wrong"):
                    with self.subTest(scenario=scenario), zipfile.ZipFile(apk, "w") as archive:
                        for abi in hashes:
                            if abi == "arm64-v8a" and scenario == "missing":
                                continue
                            payload = "other" if abi == "arm64-v8a" and scenario == "wrong" else abi
                            archive.writestr(f"lib/{abi}/libtor.so", payload.encode())
                        if scenario == "extra":
                            archive.writestr("assets/libtor.so", b"other")
                        if scenario == "duplicate":
                            with warnings.catch_warnings():
                                warnings.simplefilter("ignore", UserWarning)
                                archive.writestr("lib/arm64-v8a/libtor.so", b"arm64-v8a")
                    if scenario == "good":
                        self.assertEqual(gate.verify_tor_package(apk, root)["native_sha256"], hashes)
                    else:
                        with self.assertRaisesRegex(ValueError, "Tor entry|Tor library differs"):
                            gate.verify_tor_package(apk, root)

    def test_full_receipt_binds_installed_arm64_inputs_and_both_live_responses(self):
        native = {abi: hashlib.sha256(abi.encode()).hexdigest() for abi in gate.TOR_ABIS}
        aar = "5" * 64
        provenance = json.dumps({"native_sha256": native, "aar_sha256": aar}).encode()
        proof_sha = hashlib.sha256(provenance).hexdigest()
        arm = {"source": self.source, "test": gate.JNI_REFUSAL, "result": "PASS", "sdk": 37,
               "package_primary_abi": "arm64-v8a", "arm64_16k_load_segments": 4, "installed_apk_sha256": "1" * 64,
               "installed_test_apk_sha256": "2" * 64, "provenance_sha256": proof_sha, "aar_sha256": aar,
               "process": {"abi": "arm64-v8a", "process_64_bit": True, "elf_machine": 183,
                           "libtor_sha256": native["arm64-v8a"]}}
        report = {"tor_aar_sha256": aar, "tor_provenance_sha256": proof_sha, "arm64_libtor_sha256": native["arm64-v8a"],
                  "debug_apk_sha256": "1" * 64, "tor_refusal_cases": sorted(gate.TOR_REFUSALS),
                  "tor_origin_completed_gets": dict.fromkeys(gate.TOR_LIVE_CASES, 1)}
        distribution = {"aar_sha256": aar, "source_native_sha256": {f"jni/{abi}/libtor.so": h for abi, h in native.items()},
                        "apk_native_sha256": {f"lib/{abi}/libtor.so": h for abi, h in native.items()}}
        with patch.object(gate, "TOR_AAR_SHA256", aar), patch.object(gate, "TOR_PROVENANCE_SHA256", proof_sha), \
                patch.object(gate, "regular_blob", return_value=provenance):
            for scenario in ("good", "abi", "wrong-installed", "refusal", "missing-origin", "wrong-body", "unpublished"):
                with self.subTest(scenario=scenario):
                    arm_case, summary = deepcopy(arm), deepcopy(report)
                    if scenario == "abi":
                        arm_case["process"]["elf_machine"] = 62
                    if scenario == "wrong-installed":
                        arm_case["installed_test_apk_sha256"] = "4" * 64
                    if scenario == "refusal":
                        summary["tor_refusal_cases"].pop()
                    arm_text = json.dumps(arm_case) + "\n"
                    summary["arm64_runtime_receipt_sha256"] = hashlib.sha256(arm_text.encode()).hexdigest()
                    memory = io.BytesIO()
                    with zipfile.ZipFile(memory, "w") as archive:
                        archive.writestr("full99/arm64/verified.json", arm_text)
                        archive.writestr("full99/tor-distribution.json", json.dumps(distribution))
                        archive.writestr("full99/debug-inputs.sha256", "1" * 64 + "  app/build/outputs/apk/debug/app-debug.apk\n"
                                         + "2" * 64 + "  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk\n")
                        archive.writestr("full99/tor-publication.json", json.dumps(
                            {"ready": scenario != "unpublished", "outstanding_uploads": 0, "failures": 0, "directories": 2}))
                        for i, (case, (path, size, digest)) in enumerate(gate.TOR_LIVE_CASES.items()):
                            if scenario == "missing-origin" and i == 0:
                                continue
                            point = {"pid": 5, "request": 8, "path": path, "utc_ns": 10}
                            receipt = {"case": case, "path": path, "observer_installed": True, "fixture_gets": 1,
                                       "begin_utc_ns": 2, "end_utc_ns": 12, "events": [
                                           dict(point, phase="received"), dict(point, phase="written", status=200, size=size,
                                                sha256="0" * 64 if scenario == "wrong-body" else digest)]}
                            archive.writestr(f"full99/broad-results/batch-{i}/origin-receipt.json", json.dumps(receipt))
                    with zipfile.ZipFile(memory) as archive:
                        if scenario == "good":
                            gate.verify_integrated_tor(archive, summary, self.source)
                        else:
                            with self.assertRaises(ValueError):
                                gate.verify_integrated_tor(archive, summary, self.source)

    def test_run_attempt_mismatch_and_missing_full_receipt_prevent_authorization(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "receipts"
            with patch.object(gate, "run_record", return_value={"run_attempt": 2}), \
                    patch.object(gate, "artifact") as download:
                with self.assertRaisesRegex(ValueError, "attempt differs"):
                    gate.verify_regressions(self.approval, output)
                download.assert_not_called()
            proof = Path(directory) / "proof.zip"
            with zipfile.ZipFile(proof, "w") as archive:
                archive.writestr("full99/receipt.json", json.dumps({
                    "source_sha": self.source, "source_tree": "9" * 40,
                    "version_code": 99, "api_level": 37, "decision": "PASS",
                }))
                archive.writestr("full99/source-sha.txt", self.source)
                archive.writestr("full99/source-tree.txt", self.tree)
            with self.assertRaisesRegex(ValueError, "does not match"):
                gate.verify_full_reports(proof, self.approval)

    def test_archived_fixture_exercises_legacy_widgets_role_and_guardian_preferences(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            build = root / "app/build.gradle.kts"
            build.parent.mkdir()
            build.write_text(gate.git("show", f"{gate.BASELINE}:app/build.gradle.kts"))
            gate.create_fixture(root)
            fixture, = build.parent.rglob("UpgradeFixtureTest.kt")
            source = fixture.read_text()
            for text in ("baselineCode == 97 && candidateCode == 99", "verifySelectedDefaultHome()",
                         "GuardianPresentationMode.GUARDIAN", "Preserve widget placements on both layouts",
                         "Preserve App Library folder preference", "assistantState99(space,before,seed)",
                         'assertEquals("2.0.0",available'):
                self.assertIn(text, source)
            self.assertNotIn("applicationIdSuffix", build.read_text())

    def test_production_assets_only_follow_signed_runtime_proof(self):
        workflow = Path(gate.WORKFLOW).read_text()
        pre_sign, sign = workflow.split("Verify original production identity and sign the frozen Build 99 source", 1)
        self.assertNotIn("secrets.", pre_sign)
        self.assertIn("novaos_build99_rehearsal.py recheck", pre_sign)
        self.assertIn("novaos_build99_production.py recheck", pre_sign)
        self.assertIn('sha256sum -c "$root/instrumentation.sha256"', pre_sign)
        self.assertIn("secrets.PRIVATE_GALLERY_SIGNING_KEYSTORE_BASE64", sign)
        self.assertIn("script: bash scripts/run_build99_upgrade.sh", sign)
        self.assertEqual(sign.count("if: steps.authorize.outputs.mode == 'production'"), 2)
        self.assertLess(sign.index("script: bash scripts/run_build99_upgrade.sh"), sign.index("Stage verified Build 99 stable assets"))
        self.assertNotIn("contents: write", workflow)


if __name__ == "__main__":
    unittest.main()
