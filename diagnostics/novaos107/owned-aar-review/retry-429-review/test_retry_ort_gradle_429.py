import pathlib
import tempfile
import unittest
import sys

from retry_ort_gradle_429 import retryable, run, capture

COORD = 'com.diffplug.durian:durian-core:1.2.0'
PATH = 'com/diffplug/durian/durian-core/1.2.0/durian-core-1.2.0.pom'
GROUP = f"""   > Could not resolve {COORD}.
     Required by:
         project : > com.diffplug.spotless:com.diffplug.spotless.gradle.plugin:6.25.0 > com.diffplug.spotless:spotless-plugin-gradle:6.25.0
      > Could not resolve {COORD}.
         > Could not get resource 'https://plugins.gradle.org/m2/{PATH}'.
            > Could not GET 'https://repo.maven.apache.org/maven2/{PATH}'. Received status code 429 from server: Too Many Requests
"""
GRADLE = """FAILURE: Build failed with an exception.

* What went wrong:
A problem occurred configuring root project 'onnxruntime'.
> Could not resolve all artifacts for configuration ':classpath'.
""" + GROUP + """
* Try:
> Run with --stacktrace option to get the stack trace.

BUILD FAILED in 21s
"""
NATIVE = """[697/1063] Linking CXX shared library libonnxruntime.so
[698/1063] Generating /home/runner/work/_temp/nova107-ort/ort/java/build/libs/onnxruntime.jar
FAILED: /home/runner/work/_temp/nova107-ort/ort/java/build/libs/onnxruntime.jar
""" + GRADLE + "ninja: build stopped: subcommand failed.\n"


class RetryPolicy(unittest.TestCase):
    def test_exact_preflight(self):
        self.assertTrue(retryable(GRADLE, "preflight"))

    def test_exact_native(self):
        self.assertTrue(retryable(NATIVE, "native"))

    def test_multiple_dependencies_all_429(self):
        self.assertTrue(retryable(GRADLE.replace(GROUP, GROUP * 2), "preflight"))

    def test_mixed_403_429_refused(self):
        self.assertFalse(retryable(GRADLE.replace(GROUP, GROUP + GROUP.replace("429", "403")), "preflight"))

    def test_offline_ssl_missing_dependency_refused(self):
        for change in ("received SSL error", "offline cache missing", "Received status code 404 from server: Not Found"):
            self.assertFalse(retryable(GRADLE.replace("Received status code 429 from server: Too Many Requests", change), "preflight"))

    def test_other_source_or_task_refused(self):
        self.assertFalse(retryable(GRADLE.replace("root project 'onnxruntime'", "root project 'app'"), "preflight"))
        self.assertFalse(retryable(NATIVE.replace("java/build/libs/onnxruntime.jar", "libonnxruntime.so"), "native"))
        self.assertFalse(retryable(NATIVE + "FAILED: another-native-target\n", "native"))

    def test_missing_structure_or_mixed_cause_refused(self):
        self.assertFalse(retryable(GRADLE.replace("* Try:", ""), "preflight"))
        self.assertFalse(retryable(GRADLE.replace(GROUP, GROUP + "   > Other build failure\n"), "preflight"))
        self.assertFalse(retryable(GRADLE.replace("classpath", "implementation"), "preflight"))
        self.assertFalse(retryable(NATIVE, "preflight"))
        self.assertFalse(retryable(GRADLE, "native"))
        self.assertFalse(retryable(GRADLE + GRADLE, "preflight"))

    def test_wrong_url_or_coordinate_refused(self):
        self.assertFalse(retryable(GRADLE.replace("repo.maven.apache.org", "example.invalid"), "preflight"))
        self.assertFalse(retryable(GRADLE.replace("maven2/" + PATH, "maven2/other"), "preflight"))

    def run_fixture(self, results, mode="preflight"):
        attempts = []
        pauses = []
        command = ["same-immutable-command", "--same-pin"]
        with tempfile.TemporaryDirectory() as tmp:
            prefix = pathlib.Path(tmp) / "receipt"

            def runner(argv, path):
                self.assertIs(argv, command)
                self.assertEqual(argv, ["same-immutable-command", "--same-pin"])
                status, body = results[len(attempts)]
                attempts.append(path.name)
                path.write_text(body, encoding="utf-8")
                return status

            status = run(command, mode, prefix, pause=pauses.append, execute=runner)
            self.assertEqual(len(list(pathlib.Path(tmp).glob("receipt.attempt-*.txt"))), len(attempts))
            return status, attempts, pauses

    def test_real_subprocess_logs_and_preserves_exit(self):
        with tempfile.TemporaryDirectory() as tmp:
            log=pathlib.Path(tmp) / "actual.txt"
            self.assertEqual(capture([sys.executable, "-c", "import sys; print('fixture'); sys.exit(7)"], log), 7)
            self.assertEqual(log.read_text(encoding="utf-8"), "fixture\n")

    def test_success_no_retry(self):
        self.assertEqual(self.run_fixture([(0, "ok")]), (0, ["receipt.attempt-1.txt"], []))

    def test_429_retries_same_command_twice(self):
        self.assertEqual(self.run_fixture([(1, GRADLE), (1, GRADLE), (0, "ok")]),
                         (0, ["receipt.attempt-1.txt", "receipt.attempt-2.txt", "receipt.attempt-3.txt"], [30, 60]))

    def test_persistent_429_fails_bounded(self):
        self.assertEqual(self.run_fixture([(1, GRADLE)] * 3),
                         (1, ["receipt.attempt-1.txt", "receipt.attempt-2.txt", "receipt.attempt-3.txt"], [30, 60]))

    def test_subsequent_different_error_fails_closed(self):
        self.assertEqual(self.run_fixture([(1, GRADLE), (7, "native source mismatch")]),
                         (7, ["receipt.attempt-1.txt", "receipt.attempt-2.txt"], [30]))

if __name__ == "__main__":
    unittest.main()
