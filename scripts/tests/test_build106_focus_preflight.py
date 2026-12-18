import ast, contextlib, io, re, unittest
from pathlib import Path
DRIVER=Path(__file__).resolve().parents[1] / "novaos_build106_disposable_rehearsal.py"
HOME="com.google.android.apps.nexuslauncher/.NexusLauncherActivity"
FULL="com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity"
def load():
    tree=ast.parse(DRIVER.read_text())
    names={"focused_original_home", "prepare_original_home_focus"}
    functions=[n for n in tree.body if isinstance(n,ast.FunctionDef) and n.name in names]
    assert len(functions)==2,"Missing focused Home precondition"
    ns={"re":re}
    exec(compile(ast.Module(body=functions,type_ignores=[]),str(DRIVER),"exec"),ns)
    return ns

class FocusTests(unittest.TestCase):
    def test_exact_original_home_and_awake(self):
        check=load()["focused_original_home"]
        for component in (HOME,FULL):
            self.assertTrue(check(HOME,f"  mCurrentFocus=Window{{abc123 u0 {component}}}\n","  mWakefulness=Awake\n"))
    def test_reject_wrong_window_sleep_null_ambiguous_and_spoof(self):
        check=load()["focused_original_home"]
        for focus,power in [
          ("mCurrentFocus=Window{abc123 u0 com.android.systemui/Keyguard}","mWakefulness=Awake"),
          (f"mCurrentFocus=Window{{abc123 u0 {FULL}Other}}","mWakefulness=Awake"),
          (f"mCurrentFocus=Window{{abc123 u10 {FULL}}}","mWakefulness=Awake"),
          ("mCurrentFocus=null","mWakefulness=Awake"),
          (f"mCurrentFocus=Window{{abc123 u0 {FULL}}}","mWakefulness=Asleep"),
          (f"mCurrentFocus=Window{{abc123 u0 {FULL}}}\nmCurrentFocus=null","mWakefulness=Awake"),
          (f"mCurrentFocus=Window{{abc123 u0 {FULL}}}\nApplication Not Responding","mWakefulness=Awake"),
        ]:
            with self.subTest(focus=focus,power=power):
                self.assertFalse(check(HOME,focus,power))
    def test_waits_for_focus_not_just_role(self):
        ns=load()
        calls=[]
        windows=iter(["mCurrentFocus=null",f"mCurrentFocus=Window{{abc u0 {FULL}}}",f"mCurrentFocus=Window{{abc u0 {FULL}}}"])
        def shell(*args):
            calls.append(args)
            if args==("dumpsys","window","displays"): return next(windows)
            if args==("dumpsys","power"): return "mWakefulness=Awake"
            return ""
        class Clock:
            @staticmethod
            def sleep(s): calls.append(("sleep",s))
        ns.update(shell=shell,home_activity=lambda:HOME,require=lambda c,m: None if c else (_ for _ in ()).throw(ValueError(m)),time=Clock)
        with contextlib.redirect_stdout(io.StringIO()):
            ns["prepare_original_home_focus"](HOME)
        self.assertEqual(calls.count(("input","keyevent","KEYCODE_HOME")),1)
        self.assertEqual(calls.count(("dumpsys","window","displays")),3)
    def test_unfocused_fails_closed(self):
        ns=load()
        calls=[]
        class Clock:
            @staticmethod
            def sleep(s): pass
        def shell(*args):
            calls.append(args)
            return "mWakefulness=Awake" if args==("dumpsys","power") else "mCurrentFocus=null"
        ns.update(shell=shell,home_activity=lambda:HOME,require=lambda c,m: None if c else (_ for _ in ()).throw(ValueError(m)),time=Clock)
        with self.assertRaisesRegex(ValueError,"Original Home never acquired"):
            ns["prepare_original_home_focus"](HOME)
        self.assertEqual(calls.count(("dumpsys","window","displays")),30)
    def test_role_drift_stops_before_home_key(self):
        ns=load()
        calls=[]
        ns.update(shell=lambda *a:calls.append(a),home_activity=lambda:"foreign/.Home",require=lambda c,m: None if c else (_ for _ in ()).throw(ValueError(m)))
        with self.assertRaisesRegex(ValueError,"Original Home role"):
            ns["prepare_original_home_focus"](HOME)
        self.assertEqual(calls,[])
    def test_phase_order(self):
        code=DRIVER.read_text()
        restore='shell("cmd", "package", "set-home-activity", "--user", "0", home)'
        self.assertIn('prepare_original_home_focus(home)',code)
        self.assertLess(code.index(restore),code.index('prepare_original_home_focus(home)',code.index(restore)))
        self.assertLess(code.index('prepare_original_home_focus(home)',code.index(restore)),code.index('phase("verify", candidate, fixture)'))
        self.assertIn('shell("am", "force-stop", PACKAGE)\n            prepare_original_home_focus(home)\n            phase("after_restart"',code)

if __name__=="__main__": unittest.main(verbosity=2)
