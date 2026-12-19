"""Static, host-only checks of the protected welcome fixture generator; no Android or signer."""
import ast
from pathlib import Path
import unittest

DRIVER = Path(__file__).resolve().parents[1] / "prepare_novaos_build106_rehearsal_fixture.py"

def load():
    tree = ast.parse(DRIVER.read_bytes())
    ns = {}
    def require(condition, message):
        if not condition:
            raise ValueError(message)
    ns["require"] = require
    names = {"PROBE", "instrument", "replace_once"}
    selected = [n for n in tree.body if
                isinstance(n, ast.FunctionDef) and n.name in names or
                isinstance(n, ast.Assign) and any(isinstance(t, ast.Name) and t.id in names for t in n.targets)]
    exec(compile(ast.Module(body=selected, type_ignores=[]), str(DRIVER), "exec"), ns)
    return ns

FIXTURE = b'''    @Test fun verify() {
    private fun verifyProductionLauncher(previousHome: String) {
            var verified = false
                if (!verified) SystemClock.sleep(50)
            assertTrue("Production HOME activity resumed with window focus (activity observed: ${started != null})", verified)
    }
'''

class WelcomeProbe(unittest.TestCase):
    def test_keeps_exact_focus_assertion_and_does_not_assign_verified(self):
        ns = load()
        generated = ns["instrument"](FIXTURE)
        original_assertion = next(line for line in FIXTURE.splitlines() if b'assertTrue' in line)
        self.assertIn(original_assertion, generated)
        self.assertEqual(generated.count(original_assertion), 1)
        self.assertEqual(generated.count(b"verified = true"), FIXTURE.count(b"verified = true"))
        self.assertIn(b'if (!verified && started != null && !welcomeClicked)', generated)

    def test_never_primes_or_writes_the_real_updater_handoff(self):
        ns = load()
        generated = ns["instrument"](FIXTURE)
        self.assertNotIn(b"diagnosticPrimeWelcome", generated)
        self.assertNotIn(b".edit()", generated)
        self.assertNotIn(b"putLong", generated)
        self.assertIn(b"@Test fun verify()", generated)

    def test_generation_refuses_missing_or_duplicate_anchor(self):
        ns = load()
        for altered in (FIXTURE.replace(b'var verified = false', b'var verified = true'),
                        FIXTURE + FIXTURE):
            with self.assertRaises(ValueError):
                ns["instrument"](altered)

    def test_exact_four_labels_and_handoff_required_before_click(self):
        p = load()["PROBE"].decode()
        self.assertIn('exact("Welcome to NovaOS")', p)
        self.assertIn('exact("2.5.0 · Build 106 is installed.")', p)
        self.assertIn('exact("Home")', p)
        self.assertIn('exact("What’s New")', p)
        self.assertIn('if (title.size != 1 || body.size != 1 || home.size != 1 || news.size != 1) return false', p)
        self.assertIn('if ((target != 0L && target != candidateCode.toLong()) || pending != candidateCode.toLong() || seen >= candidateCode.toLong()) return false', p)
        click = p.index('button.performAction')
        self.assertLess(p.index('if (title.size != 1'), click)
        self.assertLess(p.index('if ((target != 0L && target != candidateCode.toLong()) || pending'), click)
        self.assertEqual(p.count("button.performAction"), 1)
        self.assertNotIn("performGlobalAction", p)
        self.assertNotIn(".edit()", p)

    def test_focus_window_and_button_revalidated(self):
        p = load()["PROBE"].decode()
        for safeguard in ('automation.windows.filter { it.isFocused }', 'focused.size != 1',
                          'TYPE_APPLICATION', 'root.windowId != window.id',
                          'node.windowId != window.id', 'node.packageName?.toString() != context.packageName',
                          'current == null || current.id != window.id', 'currentPending != candidateCode.toLong()', 'currentSeen >= candidateCode.toLong()', '!button.refresh()', 'label.text?.toString() != "Home"',
                          'node.isVisibleToUser', 'node.isEnabled', 'node.isClickable',
                          'eligible.size != 1', 'repeat(3)', 'parent != parents[cursor]', '!actionable(button)'):
            self.assertIn(safeguard, p)
        self.assertIn('info.flags = oldFlags', p)
        self.assertIn('} finally {', p)

    def test_tree_bounded_and_legacy_query_only_observational(self):
        p = load()["PROBE"].decode()
        for safeguard in ('node.getChild(index)', 'nodes.size >= 256', 'SystemClock.uptimeMillis() >= deadline',
                          '!visited.add(node)', 'child == null', 'WELCOME_TREE_INCOMPLETE'):
            self.assertIn(safeguard, p)
        self.assertIn('val legacyTitle = runCatching', p)
        self.assertEqual(p.count('findAccessibilityNodeInfosByText'), 1)
        self.assertNotIn('legacyTitle != 1', p)

if __name__ == "__main__":
    unittest.main()
