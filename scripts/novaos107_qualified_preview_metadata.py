"""Independent review-only content check for qualified focused preview metadata.

Caller MUST authenticate exact workflow, owner push/run/attempt, job/upload and
artifact raw bytes with existing standard lane receipt scaffold. This verifier
does not authorize the protected lane, pretend a partial preview is complete,
or authenticate a synthetic fixture. No APK/native bytes are accepted.
"""
import hashlib
import io
import json
import re
from xml.etree import ElementTree as ET
from zipfile import ZipFile

HEX40=re.compile(r"[0-9a-f]{40}")
HEX64=re.compile(r"[0-9a-f]{64}")
PACKAGE="uk.co.traynor.privategallery.testedition"
ANDROID="{http://schemas.android.com/apk/res/android}"
CASES=frozenset(
    "uk.co.traynor.privategallery."+c for c in (
      "core.photointelligence.PhotoVaultScanSourceTest#exactModelIndexedScopeRetirementInvalidatesRetainedReview",
      "core.photointelligence.PhotoVaultScanSourceTest#exactModelIndexedHiddenReviewRejectsTamperedOriginalOnReuse",
      "core.photointelligence.PhotoVaultScanSourceTest#hiddenOriginalIsReadOnlyAndOldEpochCannotReviewAfterUnlock",
      "core.photointelligence.PhotoVaultScanSourceTest#primaryReviewRequiresSeparateCurrentAuthentication",
      "core.photointelligence.PhotoVaultScanSourceTest#realModelReviewedPrimarySelectionMovesOnlyVerifiedEncryptedCopy",
      "core.backup.BackupRuntimeTest#measuredPopulatedFullRestorePreservesOriginalsAndReportsOnlyRealWork",
      "core.backup.BackupRuntimeTest#retirementDuringMeasuredDestinationWriteNeverPublishesVerification",
      "ExternalEditingLifecycle176Test#actualMatchedActivityResultIsRequiredAndFreshAuthenticationCannotRenewOldPrompt",
      "ExternalEditingLifecycle176Test#hiddenResultNeverFallsBackToPrimaryAndRejectedBytesAreWiped",
      "launcher.CompanionReminderReview107UiTest#incomingVisibleBodyWaitsForExactPersistedReadThenOffersWithoutRetoggle",
      "home2.TaskLocalRead107AndroidTest#restrictiveMigrationExactReadReopenRevokeAndReplay",
      "core.photointelligence.PhotoIndexEnrollmentOwnerAndroidTest#wrongOwnerAndDeviceFactoryAreDeniedBeforeIndexAccess",
      "core.companion.CompanionOutsideAdmissionTest#incomingSignalPreferenceIsSeparateAndDefaultsOff",
      "home2.TaskLocalRead107AndroidTest#durableHourAndAlwaysRequireForegroundExactReadsAndRevokeAcrossReopen",
      "core.brain.PrimaryMemorySyncJourneyAndroidTest#individuallyReviewedMemoryQueuesSendsReadsAndRevokesAcrossFreshSpaces",
      "core.home2.NovaNotesPresentation107Test#localSummaryRequiresExactSavedOrdinarySourceAndNoDraftOrReplay",
      "core.home2.NovaNotesPresentation107Test#localSummaryDialogIsExplicitAndKeepsSavedNoteAndTasksUnchanged",
      "core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSavedSourceChangesWhileVisible",
      "core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenNotebookProtectionChangesWhileVisible",
      "core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenDraftAppearsWhileVisible",
      "core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSpaceRetiresWhileVisible"))
MEMBERS=frozenset("""
provenance.txt android17-sdk.json runtime-evidence.txt semantic.json
sensitive.json semantic.python-versions.txt sensitive.python-versions.txt
model-host.txt no-secret-scan.txt debug-package.json debug-apk-sha256.txt
debug-app-signer.txt debug-test-signer.txt android-inventory.json home-health.txt
rehearsal-package.json rehearsal-unsigned.txt rehearsal-effective-manifest.xml
rehearsal-manifest-check.txt rehearsal-lint-check.txt lint-scope.txt cleanup.txt
device/sdk.txt device/android-release.txt device/build-fingerprint.txt producer-reuse.json
manifest-input-receipt.json candidate-merge-receipt.json candidate-merged-manifest.xml
""".split())
JVM_CASES=frozenset(["uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#crashWindowsQuarantineInsteadOfRevivingAnOlderApproval","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#currentIndependentMarkerRetiresReplayedAndMissingAppFilesAcrossFreshObjects","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#exactRouteBindingSurvivesReopenAcknowledgementAndRevocation","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#explicitPendingRetryReceiptAndTerminalMetadataSurviveReopen","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#legacyUnboundOutboxCannotAcquireNewRouteIdentity","uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#boundsPreserveUnicodeAndRejectOversizedBodies","uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#excerptsAreVerbatimAndNoMoreThanThree","uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#whitespaceAndEmptyNoteDoNotCreateContent","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#alwaysGrantRequiresFreshExplicitChoiceAndRevocationWitness","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#hourGrantExactScopeClockExpiryAndReplayFailClosed","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#missingCorruptAndInterruptedStatesNeverReset","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#oneExactDispatchExpiresRevokesAndCannotSurviveRestart","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#onlyRestrictiveEnrollmentThenExactExplicitAskAndRevoke"])
JVM_REPORTS=frozenset(["jvm-TEST-uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest.xml","jvm-TEST-uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest.xml","jvm-TEST-uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest.xml"])
MEMBERS=MEMBERS | JVM_REPORTS | {"jvm-inventory.json"}
BLOCKED_PERMISSIONS=frozenset("INTERNET RECEIVE_BOOT_COMPLETED SET_WALLPAPER SYSTEM_ALERT_WINDOW PACKAGE_USAGE_STATS ACCESS_NOTIFICATION_POLICY POST_NOTIFICATIONS REQUEST_INSTALL_PACKAGES SEND_SMS RECEIVE_SMS READ_SMS RECEIVE_MMS RECEIVE_WAP_PUSH READ_CELL_BROADCASTS READ_PHONE_STATE".split())
BLOCKED_COMPONENTS=frozenset("HiddenTorIsolationService SanctuaryGuardianService NativeSmsQuickReplyService GuardianNotificationListener GuardianPhoneScreeningService GuardianCloudJob SanctuaryAccessibilityService CompanionOutsideService NativeSmsEntryActivity NativeSmsDeliveryReceiver NativeMmsNoticeReceiver NativeMessagingRoleChangeReceiver NativeMmsPduProvider NovaReminderReceiver GuardianReviewLaterReceiver SanctuaryBootReceiver SanctuaryDndCleanupReceiver BackupDueJob LauncherActivity".split())
DEVICE_FILTERS=frozenset("android.intent.category.HOME android.service.notification.NotificationListenerService android.accessibilityservice.AccessibilityService android.telecom.CallScreeningService android.net.VpnService android.provider.Telephony.SMS_DELIVER android.provider.Telephony.WAP_PUSH_DELIVER android.intent.action.RESPOND_VIA_MESSAGE".split())

def need(ok,m):
    if not ok: raise ValueError(m)

def sha(b): return hashlib.sha256(b).hexdigest()

def unique(pairs):
    out={}
    for k,v in pairs:
        need(k not in out,"Duplicate JSON key")
        out[k]=v
    return out

def parse(b):
    return json.loads(b,object_pairs_hook=unique,
                      parse_constant=lambda x: (_ for _ in ()).throw(ValueError("Nonfinite JSON")))

def archive(raw):
    need(type(raw) is bytes and 0<len(raw)<=20_000_000,"Artifact bound")
    with ZipFile(io.BytesIO(raw)) as z:
        out={}
        total=0
        for info in z.infolist():
            n=info.filename
            need(n in MEMBERS and n==info.orig_filename and n not in out and not info.is_dir(),
                 "Unexpected or duplicate artifact member")
            mode=(info.external_attr>>16)&0o170000
            need(mode in (0,0o100000) and 0<info.file_size<=5_000_000,"Nonregular or oversized member")
            b=z.read(info)
            need(len(b)==info.file_size,"Member size mismatch")
            total+=len(b)
            need(total<=20_000_000,"Expanded artifact bound")
            out[n]=b
        need(set(out)==MEMBERS,"Missing required metadata")
        return out

def check_package(record,assets,natives,aar,expected_apk=None):
    need(set(record)=={"apk_sha256","aar_sha256","assets","native"},"Unexpected package receipt schema")
    need(HEX64.fullmatch(record["apk_sha256"]) is not None and record["aar_sha256"]==aar,"APK/AAR digest invalid")
    if expected_apk is not None: need(record["apk_sha256"]==expected_apk,"APK hash mismatch")
    need(set(record["assets"])==set(assets),"Missing/extra model notice asset")
    for n,(digest,size) in assets.items():
        row=record["assets"][n]
        need(set(row)=={"bytes","sha256"} and row["sha256"]==digest and type(row["bytes"]) is int and row["bytes"]==size,"Asset digest/size mismatch "+n)
    need(set(record["native"])==set(natives),"Wrong native ABI inventory")
    for n,(digest,size) in natives.items():
        row=record["native"][n]
        need(set(row)=={"bytes","sha256"} and row["sha256"]==digest and type(row["bytes"]) is int and row["bytes"]==size,"Native digest/size mismatch "+n)

def actual_manifest(raw):
    need(b"<!DOCTYPE" not in raw.upper() and b"<!ENTITY" not in raw.upper(),"Manifest DTD")
    m=ET.fromstring(raw); app=m.find("application"); a=ANDROID
    need(m.tag=="manifest" and m.get("package")==PACKAGE and m.get(a+"versionCode")=="107" and m.get(a+"versionName")=="2.6.0-Test-Edition" and not m.get(a+"sharedUserId"),"Restricted identity mismatch")
    need(app is not None and app.get(a+"allowBackup")=="false" and app.get(a+"debuggable")!="true","Restricted app backup/debug mismatch")
    for n in m:
        if n.tag.startswith("uses-permission"):
            need(n.get(a+"name") not in {"android.permission."+p for p in BLOCKED_PERMISSIONS},"Forbidden permission")
    seen=set(); exports={}; components={}
    for n in app:
        if n.tag not in ("activity","activity-alias","service","receiver","provider"): continue
        name=n.get(a+"name",""); short=name.split(".")[-1]
        need(bool(name) and name not in seen and short not in BLOCKED_COMPONENTS,"Forbidden/duplicate component")
        seen.add(name); components[short]=n
        need(n.get(a+"exported") in ("true","false"),"Implicit export")
        if n.get(a+"exported")=="true": exports[name]=n
        if n.tag=="provider":
            auth=(n.get(a+"authorities") or "").split(";")
            need(n.get(a+"exported")=="false" and all(x.startswith(PACKAGE+".") for x in auth),"Unsafe provider")
    need(not ({n.get(a+"name") for n in app.findall(".//intent-filter/*")}&DEVICE_FILTERS),"Device-role filter")
    launch="uk.co.traynor.privategallery.TestEditionLauncherActivity"; profile="androidx.profileinstaller.ProfileInstallReceiver"
    need(set(exports)=={launch,profile},"Unexpected exported components")
    need(components.get("MainActivity") is not None and components["MainActivity"].get(a+"name")=="uk.co.traynor.privategallery.MainActivity" and components["MainActivity"].get(a+"exported")=="false" and components["MainActivity"].get(a+"enabled")!="false","Main workspace boundary")
    need(components.get("NovaLauncherActivity") is not None and components["NovaLauncherActivity"].get(a+"exported")=="false","Launcher boundary")
    n=exports[profile]
    need(n.tag=="receiver" and n.get(a+"permission")=="android.permission.DUMP" and n.get(a+"enabled")=="true" and n.get(a+"directBootAware")=="false","Profile receiver contract")
    def filters(c):
        return sorted(tuple(sorted((x.tag,x.get(a+"name")) for x in f)) for f in c.findall("intent-filter"))
    need(exports[launch].tag=="activity" and filters(exports[launch])==[(("action","android.intent.action.MAIN"),("category","android.intent.category.LAUNCHER"))],"Launcher filter mismatch")
    need(filters(n)==sorted((("action","androidx.profileinstaller.action."+x),) for x in ("INSTALL_PROFILE","SKIP_FILE","SAVE_PROFILE","BENCHMARK_OPERATION")),"Profile receiver actions")

def verify_jvm(m):
    inv=parse(m["jvm-inventory.json"])
    need(set(inv)=={"count","cases","failures","errors","skipped","report_sha256"}
        and inv["count"]==13 and type(inv["cases"]) is list and len(inv["cases"])==13
        and set(inv["cases"])==JVM_CASES and all(type(inv[k]) is int and inv[k]==0 for k in ("errors","failures","skipped"))
        and set(inv["report_sha256"])==JVM_REPORTS,"Wrong exact V23 JVM inventory")
    seen=set()
    for name in sorted(JVM_REPORTS):
        raw=m[name]
        need(sha(raw)==inv["report_sha256"][name] and b"<!DOCTYPE" not in raw.upper() and b"<!ENTITY" not in raw.upper(),"Invalid JVM report bytes")
        root=ET.fromstring(raw)
        cls=name.removeprefix("jvm-TEST-").removesuffix(".xml")
        need(root.tag=="testsuite" and root.get("name")==cls and all(root.get(k)=="0" for k in ("errors","failures","skipped")),"Wrong JVM suite or failing report")
        cases=root.findall("testcase")
        need(str(len(cases))==root.get("tests") and not root.findall(".//failure") and not root.findall(".//error") and not root.findall(".//skipped"),"Failed or incomplete JVM report")
        for case in cases:
            ident=case.get("classname","")+"#"+case.get("name","")
            need(case.get("classname")==cls and ident in JVM_CASES and ident not in seen,"Unreviewed or duplicate JVM test")
            seen.add(ident)
    need(seen==JVM_CASES,"Missing JVM test reports")
    return {"jvm_cases":sorted(seen),"jvm_inventory_sha256":sha(m["jvm-inventory.json"])}

def verify_partial(raw, *, source, tree, wrapper, run, admission, engineering_receipt, runtime_pin, expected_artifact_sha256, producer_reuse_sha256):
    """Content evidence only. Caller independently authenticates origin and raw pin."""
    need(all(type(x) is str and HEX40.fullmatch(x) for x in (source,tree,wrapper)) and type(run) is int and run>0,"Expected source/run identity")
    need(sha(raw)==expected_artifact_sha256,"Artifact digest mismatch")
    m=archive(raw)
    need(sha(m["producer-reuse.json"])==producer_reuse_sha256,"Producer reuse receipt digest mismatch")
    reuse=parse(m["producer-reuse.json"])
    need(reuse["scope"]=="REUSED_EXACT_ADMITTED_INPUTS_ONLY" and reuse["source"]=="cc1560b8ff46787f8f60632f7d9f688c79d1099b" and reuse["wrapper"]=="573974514239a970bc403c8a3417c755dd3eaf61" and reuse["run"]==50860394209 and reuse["entries"]==34,"Wrong exact reviewed producer reuse identity")
    prefix=f"scope=TEMPORARY_MODEL_EQUIPPED_QUALIFICATION_PREVIEW_ONLY\nrun={run}\nattempt=1\nwrapper={wrapper}\nsource={source}\nsource_tree={tree}\n".encode()
    need(m["provenance.txt"].startswith(prefix),"Wrong source, wrapper, run or attempt")
    need(admission["status"]=="approved" and admission["approval"]["owner_all_temporary_qualification_artifact_recipients_confirmed"] is True,"No exact distribution approval")
    need(runtime_pin["status"]=="reviewed" and runtime_pin["aar_sha256"]==engineering_receipt["owned_runtime"]["aar_sha256"]==admission["runtime"]["aar_sha256"],"No exact approved runtime")
    assets={x["asset"]:(x["sha256"],x["size_bytes"]) for x in admission["model_sources"].values()}
    notices={x["name"]:(x["sha256"],x["size_bytes"]) for x in engineering_receipt["notice_inventory"]}
    need(len(assets)==3 and len(notices)==30 and {k:v[0] for k,v in notices.items()}==admission["required_notices"],"Notice/model pin disagreement")
    assets.update({"licenses/"+k:v for k,v in notices.items()})
    for mode,quant,asset,fp_sha,fp_size,key in (
        ("semantic","uint8","semantic-uint8.onnx","41dd51c1d0f7e2fdd829ce0ca4ec5782d8b0c135801c9cb9adea55f8b4184623",94140445,"source_sha256"),
        ("sensitive","int8","sensitive.onnx","9d22d35b12239410b320425179ce3c1fd2a2ff0455254cc0e47ff00404fb6367",22472582,"source_pin")):
        r=parse(m[mode+".json"])
        need(r.get("release_admitted") is False and r.get("same_run_repeat_fp32") is True and r.get("same_run_repeat_"+quant) is True,"Missing deterministic source rebuild")
        need(r.get(key)==admission["model_sources"][mode]["source_checkpoint_sha256"],"Wrong source checkpoint")
        es=r.get("exports")
        need(type(es) is list and len(es)==2,"Missing exact rebuild repeats")
        for e in es:
            need((e["fp32"]["sha256"],e["fp32"]["bytes"])==(fp_sha,fp_size) and (e[quant]["sha256"],e[quant]["bytes"])==assets[asset],"Rebuilt graph identity mismatch")
    # The exact V8 actual APK JNI byte-size receipts and canonical SHA pins.
    native_size={"arm64-v8a/libonnxruntime.so":18226400,"arm64-v8a/libonnxruntime4j_jni.so":100632,"x86_64/libonnxruntime.so":21892080,"x86_64/libonnxruntime4j_jni.so":90712}
    need(runtime_pin["native_sha256"]==engineering_receipt["owned_runtime"]["native_sha256"] and set(runtime_pin["native_sha256"])==set(native_size),"Native pin disagreement")
    natives={k:(v,native_size[k]) for k,v in runtime_pin["native_sha256"].items()}
    hashes={}
    for line in m["debug-apk-sha256.txt"].decode().splitlines():
        d,sep,p=line.partition("  ")
        need(sep and HEX64.fullmatch(d) and p not in hashes,"APK checksum row malformed")
        hashes[p]=d
    app="app/build/outputs/apk/debug/app-debug.apk"; test="app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    need(set(hashes)=={app,test},"APK checksum inventory mismatch")
    check_package(parse(m["debug-package.json"]),assets,natives,runtime_pin["aar_sha256"],hashes[app])
    check_package(parse(m["rehearsal-package.json"]),assets,natives,runtime_pin["aar_sha256"])
    inv=parse(m["android-inventory.json"])
    need(set(inv)=={"count","cases","failures","errors","skipped"} and inv["count"]==len(CASES) and type(inv["cases"]) is list and sorted(inv["cases"])==sorted(CASES) and all(type(inv[x]) is int and inv[x]==0 for x in ("failures","errors","skipped")),"Wrong passing Android identities")
    jvm=verify_jvm(m)
    actual_manifest(m["rehearsal-effective-manifest.xml"])
    need(b"No V1 signature material or APK signing block" in m["rehearsal-unsigned.txt"],"Unsigned APK evidence missing")
    for name in ("debug-app-signer.txt","debug-test-signer.txt"):
        need(b"CN=Android Debug" in m[name],"Not ephemeral Android debug signer")
    def signer(raw):
        match=re.fullmatch(rb"V2 Signer: certificate DN: C=US, O=Android, CN=Android Debug\nV2 Signer: certificate SHA-256 digest: ([a-fA-F0-9]{64})\nV2 Signer: certificate SHA-1 digest: [a-fA-F0-9]{40}\nV2 Signer: certificate MD5 digest: [a-fA-F0-9]{32}\n",raw)
        need(match is not None,"Missing exact single V2 debug signer receipt")
        return match.group(1).lower()
    need(signer(m["debug-app-signer.txt"])==signer(m["debug-test-signer.txt"]),"Debug signer mismatch")
    need(m["lint-scope.txt"]==b"debug_lint=PASS\nrehearsal_lint=PASS_EXISTING_STRICT_POLICY\nactual_release_lint=NOT_RUN_EXISTING_CREDENTIAL_GATE\n","Wrong bounded lint scope")
    need(m["cleanup.txt"]==b"runner-local binaries and source inputs disposed\n","Missing cleanup receipt")
    need(m["device/sdk.txt"].strip()==b"37" and (m["device/android-release.txt"].strip()==b"17" or m["device/android-release.txt"].strip().startswith(b"17.")) and bool(m["device/build-fingerprint.txt"].strip()),"Incorrect Android 17 device receipt")
    need(m["runtime-evidence.txt"]==b"Owned runtime evidence verified; no AAR emitted\n","Missing actual V5/V6 verifier success")
    need(b"Build 107 Test Edition identity, private providers and device-role isolation verified." in m["rehearsal-manifest-check.txt"],"Existing restricted manifest check missing")
    # Do not infer main/release, VPN/Tor, Guardian, recovery, paid provider,
    # retained inventory or exact complete preview from these bounded tests.
    return {"scope":"PARTIAL_QUALIFICATION_CONTENT_ONLY","source":source,"tree":tree,"artifact_sha256":sha(raw),"android_cases":sorted(CASES),"exact_model_runtime_and_notice_package_bytes":True,"actual_restricted_manifest":True,"actual_release_preview":False,"full_security_prerequisite_satisfied":False,**jvm}

def require_full_precertification(*args,**kwargs):
    verify_partial(*args,**kwargs)
    raise ValueError("Full protected prerequisite requires authentic release and remaining boundary/inventory evidence; partial preview cannot activate eight shards")
