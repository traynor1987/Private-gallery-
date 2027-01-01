#!/usr/bin/env python3
"""Plan eight Android 17 shards and verify their exact case inventories."""

import argparse
from collections import defaultdict
import json
import os
from pathlib import Path
import re

from build99_broad_batches import FRESH, batches
from build99_tor_origin import PATHS as TOR_ORIGINS, REFUSALS
from novaos_security_sms_role import SMS_CASES
from verify_novaos99_full_evidence import (
    BACKUP, GUARDIAN_REPORTS, LAUNCHER, TOR_CLASS, VPN_CLASSES,
    discovered_cases, exact_cases, fixture_selectors, manifest_cases,
    require, sha256_file, xml_cases,
)

REPO = Path(__file__).resolve().parents[1]
BASELINE = REPO / "docs/novaos2/review/build100-security-inventory.tsv"
REGRESSIONS = REPO / "docs/novaos2/review/build101-security-regressions.json"
ANDROID_TIMINGS = REPO / "docs/novaos2/review/build105-security-android-timings.tsv"
SHARDS = 8
FIXTURES = ("native-routes", "evidence-locker", "process-restarts", "guardian")
# Use XML duration to distribute work. These fixed estimates account for operations
# outside the XML measurements and do not represent measured shard wall time.
BATCH_OVERHEAD_MS = 12_000
NEW_CASE_MS = 12_000
FIXTURE_OVERHEAD_MS = dict(zip(FIXTURES, (120_000, 120_000, 180_000, 50_000)))
FIXTURE_OVERHEAD_MS["sms-role"] = 90_000
NATIVE_FRESH = set(TOR_ORIGINS) | REFUSALS
BUILD111_BRANCH = "refs/heads/review/novaos-build111-certified-security-v4"
BUILD112_BRANCH = "refs/heads/review/novaos-build112-certified-security-v1"
BUILD113_BRANCH = "refs/heads/review/novaos-build113-certified-security-v1"
BUILD114_BRANCH = "refs/heads/review/novaos-build114-certified-security-v1"
BUILD111_FRESH = {
    "uk.co.traynor.privategallery.core.companion.CompanionContinuity111Test#optInReopensOnlyCompletedDialogueWithoutRestoringActionAuthority",
    "uk.co.traynor.privategallery.core.guardian.GuardianDurableAnalysis111Test#exactDurableAdvisoryCanFinalizeInterruptedReceiptAfterReopenWithoutSendingAgain",
    "uk.co.traynor.privategallery.core.guardian.GuardianDurableAnalysis111Test#oldConsentDoesNotExpandAndExplicitNewScopePreservesEveryEncryptedReceipt",
    "uk.co.traynor.privategallery.home2.CompanionScheduledReminder110UiTest#undoCannotDeleteEditedReminderAndRevocationRetiresReceipt",
    "uk.co.traynor.privategallery.home2.CompanionScheduledReminder110UiTest#unreadableDeliveryIndexIsNotAbsence",
    "uk.co.traynor.privategallery.core.guardian.GuardianContextConsent110Test#legacyGrantsCannotSendContextAndEncryptedReceiptsSurviveReconsent",
    "uk.co.traynor.privategallery.core.guardian.GuardianHistory110AcceptanceTest#explicitHistoryReviewPersistsAllBatchesAndKeepsHarmIndependentOfNormalMessages",
    "uk.co.traynor.privategallery.home2.CompanionScheduledReminder110UiTest#confirmedReminderCreatesOneDurableTaskAndUndoCancelsOnlyThatReminder",
}

BUILD112_FRESH = BUILD111_FRESH | {
    "uk.co.traynor.privategallery.core.companion.CompanionAlwaysGrant112Test#changedOrMissingSignerRetiresRestorationAndLiveGrant",
    "uk.co.traynor.privategallery.core.companion.CompanionAlwaysGrant112Test#durablePauseAndRevokeSurviveReopenedStore",
    "uk.co.traynor.privategallery.core.companion.CompanionAlwaysGrant112Test#failedPauseWriteRetiresOldUnpausedGrant",
    "uk.co.traynor.privategallery.core.companion.CompanionAlwaysGrant112Test#failedRevocationReportsUncertaintyAndImmediatelyRetiresCache",
    "uk.co.traynor.privategallery.core.companion.CompanionAlwaysGrant112Test#legacyBackupCannotRestoreWithoutExactAdmission",
    "uk.co.traynor.privategallery.core.companion.CompanionChatPanel111Test#compactMenuKeepsDedicatedSectionsAndPinnedComposer",
    "uk.co.traynor.privategallery.core.companion.CompanionChatPanel111Test#practicalReminderMarkerIsVisibleWithoutChangingWarningSeverity",
    "uk.co.traynor.privategallery.core.companion.CompanionLocalRefresh112Test#optedInRefreshRestoresIntentNotResultAndRechecksScope",
    "uk.co.traynor.privategallery.core.companion.CompanionLocalUnread112Test#consentAndFreshCountsMatchTheEncryptedUnreadProjectionWithoutLeakingText",
    "uk.co.traynor.privategallery.core.guardian.GuardianDurableAnalysis111Test#verifiedWarningSupportsOnlyReviewedShortCooldownAndFailsClosedOnRevocation",
    "uk.co.traynor.privategallery.core.guardian.OwnerHistoryJournal112Test#journalSurvivesReopenWithoutTouchingReceiptLedger",
    "uk.co.traynor.privategallery.home2.CompanionPrimaryQuery112Test#scopedPrimaryRecordsRefreshAndProtectedNotesNeverLeaveTheirNotebook",
    "uk.co.traynor.privategallery.launcher.LauncherPageCarousel112UiTest#coverEmptyHomeLongPressCarouselMovesPagesWithoutChangingInner",
    "uk.co.traynor.privategallery.launcher.LauncherPageCarousel112UiTest#innerCarouselRetiresPageMutationsOnLockOrProtection",
    "uk.co.traynor.privategallery.launcher.LauncherWidgetStudio112UiTest#coverVisualSearchPlacesOnlyTheExactSelectedWidgetAndFreeCell",
    "uk.co.traynor.privategallery.launcher.LauncherWidgetStudio112UiTest#innerExpandableProviderNeverPlacesUnsupportedOrNonmatchingWidgets",
    "uk.co.traynor.privategallery.launcher.RemoteMessageWizard108UiTest#individualHistoryNeverGrantsOrRevealsAndNeedsBothConsents",
    "uk.co.traynor.privategallery.launcher.RemoteMessageWizard108UiTest#restoredInFlightClaimSettlesWithoutRepeatingIt",
    "uk.co.traynor.privategallery.launcher.RemoteMessageWizard108UiTest#stopDuringInFlightReviewRetainsJournalWhenClearFailsAndAllowsExplicitRetry",
}


def baseline(path=BASELINE):
    inventory = {"android": {}, "jvm": {}}
    for row in path.read_text().splitlines():
        if row.startswith("#"):
            continue
        platform, milliseconds, identity = row.split("\t")
        tests = inventory[platform]
        require("#" in identity and identity not in tests, f"Invalid baseline case: {identity}")
        tests[identity] = NEW_CASE_MS if milliseconds == "-" else int(milliseconds)
        require(tests[identity] >= 0, f"Negative case time: {identity}")
    require(tuple(map(len, inventory.values())) == (1325, 799), "Unexpected Build 100 baseline counts")
    return inventory


def expand(selection, classes):
    names = selection.split(",")
    cases = set()
    for name in names:
        matches = {name} if "#" in name else classes[name]
        require(matches and not cases.intersection(matches), f"Duplicate or empty selection: {name}")
        cases.update(matches)
    return cases


def measured_android_timings(path=ANDROID_TIMINGS):
    """Load estimates separately from the baseline inventory that enforces coverage."""
    timings = {}
    for row in path.read_text().splitlines():
        if row.startswith("#"):
            continue
        milliseconds, identity = row.split("\t")
        require(identity.count("#") == 1 and identity not in timings and milliseconds.isascii()
                and milliseconds.isdecimal() and int(milliseconds) <= 600_000,
                f"Invalid Android timing sample: {identity}")
        timings[identity] = int(milliseconds)
    require(timings, "Empty Android timing sample")
    return timings


def plan(android, jvm, history, *, android_timings=None, fresh=FRESH):
    for platform, cases in (("android", android), ("jvm", jvm)):
        require(history[platform].keys() <= cases, f"Missing Build 100 {platform} coverage: "
                f"{sorted(history[platform].keys() - cases)}")
    classes = defaultdict(set)
    for case in sorted(android):
        classes[case.split("#")[0]].add(case)
    routes = set().union(*(classes[name] for name in (*VPN_CLASSES, TOR_CLASS)))
    process = classes[LAUNCHER] | classes[BACKUP]
    guardian = set().union(*(classes[name] for name in GUARDIAN_REPORTS))
    dedicated = dict(zip(FIXTURES, (routes, manifest_cases(), process, guardian)))
    sms = android.intersection(SMS_CASES)
    if sms:
        require(sms == SMS_CASES, "Incomplete Android SMS role discovery")
        dedicated["sms-role"] = sms

    timings = history["android"] if android_timings is None else history["android"] | android_timings

    def duration(cases):
        return sum(timings.get(case, NEW_CASE_MS) for case in cases)

    # Live origin and refusal assertions retain their dedicated, fresh app batches.
    selections = list(batches(android, fixture_selectors(), dedicated["evidence-locker"] | sms, fresh, limit=65))
    native_batches = [selection for selection in selections if selection in NATIVE_FRESH]
    require(set(native_batches) == NATIVE_FRESH, "Missing native Tor fresh batches")
    work = []
    for name, cases in dedicated.items():
        require(cases and cases <= android, f"Incomplete fixture discovery: {name}")
        work.append({"cases": sorted(cases), "fixture": name, "selections": [],
                     "weight_ms": duration(cases) + FIXTURE_OVERHEAD_MS[name]})
    for selection in selections:
        if selection not in NATIVE_FRESH:
            members = expand(selection, classes)
            work.append({"cases": sorted(members), "fixture": None, "selections": [selection],
                         "weight_ms": duration(members) + BATCH_OVERHEAD_MS})
    work[0]["cases"] = sorted(routes | NATIVE_FRESH)
    work[0]["selections"] = native_batches
    work[0]["weight_ms"] += duration(NATIVE_FRESH) + len(native_batches) * BATCH_OVERHEAD_MS

    shards = [{"shard": shard, "estimated_ms": 0, "work": []} for shard in range(1, SHARDS + 1)]
    # Dedicated fixture sequences get different disposable runners even if the
    # timings suggest combining them. Balance broad batches across all runners
    # after reserving those separate environments.
    fixture_work = sorted(work[:len(dedicated)], key=lambda item: (-item["weight_ms"], item["fixture"]))
    other_work = sorted(work[len(dedicated):], key=lambda item: (-item["weight_ms"], item["cases"][0]))
    for shard, item in zip(shards, fixture_work):
        shard["work"].append(item)
        shard["estimated_ms"] += item["weight_ms"]
    for item in other_work:
        shard = min(shards, key=lambda item: (item["estimated_ms"], item["shard"]))
        shard["work"].append(item)
        shard["estimated_ms"] += item["weight_ms"]
    verify_partition(shards, android)
    return shards


def verify_partition(shards, android):
    require([shard["shard"] for shard in shards] == list(range(1, SHARDS + 1)),
            "Expected eight numbered shards")
    seen = set()
    for shard in shards:
        require(shard["work"], f"Empty shard {shard['shard']}")
        for task in shard["work"]:
            cases = set(task["cases"])
            require(cases and len(cases) == len(task["cases"]) and not seen.intersection(cases),
                    f"Duplicate or empty test assignment in shard {shard['shard']}")
            seen.update(cases)
    exact_cases(seen, android, "Security shard Android union")


def required_regressions(path=REGRESSIONS):
    document = json.loads(path.read_text())
    require(set(document) == {"android", "jvm"}, "Invalid Build 101 regression manifest")
    for platform, names in document.items():
        require(isinstance(names, list) and len(names) == len(set(names)) > 0
                and all(isinstance(name, str) and name.count("#") == 1 for name in names),
                f"Missing or invalid Build 101 {platform} regression identity")
    return document


def build_plan(discovery, jvm_reports, app_apk, test_apk, toolchain, source, tree, run_id, *, required_cases=None):
    require(all(re.fullmatch(r"[a-f0-9]{40}", value) for value in (source, tree)), "Invalid Git identity")
    require(run_id.isascii() and run_id.isdecimal() and int(run_id) > 0, "Invalid run ID")
    android = discovered_cases(discovery.read_text())
    jvm = xml_cases(jvm_reports)
    history = baseline()
    if required_cases is not None:
        for platform, cases in (("android", android), ("jvm", jvm)):
            required = set(required_cases[platform])
            require(required and not required.intersection(history[platform]),
                    f"Build 101 {platform} manifest must identify new regression cases")
            require(required <= cases, f"Missing Build 101 {platform} regression coverage: {sorted(required - cases)}")
    # The eight Build111 state-changing tests each need their own app-data clear.
    # Scope this requirement to the actual new lane, never historical planners.
    branch=os.environ.get("GITHUB_REF")
    fresh=FRESH | (BUILD112_FRESH if branch==BUILD112_BRANCH else BUILD111_FRESH if branch==BUILD111_BRANCH else set())
    if branch in (BUILD113_BRANCH, BUILD114_BRANCH):
        # Exact compiled discovery must match the independently reviewed partition.
        # Keep the prior Build112 batches and isolated fixtures, not a new balance.
        if branch == BUILD114_BRANCH:
            from novaos_build114_coverage import reviewed_partition
        else:
            from novaos_build113_coverage import reviewed_partition
        for platform, cases in (("android", android), ("jvm", jvm)):
            require(history[platform].keys() <= cases,
                    f"Missing Build 100 {platform} baseline")
        shards = reviewed_partition(android, jvm)
        verify_partition(shards, android)
    else:
        shards = plan(android, jvm, history, android_timings=measured_android_timings(), fresh=fresh)
    return {
        "schema": 1, "source": source, "tree": tree, "run_id": int(run_id),
        "baseline_sha256": sha256_file(BASELINE), "discovery_sha256": sha256_file(discovery),
        "app_sha256": sha256_file(app_apk), "instrumentation_sha256": sha256_file(test_apk),
        "toolchain_sha256": sha256_file(toolchain),
        "jvm_cases": sorted(jvm), "shards": shards,
    }


def cli():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("discovery", type=Path)
    args.add_argument("jvm_reports", type=Path)
    args.add_argument("app_apk", type=Path)
    args.add_argument("test_apk", type=Path)
    args.add_argument("toolchain", type=Path)
    args.add_argument("source")
    args.add_argument("tree")
    args.add_argument("run_id")
    args.add_argument("output", type=Path)
    values = args.parse_args()
    document = build_plan(values.discovery, values.jvm_reports, values.app_apk,
                          values.test_apk, values.toolchain, values.source, values.tree, values.run_id)
    with values.output.open("x") as output:
        json.dump(document, output, indent=2, sort_keys=True)
        output.write("\n")


if __name__ == "__main__":
    cli()



