"""Focused real recipient proof, never a certification shard receipt."""
import json
from pathlib import Path
import sys
from novaos_security_shard_runtime import OUT, STAGE, read_json, artifact_manifest, copy_proof, write_json
from novaos_security_shards import expand
from verify_novaos99_full_evidence import exact_cases, xml_cases, sha256_file, require, same_text
from build99_tor_origin import PATHS as TOR_ORIGINS
from novaos107_connected_classes import ARCHIVE

PROOF = Path("app/build/recipient-probe")
NAME = "Verify focused recipient execution"
UPLOAD = "Retain recipient diagnostic proof"
ARTIFACT = "novaos109-recipient-probe-attempt-1"
# These eight Build111 standalone state-changing fixtures remain in the full suite,
# but must never be picked as a short recipient diagnostic outside the shard
# runner's explicitly authorized, isolated fixture route.
BUILD111_PRODUCT = "4b013c94dd9a36e9f020c875e4bbbed926a2c334"
BUILD111_SHARD_ONLY = {
    "uk.co.traynor.privategallery.core.companion.CompanionContinuity111Test#optInReopensOnlyCompletedDialogueWithoutRestoringActionAuthority",
    "uk.co.traynor.privategallery.core.guardian.GuardianDurableAnalysis111Test#exactDurableAdvisoryCanFinalizeInterruptedReceiptAfterReopenWithoutSendingAgain",
    "uk.co.traynor.privategallery.core.guardian.GuardianDurableAnalysis111Test#oldConsentDoesNotExpandAndExplicitNewScopePreservesEveryEncryptedReceipt",
    "uk.co.traynor.privategallery.home2.CompanionScheduledReminder110UiTest#undoCannotDeleteEditedReminderAndRevocationRetiresReceipt",
    "uk.co.traynor.privategallery.home2.CompanionScheduledReminder110UiTest#unreadableDeliveryIndexIsNotAbsence",
    "uk.co.traynor.privategallery.core.guardian.GuardianContextConsent110Test#legacyGrantsCannotSendContextAndEncryptedReceiptsSurviveReconsent",
    "uk.co.traynor.privategallery.core.guardian.GuardianHistory110AcceptanceTest#explicitHistoryReviewPersistsAllBatchesAndKeepsHarmIndependentOfNormalMessages",
    "uk.co.traynor.privategallery.home2.CompanionScheduledReminder110UiTest#confirmedReminderCreatesOneDurableTaskAndUndoCancelsOnlyThatReminder",
}

BUILD112_PRODUCT = "6035995aec007c5409b880e6d288274bbe933dfc"
BUILD112_SHARD_ONLY = BUILD111_SHARD_ONLY | {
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


BUILD113_PRODUCT = "13d4b78edb06244cdb654b8061a9ac16323f5fd9"

BUILD114_PRODUCT = "1bc8af6488ab8e867715de33c0d8501969922a1d"

def artifact_name(branch):
    from novaos_security_shard_evidence import BUILD109_BRANCH, BUILD111_BRANCH, BUILD112_BRANCH, BUILD113_BRANCH, BUILD114_BRANCH
    require(branch in (BUILD109_BRANCH, BUILD111_BRANCH, BUILD112_BRANCH, BUILD113_BRANCH, BUILD114_BRANCH), "Unexpected recipient diagnostic branch")
    return "novaos114-recipient-probe-attempt-1" if branch==BUILD114_BRANCH else "novaos113-recipient-probe-attempt-1" if branch==BUILD113_BRANCH else "novaos112-recipient-probe-attempt-1" if branch==BUILD112_BRANCH else "novaos111-recipient-probe-attempt-1" if branch == BUILD111_BRANCH else ARTIFACT


def choice(plan):
    # The 113 recipient diagnostic is not a standalone full security batch.
    # Exclude all 33 separately isolated cases; do not use a convenience probe
    # to exercise their special fixture authority.
    shard_only_113 = set()
    if plan.get("product_source") == BUILD113_PRODUCT:
        from novaos_build113_coverage import standalone_cases
        shard_only_113 = standalone_cases({c for shard in plan["shards"] for task in shard["work"] for c in task["cases"]})
    if plan.get("product_source") == BUILD114_PRODUCT:
        from novaos_build114_coverage import standalone_cases
        shard_only_113 = standalone_cases({c for shard in plan["shards"] for task in shard["work"] for c in task["cases"]})
    options = []
    for shard in plan["shards"]:
        for task in shard["work"]:
            if task["fixture"]:
                continue
            classes = {}
            for case in task["cases"]:
                classes.setdefault(case.split("#", 1)[0], set()).add(case)
            for selection in task["selections"]:
                if selection not in TOR_ORIGINS:
                    cases = expand(selection, classes)
                    require(cases <= set(task["cases"]), "Unplanned diagnostic cases")
                    if (cases & shard_only_113) or (plan.get("product_source")==BUILD112_PRODUCT and cases & BUILD112_SHARD_ONLY) or (plan.get("product_source") == BUILD111_PRODUCT and cases & BUILD111_SHARD_ONLY):
                        continue
                    options.append((len(cases), selection, sorted(cases)))
    require(options, "No independent focused selection in authenticated plan")
    _, selection, cases = min(options)
    return selection, cases


def verify_report(root, plan):
    selection, cases = choice(plan)
    out = root / OUT
    same_text(out / "broad-batches.txt", selection)
    batch = out / "broad-results/batch-1"
    same_text(batch / "gradle-status.txt", "0")
    exact_cases(xml_cases(batch), set(cases), "Exact focused recipient cases")
    same_text(out / "runtime-exit-status.txt", "0")
    same_text(out / "fixture-cleanup-status.txt", "0")
    require(read_json(out / "toolchain-proof.json") == {
        "sha256": plan["toolchain_sha256"], "decision": "PASS"}, "Wrong probe toolchain")
    return {"decision": "PASS", "diagnostic_only": True, "selection": selection,
            "cases": cases, "source": plan["source"], "tree": plan["tree"],
            "run_id": plan["run_id"], "app_sha256": plan["app_sha256"],
            "instrumentation_sha256": plan["instrumentation_sha256"],
            "class_archive_sha256": sha256_file(STAGE / ARCHIVE)}


def retain():
    plan = read_json(STAGE / "plan.json")
    proof = verify_report(Path("."), plan)
    PROOF.mkdir()
    for p in (OUT / "broad-batches.txt", OUT / "broad-results", OUT / "runtime-exit-status.txt",
              OUT / "fixture-cleanup-status.txt", OUT / "toolchain-proof.json"):
        copy_proof(p, PROOF)
    write_json(PROOF / "receipt.json", {**proof, "files": artifact_manifest(PROOF)})
    print(json.dumps(proof))


if __name__ == "__main__":
    if sys.argv[1:] == ["select"]:
        selection, _ = choice(read_json(STAGE / "plan.json"))
        (OUT / "broad-batches.txt").write_text(selection + "\n")
    elif sys.argv[1:] == ["retain"]:
        retain()
    else:
        raise ValueError("Unexpected recipient probe operation")

