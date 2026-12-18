"""Test the release invocation and restoration without Gradle or signing."""
import ast
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock

SCRIPT = Path(__file__).resolve().parents[1] / "novaos_build106_rehearsal_inputs.py"

def extract():
    tree = ast.parse(SCRIPT.read_text())
    names = {"compile_unsigned_release", "unsigned_gradle"}
    nodes = [n for n in tree.body if
             (isinstance(n, ast.FunctionDef) and n.name in names) or
             (isinstance(n, ast.Assign) and any(isinstance(t, ast.Name) and
              t.id in {"RELEASE_BUILD", "SIGNER_ASSERTION"} for t in n.targets))]
    def require(ok, message):
        if not ok:
            raise ValueError(message)
    scope = {"require": require, "subprocess": Mock(), "git": Mock(return_value=b"app/build.gradle.kts\n")}
    exec(compile(ast.Module(body=nodes, type_ignores=[]), str(SCRIPT), "exec"), scope)
    return scope

class ReleaseHeapTest(unittest.TestCase):
    def run_build(self, failure=False):
        scope = extract()
        with TemporaryDirectory() as directory:
            root = Path(directory)
            gradle = root / scope["RELEASE_BUILD"]
            gradle.parent.mkdir()
            original = b"before\n" + scope["SIGNER_ASSERTION"] + b"after\n"
            gradle.write_bytes(original)
            init = root / "compose.gradle"
            env = {"PATH": "/usr/bin"}
            calls = []
            def run(args, **kw):
                self.assertEqual(gradle.read_bytes(), b"before\nafter\n")
                self.assertEqual(kw["cwd"], root)
                self.assertEqual(kw["env"], env)
                self.assertTrue(kw["check"])
                calls.append(args)
                if failure and len(calls) == 2:
                    raise RuntimeError("simulated compiler failure")
            scope["subprocess"].run.side_effect = run
            if failure:
                with self.assertRaisesRegex(RuntimeError, "compiler failure"):
                    scope["compile_unsigned_release"](root, init, env)
            else:
                scope["compile_unsigned_release"](root, init, env)
            self.assertEqual(gradle.read_bytes(), original)
            self.assertEqual(calls[1], ["./gradlew", "--init-script", init,
                             "lintRelease", "assembleRelease", "--no-daemon",
                             "--console=plain", "-Pkotlin.daemon.jvmargs=-Xmx3g",
                             "--max-workers=2"])
    def test_release_tasks_and_heap(self):
        self.run_build()
    def test_restores_original_on_failure(self):
        self.run_build(failure=True)
