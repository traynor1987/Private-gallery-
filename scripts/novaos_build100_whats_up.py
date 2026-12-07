"""Offline exact-source and feature-report contracts for What’s Up Build 100.

These checks consume supplied objects and reports. The controls-tree pin must be
held and accepted independently. There is no hosted admission, signing, or
authorization entry point here. The existing Wave B controls remain separate.
"""

import argparse
import json
from hashlib import sha1, sha256
from io import BytesIO
from zipfile import BadZipFile, ZipFile
from pathlib import Path
import re

from novaos_build100_intake import changed_paths, commit_tree, git, is_sha, require, tree_entries
from novaos_build100_evidence import debug_reports
from novaos_build100_runtime import verify_runtime_evidence
from novaos_build100_upgrade_receipts import WHATS_UP_WORKSPACE
from verify_novaos99_full_evidence import PACKAGE, verify as verify_full


ANCHOR = "ff4a6febf2546565d3d1cdd06a2947f8a011fdae"
ANCHOR_TREE = "42a06fe88c148953a591c906c97254cd3988b0a9"
PRODUCT_TREE = "f00c0e584267abcb291c5f348a9c04ef790ea2cb"
INERT_HEAD = "b616e438dee08101c063f0df19bbf24784c4bfe5"
INERT_MERGE = "c490503d7086f9bc54632e79732755d30821f4c1"
INERT_TREE = "601edd2c208d1e3f2191c07665e859df107575ae"
VERIFICATION_PATHS = frozenset({
    ".github/workflows/novaos100-whats-up-focused.yml",
    ".github/workflows/novaos100-whats-up-full.yml",
    "scripts/novaos_build100_whats_up.py",
    "scripts/verify_novaos_whats_up_context.sh",
    "scripts/tests/test_novaos_build100_whats_up_ci.py",
})
CONTROL_PATHS = frozenset({
    "scripts/novaos_build100_whats_up.py",
    "scripts/tests/test_novaos_build100_whats_up.py",
    "scripts/verify_sanctuary_browser_scope.py",
    "scripts/verify_novaos99_full_evidence.py",
    "scripts/run_novaos99_full.sh",
    "scripts/verify_novaos_whats_up_context.sh",
    "scripts/run_novaos_whats_up_focused_case.sh",
    "docs/novaos2/BUILD100_WHATS_UP_DRAFT.md",
    "scripts/run_novaos_whats_up_debug_upgrade.sh",
    "scripts/record_novaos_whats_up_upgrade.py",
    "scripts/fixtures/Build100HiddenUpgrade94Test.kt",
    "scripts/fixtures/Build100InstalledApkWitness.kt",
    "scripts/fixtures/Build100LauncherProcess70Test.kt",
    "scripts/novaos_build100_upgrade_receipts.py",
    "scripts/novaos_build100_evidence.py",
    ".github/workflows/novaos100-whats-up-focused.yml",
    ".github/workflows/novaos100-whats-up-full.yml",
    ".github/workflows/novaos99-reproduce.yml",
    ".github/workflows/novaos99-compare.yml",
    "scripts/verify_novaos_whats_up_prerequisite.py",
    "scripts/tests/test_novaos_build100_whats_up_ci.py",
})
WHAT_CASE = f"{PACKAGE}.launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText"
GUARDIAN_CASE = (
    f"{PACKAGE}.launcher.GuardianInbox77UiTest#"
    "inboxNotificationOpensFullScreenConversationAfterDeviceAuthentication"
)
INTELLIGENCE = frozenset(f"{PACKAGE}.intelligence.IntelligenceLauncherUiTest#{method}" for method in (
    "coverKeepsGuardianNextToHomeAndOpensFullHeightIntelligence",
    "innerShowsBriefingAndChatAndUsesLocalNavigation",
    "coverSanctuaryPausesPrivateAndCloudQuestions",
    "innerUnfoldAndRefoldKeepFullHeightIntelligenceSelected",
    "coverEnteringSanctuaryClearsChatAndDismissesCloudConsent",
    "coverCloudDisconnectedLeavesOfflineCommandsAvailable",
))
GROUPS = {"launcher": frozenset({WHAT_CASE}), "guardian": frozenset({GUARDIAN_CASE}),
          "intelligence": INTELLIGENCE}
FEATURE_CASES = frozenset().union(*GROUPS.values())


def parents(repo, commit):
    return git(repo, "rev-list", "--parents", "-n", "1", commit).decode().strip().split()[1:]


def tree_digest(entries):
    """Reconstruct a reviewed SHA-1 Git tree from reachable mode/blob entries."""
    root = {}
    for path, entry in entries.items():
        parts = path.split("/")
        require(all(part and part not in {".", ".."} and "\0" not in part for part in parts),
                "Invalid Git tree path")
        folder = root
        for name in parts[:-1]:
            folder = folder.setdefault(name.encode(), {})
            require(isinstance(folder, dict), "Git tree has colliding paths")
        mode, kind, blob = entry.split()
        require((mode, kind) in {("100644", "blob"), ("100755", "blob"),
                                ("120000", "blob"), ("160000", "commit")} and is_sha(blob),
                "Invalid Git tree entry")
        leaf = parts[-1].encode()
        require(leaf not in folder, "Git tree has colliding paths")
        folder[leaf] = (mode.encode(), bytes.fromhex(blob))

    def serialize(folder):
        out = bytearray()
        for name, entry in sorted(folder.items(), key=lambda item: item[0] + (
                b"/" if isinstance(item[1], dict) else b"")):
            mode, oid = (b"40000", serialize(entry)) if isinstance(entry, dict) else entry
            out.extend(mode + b" " + name + b"\0" + oid)
        return sha1(b"tree " + str(len(out)).encode() + b"\0" + out).digest()

    return serialize(root).hex()


def verify_overlay(repo, control_tree, candidate_tree):
    """Remove trusted control bytes and recover the exact reviewed product tree."""
    baseline = tree_entries(repo, ANCHOR_TREE)
    controls = tree_entries(repo, control_tree)
    candidate = tree_entries(repo, candidate_tree)
    control_paths = changed_paths(baseline, controls)
    require(control_paths == CONTROL_PATHS, "Controls changed an unreviewed path")
    product = candidate.copy()
    for path in control_paths:
        old_mode = baseline[path].split()[0] if path in baseline else "100644"
        mode, kind, blob = controls.get(path, "missing missing missing").split()
        require(mode in {"100644", "100755"} and mode == old_mode and kind == "blob" and is_sha(blob),
                "Controls must keep existing regular file modes and add only non-executable files")
        require(candidate.get(path) == controls[path], "Candidate control bytes or mode differ")
        if path in baseline:
            product[path] = baseline[path]
        else:
            del product[path]
    require(tree_digest(product) == PRODUCT_TREE, "Integrated candidate differs from the exact reviewed product tree")
    return sorted(changed_paths(baseline, product))


def verify_source(repo, controls_head, controls_merge, candidate, trusted_controls_tree):
    require(commit_tree(repo, ANCHOR) == ANCHOR_TREE, "Accepted controls anchor differs")
    require(is_sha(trusted_controls_tree) and commit_tree(repo, controls_head) == trusted_controls_tree
            and commit_tree(repo, controls_merge) == trusted_controls_tree,
            "Independently pinned controls tree differs")
    require(parents(repo, controls_head) == [ANCHOR]
            and parents(repo, controls_merge) == [ANCHOR, controls_head],
            "Control successor must use the exact normal main merge over the accepted anchor")
    require(parents(repo, candidate) == [controls_merge], "Candidate must be based on the exact controls merge")
    candidate_tree = commit_tree(repo, candidate)
    paths = verify_overlay(repo, trusted_controls_tree, candidate_tree)
    return {"decision": "local_whats_up_source_plan_only", "source": candidate, "tree": candidate_tree,
            "control_tree": trusted_controls_tree, "product_tree": PRODUCT_TREE, "product_paths": paths}


def verify_verification_source(repo, controls_head, controls_merge, candidate, trusted_controls_tree):
    """Bind an independently pinned verification-only successor of merged PR #93."""
    require(commit_tree(repo, ANCHOR) == ANCHOR_TREE
            and commit_tree(repo, INERT_HEAD) == INERT_TREE and commit_tree(repo, INERT_MERGE) == INERT_TREE
            and parents(repo, INERT_HEAD) == [ANCHOR] and parents(repo, INERT_MERGE) == [ANCHOR, INERT_HEAD],
            "Reviewed inert PR #93 ancestry or tree differs")
    require(is_sha(trusted_controls_tree) and commit_tree(repo, controls_head) == trusted_controls_tree
            and commit_tree(repo, controls_merge) == trusted_controls_tree,
            "Independently pinned verification controls tree differs")
    require(parents(repo, controls_head) == [INERT_MERGE]
            and parents(repo, controls_merge) == [INERT_MERGE, controls_head],
            "Expected the exact normal verification controls merge over PR #93")
    inert = tree_entries(repo, INERT_TREE)
    changed = tree_entries(repo, trusted_controls_tree)
    require(changed_paths(inert, changed) == VERIFICATION_PATHS,
            "Verification controls changed outside their exact allowance")
    require(parents(repo, candidate) == [controls_merge],
            "Candidate must descend directly from the verification controls merge")
    candidate_tree = commit_tree(repo, candidate)
    paths = verify_overlay(repo, trusted_controls_tree, candidate_tree)
    return {"decision": "local_whats_up_verification_source_plan_only", "source": candidate,
            "tree": candidate_tree, "control_tree": trusted_controls_tree,
            "inert_merge": INERT_MERGE, "product_tree": PRODUCT_TREE, "product_paths": paths}


def passing_transcript(text, expected):
    """Accept only one start and pass per exact Android test identity."""
    fields, started, finished, summaries, endings = {}, set(), set(), [], []
    active = None
    for line in text.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            key, _, value = line.removeprefix("INSTRUMENTATION_STATUS: ").partition("=")
            if key in {"class", "test"}:
                require(key not in fields, "Duplicate Android status field")
                fields[key] = value
        elif line.startswith("INSTRUMENTATION_STATUS_CODE:"):
            status = line.partition(":")[2].strip()
            require(fields.keys() == {"class", "test"} and status in {"0", "1"},
                    "Missing identity or non-passing Android result")
            case = fields["class"] + "#" + fields["test"]
            require(case in expected, "Unexpected Android case")
            if status == "1":
                require(active is None and case not in started, "Duplicate or overlapping Android start")
                started.add(case)
                active = case
            else:
                require(case == active and case not in finished, "Missing start or duplicate Android result")
                finished.add(case)
                active = None
            fields.clear()
        elif re.match(r"^OK \(\d+ tests?\)", line):
            summaries.append(line.rstrip())
        elif line.startswith("INSTRUMENTATION_CODE:"):
            endings.append(line)
        elif line.startswith(("INSTRUMENTATION_FAILED", "INSTRUMENTATION_ABORTED", "FAILURES!!!")):
            raise ValueError("Android instrumentation explicitly failed")
    count = len(expected)
    require(not fields and active is None and started == finished == expected
            and summaries == [f"OK ({count} {'test' if count == 1 else 'tests'})"]
            and endings == ["INSTRUMENTATION_CODE: -1"]
            and text.rstrip().endswith("\nINSTRUMENTATION_CODE: -1"),
            "Incomplete or substituted Android feature report")
    return count


def focused_reports(directory, source, tree):
    require(is_sha(source) and is_sha(tree), "Expected full focused source and tree identities")
    require((directory / "source.txt").read_text().splitlines() == [source, tree],
            "Focused feature reports differ from the exact source and tree")
    serials, apk_inputs, counts = set(), set(), {}
    for name, expected in GROUPS.items():
        group = directory / name
        serial, avd = (group / "emulator.txt").read_text().splitlines()
        require(re.fullmatch(r"emulator-[0-9]+", serial) and serial not in serials
                and avd == f"novaos-whats-up-{name}", "Expected distinct scoped emulator identities")
        serials.add(serial)
        require((group / "sdk.txt").read_text().strip() == "37"
                and re.fullmatch(r"17(?:\.[0-9]+)*", (group / "android-release.txt").read_text().strip()),
                "Wrong focused Android version")
        inputs = (group / "debug-inputs.sha256").read_text().splitlines()
        require(len(inputs) == 2 and all(re.fullmatch(r"[0-9a-f]{64}  " + re.escape(path), witness)
                    for witness, path in zip(inputs, (
                        "app/build/outputs/apk/debug/app-debug.apk",
                        "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"), strict=True)),
                "Missing exact app and test APK digest roles")
        apk_inputs.add(tuple(inputs))
        counts[name] = passing_transcript((group / "instrumentation.txt").read_text(), expected)
    require(len(apk_inputs) == 1, "Focused emulators used different APK inputs")
    return counts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    for name in ("source", "verification-source"):
        source = sub.add_parser(name)
        source.add_argument("repo", type=Path)
        for arg in ("controls_head", "controls_merge", "candidate", "trusted_controls_tree"):
            source.add_argument(arg)
    for name in ("focused", "full"):
        check = sub.add_parser(name)
        check.add_argument("directory", type=Path)
        check.add_argument("source")
        check.add_argument("tree")
    for name in ("debug", "runtime"):
        check = sub.add_parser(name)
        check.add_argument("archive", type=Path)
        check.add_argument("source")
        check.add_argument("tree")
        check.add_argument("archive_sha256")
    for name in ("selection", "check-group"):
        command = sub.add_parser(name)
        command.add_argument("group", choices=GROUPS)
        if name == "check-group":
            command.add_argument("transcript", type=Path)
    args = parser.parse_args()
    try:
        if args.action == "selection":
            print(",".join(sorted(GROUPS[args.group])))
        elif args.action == "check-group":
            print(passing_transcript(args.transcript.read_text(), GROUPS[args.group]))
        elif args.action in {"source", "verification-source"}:
            check_source = verify_source if args.action == "source" else verify_verification_source
            print(json.dumps(check_source(args.repo, args.controls_head, args.controls_merge,
                                          args.candidate, args.trusted_controls_tree)))
        elif args.action == "focused":
            print(json.dumps(focused_reports(args.directory, args.source, args.tree)))
        elif args.action == "full":
            verify_full(args.directory, args.source, args.tree, whats_up_build100=True)
        else:
            data = args.archive.read_bytes()
            require(is_sha(args.archive_sha256, 64) and sha256(data).hexdigest() == args.archive_sha256,
                    "Archive differs from its exact digest")
            if args.action == "runtime":
                print(json.dumps(verify_runtime_evidence(
                    Path.cwd(), data, args.source, args.tree, args.archive_sha256)))
            else:
                with ZipFile(BytesIO(data)) as archive:
                    require(len(archive.namelist()) == len(set(archive.namelist())),
                            "Duplicate members in debug archive")
                    print(json.dumps(debug_reports(archive, args.source, args.tree,
                                                   workspace=WHATS_UP_WORKSPACE)))
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        parser.exit(1, f"What’s Up offline check failed: {error}\n")


if __name__ == "__main__":
    main()
