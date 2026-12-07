from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import novaos_build100_whats_up as gate
from novaos_build100_upgrade_receipts import WHATS_UP_WORKSPACE, apk_digests


def raw(cases, failure=False):
    transcript = []
    for name in sorted(cases):
        cls, method = name.split("#")
        for status in ("1", "-2" if failure else "0"):
            transcript.extend((f"INSTRUMENTATION_STATUS: class={cls}",
                               f"INSTRUMENTATION_STATUS: test={method}",
                               f"INSTRUMENTATION_STATUS_CODE: {status}"))
    count = len(cases)
    transcript.extend((f"OK ({count} {'test' if count == 1 else 'tests'})",
                       "INSTRUMENTATION_CODE: -1"))
    return "\n".join(transcript) + "\n"


class FocusedCaseTest(unittest.TestCase):
    def test_passing_exact_groups(self):
        self.assertEqual([gate.passing_transcript(raw(cases), cases) for cases in gate.GROUPS.values()],
                         [1, 1, 6])

    def test_stdout_pass_without_real_result(self):
        with self.assertRaises(ValueError):
            gate.passing_transcript("OK (1 test)\nINSTRUMENTATION_CODE: -1\n", gate.GROUPS["launcher"])

    def test_nonpass_report_even_with_pass_summary(self):
        with self.assertRaises(ValueError):
            gate.passing_transcript(raw(gate.GROUPS["launcher"], failure=True), gate.GROUPS["launcher"])

    def test_substituted_passing_case(self):
        with self.assertRaises(ValueError):
            gate.passing_transcript(raw(gate.GROUPS["guardian"]), gate.GROUPS["launcher"])

    def test_focus_source_and_apks_are_exact_across_devices(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source, tree = "a" * 40, "b" * 40
            (root / "source.txt").write_text(f"{source}\n{tree}\n")
            for index, (group, cases) in enumerate(gate.GROUPS.items()):
                target = root / group
                target.mkdir()
                (target / "instrumentation.txt").write_text(raw(cases))
                (target / "emulator.txt").write_text(f"emulator-{5554 + index * 2}\nnovaos-whats-up-{group}\n")
                (target / "sdk.txt").write_text("37\n")
                (target / "android-release.txt").write_text("17\n")
                (target / "debug-inputs.sha256").write_text(
                    f'{"a" * 64}  app/build/outputs/apk/debug/app-debug.apk\n'
                    f'{"b" * 64}  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk\n')
            self.assertEqual(gate.focused_reports(root, source, tree),
                             {"launcher": 1, "guardian": 1, "intelligence": 6})
            with self.assertRaisesRegex(ValueError, "source and tree"):
                gate.focused_reports(root, source, "c" * 40)
            path = root / "launcher" / "debug-inputs.sha256"
            saved = path.read_text()
            path.write_text(saved.replace("a" * 64, "c" * 64))
            with self.assertRaisesRegex(ValueError, "different APK"):
                gate.focused_reports(root, source, tree)
            path.write_text(saved)
            (root / "guardian" / "emulator.txt").write_text("emulator-5554\nnovaos-whats-up-guardian\n")
            with self.assertRaisesRegex(ValueError, "distinct scoped emulator"):
                gate.focused_reports(root, source, tree)

    def test_whats_up_debug_profile_does_not_accept_wave_b_path(self):
        entries = [
            ("a", "baseline/app/build/outputs/apk/debug/app-debug.apk"),
            ("b", "candidate/app/build/outputs/apk/debug/app-debug.apk"),
            ("c", "baseline/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"),
        ]
        wave_b = "\n".join(f"{digit * 64}  /tmp/wave-b-debug-upgrade/{suffix}" for digit, suffix in entries)
        whats_up = wave_b.replace("wave-b-debug-upgrade", WHATS_UP_WORKSPACE)
        self.assertEqual(apk_digests(wave_b), apk_digests(whats_up, workspace=WHATS_UP_WORKSPACE))
        with self.assertRaisesRegex(ValueError, "Wrong path"):
            apk_digests(wave_b, workspace=WHATS_UP_WORKSPACE)
        with self.assertRaisesRegex(ValueError, "Wrong path"):
            apk_digests(whats_up)


class ScopeTest(unittest.TestCase):
    def test_the_only_accepted_overlay_preserves_modes_and_exact_bytes(self):
        root = {"old": "100644 blob " + "a" * 40}
        product = {**root, "product": "100644 blob " + "b" * 40}
        controls = {**root, "control": "100644 blob " + "c" * 40}
        accepted = {**product, **controls}
        entries = {"base": root, "product": product, "controls": controls, "candidate": accepted}
        with patch.multiple(gate, ANCHOR_TREE="base", PRODUCT_TREE=gate.tree_digest(product),
                            CONTROL_PATHS=frozenset({"control"})), patch.object(
                                gate, "tree_entries", side_effect=lambda _, tree: entries[tree]):
            self.assertEqual(gate.verify_overlay(Path("."), "controls", "candidate"), ["product"])
            for label, invalid in (
                ("wrong mode", {**accepted, "product": accepted["product"].replace("100644", "100755")}),
                ("wrong bytes", {**accepted, "product": root["old"]}),
                ("extra path", {**accepted, "extra": root["old"]}),
            ):
                with self.subTest(label=label), self.assertRaisesRegex(ValueError, "exact reviewed product tree"):
                    entries["candidate"] = invalid
                    gate.verify_overlay(Path("."), "controls", "candidate")
            entries["candidate"] = product
            with self.assertRaisesRegex(ValueError, "control bytes or mode differ"):
                gate.verify_overlay(Path("."), "controls", "candidate")
            entries["controls"] = root
            with self.assertRaisesRegex(ValueError, "unreviewed path"):
                gate.verify_overlay(Path("."), "controls", "candidate")
            entries["controls"] = {**controls, "unexpected": root["old"]}
            with self.assertRaisesRegex(ValueError, "unreviewed path"):
                gate.verify_overlay(Path("."), "controls", "candidate")

    def test_exact_parent_and_independent_tree_pin(self):
        anchors = ["a" * 40, "b" * 40, "c" * 40, "d" * 40]
        main, head, merged, source = anchors
        commits = {main: "2" * 40, head: "3" * 40, merged: "3" * 40, source: "4" * 40}
        order = {head: [main], merged: [main, head], source: [merged]}
        with patch.multiple(gate, ANCHOR=main, ANCHOR_TREE=commits[main]), patch.object(
                gate, "commit_tree", side_effect=lambda _, commit: commits[commit]), patch.object(
                gate, "parents", side_effect=lambda _, commit: order[commit]), patch.object(
                gate, "verify_overlay", return_value=["product"]):
            self.assertEqual(gate.verify_source(Path("."), head, merged, source, commits[head])["decision"],
                             "local_whats_up_source_plan_only")
            with self.assertRaisesRegex(ValueError, "pinned controls tree differs"):
                gate.verify_source(Path("."), head, merged, source, commits[source])
            order[merged] = [head, main]
            with self.assertRaisesRegex(ValueError, "normal main merge"):
                gate.verify_source(Path("."), head, merged, source, commits[head])
            order[merged] = [main, head]
            order[source] = [head]
            with self.assertRaisesRegex(ValueError, "exact controls merge"):
                gate.verify_source(Path("."), head, merged, source, commits[head])


if __name__ == "__main__":
    unittest.main()
