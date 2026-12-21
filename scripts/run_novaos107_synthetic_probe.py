"""Exact synthetic diagnostics; no owner data, real network/roles, or APK retention."""
from pathlib import Path
from zipfile import ZipFile
from xml.etree import ElementTree as ET
import hashlib, json, os, re, sys
from run_novaos107_test_edition import certificate, digest, run_tool, require, verify_result
from run_novaos106_test_edition import adb

PACKAGE = "uk.co.traynor.privategallery.synthetic107"
A = "{http://schemas.android.com/apk/res/android}"
CASES = [
  "uk.co.traynor.privategallery.home2.NovaCalendarSyntheticIsolationTest#realProviderStaysHiddenAndAndroidPermissionAbsent",
  "uk.co.traynor.privategallery.home2.NovaCalendarConsent107UiTest#askOnceHourAndDenyAreRealLocalProviderReviewBoundaries",
  "uk.co.traynor.privategallery.novaos2.NovaContactsDurableConsentAndroidTest#savedContactsGrantAndRevokeRejectReplayedEncryptedAppFile",
  "uk.co.traynor.privategallery.novaos2.NovaContactsDurableConsentAndroidTest#hiddenAndRetiredPrimaryCannotReopenSavedContactsGrant",
  "uk.co.traynor.privategallery.novaos2.NovaContactReview107UiTest#savedAlwaysRequiresNewExplicitExactSearchAndCanBeRevoked",
  "uk.co.traynor.privategallery.core.guardian.CompanionReminderSource107Test#exactLowRiskSourceRetiresOnConcealmentOwnerWarningOrHold",
  "uk.co.traynor.privategallery.core.guardian.CompanionReminderSource107Test#metadataGateRejectsUnknownPartialPreviouslyProtectedAndHistory",
  "uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#automaticOfferRequiresLiveConsentAndViewportAndExplicitTransfer",
  "uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#automaticOfferRevocationDiscardsInFlightResult",
  "uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#selectedNotificationPaneRequiresAuthenticationAndSeparateReviewAndTransfer",
  "uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#incomingVisibleBodyWaitsForExactPersistedReadThenOffersWithoutRetoggle",
  "uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#perSourceRevocationRetiresVisibleOfferWithoutChangingViewportOrGlobalConsent",
  "uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#approvedIncomingTitleRequiresPrimaryApplyAndOneDurableTask",
  "uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#ownerEnteredMessageRequiresReviewApplyAndOneDurableTask",
  "uk.co.traynor.privategallery.novaos2.NovaContactReview107UiTest#oneExactSearchIsExplicitAndCannotBeRetargeted",
  "uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxAndroidTest#actualAndroidKeyStoreWitnessRejectsOldEncryptedOutboxAfterReopen",
  "uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxAndroidTest#retiredSpaceAndHiddenSpaceCannotUseWitness",
  "uk.co.traynor.privategallery.core.photointelligence.PhotoIndexDurableStoreAndroidTest#androidKeyStoreRejectsRestoredOrdinaryAppFiles",
  "uk.co.traynor.privategallery.home2.NovaCalendarDurableConsentAndroidTest#savedCalendarGrantAndRevokeRejectReplayedEncryptedAppFile",
  "uk.co.traynor.privategallery.home2.NovaCalendarDurableConsentAndroidTest#hiddenAndRetiredPrimaryCannotReopenSavedCalendarGrant",
  "uk.co.traynor.privategallery.core.brain.PrimaryMemorySyncJourneyAndroidTest#individuallyReviewedMemoryQueuesSendsReadsAndRevokesAcrossFreshSpaces",
  "uk.co.traynor.privategallery.core.brain.PrimaryMemorySyncTransportTest#approvedUploadHasOnlyExactSealedPayloadAndReceipt",
  "uk.co.traynor.privategallery.core.brain.PrimaryMemorySyncTransportTest#wrongCapabilityAndRetirementCannotDispatch",
  "uk.co.traynor.privategallery.core.brain.PrimaryMemorySyncTransportTest#staleOrWrongReceiptNotAdmittedAndRevokeOnlySendsStream",
  "uk.co.traynor.privategallery.core.brain.PrimaryMemorySyncTransportTest#exactAcknowledgedReadOnly",
  "uk.co.traynor.privategallery.novaos2.NovaContactReview107UiTest#androidGrantDoesNotReadUntilExplicitReviewAndHideRevokes",
  "uk.co.traynor.privategallery.novaos2.NovaContactReview107UiTest#revokedRuntimeAndSpaceRetireExistingDirectory",
  "uk.co.traynor.privategallery.novaos2.NovaContactReview107UiTest#hiddenSpaceCannotOfferOrReadDeviceContacts",
  "uk.co.traynor.privategallery.novaos2.NovaContactReview107UiTest#noAndroidGrantCannotRead",
  "uk.co.traynor.privategallery.core.brain.PrimaryMemoryLocalStoreTest#primary_only_explicit_storage_reopens_and_rejects_stale_writes",
  "uk.co.traynor.privategallery.core.brain.PrimaryMemoryLocalStoreTest#malformed_encrypted_snapshot_is_not_reinitialized_or_overwritten",
  "uk.co.traynor.privategallery.core.brain.PrimaryMemoryLocalStoreTest#encrypted_replay_and_deletion_fail_closed_across_reopened_contexts",
  "uk.co.traynor.privategallery.ui.CameraWaveE107UiTest#visibleStopAndLockRequiresAuthorityAndNeverClaimsSave",
  "uk.co.traynor.privategallery.ui.CameraWaveE107UiTest#compensationIsDiscreteAndDisabledAtLimitsAndDuringCapture",
  "uk.co.traynor.privategallery.ui.CameraWaveE107UiTest#savedPhotoCropChoiceIsExplicitAndCannotChangeDuringCapture",
  "uk.co.traynor.privategallery.ui.CameraWaveE107UiTest#modeStripSwipesWithoutCaptureAndDisablesChangesWhileBusy",
  "uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#routeCarriesNoPrivatePayload",
  "uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#companionBreadPhraseRequiresExplicitApplyAndOneDurableTask",
  "uk.co.traynor.privategallery.home2.NovaTaskReminderRestart107Test#encryptedTaskSnoozeAndRecurrenceSurviveFreshAuthorityReopen",
  "uk.co.traynor.privategallery.novaos2.OwnerEvidencePdf107AndroidTest#rendersReadableMultiPagePdfFromSyntheticCatalogue",
  "uk.co.traynor.privategallery.core.photointelligence.PhotoPrimaryDestinationUiTest#ordinaryDeviceReviewRequestsFreshPrimaryAuthenticationOnlyAfterConfirmation",
  "uk.co.traynor.privategallery.core.photointelligence.PhotoPrimaryDestinationUiTest#pinConfirmationIsExplicitAndInputIsWiped",
  "uk.co.traynor.privategallery.home2.NovaAndroidCalendarRange107Test#visibleRangeProjectsTimedAndUtcAllDayAcrossDatesAndRetiresRead",
  "uk.co.traynor.privategallery.home2.NovaAndroidCalendarRange107Test#combinedAgendaDoesNotClaimEmptyWhenAndroidRowsOrPendingReadExist",
  "uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#withdrawnAccessRetiresInFlightSuggestionEvenAfterAccessReturns",
  "uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#ownerMustRequestReviewThenExplicitlyOpenApprovedRoute",
  "uk.co.traynor.privategallery.launcher.GuardianAdaptiveActionUiTest#existingMessageProtectionNeverOffersSecondCooldownButWiderManualReviewRemains",
  "uk.co.traynor.privategallery.launcher.GuardianAdaptiveActionUiTest#persistedDismissalRequiresSuccessfulWriteAndSurvivesRecomposition",
  "uk.co.traynor.privategallery.novaos2.HealthConnectRead107Test#retiredAuthorityStopsEvenGrantedMetricBeforeProviderLookup",
  "uk.co.traynor.privategallery.novaos2.HealthConnectRead107Test#exactMetricDateAndPermissionRetireSyntheticReceipt",
  "uk.co.traynor.privategallery.novaos2.NovaUsageReview107UiTest#changingPeriodAndClearingReviewRequireNewExplicitRead",
  "uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryRequiresExactSavedOrdinarySourceAndNoDraftOrReplay",
  "uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDialogIsExplicitAndKeepsSavedNoteAndTasksUnchanged",
  "uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSavedSourceChangesWhileVisible",
  "uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenNotebookProtectionChangesWhileVisible",
  "uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenDraftAppearsWhileVisible",
  "uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSpaceRetiresWhileVisible"
]
FOCUSED_CASES = CASES[-6:]

# Only fixed code identifiers and source lines. Never log exception messages,
# instrumentation bundles, contact contents, dumps, or unrecognized stack frames.
_CONTACT_TRACE_FILES = {
    "NovaContactReview107UiTest.kt", "NovaUtilityContacts.kt", "NovaContactReviewGate.java",
    "SpaceContext.kt", "EvidenceAccess.kt", "HiddenSession.kt", "TextActions.kt",
    "Actions.kt", "SemanticsNodeInteraction.kt", "AndroidComposeTestRule.android.kt",
    "AndroidComposeUiTest.android.kt", "ComposeUiTest.kt", "TestOwner.kt",
    "NovaCalendarConsent107UiTest.kt", "NovaAndroidCalendar.kt", "NovaCalendarLocalConsent.java",
    "NovaContactsDurableConsentAndroidTest.kt", "AndroidContactsDurableConsent.kt",
    "CompanionReminderReview107UiTest.kt", "CompanionReminderReview.kt", "CompanionReminderSource107Test.kt",
    "GuardianCaptureStore.kt", "CompanionReminder107UiTest.kt", "CompanionTransferredReminder.kt",
    "NovaUsageReview107UiTest.kt", "NovaUtilities.kt", "NovaStorageIntelligence.kt",
    "NovaUsageHistory.kt", "NovaUsageReadPolicy.java", "SpacePreferences.kt", "NovaUtilityUsage.kt",
    "NovaNotesPresentation107Test.kt", "NovaNotesDraft.kt", "NovaNoteLocalSummaryRequest.kt",
    "NovaNoteLocalExtract.java", "NovaNotesLibrary.kt",
}
def contact_failure_fingerprint(output):
    prefix = r"(?:uk\.co\.traynor\.privategallery\.|androidx\.compose\.ui\.test\.)"
    pattern = re.compile(r"(?m)^[ \t]+at (" + prefix + r"[A-Za-z_$][A-Za-z0-9_.$-]{0,180})\(([A-Za-z][A-Za-z0-9_.]{0,70}):([1-9][0-9]{0,4})\)[ \t]*$")
    # Fixed source filename allowlist, no free-form details. Bound output.
    return [f"{cls}({file}:{line})" for cls,file,line in pattern.findall(output)
            if file in _CONTACT_TRACE_FILES][:12]


def check_apk(path):
    if sys.flags.optimize: raise ValueError("Optimized verification forbidden")
    if path.is_symlink() or not path.is_file(): raise ValueError("Invalid APK")
    seen=set()
    with ZipFile(path) as archive:
        for entry in archive.infolist():
            name=entry.filename
            parts=name.rstrip("/").split("/")
            if name.startswith("/") or "\\" in name or name.rstrip("/") in seen or any(p in ("", ".", "..") for p in parts) or entry.orig_filename != name:
                raise ValueError("Ambiguous ZIP entry")
            seen.add(name.rstrip("/"))
            lower=name.lower()
            if (lower.startswith("assets/photointelligence/") or lower.endswith((".onnx",".traineddata",".tflite",".safetensors",".gguf"))
                or "onnxruntime" in lower):
                raise ValueError("Forbidden runtime or model payload: "+name)
            if re.fullmatch(r"classes(?:[0-9]+)?\.dex",name):
                if entry.file_size > 100_000_000: raise ValueError("DEX exceeds validation bound")
                if b"Lai/onnxruntime/" in archive.read(entry):
                    raise ValueError("Forbidden ORT API in DEX")
        if not any(re.fullmatch(r"classes(?:[0-9]+)?\.dex",name) for name in seen):
            raise ValueError("Missing application DEX")
    with path.open("rb") as stream:
        return hashlib.file_digest(stream,"sha256").hexdigest()


def verify_manifest(path, test=False):
    root=ET.parse(path).getroot()
    package=PACKAGE+(".test" if test else "")
    require(root.get("package")==package and not root.get(A+"sharedUserId"),"Wrong isolated package")
    dynamic=package+".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
    app_dynamic=PACKAGE+".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
    permitted={dynamic,app_dynamic} if test else {dynamic}
    requested=[p.get(A+"name") for p in root if p.tag.startswith("uses-permission")]
    require(set(requested)<=permitted and len(requested)==len(set(requested)),"Unexpected or duplicate permission")
    declarations=root.findall("permission")
    require(not root.findall("permission-tree") and not root.findall("permission-group"),"Unexpected permission declaration")
    require(len(declarations)<=1,"Unexpected duplicate declaration")
    for declaration in declarations:
        require(declaration.get(A+"name")==dynamic and declaration.get(A+"protectionLevel") in {"signature","0x2","0x00000002","2"},"Dynamic permission is not exact signature protection")
    if dynamic in requested or not test:
        require(len(declarations)==1,"Missing own signature permission declaration")
    app=root.find("application")
    require(app is not None,"Missing application")
    if test:
        entries=root.findall("instrumentation")
        require(len(entries)==1 and entries[0].get(A+"targetPackage")==PACKAGE and entries[0].get(A+"name")=="androidx.test.runner.AndroidJUnitRunner","Wrong runner")
    else:
        require(root.get(A+"versionCode")=="107" and root.get(A+"versionName")=="2.6.0-Synthetic-Only","Wrong diagnostic version")
        require(app.get(A+"allowBackup")=="false" and app.get(A+"debuggable")=="true","Wrong debug scope")
        require(not root.findall("instrumentation"),"Unexpected app instrumentation")
    denied={"android.intent.category.HOME","android.intent.category.LAUNCHER","android.service.notification.NotificationListenerService",
            "android.accessibilityservice.AccessibilityService","android.telecom.CallScreeningService","android.net.VpnService",
            "android.provider.Telephony.SMS_DELIVER","android.provider.Telephony.WAP_PUSH_DELIVER","android.intent.action.RESPOND_VIA_MESSAGE"}
    omitted={"NativeSmsEntryActivity","NativeSmsQuickReplyService","NativeSmsDeliveryReceiver","NativeMmsNoticeReceiver","NativeMessagingRoleChangeReceiver",
            "NativeMmsPduProvider","LauncherActivity","NovaShareTargetActivity","HiddenVpnBrowserActivity","HealthConnectPermissionUsage",
            "GuardianPhoneScreeningService","GuardianNotificationListener","GuardianCloudJob","CompanionOutsideService","SanctuaryGuardianService",
            "SanctuaryAccessibilityService","BackupDueJob","HiddenTorIsolationService","HiddenTorService","VpnOwnershipService","GoBackend$VpnService",
            "GuardianReviewLaterReceiver","SanctuaryDndCleanupReceiver","SanctuaryBootReceiver","NovaReminderReceiver","TestEditionLauncherActivity","CiAccessibilityService178"}
    harness={"androidx.test.core.app.InstrumentationActivityInvoker$"+suffix for suffix in ("BootstrapActivity","EmptyActivity","EmptyFloatingActivity")}
    seen=set()
    for node in app:
        if node.tag not in {"activity","activity-alias","service","receiver","provider"}: continue
        name=node.get(A+"name","")
        require(name and name not in seen and name.split(".")[-1] not in omitted,"Unexpected or duplicate component")
        seen.add(name)
        filters=node.findall("intent-filter")
        require(not any(x.get(A+"name") in denied for x in node.findall(".//intent-filter/*")),"Device-role or launcher filter: "+name)
        exported=node.get(A+"exported")
        require(exported in {"true","false"} or (exported is None and not filters and node.tag!="provider"),"Unknown or implicit filtered export")
        if node.tag=="provider":
            require(exported=="false" and all(x.startswith(package+".") for x in node.get(A+"authorities","").split(";")),"Unexpected provider")
        if test and name in harness:
            # Exact lifecycle helpers must remain explicit, filter-free activities.
            require(node.tag=="activity" and exported=="true" and not filters and node.get(A+"permission") is None,"Unexpected test lifecycle helper")
        if exported!="true": continue
        if test:
            require(node.tag=="activity" and name in harness and not filters and node.get(A+"permission") is None,"Unexpected exported test component")
        else:
            require(node.tag=="receiver" and name=="androidx.profileinstaller.ProfileInstallReceiver" and node.get(A+"permission")=="android.permission.DUMP","Unexpected app export")
            require(node.get(A+"enabled")=="true" and node.get(A+"directBootAware")=="false","Unexpected profile receiver lifecycle")
            require(all(len(f)==1 and f[0].tag=="action" for f in filters) and sorted(f[0].get(A+"name") for f in filters)==sorted("androidx.profileinstaller.action."+x for x in ("INSTALL_PROFILE","SKIP_FILE","SAVE_PROFILE","BENCHMARK_OPERATION")),"Unexpected profile receiver filters")
    if not test:
        activities=[x for x in app.findall("activity") if x.get(A+"name")=="androidx.activity.ComponentActivity"]
        require(len(activities)==1 and activities[0].get(A+"exported")=="false","Unrestricted Compose harness")

def installed(package):
    return "package:"+package in adb("shell","pm","list","packages").stdout.splitlines()

def clean(package):
    adb("uninstall",package,check=False)
    require(not installed(package),"Package cleanup failed")

def no_crashes():
    require(not any(line.strip() and not line.lstrip().startswith("---------") for line in adb("logcat","-b","crash","-d").stdout.splitlines()),"Crash buffer not empty")

def main(apk, tests, output):
    require(sys.flags.optimize==0,"Optimized verification forbidden")
    require(os.environ.get("GITHUB_REPOSITORY")=="traynor1987/Private-gallery-" and os.environ.get("GITHUB_REPOSITORY_ID")=="1374324372" and os.environ.get("GITHUB_ACTOR_ID")=="16270479" and os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted","Wrong runner")
    require(adb("shell","getprop","ro.kernel.qemu").stdout.strip()=="1" and adb("shell","getprop","ro.build.version.sdk").stdout.strip()=="37","Wrong emulator")
    for other in ("uk.co.traynor.privategallery","uk.co.traynor.privategallery.testedition","uk.co.traynor.privategallery.restoreedition","uk.co.traynor.privategallery.hiddenprototype"):
        require(not installed(other),"Other NovaOS package present")
    source=os.environ["GITHUB_SHA"]
    require(run_tool("git","rev-parse","HEAD").strip()==source,"Wrong source")
    hashes=[check_apk(p) for p in (apk,tests)]
    sdk=Path(os.environ["ANDROID_HOME"]); tools=sdk/"build-tools/36.0.0"
    signers=[]
    for label,p in enumerate((apk,tests)):
        require(not p.is_symlink(),"Symlink APK")
        run_tool(tools/"zipalign","-c","-P","16","4",p)
        signers.append(certificate(run_tool(tools/"apksigner","verify","--verbose","--print-certs",p)))
        path=output.parent/("manifest-"+str(label)+".xml")
        path.write_text(run_tool(sdk/"cmdline-tools/latest/bin/apkanalyzer","manifest","print",p))
        root=ET.parse(path).getroot()
        print("Actual manifest package:",root.get("package"),"permissions:",sorted(str(x.get(A+"name")) for x in root if x.tag.startswith("uses-permission")),flush=True)
        print("Actual exported components:",[(x.tag,x.get(A+"name"),x.get(A+"permission")) for x in root.find("application") if x.get(A+"exported")=="true"],flush=True)
        print("Actual component intent filters:",[(x.tag,x.get(A+"name"),[[(y.tag,y.get(A+"name")) for y in filt] for filt in x.findall("intent-filter")]) for x in root.find("application") if x.findall("intent-filter")],flush=True)
        verify_manifest(path, bool(label)); path.unlink()
    expected=os.environ.get("NOVA_SYNTHETIC_EXPECTED_SIGNER","")
    require(re.fullmatch("[0-9a-f]{64}",expected) and signers==[expected,expected],"Mismatched disposable debug signers")
    results=[]
    try:
        for case in FOCUSED_CASES:
            for pkg in (PACKAGE+".test",PACKAGE): clean(pkg)
            adb("logcat","-b","crash","-c"); no_crashes()
            require("Success" in adb("install",str(apk)).stdout and installed(PACKAGE),"App install failed")
            require("Success" in adb("install","-t",str(tests)).stdout and installed(PACKAGE+".test"),"Test install failed")
            print("RUN "+case,flush=True)
            result=adb("shell","am","instrument","-w","-r","-e","class",case,PACKAGE+".test/androidx.test.runner.AndroidJUnitRunner",check=False,timeout=600)
            combined=result.stdout+result.stderr
            try:
                require(result.returncode==0,"Instrumentation failed: "+case)
                verify_result(combined,case)
            except (ValueError,AssertionError):
                print("Instrumentation status codes:",re.findall(r"(?m)^INSTRUMENTATION_(?:STATUS_)?CODE: -?\d+\s*$",combined),flush=True)
                print("Instrumentation exception classes:",sorted(set(re.findall(r"(?m)^(?:INSTRUMENTATION_STATUS: stack=|Caused by: )([\w.$]+(?:Exception|Error))\b",combined))),flush=True)
                if any(token in case for token in ("NovaContactReview107UiTest#", "NovaContactsDurableConsentAndroidTest#", "NovaCalendarConsent107UiTest#", "CompanionReminderReview107UiTest#", "CompanionReminderSource107Test#", "CompanionReminder107UiTest#", "NovaUsageReview107UiTest#", "NovaNotesPresentation107Test#")):
                    print("Synthetic allowed code-frame fingerprint:", contact_failure_fingerprint(combined), flush=True)
                raise
            no_crashes()
            for pkg in (PACKAGE+".test",PACKAGE): clean(pkg)
            no_crashes()
            require([digest(apk),digest(tests)]==hashes,"APK changed during journey")
            results.append({"method":case,"decision":"PASS"})
            print("PASS "+case,flush=True)
        output.write_text(json.dumps({"scope":"MODEL_FREE_SYNTHETIC_NOTES_ONLY_DIAGNOSTIC_NOT_CERTIFICATION","source":source,
            "app_sha256":hashes[0],"test_sha256":hashes[1],"signer_sha256":signers[0],"package":PACKAGE,"cases":results,"decision":"PASS"},sort_keys=True,indent=2)+"\n")
    finally:
        for pkg in (PACKAGE+".test",PACKAGE): clean(pkg)
if __name__=="__main__":
    main(*(Path(arg) for arg in sys.argv[1:]))
