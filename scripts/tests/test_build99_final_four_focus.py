import unittest
from pathlib import Path


class Build99FinalFourFocusTest(unittest.TestCase):
    def test_each_batch_starts_from_a_recorded_focused_home_frame(self):
        script = Path("scripts/run_build99_final_four.sh").read_text()
        case = script.split("case_run() {", 1)[1].split("gallery=", 1)[0]

        clear = case.index('adb shell pm clear "$package"')
        prepare = case.index('prepare_focused_launcher "$dest"')
        execute = case.index("./gradlew :app:connectedDebugAndroidTest")
        self.assertLess(clear, prepare)
        self.assertLess(prepare, execute)
        self.assertIn("mCurrentFocus=.*com\\.google\\.android\\.apps\\.nexuslauncher", script)
        self.assertIn("mWakefulness=Awake", script)
        self.assertIn("mCurrentFocus=|mFocusedApp=", case)
        self.assertIn('> "$dest/focus-during.txt"', case)
        self.assertIn('dumpsys window displays > "$dest/window-after.txt"', case)
        self.assertIn('dumpsys power > "$dest/power-after.txt"', case)


if __name__ == "__main__":
    unittest.main()
