import ast, contextlib, io, json, re, unittest
from pathlib import Path
DRIVER=Path(__file__).resolve().parents[1] / "novaos_build106_rehearsal_runtime.py"
HOME="com.google.android.apps.nexuslauncher/.NexusLauncherActivity"
FULL="com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity"
def display(focus, number=0):
    return f" Display: mDisplayId={number}\n  mCurrentFocus={focus}\n"

def power_dump(state="Awake", suffix=""):
    return ("POWER MANAGER (dumpsys power)\n\nPower Manager State:\n"
            f"  mWakefulness={state}\n  mWakefulnessChanging=false\n\n"
            "Settings and Configuration:\n  mStayOnWhilePluggedInSetting=7\n" + suffix)

def load():
    tree=ast.parse(DRIVER.read_text())
    names={"original_home_focus_evidence", "focused_original_home", "prepare_original_home_focus"}
    functions=[n for n in tree.body if isinstance(n,ast.FunctionDef) and n.name in names]
    assert len(functions)==3,"Missing focused Home precondition"
    ns={"re":re,"json":json}
    exec(compile(ast.Module(body=functions,type_ignores=[]),str(DRIVER),"exec"),ns)
    return ns

class FocusTests(unittest.TestCase):
    def test_exact_original_home_and_awake(self):
        check=load()["focused_original_home"]
        for component in (HOME,FULL):
            self.assertTrue(check(HOME,display(f"Window{{abc123 u0 {component}}}"),power_dump()))
    def test_reject_wrong_window_sleep_null_ambiguous_and_spoof(self):
        check=load()["focused_original_home"]
        for focus,power in [
          ("mCurrentFocus=Window{abc123 u0 com.android.systemui/Keyguard}",power_dump()),
          (f"mCurrentFocus=Window{{abc123 u0 {FULL}Other}}",power_dump()),
          (f"mCurrentFocus=Window{{abc123 u10 {FULL}}}",power_dump()),
          ("mCurrentFocus=null",power_dump()),
          (f"mCurrentFocus=Window{{abc123 u0 {FULL}}}",power_dump("Asleep")),
          (f"mCurrentFocus=Window{{abc123 u0 {FULL}}}\nmCurrentFocus=null",power_dump()),
          (f"mCurrentFocus=Window{{abc123 u0 {FULL}}}\nApplication Not Responding",power_dump()),
        ]:
            with self.subTest(focus=focus,power=power):
                self.assertFalse(check(HOME," Display: mDisplayId=0\n"+focus,power))
    def test_inactive_secondary_display_not_ambiguous(self):
        check=load()["focused_original_home"]
        primary=display(f"Window{{abc u0 {FULL}}}")
        secondary=display("null",7)
        for windows in (primary+secondary, secondary+primary):
            self.assertTrue(check(HOME, windows, power_dump()))
    def test_reject_missing_default_duplicate_display_and_competing_focus(self):
        check=load()["focused_original_home"]
        focused=f"Window{{abc u0 {FULL}}}"
        for windows in (
            display(focused,7), display("null")+display(focused,7),
            display(focused)+display("null",0),
            display(focused)+display(focused,7),
            display(focused)+display("Window{def u0 Keyguard}",7),
            display(focused)+"mCurrentFocus=null",
            display(focused)+" Display: mDisplayId=7\n",
            "mCurrentFocus="+focused+"\n"+display("null"),
            display(focused)+display("null",7)+display("null",7),
        ):
            with self.subTest(windows=windows):
                self.assertFalse(check(HOME,windows,power_dump()))
    def test_reason_evidence_on_timeout_without_window_text(self):
        ns=load()
        class Clock:
            @staticmethod
            def sleep(s): pass
        def shell(*args):
            if args==("dumpsys","power"): return power_dump()
            return display("Window{abc u0 synthetic arbitrary title}")
        ns.update(shell=shell,home_activity=lambda:HOME,require=lambda c,m: None if c else (_ for _ in ()).throw(ValueError(m)),time=Clock)
        out=io.StringIO()
        with contextlib.redirect_stdout(out), self.assertRaisesRegex(ValueError,"Original Home never acquired"):
            ns["prepare_original_home_focus"](HOME)
        self.assertIn("FOCUS_TITLE_NOT_COMPONENT",out.getvalue())
        self.assertNotIn("synthetic arbitrary title",out.getvalue())
        self.assertEqual(out.getvalue().count("ORIGINAL_HOME_FOCUS_OBSERVATION"),30)
    def test_global_power_ignores_numbered_telemetry_only_outside_state(self):
        check=load()["focused_original_home"]
        focused=display(f"Window{{abc u0 {FULL}}}")
        stats="\nWakefulness Session Power Group powerGroupId: 0\n    mWakefulness=1\n"
        self.assertTrue(check(HOME, focused, power_dump(suffix=stats)))
        for power in (
            power_dump("Asleep", stats),
            power_dump("Dozing", stats),
            power_dump("Dreaming", stats),
            power_dump("1", stats),
            power_dump("Awake\n  mWakefulness=Awake", stats),
            power_dump("Awake\n  mWakefulness=1", stats),
            "mWakefulness=Awake",
            "Settings and Configuration:\n mWakefulness=Awake",
            "Power Manager State:\n mWakefulness=Awake",
            power_dump(suffix="\nPower Manager State:\n mWakefulness=Awake\n"),
            power_dump(suffix="\nSettings and Configuration:\n mWakefulness=Awake\n"),
        ):
            with self.subTest(power=power):
                self.assertFalse(check(HOME,focused,power))
    def test_power_evidence_counts_not_raw_dump(self):
        evidence=load()["original_home_focus_evidence"]
        focused=display(f"Window{{abc u0 {FULL}}}")
        result=evidence(HOME, focused, power_dump(suffix="\n    mWakefulness=1\n"))
        self.assertEqual(result["wakefulness_field_count"],2)
        self.assertEqual(result["global_wakefulness_field_count"],1)
        self.assertEqual(result["power"],"Awake")
        self.assertEqual(result["reason"],"CONFIRMED")

    def test_waits_for_focus_not_just_role(self):
        ns=load()
        calls=[]
        windows=iter([display("null"),display(f"Window{{abc u0 {FULL}}}"),display(f"Window{{abc u0 {FULL}}}")])
        def shell(*args):
            calls.append(args)
            if args==("dumpsys","window","displays"): return next(windows)
            if args==("dumpsys","power"): return power_dump()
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
            return power_dump() if args==("dumpsys","power") else display("null")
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
        self.assertLess(code.index('prepare_original_home_focus(home)',code.index(restore)),code.index('phase("verify", apk, fixture)'))
        self.assertIn('shell("am", "force-stop", PACKAGE)\n        prepare_original_home_focus(home)\n        phases["after_restart"] = phase("after_restart"',code)

if __name__=="__main__": unittest.main(verbosity=2)
