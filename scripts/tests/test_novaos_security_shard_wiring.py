from hashlib import sha256
from io import BytesIO
import json
import os
import shlex
import sys
from pathlib import Path
from struct import pack
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch
from zipfile import ZipFile

import yaml

import novaos_security_companions as companions

import collect_novaos_security_shards as actions
import novaos_build102_scope as scope
import novaos_security_shard_evidence as aggregate
from novaos_security_shard_runtime import BOM_PINS, REPO, compose_seed, verify_build103_cases
from novaos_security_shards import baseline, plan, required_regressions
from novaos_security_sms_role import SMS_CASES
from novaos_release_dispatch import OWNER_ID

SOURCE = "a" * 40
TREE = "b" * 40


class WorkflowWiringTests(unittest.TestCase):
    def test_build107_recipient_proof_rejects_zero_and_missing_cases(self):
        import novaos107_recipient_probe as probe
        first = "example.Tests#one"
        second = "example.Tests#two"
        plan = {"source": SOURCE, "tree": TREE, "run_id": "123",
                "app_sha256": "a" * 64, "instrumentation_sha256": "b" * 64,
                "toolchain_sha256": "c" * 64,
                "shards": [{"work": [{"fixture": "", "cases": [first, second],
                                      "selections": ["example.Tests"]}]}]}
        with TemporaryDirectory() as directory:
            root = Path(directory)
            out = root / probe.OUT
            batch = out / "broad-results/batch-1"
            batch.mkdir(parents=True)
            for name, value in (("broad-batches.txt", "example.Tests"), ("runtime-exit-status.txt", "0"),
                                ("fixture-cleanup-status.txt", "0")):
                (out / name).write_text(value + "\n")
            (batch / "gradle-status.txt").write_text("0\n")
            (out / "toolchain-proof.json").write_text(json.dumps(
                {"sha256": plan["toolchain_sha256"], "decision": "PASS"}))
            archive = root / "shared" / probe.ARCHIVE
            archive.parent.mkdir(parents=True)
            archive.write_bytes(b"authenticated class archive fixture")
            report = batch / "TEST-example.xml"
            with patch.object(probe, "STAGE", root / "shared"):
                with self.assertRaisesRegex(ValueError, "No test reports"):
                    probe.verify_report(root, plan)
                report.write_text('<testsuite tests="1"><testcase classname="example.Tests" name="one"/></testsuite>')
                with self.assertRaisesRegex(ValueError, "missing="):
                    probe.verify_report(root, plan)
                report.write_text('<testsuite tests="2"><testcase classname="example.Tests" name="one"/>'
                                  '<testcase classname="example.Tests" name="two"/></testsuite>')
                self.assertEqual(probe.verify_report(root, plan)["cases"], [first, second])

    def test_build107_retains_genuine_classes_and_rejects_unsafe_restore(self):
        from novaos107_connected_classes import pack, restore, ROOTS, ARCHIVE
        from zipfile import ZipFile
        previous = Path.cwd()
        with TemporaryDirectory() as directory:
            try:
                os.chdir(directory)
                ROOTS.parent.mkdir(parents=True)
                root = Path("app/build/intermediates/built_in_kotlinc/debugAndroidTest/classes")
                root.mkdir(parents=True)
                sample = root / "Example.class"
                sample.write_bytes(b"original compiled class")
                ROOTS.write_text(str(root) + "\n")
                pack()
                with self.assertRaisesRegex(ValueError, "existing class destination"):
                    restore(ARCHIVE)
                sample.unlink()
                restore(ARCHIVE)
                self.assertEqual(sample.read_bytes(), b"original compiled class")
                sample.unlink()
                for name in ("../outside.class", "app/build/debug/Bad.class",
                             "app/build/debugAndroidTest/../../outside.class"):
                    bad = Path("bad.zip")
                    with ZipFile(bad, "w") as z:
                        z.writestr(name, b"test")
                    with self.assertRaisesRegex(ValueError, "Unsafe instrumentation class path"):
                        restore(bad)
                    bad.unlink()
                self.assertFalse(sample.exists())
            finally:
                os.chdir(previous)

    def test_build107_exact_agp_three_root_archive_round_trip(self):
        from novaos107_connected_classes import pack, restore, ROOTS, ARCHIVE
        from shutil import rmtree
        from zipfile import ZipFile
        guard = (REPO / "scripts/novaos107_connected_graph.gradle").read_text()
        self.assertIn("java.nio.file.Files.write(", guard)
        self.assertIn("roots, java.nio.charset.StandardCharsets.UTF_8", guard)
        self.assertNotIn("roots.join(", guard)
        previous = Path.cwd()
        with TemporaryDirectory() as directory:
            try:
                os.chdir(directory)
                ROOTS.parent.mkdir(parents=True)
                kotlin = Path("app/build/intermediates/built_in_kotlinc/debugAndroidTest/compileDebugAndroidTestKotlin/classes")
                java = Path("app/build/intermediates/javac/debugAndroidTest/compileDebugAndroidTestJavaWithJavac/classes")
                jar = Path("app/build/intermediates/compile_and_runtime_r_class_jar/debugAndroidTest/processDebugAndroidTestResources/R.jar")
                files = {kotlin / "example/KotlinTest.class": b"\xca\xfe\xba\xbeKotlin",
                         kotlin / "META-INF/app_debugAndroidTest.kotlin_module": b"metadata",
                         java / "example/JavaTest.class": b"\xca\xfe\xba\xbeJava"}
                for path, data in files.items():
                    path.parent.mkdir(parents=True, exist_ok=True)
                    path.write_bytes(data)
                jar.parent.mkdir(parents=True)
                with ZipFile(jar, "w") as z:
                    z.writestr("example/R.class", b"\xca\xfe\xba\xbeR")
                files[jar] = jar.read_bytes()
                roots = sorted(str(p) for p in (kotlin, java, jar))
                # Reproduce the exact V12 log failure. Unsafe paths must stay rejected.
                ROOTS.write_text("\\n".join(roots) + "\\n")
                with self.assertRaisesRegex(ValueError, "Unsafe instrumentation class path"):
                    pack()
                self.assertFalse(ARCHIVE.exists())
                # Files.write(Iterable, UTF_8) writes the platform line separator.
                ROOTS.write_bytes(("\n".join(roots) + "\n").encode("utf-8"))
                self.assertEqual(ROOTS.read_text().splitlines(), roots)
                pack()
                with ZipFile(ARCHIVE) as z:
                    self.assertEqual(set(z.namelist()), {p.as_posix() for p in files})
                    self.assertEqual({p: z.read(p.as_posix()) for p in files}, files)
                rmtree(kotlin)
                rmtree(java)
                jar.unlink()
                restore(ARCHIVE)
                self.assertEqual({p: p.read_bytes() for p in files}, files)
                with ZipFile(jar) as z:
                    self.assertEqual(z.read("example/R.class"), b"\xca\xfe\xba\xbeR")
                with self.assertRaisesRegex(ValueError, "existing class destination"):
                    restore(ARCHIVE)
            finally:
                os.chdir(previous)

    def test_build107_recipient_fixture_router_keeps_exact_security_guard(self):
        router = (REPO / "scripts/verify_novaos_fixture_context.sh").read_text()
        central = (REPO / "scripts/verify_novaos_security_context.sh").read_text()
        with TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "scripts").mkdir()
            (root / "bin").mkdir()
            (root / "scripts/verify_novaos_fixture_context.sh").write_text(router)
            (root / "scripts/verify_novaos_security_context.sh").write_text(central)
            subprocess.run(["git", "init", "-q", str(root)], check=True)
            subprocess.run(["git", "-C", str(root), "-c", "user.name=Fixture",
                            "-c", "user.email=fixture@example.invalid", "commit",
                            "--allow-empty", "-qm", "fixture"], check=True)
            source, tree = subprocess.check_output(
                ["git", "rev-parse", "HEAD", "HEAD^{tree}"], cwd=root, text=True).splitlines()
            # Stub only the separately tested Python scope verifier. Verify
            # the shell routes into that verifier, with no bootstrap bypass.
            fake = root / "bin/python3"
            fake.write_text('#!/bin/bash\n[[ "$*" == "-B scripts/novaos_build107_scope.py" ]] && '
                            '[[ "$NOVAOS_BUILD107_SCOPE_SHA256" == "$FIXTURE_SCOPE" && '
                            '"$NOVAOS_BUILD107_SECURITY_REVIEW_SHA256" == "$FIXTURE_SCOPE" ]]\n')
            fake.chmod(0o755)
            repo = "traynor1987/Private-gallery-"
            branch = "refs/heads/" + aggregate.BUILD107_BRANCH
            env = {"PATH": str(root / "bin") + ":/usr/bin:/bin",
                   "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted",
                   "GITHUB_REPOSITORY": repo, "GITHUB_REPOSITORY_ID": "1374324372",
                   "GITHUB_EVENT_NAME": "push", "GITHUB_REF": branch,
                   "GITHUB_WORKFLOW_REF": f"{repo}/.github/workflows/novaos-security-shards.yml@{branch}",
                   "GITHUB_SHA": source, "GITHUB_WORKFLOW_SHA": source,
                   "GITHUB_ACTOR_ID": "16270479", "GITHUB_RUN_ID": "123",
                   "GITHUB_RUN_ATTEMPT": "1", "GITHUB_JOB": "recipient_probe",
                   "NOVAOS_SECURITY_SHARD": "1", "NOVAOS_BUILD107_SOURCE": source,
                   "NOVAOS_BUILD107_TREE": tree, "FIXTURE_SCOPE": "c" * 64,
                   "NOVAOS_BUILD107_SCOPE_SHA256": "c" * 64,
                   "NOVAOS_BUILD107_SECURITY_REVIEW_SHA256": "c" * 64}

            def guard(surface, **changes):
                return subprocess.run(["bash", "scripts/verify_novaos_fixture_context.sh", surface],
                                      cwd=root, env={**env, **changes}, capture_output=True).returncode

            for surface in ("vpn", "onion"):
                self.assertEqual(guard(surface), 0)
                for changes in ({"GITHUB_ACTOR_ID": "1"}, {"GITHUB_RUN_ATTEMPT": "2"},
                                {"NOVAOS_SECURITY_SHARD": "2"}, {"GITHUB_REPOSITORY_ID": "1"},
                                {"GITHUB_EVENT_NAME": "pull_request"}, {"RUNNER_ENVIRONMENT": "self-hosted"},
                                {"NOVAOS_BUILD107_SOURCE": "a" * 40}, {"NOVAOS_BUILD107_TREE": "b" * 40},
                                {"GITHUB_WORKFLOW_SHA": "a" * 40}, {"GITHUB_WORKFLOW_REF": "foreign"},
                                {"NOVAOS_BUILD107_SCOPE_SHA256": "d" * 64},
                                {"NOVAOS_BUILD107_SECURITY_REVIEW_SHA256": "d" * 64},
                                {"GITHUB_JOB": "prepare"}):
                    self.assertNotEqual(guard(surface, **changes), 0, changes)
                old = "refs/heads/review/novaos-build101-security"
                self.assertNotEqual(guard(surface, GITHUB_REF=old,
                    GITHUB_WORKFLOW_REF=f"{repo}/.github/workflows/novaos-security-shards.yml@{old}",
                    NOVAOS_BUILD101_SOURCE=source, NOVAOS_BUILD101_TREE=tree), 0)
            for surface in ("hidden", "evidence", "unknown"):
                self.assertNotEqual(guard(surface), 0)
            for surface in ("vpn", "onion", "hidden", "evidence"):
                self.assertEqual(guard(surface, GITHUB_JOB="shard"), 0)

    def test_build107_normal_matrix_waits_for_real_recipient_probe(self):
        live = yaml.load((REPO / ".github/workflows/novaos-security-shards.yml").read_text(), Loader=yaml.BaseLoader)
        jobs = live["jobs"]
        self.assertEqual(jobs["shard"]["needs"], ["prepare", "recipient_probe"])
        self.assertIn("needs.recipient_probe.result == 'success'", jobs["shard"]["if"])
        probe = jobs["recipient_probe"]
        self.assertEqual(probe["needs"], "prepare")
        self.assertEqual(probe["permissions"], {"contents": "read", "actions": "read"})
        self.assertNotIn("strategy", probe)
        self.assertIn("Verify focused recipient execution", [step.get("name") for step in probe["steps"]])

    def test_build107_connected_recipient_excludes_code_producers_and_checks_bytes(self):
        wrapper = (REPO / "scripts/run_novaos_security_connected.sh").read_text()
        guard = (REPO / "scripts/novaos107_connected_graph.gradle").read_text()
        self.assertIn("gradle.taskGraph.whenReady", guard)
        self.assertIn(":app:connectedDebugAndroidTest", guard)
        self.assertIn("Unexpected source-producing tasks", guard)
        self.assertIn("task.classes.files", guard)
        self.assertNotIn("task.rClasses", guard)
        self.assertNotIn("task.buildConfigClasses", guard)
        self.assertNotIn("task.testData", guard)
        self.assertIn("task.doFirst", guard)
        with TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "scripts").mkdir()
            (root / "scripts/run_novaos_security_connected.sh").write_text(wrapper)
            (root / "scripts/verify_novaos_security_context.sh").write_text(
                '#!/bin/bash\n[[ "$1" == "$GITHUB_JOB" ]]\n')
            out = root / "app/build/full99"
            out.mkdir(parents=True)
            apk = root / "app.apk"
            instrument = root / "instrument.apk"
            apk.write_bytes(b"app")
            instrument.write_bytes(b"instrument")
            (out / "debug-inputs.sha256").write_text(
                f"{sha256(b'app').hexdigest()}  app.apk\n"
                f"{sha256(b'instrument').hexdigest()}  instrument.apk\n")
            fake = root / "gradlew"
            fake.write_text('#!/bin/bash\nprintf "%s\\n" "$@" > args.txt\n'
                            'if [[ "${TAMPER:-}" == yes ]]; then echo altered > app.apk; fi\n'
                            'exit "${GRADLE_STATUS:-0}"\n')
            fake.chmod(0o755)
            env = dict(os.environ, GITHUB_REF="refs/heads/" + aggregate.BUILD107_BRANCH,
                       GITHUB_JOB="shard", RUNNER_TEMP=directory)
            cmd = ["bash", "scripts/run_novaos_security_connected.sh"]
            def run(args, **overrides):
                return subprocess.run(cmd + args, cwd=root, env=dict(env, **overrides),
                                      capture_output=True, text=True)
            selection = "-Pandroid.testInstrumentationRunnerArguments.class=Example#test"
            self.assertEqual(run(["connectedDebugAndroidTest", selection]).returncode, 0)
            args = (root / "args.txt").read_text().splitlines()
            for name in ("packageDebug", "packageDebugAndroidTest", "compileDebugKotlin",
                         "compileDebugAndroidTestKotlin", "compileDebugJavaWithJavac",
                         "compileDebugAndroidTestJavaWithJavac", "bundleDebugClassesToCompileJar"):
                index = args.index(":app:" + name)
                self.assertEqual(args[index - 1], "-x")
            self.assertIn("scripts/novaos107_connected_graph.gradle", args)
            self.assertIn(".github/scripts/novaos_security_connected.gradle", args)
            self.assertIn(selection, args)
            self.assertNotIn("--dry-run", args)
            self.assertEqual(run(["connectedDebugAndroidTest"], GRADLE_STATUS="7").returncode, 7)
            self.assertNotEqual(run(["--verify-task-graph"]).returncode, 0)
            self.assertEqual(run(["--verify-task-graph"], GITHUB_JOB="prepare").returncode, 0)
            self.assertIn("--dry-run", (root / "args.txt").read_text().splitlines())
            self.assertNotEqual(run(["connectedDebugAndroidTest"], TAMPER="yes").returncode, 0)
            (root / "args.txt").unlink()
            self.assertNotEqual(run(["connectedDebugAndroidTest"]).returncode, 0)
            self.assertFalse((root / "args.txt").exists())

    def test_privileged_vpn_fixture_imports_do_not_dirty_source(self):
        # sudo normally strips PYTHONDONTWRITEBYTECODE. Exercise the exact
        # fixture command's Python flag under that environment, without sudo,
        # network, fixture launch or production data.
        setup = (REPO / "scripts/setup_hidden_vpn_fixture1762.sh").read_text()
        cleanup = (REPO / "scripts/cleanup_hidden_vpn_fixture1762.sh").read_text()
        command = next(line for line in setup.splitlines()
                       if line.startswith("sudo python3") and "scripts/hidden_vpn_fixture1762.py " in line)
        self.assertEqual(shlex.split(command)[:4],
                         ["sudo", "python3", "-B", "scripts/hidden_vpn_fixture1762.py"])
        for line in (setup + "\n" + cleanup).splitlines():
            if "sudo python3" in line:
                self.assertIn("sudo python3 -B scripts/", line)
        with TemporaryDirectory() as directory:
            root = Path(directory)
            scripts = root / "scripts"
            scripts.mkdir()
            for name in ("hidden_vpn_fixture1762.py", "evidence179_fixture_endpoints.py",
                         "evidence179_fixture_http.py"):
                (scripts / name).write_bytes((REPO / "scripts" / name).read_bytes())
            env = dict(os.environ)
            env.pop("PYTHONDONTWRITEBYTECODE", None)
            env.pop("PYTHONPYCACHEPREFIX", None)
            subprocess.run([sys.executable, "-B", str(scripts / "hidden_vpn_fixture1762.py"), "--help"],
                           env=env, check=True, capture_output=True)
            self.assertFalse(list(root.rglob("*.pyc")))

    def test_build107_checkout_cleanliness_still_rejects_tracked_and_untracked_changes(self):
        import novaos_build107_scope as scope107
        with TemporaryDirectory() as directory:
            root = Path(directory)
            def git(repo, *args):
                return subprocess.check_output(["git", "-C", str(repo), *args], stderr=subprocess.DEVNULL)
            git(root, "init", "-q")
            (root / "tracked.py").write_text("original")
            git(root, "add", "tracked.py")
            git(root, "-c", "user.name=Fixture", "-c", "user.email=fixture@example.invalid", "commit", "-qm", "fixture")
            scope107.verify_clean_checkout(root, git)
            (root / "tracked.py").write_text("changed")
            with self.assertRaisesRegex(ValueError, "Tracked source changed"):
                scope107.verify_clean_checkout(root, git)
            git(root, "checkout", "--", "tracked.py")
            (root / "unknown.py").write_text("unreviewed")
            with self.assertRaisesRegex(ValueError, "Untracked source files.*unknown.py"):
                scope107.verify_clean_checkout(root, git)

    def test_build107_only_shared_preparation_archive_has_scoped_byte_budget(self):
        run = {"head_branch": aggregate.BUILD107_BRANCH}
        job = {"name": actions.PREPARE_JOB}
        limit = actions.artifact_download_limit
        self.assertLess(actions.DOWNLOAD_LIMIT, 275895793)
        self.assertGreaterEqual(limit(run, job, actions.PREPARE_ARTIFACT, actions.PREPARE_UPLOAD), 275895793)
        self.assertEqual(limit(run, job, actions.PREPARE_ARTIFACT, actions.PREPARE_UPLOAD), 320 << 20)
        for branch, name, artifact, upload in (
            (aggregate.BUILD106_BRANCH, actions.PREPARE_JOB, actions.PREPARE_ARTIFACT, actions.PREPARE_UPLOAD),
            (aggregate.BUILD107_BRANCH, "Different job", actions.PREPARE_ARTIFACT, actions.PREPARE_UPLOAD),
            (aggregate.BUILD107_BRANCH, actions.PREPARE_JOB, "arbitrary.zip", actions.PREPARE_UPLOAD),
            (aggregate.BUILD107_BRANCH, actions.PREPARE_JOB, actions.PREPARE_ARTIFACT, "Different upload"),
        ):
            self.assertEqual(limit({"head_branch": branch}, {"name": name}, artifact, upload), 256 << 20)

    def test_build107_shared_artifact_checks_metadata_before_download(self):
        run = {"id": 51087089153, "head_branch": aggregate.BUILD107_BRANCH, "head_sha": SOURCE,
               "created_at": "2026-12-22T15:00:00Z"}
        job = {"id": 157747045178, "name": actions.PREPARE_JOB, "run_attempt": 1,
               "started_at": "2026-12-22T15:01:00Z", "completed_at": "2026-12-22T15:13:00Z"}
        row = {"id": 17560539777, "name": actions.PREPARE_ARTIFACT, "size_in_bytes": 275895793,
               "digest": "sha256:" + "a" * 64, "expired": False, "created_at": "2026-12-22T15:12:51Z",
               "workflow_run": {"id": run["id"], "head_branch": run["head_branch"], "head_sha": SOURCE,
                                "repository_id": actions.REPO_ID, "head_repository_id": actions.REPO_ID}}
        api = Mock()
        for changed in ({"size_in_bytes": (320 << 20) + 1}, {"expired": True}, {"digest": "bad"}):
            invalid = dict(row, **changed)
            api.get.return_value = invalid
            with self.assertRaisesRegex(ValueError, "Artifact metadata"):
                actions.authenticate_artifact(api, run, job, invalid, actions.PREPARE_ARTIFACT, actions.PREPARE_UPLOAD)
        api.get.return_value = dict(row, size_in_bytes=row["size_in_bytes"] + 1)
        with self.assertRaisesRegex(ValueError, "Artifact metadata"):
            actions.authenticate_artifact(api, run, job, row, actions.PREPARE_ARTIFACT, actions.PREPARE_UPLOAD)
        api.download.assert_not_called()
        api.get.return_value = row
        api.download.side_effect = [b"upload log", b"wrong bytes"]
        with patch.object(actions, "verify_upload_log") as verify:
            with self.assertRaisesRegex(ValueError, "Downloaded artifact bytes differ"):
                actions.authenticate_artifact(api, run, job, row, actions.PREPARE_ARTIFACT, actions.PREPARE_UPLOAD)
            verify.assert_called_once()
        self.assertEqual(api.download.call_args.kwargs["limit"], row["size_in_bytes"])

    def test_sms_role_is_kept_in_its_own_ordered_fixture(self):
        history = baseline()
        android = set(history["android"]) | SMS_CASES
        jvm = set(history["jvm"])
        shards = plan(android, jvm, history)
        tasks = [task for shard in shards for task in shard["work"] if SMS_CASES.intersection(task["cases"])]
        self.assertEqual(len(tasks), 1)
        self.assertEqual(tasks[0]["fixture"], "sms-role")
        self.assertEqual(set(tasks[0]["cases"]), SMS_CASES)
        self.assertFalse(tasks[0]["selections"])
        with self.assertRaisesRegex(ValueError, "Incomplete Android SMS role discovery"):
            plan(android - {min(SMS_CASES)}, jvm, history)

    def test_partial_retry_keeps_original_successful_execution(self):
        run = {"id": 100, "run_attempt": 2, "head_sha": SOURCE, "head_branch": aggregate.BRANCH}
        first = [
            {"id": 1000 + i, "run_id": run["id"], "run_attempt": 1, "head_sha": SOURCE,
             "head_branch": aggregate.BRANCH, "name": aggregate.job_name(i), "status": "completed",
             "conclusion": "failure" if i == 2 else "success",
             "started_at": "2026-12-10T11:10:41Z", "completed_at": "2026-12-10T11:25:02Z",
             "steps": [{"name": "Verify shard results", "status": "completed"}]}
            for i in range(1, 9)
        ]
        second = [dict(row, id=row["id"] + 10, run_attempt=2) for row in first]
        second[1].update(conclusion="success", started_at="2026-12-10T12:08:22Z", completed_at="2026-12-10T12:26:10Z")
        attempts = {1: {"jobs": first, "total_count": 8}, 2: {"jobs": second, "total_count": 8}}
        effective = aggregate.latest_jobs(run, attempts)
        self.assertEqual(effective[aggregate.job_name(1)], (1, first[0]))
        self.assertEqual(effective[aggregate.job_name(2)], (2, second[1]))
        second[0]["steps"] = [{"name": "Unverified step", "status": "completed"}]
        with self.assertRaisesRegex(ValueError, "differs from its original execution"):
            aggregate.latest_jobs(run, attempts)

    def test_build107_restamped_disabled_companions_cannot_replace_shard_evidence(self):
        run = {"id": 100, "run_attempt": 3, "head_sha": SOURCE,
               "head_branch": aggregate.BUILD107_BRANCH}
        def row(name, attempt, identity, conclusion, start, end, **extra):
            return dict(id=identity, run_id=100, run_attempt=attempt, head_sha=SOURCE,
                        head_branch=aggregate.BUILD107_BRANCH, name=name, status="completed",
                        conclusion=conclusion, started_at=start, completed_at=end, **extra)
        start = "2026-12-23T14:50:28Z"
        end = "2026-12-23T14:50:27Z"
        skipped = [row(name, 1, 200 + i, "skipped", start, end, steps=[], runner_id=None,
                       runner_name=None, runner_group_id=None, runner_group_name=None,
                       labels=["ubuntu-24.04"])
                   for i, name in enumerate(sorted(aggregate.BUILD107_DISABLED_COMPANIONS))]
        first = [row(aggregate.job_name(i), 1, 1000 + i,
                     "failure" if i in (2, 3, 8) else "success",
                     "2026-12-23T15:00:22Z", "2026-12-23T15:44:30Z",
                     steps=[{"name": "Verify shard results", "status": "completed"}])
                 for i in range(1, 9)]
        second = [dict(r, id=r["id"] + 20, run_attempt=2) for r in first]
        for i in (2, 3, 8):
            second[i-1].update(conclusion="failure" if i == 8 else "success",
                               started_at="2026-12-23T17:08:41Z",
                               completed_at="2026-12-23T17:40:32Z")
        third = [dict(r, id=r["id"] + 20, run_attempt=3) for r in second]
        third[7].update(started_at="2026-12-23T17:47:20Z",
                        completed_at="2026-12-23T17:47:36Z")
        def page(rows):
            return {"jobs": rows, "total_count": len(rows)}
        attempts = {1: page(first + skipped),
                    2: page(second + [dict(r, id=r["id"]+20, run_attempt=2,
                                          started_at="2026-12-23T17:08:39Z") for r in skipped]),
                    3: page(third + [dict(r, id=r["id"]+40, run_attempt=3,
                                         started_at="2026-12-23T17:47:18Z") for r in skipped])}
        effective = aggregate.latest_jobs(run, attempts)
        for i in range(1, 9):
            expected = (3, third[7]) if i == 8 else ((2, second[i-1]) if i in (2, 3) else (1, first[i-1]))
            self.assertEqual(effective[aggregate.job_name(i)], expected)
        import copy
        for changed in ({"steps": [{"name": "Upload"}]}, {"runner_id": 7},
                        {"conclusion": "success"}, {"completed_at": "2026-12-23T17:47:18Z"},
                        {"runner_group_id": 5}, {"labels": ["other"]}):
            with self.subTest(changed=changed):
                invalid = copy.deepcopy(attempts)
                invalid[2]["jobs"][8].update(changed)
                with self.assertRaisesRegex(ValueError, "unchanged skipped placeholder"):
                    aggregate.latest_jobs(run, invalid)
        invalid = copy.deepcopy(attempts)
        invalid[2]["jobs"][0]["steps"] = []
        with self.assertRaisesRegex(ValueError, "differs from its original execution"):
            aggregate.latest_jobs(run, invalid)
        invalid = copy.deepcopy(attempts)
        invalid[3]["jobs"][7]["started_at"] = "2026-12-23T17:39:00Z"
        with self.assertRaisesRegex(ValueError, "overlapping executions"):
            aggregate.latest_jobs(run, invalid)

    def test_seed_requires_exact_dependency_metadata(self):
        seed = compose_seed()
        primary = b"original plugin metadata"
        extra = b"extra BOM metadata"
        seed.PINS = {"plugin.pom": sha256(primary).hexdigest()}
        bom = next(iter(BOM_PINS))
        extra_pins = {bom: sha256(extra).hexdigest()}
        with TemporaryDirectory() as directory:
            root = Path(directory)
            plugin = root / seed.RELATIVE / "plugin.pom"
            plugin.parent.mkdir(parents=True)
            plugin.write_bytes(primary)
            seed.verify(root)
            with self.assertRaisesRegex(ValueError, "Unexpected Compose seed paths"):
                seed.verify(root, extra_pins)
            metadata = root / bom
            metadata.parent.mkdir(parents=True)
            metadata.write_bytes(extra)
            seed.verify(root, extra_pins)
            with self.assertRaisesRegex(ValueError, "Unexpected Compose seed paths"):
                seed.verify(root)
            metadata.write_bytes(b"tampered")
            with self.assertRaisesRegex(ValueError, "SHA-256 mismatch"):
                seed.verify(root, extra_pins)

    def test_workflow_requires_the_pinned_source_and_preview(self):
        # Exact historical 106 workflow is kept as a non-triggering reference;
        # the current product's active older workflow remains byte-preserved.
        path = REPO / "docs/novaos107/protected-lane-draft/build106-certified-lane.reference.yml"
        workflow = yaml.load(path.read_text(), Loader=yaml.BaseLoader)
        self.assertEqual(workflow["on"], {"push": {"branches": [aggregate.BRANCH, aggregate.BUILD102_BRANCH, aggregate.BUILD103_BRANCH, aggregate.BUILD104_BRANCH, aggregate.BUILD106_BRANCH]}})
        self.assertEqual(workflow["permissions"], {"contents": "read"})
        jobs = workflow["jobs"]
        self.assertEqual(set(jobs), {"prepare", "shard", "aggregate", *companions.JOBS})
        for job in jobs.values():
            self.assertIn("refs/heads/" + aggregate.BUILD104_BRANCH, job["if"])
            self.assertIn("refs/heads/" + aggregate.BUILD106_BRANCH, job["if"])
            self.assertIn("refs/heads/" + aggregate.BUILD103_BRANCH, job["if"])
            self.assertIn("github.sha == vars.NOVAOS_BUILD101_SOURCE", job["if"])
            self.assertIn("github.actor_id == '16270479'", job["if"])
            self.assertEqual(job["permissions"], {"contents": "read", "actions": "read"})
        prepare = jobs["prepare"]
        self.assertIn("github.run_attempt == '1'", prepare["if"])
        self.assertIn("vars.NOVAOS_BUILD101_PREVIEW_SHA256 != ''", prepare["if"])
        self.assertNotIn("vars.NOVAOS_BUILD102_", prepare["if"])
        steps = [step.get("name") for step in prepare["steps"]]
        self.assertLess(steps.index(actions.BUILD102_SCOPE_STEP), steps.index("Build and check exact-source debug artifacts"))
        self.assertLess(steps.index(actions.BUILD103_SCOPE_STEP), steps.index("Build and check exact-source debug artifacts"))
        self.assertLess(steps.index(actions.BUILD104_SCOPE_STEP), steps.index("Build and check exact-source debug artifacts"))
        self.assertLess(steps.index(actions.BUILD106_SCOPE_STEP), steps.index("Build and check exact-source debug artifacts"))
        shard = jobs["shard"]
        self.assertEqual(shard["strategy"], {
            "fail-fast": "false", "matrix": {"shard": [str(i) for i in range(1, 9)]},
        })
        self.assertEqual(jobs["aggregate"]["needs"], ["prepare", "shard"])
        self.assertEqual(jobs["focused_comparison"]["needs"], ["prepare", "final_four"])
        self.assertEqual(jobs["final_four"]["needs"], "prepare")
        self.assertEqual(jobs["focused_api37"]["needs"], "prepare")
        for job, required in ((prepare, actions.PREPARE_STEPS), (shard, aggregate.MANDATORY_STEPS)):
            self.assertLessEqual(required, {step.get("name") for step in job["steps"]})

    def test_107_staged_lane_is_unconditionally_inactive(self):
        import novaos_build107_scope as scope107
        draft = REPO / "docs/novaos107/protected-lane-draft/build107-security-lane.template.yml"
        workflow = yaml.load(draft.read_text(), Loader=yaml.BaseLoader)
        self.assertEqual(workflow["on"], {"push": {"branches": ["review/novaos-build107-certified-security"]}})
        self.assertEqual(workflow["permissions"], {"contents": "read"})
        jobs = workflow["jobs"]
        self.assertEqual(set(jobs), {"prepare", "shard", "aggregate", *companions.JOBS})
        for job in jobs.values():
            self.assertIn("${{ false &&", job["if"])
            self.assertIn("github.actor_id == '16270479'", job["if"])
            self.assertIn("__INDEPENDENT_APPROVAL_DIGEST__", job["if"])
            self.assertEqual(job["permissions"], {"contents": "read", "actions": "read"})
        self.assertEqual(jobs["shard"]["strategy"], {
            "fail-fast": "false", "matrix": {"shard": [str(i) for i in range(1, 9)]}})
        self.assertEqual(jobs["aggregate"]["needs"], ["prepare", "shard"])
        self.assertEqual(jobs["focused_comparison"]["needs"], ["prepare", "final_four"])
        self.assertEqual(jobs["final_four"]["needs"], "prepare")
        self.assertEqual(jobs["focused_api37"]["needs"], "prepare")
        # Historical template must remain inert; the live lane must instead
        # require the exact bound digest and keep historical companions inactive.
        self.assertRegex(scope107.REVIEW_SHA256, r"^[0-9a-f]{64}$")
        with patch.dict("os.environ", {}, clear=True):
            with self.assertRaisesRegex(ValueError, "approval pin mismatch"):
                scope107.readiness()
        pins = {"NOVAOS_BUILD107_SCOPE_SHA256": scope107.REVIEW_SHA256,
                "NOVAOS_BUILD107_SECURITY_REVIEW_SHA256": scope107.REVIEW_SHA256}
        with patch.dict("os.environ", pins, clear=True):
            scope107.readiness()
            with patch.dict("os.environ", {"NOVAOS_BUILD107_SECURITY_REVIEW_SHA256": "0" * 64}):
                with self.assertRaisesRegex(ValueError, "approval pin mismatch"):
                    scope107.readiness()
        live = yaml.load((REPO / ".github/workflows/novaos-security-shards.yml").read_text(), Loader=yaml.BaseLoader)
        self.assertEqual(live["on"], {"push": {"branches": [aggregate.BUILD107_BRANCH]}})
        self.assertEqual(live["jobs"]["shard"]["strategy"], jobs["shard"]["strategy"])
        for job in companions.JOBS:
            self.assertEqual(live["jobs"][job]["if"], "${{ false }}")
        for job in ("prepare", "shard", "aggregate"):
            guard = live["jobs"][job]["if"]
            self.assertIn("github.sha == vars.NOVAOS_BUILD107_SOURCE", guard)
            self.assertIn(scope107.REVIEW_SHA256, guard)
            self.assertIn("github.actor_id == '16270479'", guard)

    def test_107_collector_bootstrap_is_explicit_and_full_context_is_default(self):
        from novaos_security_shard_runtime import context
        env = {"GITHUB_REF": "refs/heads/" + aggregate.BUILD107_BRANCH,
               "GITHUB_SHA": SOURCE, "GITHUB_RUN_ID": "123"}
        with patch.dict("os.environ", env, clear=True), \
                patch("subprocess.run") as run, patch("subprocess.check_output", return_value=TREE):
            self.assertEqual(context("prepare", collector_bootstrap=True), (SOURCE, TREE, "123"))
            run.assert_called_once_with(["bash", "scripts/verify_novaos_security_context.sh", "prepare", "collector-bootstrap"], check=True, stdout=sys.stderr)
            run.reset_mock()
            self.assertEqual(context("prepare"), (SOURCE, TREE, "123"))
            run.assert_called_once_with(["bash", "scripts/verify_novaos_security_context.sh", "prepare"], check=True, stdout=sys.stderr)

    def test_build107_fixture_selector_stdout_is_data_only(self):
        import novaos_security_shard_runtime as runtime
        # A successful Build107 guard emits a JSON receipt. A selector read by
        # Bash must emit only the fixture identity; keep guard output on stderr.
        from contextlib import redirect_stdout
        from io import StringIO
        with TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "scripts").mkdir()
            (root / "scripts/verify_novaos_security_context.sh").write_text(
                "echo '{\"scope\":\"verified\"}'\n")
            output = root / "out"
            output.mkdir()
            previous = Path.cwd()
            try:
                os.chdir(root)
                subprocess.run(["git", "init", "-q"], check=True)
                subprocess.run(["git", "-c", "user.name=Fixture", "-c",
                                "user.email=fixture@example.invalid", "commit",
                                "--allow-empty", "-qm", "fixture"], check=True)
                env = {"GITHUB_REF": "refs/heads/" + aggregate.BUILD107_BRANCH,
                       "GITHUB_SHA": SOURCE, "GITHUB_RUN_ID": "123"}
                with patch.dict("os.environ", env), patch.object(runtime, "OUT", output):
                    for fixture in (None, "native-routes", "evidence-locker",
                                    "process-restarts", "sms-role", "guardian"):
                        with self.subTest(fixture=fixture):
                            # Capture the actual guard subprocess invocation, not a fake success.
                            with (root / "guard-log.txt").open("w+") as guard_log, \
                                    patch.object(sys, "stderr", guard_log), redirect_stdout(StringIO()) as result:
                                runtime.context("shard")
                                runtime.select({"shards": [{"work": [{"fixture": fixture,
                                    "selections": ["Example#case"]}]}]}, 1)
                                guard_log.seek(0)
                                self.assertEqual(guard_log.read().strip(), '{"scope":"verified"}')
                                self.assertEqual(result.getvalue().strip(), fixture or "")
                                self.assertEqual((output / "broad-batches.txt").read_text(), "Example#case\n")
            finally:
                os.chdir(previous)

    def test_repository_and_attempt_guard(self):
        source, tree = subprocess.check_output(["git", "rev-parse", "HEAD", "HEAD^{tree}"],
                                               cwd=REPO, text=True).splitlines()
        branch = "refs/heads/" + aggregate.BRANCH
        repo = "traynor1987/Private-gallery-"
        env = {"PATH": "/usr/bin:/bin", "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted",
               "GITHUB_REPOSITORY": repo, "GITHUB_REPOSITORY_ID": "1374324372",
               "GITHUB_EVENT_NAME": "push", "GITHUB_REF": branch,
               "GITHUB_WORKFLOW_REF": f"{repo}/{aggregate.WORKFLOW_PATH}@{branch}",
               "GITHUB_SHA": source, "GITHUB_WORKFLOW_SHA": source, "NOVAOS_BUILD101_SOURCE": source,
               "NOVAOS_BUILD101_TREE": tree, "GITHUB_RUN_ID": "123",
               "GITHUB_RUN_ATTEMPT": "2", "GITHUB_JOB": "shard", "NOVAOS_SECURITY_SHARD": "8"}

        def guard(action, **changes):
            return subprocess.run(["bash", "scripts/verify_novaos_security_context.sh", action],
                                  env={**env, **changes}, cwd=REPO, capture_output=True).returncode

        self.assertEqual(0, guard("shard"))
        self.assertNotEqual(0, guard("shard", GITHUB_WORKFLOW_SHA=SOURCE))
        self.assertNotEqual(0, guard("shard", GITHUB_REPOSITORY_ID="1"))
        self.assertNotEqual(0, guard("shard", GITHUB_REF="refs/heads/main"))
        self.assertNotEqual(0, guard("shard", NOVAOS_SECURITY_SHARD="9"))
        self.assertNotEqual(0, guard("prepare", GITHUB_JOB="prepare"))
        self.assertEqual(0, guard("prepare", GITHUB_JOB="prepare", GITHUB_RUN_ATTEMPT="1"))
        branch102 = "refs/heads/" + aggregate.BUILD102_BRANCH
        pins = {"GITHUB_REF": branch102, "GITHUB_WORKFLOW_REF": f"{repo}/{aggregate.WORKFLOW_PATH}@{branch102}"}
        self.assertNotEqual(0, guard("shard", **pins))
        self.assertEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="1"))

        branch103 = "refs/heads/" + aggregate.BUILD103_BRANCH
        pins = {"GITHUB_REF": branch103, "GITHUB_WORKFLOW_REF": f"{repo}/{aggregate.WORKFLOW_PATH}@{branch103}"}
        self.assertEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="1"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479", GITHUB_SHA=SOURCE))

        branch104 = "refs/heads/" + aggregate.BUILD104_BRANCH
        pins = {"GITHUB_REF": branch104, "GITHUB_WORKFLOW_REF": f"{repo}/{aggregate.WORKFLOW_PATH}@{branch104}"}
        self.assertEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="1"))
        self.assertNotEqual(0, guard("prepare", **pins, GITHUB_ACTOR_ID="16270479", GITHUB_JOB="prepare"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479", GITHUB_SHA=SOURCE))

        retired106 = "refs/heads/review/novaos-build106-security"
        self.assertNotEqual(0, guard("shard", GITHUB_REF=retired106,
                                     GITHUB_WORKFLOW_REF=f"{repo}/{aggregate.WORKFLOW_PATH}@{retired106}",
                                     GITHUB_ACTOR_ID="16270479"))
        branch106 = "refs/heads/" + aggregate.BUILD106_BRANCH
        pins = {"GITHUB_REF": branch106, "GITHUB_WORKFLOW_REF": f"{repo}/{aggregate.WORKFLOW_PATH}@{branch106}"}
        self.assertEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="1"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479", GITHUB_SHA=SOURCE))

    def test_104_rejects_same_count_replacement_or_recycled_regression(self):
        ledgers = [required_regressions(REPO / f"docs/novaos2/review/build{n}-security-regressions.json")
                   for n in (101, 102, 103, 104)]
        earlier = {platform: sorted(set().union(*(doc[platform] for doc in ledgers[:-1])))
                   for platform in ("android", "jvm")}
        additions = ledgers[-1]
        verify_build103_cases(earlier, additions)
        for platform, minimum in (("android", 8), ("jvm", 11)):
            self.assertGreaterEqual(len(additions[platform]), minimum)
            with self.assertRaisesRegex(ValueError, "Changed Build 103"):
                verify_build103_cases({**earlier, platform: earlier[platform][1:] + ["OtherTest#replacement"]}, additions)
            with self.assertRaisesRegex(ValueError, "must add new coverage"):
                verify_build103_cases(earlier, {**additions, platform: [earlier[platform][0]]})

    def test_103_includes_full_102_plan_and_wave_b_corrections(self):
        # Build 102 run 48877413964, shared artifact 16570393814, plus five Android and one JVM cases.
        history = baseline()
        expected = {
            "android": (1357, "a4f6f90daf40824298a2a77e6d618e7fd93049bb3e7a62afc335b33a0728d37e"),
            "jvm": (836, "519bb6dd963056094e47cb850bface6963a30d57d9eb0f6581e9873b05f8fcbf"),
        }
        for platform, (count, digest) in expected.items():
            cases = set(history[platform])
            for build in (101, 102, 103):
                cases.update(required_regressions(REPO / f"docs/novaos2/review/build{build}-security-regressions.json")[platform])
            self.assertEqual(len(cases), count)
            self.assertEqual(sha256(("\n".join(sorted(cases)) + "\n").encode()).hexdigest(), digest)

    def test_final_four_preserves_the_wide_and_fresh_group_assignments(self):
        cases = companions.group_table("run_build99_final_four.sh")
        self.assertEqual(set(cases), {
            "gallery", "screenshot", "hidden-settings", "toolbar", "together", "editor-then-recreation",
            "privacy-lifecycle", "gallery-storage", "hidden-privacy", "browser-behavior", "launcher-guardian",
            "cover", "inner",
        })
        four = ",".join(cases[name] for name in ("gallery", "screenshot", "hidden-settings", "toolbar"))
        for mode in ("together", "cover", "inner"):
            self.assertEqual(cases[mode], four)
        compare = companions.group_table("run_build99_focus_comparison.sh")
        self.assertEqual(len(compare), 17)
        self.assertEqual(compare["screenshot_recreation"], cases["screenshot"])
        self.assertIn("nativeConfirmDialogCompletesWithoutReplacingParentPage", compare["notices"])

    def test_regressions_explicitly_add_cases_to_both_inventories(self):
        history = baseline()
        for platform, cases in required_regressions().items():
            self.assertFalse(set(cases).intersection(history[platform]))

    def test_build102_companion_requires_each_wave_b_test_alongside_wave_a(self):
        wave_classes = companions.WAVE_CLASSES | companions.WAVE_B_CLASSES
        classes = {name: {f"{name}#requiredCase"} for name in wave_classes}
        receipt = dict(source=SOURCE, tree=TREE, build_fingerprint="synthetic-fingerprint",
                       app_sha256="1" * 64, instrumentation_sha256="2" * 64)

        def transcript(cases):
            rows = []
            for identity in sorted(cases):
                name, method = identity.split("#")
                for status in (1, 0):
                    rows.extend([f"INSTRUMENTATION_STATUS: class={name}", f"INSTRUMENTATION_STATUS: test={method}",
                                 f"INSTRUMENTATION_STATUS_CODE: {status}"])
            count = len(cases)
            return "\n".join([*rows, f"OK ({count} {'test' if count == 1 else 'tests'})", "INSTRUMENTATION_CODE: -1", ""])

        with TemporaryDirectory() as directory, patch.object(companions, "verify_wave_a") as visual:
            root = Path(directory)
            focused = root / companions.REPORTS["focused_companion"]
            focused.mkdir(parents=True)
            (focused / "source.txt").write_text(f"{SOURCE}\n{TREE}\n")
            for index, name in enumerate(companions.DEVICES, 5554):
                group = focused / name
                group.mkdir()
                (group / "emulator.txt").write_text(f"emulator-{index}\nbuild101-focus-{name}\n")
                (group / "sdk.txt").write_text("37\n")
                (group / "android-release.txt").write_text("17\n")
                (group / "build-fingerprint.txt").write_text(receipt["build_fingerprint"] + "\n")
                (group / "debug-inputs.sha256").write_text(f"{'1' * 64}  {companions.APP}\n{'2' * 64}  {companions.TEST}\n")
                (group / "installed-apks.txt").write_text(f"{'1' * 64}\n{'2' * 64}\n")
                cases = set().union(*classes.values()) if name == "wave-a" else companions.FOCUSED_TESTS[name]
                (group / "instrumentation.txt").write_text(transcript(cases))
            self.assertEqual(companions.focused_companion(root, receipt, classes, build=102)["wave-a"], len(wave_classes))
            visual.assert_called_once_with(focused / "wave-a", wave_classes, build=102)
            with self.assertRaisesRegex(ValueError, "Unexpected Android case"):
                companions.focused_companion(root, receipt, classes, build=101)
            wave = focused / "wave-a" / "instrumentation.txt"
            wave.write_text(transcript(set().union(*(classes[name] for name in companions.WAVE_CLASSES))))
            self.assertEqual(companions.focused_companion(root, receipt, classes)["wave-a"], len(companions.WAVE_CLASSES))
            with self.assertRaisesRegex(ValueError, "Incomplete or substituted Android feature report"):
                companions.focused_companion(root, receipt, classes, build=102)


class PreviewArchiveTests(unittest.TestCase):
    def archive(self, *, changed=None, lost_test=False, build=101, lost_functional=False, changed_report=False):
        shots = actions.BUILD102_PREVIEW_SHOTS if build == 102 else actions.PREVIEW_SHOTS
        tests = actions.BUILD102_PREVIEW_TESTS if build == 102 else actions.PREVIEW_TESTS
        functional_tests = actions.BUILD102_FUNCTIONAL_TESTS
        if build == 103:
            shots, tests = actions.BUILD103_PREVIEW_SHOTS, actions.preview103.SNAPSHOT_TESTS
            functional_tests = actions.preview103.FUNCTIONAL_TESTS
        if build == 104:
            shots, tests = actions.BUILD104_PREVIEW_SHOTS, actions.preview104.SNAPSHOT_TESTS
            functional_tests = actions.preview104.FUNCTIONAL_TESTS
        def viewport(name):
            if build == 104 and name.startswith(("grid-392-", "collections-392-")):
                return 392, 840
            if build == 104 and name.startswith(("grid-840-", "collections-840-")):
                return 840, 900
            if name.startswith(("inner", "grid-inner", "widget-inner-")) or name in ("desktop-mode.png", "widget-unfolded.png"):
                return 790, 880
            return 398, 880
        pngs = {name: b"\x89PNG\r\n\x1a\n" + b"\0" * 8
                + pack(">II", *viewport(name)) + b"\0" * 8192 + name.encode() for name in shots}
        receipt = {"schema": 1, "source": SOURCE, "tree": TREE, "result": "PASS",
                   "screenshots": {name: sha256(data).hexdigest() for name, data in pngs.items()}}
        def report(selected):
            cases = "".join(f'<testcase classname="{cls}" name="{method}"/>'
                            for cls, method in (test.split("#") for test in selected))
            return f'<testsuite tests="{len(selected)}">{cases}</testsuite>'.encode()

        reports = {"android-1.xml": report(sorted(tests)[1 if lost_test else 0:])}
        functional = "functional-tests/TEST-test.xml"
        if build in (102, 103, 104):
            reports[functional] = report(sorted(functional_tests)[1 if lost_functional else 0:])
            receipt.update(purpose="fictional Android preview", debug_apk_sha256="c" * 64, test_apk_sha256="d" * 64,
                           functional_tests=sorted(functional_tests), snapshot_tests=sorted(tests),
                           android_reports={name: sha256(xml).hexdigest() for name, xml in reports.items()})
        payload = BytesIO()
        with ZipFile(payload, "w") as archive:
            archive.writestr("receipt.json", json.dumps(receipt))
            for name, data in pngs.items():
                archive.writestr(name, data if name != changed else data[:-1])
            if build in (102, 103, 104):
                archive.writestr("debug-inputs.sha256", f"{'c' * 64}  app/build/outputs/apk/debug/app-debug.apk\n"
                                 f"{'d' * 64}  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk\n")
            for name, xml in reports.items():
                archive.writestr(name, xml + b" " if changed_report and name == functional else xml)
        return payload.getvalue()

    def test_five_screenshots_backed_by_both_exact_cases(self):
        self.assertEqual(set(actions.read_preview(self.archive(), SOURCE, TREE)), actions.PREVIEW_SHOTS)

    def test_preview_rejects_stale_source_changed_png_or_missing_test(self):
        with self.assertRaisesRegex(ValueError, "exact passing focused preview"):
            actions.read_preview(self.archive(), TREE, SOURCE)
        with self.assertRaisesRegex(ValueError, "screenshot bytes"):
            actions.read_preview(self.archive(changed="inner-dark.png"), SOURCE, TREE)
        with self.assertRaisesRegex(ValueError, "Focused preview Android tests"):
            actions.read_preview(self.archive(lost_test=True), SOURCE, TREE)

    def test_build102_requires_all_exact_build102_preview_results(self):
        actual = set(actions.read_preview(self.archive(build=102), SOURCE, TREE, build=102))
        self.assertEqual(actual, actions.BUILD102_PREVIEW_SHOTS)
        with self.assertRaisesRegex(ValueError, "exact passing focused preview"):
            actions.read_preview(self.archive(), SOURCE, TREE, build=102)
        with self.assertRaisesRegex(ValueError, "Focused preview Android tests"):
            actions.read_preview(self.archive(build=102, lost_test=True), SOURCE, TREE, build=102)

        with self.assertRaisesRegex(ValueError, "Focused preview Android tests"):
            actions.read_preview(self.archive(build=102, lost_functional=True), SOURCE, TREE, build=102)
        with self.assertRaisesRegex(ValueError, "Android report hashes differ"):
            actions.read_preview(self.archive(build=102, changed_report=True), SOURCE, TREE, build=102)

    def test_build103_requires_corrective_interactions_and_complete_reports(self):
        self.assertEqual(set(actions.read_preview(self.archive(build=103), SOURCE, TREE, build=103)),
                         actions.BUILD103_PREVIEW_SHOTS)
        with self.assertRaisesRegex(ValueError, "exact passing focused preview"):
            actions.read_preview(self.archive(build=102), SOURCE, TREE, build=103)
        for kwargs in (dict(changed="grid-inner-top-row.png"), dict(lost_functional=True),
                       dict(lost_test=True), dict(changed_report=True)):
            with self.subTest(kwargs=kwargs), self.assertRaises(ValueError):
                actions.read_preview(self.archive(build=103, **kwargs), SOURCE, TREE, build=103)

    def test_build104_requires_exact_reports_captures_source_and_workflow(self):
        self.assertEqual(set(actions.read_preview(self.archive(build=104), SOURCE, TREE, build=104)),
                         actions.BUILD104_PREVIEW_SHOTS)
        with self.assertRaisesRegex(ValueError, "exact passing focused preview"):
            actions.read_preview(self.archive(build=103), SOURCE, TREE, build=104)
        for kwargs in (dict(changed="widget-inner-live.png"), dict(changed="appearance-premium.png"),
                       dict(lost_functional=True), dict(lost_test=True), dict(changed_report=True)):
            with self.subTest(kwargs=kwargs), self.assertRaises(ValueError):
                actions.read_preview(self.archive(build=104, **kwargs), SOURCE, TREE, build=104)
        api = Mock()
        api.get.return_value = {"total_count": 0, "workflow_runs": []}
        with self.assertRaisesRegex(ValueError, "one authoritative exact-source focused run"):
            actions.preview(api, SOURCE, TREE, build=104)
        api.get.assert_called_once_with("actions/workflows/novaos-build104-preview.yml/runs", per_page=100, page=1,
                                        branch="review/novaos-build104-preview", head_sha=SOURCE, event="push")

    def test_build103_uses_only_exact_preview_source(self):
        api = Mock()
        api.get.return_value = {"total_count": 0, "workflow_runs": []}
        with self.assertRaisesRegex(ValueError, "one authoritative exact-source focused run"):
            actions.preview(api, SOURCE, TREE, build=103)
        api.get.assert_called_once_with("actions/workflows/novaos-build103-preview.yml/runs", per_page=100, page=1,
                                        branch="review/novaos-build103-preview", head_sha=SOURCE, event="push")

    def test_build102_automatically_requires_one_exact_focused_run(self):
        api = Mock()
        api.get.return_value = {"total_count": 2, "workflow_runs": [{"id": 102}, {"id": 103}]}
        with self.assertRaisesRegex(ValueError, "one authoritative exact-source focused run"):
            actions.preview(api, SOURCE, TREE, build=102)
        api.get.assert_called_once_with("actions/workflows/novaos-build102-preview.yml/runs", per_page=100, page=1,
                                        branch="review/novaos-build102-preview", head_sha=SOURCE, event="push")


class ReviewedScopeTests(unittest.TestCase):
    def test_build102_binds_the_committed_scope_to_the_hosted_owner_push(self):
        owner = {"id": OWNER_ID, "login": "traynor1987", "type": "User"}
        repository = {"id": 1374324372, "full_name": "traynor1987/Private-gallery-"}
        event = {"sender": owner, "repository": repository, "after": SOURCE,
                 "ref": "refs/heads/review/novaos-build102-security"}
        run = {"actor": owner, "triggering_actor": owner}
        api = Mock()
        api.get.return_value = {"sha": SOURCE, "tree": {"sha": TREE}}
        with patch.object(scope, "scope_record", return_value=({}, "c" * 64)):
            actual = scope.authenticate_scope(api, REPO, run, SOURCE, TREE, event)
            self.assertEqual(actual, {"sha256": "c" * 64, "source": SOURCE, "tree": TREE})
            api.get.assert_called_once_with(f"git/commits/{SOURCE}")
            with self.assertRaisesRegex(ValueError, "authenticated owner push"):
                scope.authenticate_scope(api, REPO, run, SOURCE, TREE, {**event, "after": TREE})
            api.get.return_value = {"sha": SOURCE, "tree": {"sha": SOURCE}}
            with self.assertRaisesRegex(ValueError, "source tree differs"):
                scope.authenticate_scope(api, REPO, run, SOURCE, TREE, event)


if __name__ == "__main__":
    unittest.main()
