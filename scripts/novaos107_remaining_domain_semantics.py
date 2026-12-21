"""Pre-certification facts for four remaining Build 107 review domains.

Called only after original preview, prior JVM and unsigned sidecar origins and
content have been authenticated. Static/limited focused evidence is not full
runtime acceptance; normal eight-shard/host/aggregate tests remain mandatory.
"""
from hashlib import sha256
import json
import re
from xml.etree import ElementTree as ET
from novaos107_standard_receipt import require, unique
from verify_backup_exclusions import manifest_errors, rules_errors

PREFIX="uk.co.traynor.privategallery."
ANDROID="{http://schemas.android.com/apk/res/android}"
MAIN="app/src/main/AndroidManifest.xml"
RELEASE="app/src/release/AndroidManifest.xml"
RECOVERY="app/src/main/java/uk/co/traynor/privategallery/core/media/ExternalEditRecoveryStore.java"
GUARDIAN_CAPTURE="app/src/main/java/uk/co/traynor/privategallery/core/guardian/GuardianCapture.kt"
CAMERA_CHECK="app/src/test/java/uk/co/traynor/privategallery/core/camera/CameraRevocationCleanupChecks.java"
LOCAL_EXTRACT="app/src/main/java/uk/co/traynor/privategallery/home2/NovaNoteLocalExtract.java"

BACKUP=("core.backup.BackupRuntimeTest#measuredPopulatedFullRestorePreservesOriginalsAndReportsOnlyRealWork",
        "core.backup.BackupRuntimeTest#retirementDuringMeasuredDestinationWriteNeverPublishesVerification")
GUARDIAN=("launcher.CompanionReminderReview107UiTest#incomingVisibleBodyWaitsForExactPersistedReadThenOffersWithoutRetoggle",
          "core.companion.CompanionOutsideAdmissionTest#incomingSignalPreferenceIsSeparateAndDefaultsOff")
RETURN=("ExternalEditingLifecycle176Test#actualMatchedActivityResultIsRequiredAndFreshAuthenticationCannotRenewOldPrompt",
        "ExternalEditingLifecycle176Test#hiddenResultNeverFallsBackToPrimaryAndRejectedBytesAreWiped")
AI=("home2.TaskLocalRead107AndroidTest#restrictiveMigrationExactReadReopenRevokeAndReplay",
    "home2.TaskLocalRead107AndroidTest#durableHourAndAlwaysRequireForegroundExactReadsAndRevokeAcrossReopen",
    "core.brain.PrimaryMemorySyncJourneyAndroidTest#individuallyReviewedMemoryQueuesSendsReadsAndRevokesAcrossFreshSpaces",
    "core.home2.NovaNotesPresentation107Test#localSummaryRequiresExactSavedOrdinarySourceAndNoDraftOrReplay",
    "core.home2.NovaNotesPresentation107Test#localSummaryDialogIsExplicitAndKeepsSavedNoteAndTasksUnchanged",
    "core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSavedSourceChangesWhileVisible",
    "core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenNotebookProtectionChangesWhileVisible",
    "core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenDraftAppearsWhileVisible",
    "core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSpaceRetiresWhileVisible",
    "core.photointelligence.PhotoIndexEnrollmentOwnerAndroidTest#wrongOwnerAndDeviceFactoryAreDeniedBeforeIndexAccess")

def sha(raw):
    require(type(raw) is bytes and 0<len(raw)<=5_000_000,"Missing bounded domain evidence")
    return sha256(raw).hexdigest()

def parse(raw): return json.loads(raw,object_pairs_hook=unique)

def xml(raw):
    sha(raw)
    require(b"<!DOCTYPE" not in raw.upper() and b"<!ENTITY" not in raw.upper(),
            "Unsafe domain XML")
    return ET.fromstring(raw)

def exact_cases(members,preview,wanted):
    inv=parse(members["android-inventory.json"])
    cases=inv["cases"]
    require(type(cases) is list and all(type(x) is str for x in cases) and
            len(set(cases))==len(cases)==inv["count"] and
            all(type(inv[x]) is int and inv[x]==0 for x in ("failures","errors","skipped")) and
            sorted(cases)==sorted(preview["android_cases"]),"Wrong authenticated Android cases")
    selected=sorted(PREFIX+x for x in wanted)
    require(set(selected)<=set(cases),"Missing exact focused domain cases")
    return selected

def derive_remaining(repo,scope,preview,members,release,release_members,expected_decoded,prior,git):
    source,tree=scope["product_source"],scope["product_tree"]
    require(preview["scope"]=="PARTIAL_QUALIFICATION_CONTENT_ONLY" and
            (preview["source"],preview["tree"])==(source,tree) and
            preview["full_security_prerequisite_satisfied"] is False and preview["actual_restricted_manifest"] is True,
            "Wrong preceding focused preview")
    require(release["scope"]=="AUTHENTICATED_UNSIGNED_PACKAGE_ONLY" and
            release["result"]["signed"] is False and "backup-exclusions" in release["result"]["checks"] and
            sha(expected_decoded)==release["result"]["decoded_manifest_sha256"],
            "Wrong preceding unsigned backup/manifest proof")
    require(prior["scope"]=="V19_FOCUSED_JVM_PRIOR_EVIDENCE_ONLY" and
            (prior["reuse_product_source"],prior["reuse_product_tree"])==(source,tree) and
            prior["focused_jvm_cases"]==13 and prior["full_security_prerequisite_satisfied"] is False,
            "Wrong preceding focused host evidence")
    def read(p):
        raw=git(repo,"show",f"{source}:{p}")
        sha(raw)
        return raw
    def hashes(paths): return {p:sha(read(p)) for p in paths}
    def component(root,tag,name,exported,permission):
        rows=[r for r in root.findall("application/"+tag) if r.get(ANDROID+"name")==name]
        require(len(rows)==1 and rows[0].get(ANDROID+"exported")==exported and
            rows[0].get(ANDROID+"permission")==permission,"Wrong source component authority: "+name)
        return rows[0]
    main_raw,release_raw=read(MAIN),read(RELEASE)
    main,release_xml=xml(main_raw),xml(release_raw)
    require(not manifest_errors(main),"Source backup eligibility changed")
    files=git(repo,"ls-tree","-r","--name-only","-z",source,"--","app/src/main/res")
    require(files.endswith(b"\0"),"Wrong frozen backup rule inventory")
    rules=sorted(p for p in files[:-1].decode().split("\0")
                 if re.fullmatch(r"app/src/main/res/xml[^/]*/data_extraction_rules\.xml",p))
    require(bool(rules) and len(set(rules))==len(rules),"Missing frozen backup rules")
    require(all(not rules_errors(xml(read(p))) for p in rules),"Source backup exclusion rules changed")
    require(any(r.get(ANDROID+"name")=="android.permission.CAMERA" for r in main.findall("uses-permission")),
            "Expected source camera declaration missing")
    component(main,"service",".core.guardian.GuardianPhoneScreeningService","true","android.permission.BIND_SCREENING_SERVICE")
    component(main,"service",".core.guardian.GuardianNotificationListener","false","android.permission.BIND_NOTIFICATION_LISTENER_SERVICE")
    component(main,"service",".core.guardian.GuardianCloudJob","false","android.permission.BIND_JOB_SERVICE")
    component(main,"service",".core.companion.CompanionOutsideService","false",None)
    app=release_xml.find("application")
    require(app is not None and len(app)>0 and all(n.get(ANDROID+"enabled")=="false" for n in app),
            "Release role enabled before owner authorization")
    component(release_xml,"receiver",".core.messaging.NativeSmsDeliveryReceiver","true","android.permission.BROADCAST_SMS")
    component(release_xml,"receiver",".core.messaging.NativeMmsNoticeReceiver","true","android.permission.BROADCAST_WAP_PUSH")
    require(members["no-secret-scan.txt"]==b"PASS: no tracked secret material detected\n",
            "Exact qualification no-secret scan absent")
    package=release_members["unsigned-package-receipt.json"]
    package_record=parse(package)
    require(package_record["identity"]["signed"] is False and package_record["apk_retained"] is False,
            "Wrong unsigned package proof")
    common={"product_source":source,"product_tree":tree,
            "preview_artifact_sha256":preview["artifact_sha256"],
            "android_inventory_sha256":sha(members["android-inventory.json"]),
            "standard_lane_dynamic_tests_required":True,"full_domain_runtime_accepted":False}
    return {
      "encrypted-backup-compatibility":{**common,"scope":"SOURCE_AND_UNSIGNED_BACKUP_EXCLUSIONS_AND_FOCUSED_RESTORE_ONLY",
          "backup_source_sha256":{MAIN:sha(main_raw),**hashes(rules)},
          "release_artifact_sha256":release["artifact_sha256"],"unsigned_package_sha256":sha(package),
          "focused_cases":exact_cases(members,preview,BACKUP),"physical_upgrade_vendor_transfer_claim":False},
      "guardian-camera-sms-notification":{**common,"scope":"STATIC_ROLE_AUTHORITY_AND_BOUNDED_COMPANION_CAMERA_HOST_ONLY",
          "source_sha256":{MAIN:sha(main_raw),RELEASE:sha(release_raw),**hashes((GUARDIAN_CAPTURE,CAMERA_CHECK))},
          "restricted_manifest_sha256":sha(members["rehearsal-effective-manifest.xml"]),
          "prior_host_artifact_sha256":prior["artifact_sha256"],
          "focused_cases":exact_cases(members,preview,GUARDIAN),"full_camera_or_device_sms_notification_claim":False},
      "recovery":{**common,"scope":"FOCUSED_EXTERNAL_RETURN_AND_AUTHORITY_RETIREMENT_ONLY",
          "recovery_store_sha256":sha(read(RECOVERY)),"focused_cases":exact_cases(members,preview,RETURN),
          "full_recovery_or_physical_upgrade_claim":False},
      "ai-local-authority-no-paid":{**common,"scope":"LOCAL_OWNER_AUTHORITY_FOCUSED_AND_NO_SECRET_QUALIFICATION_ONLY",
          "local_extract_sha256":sha(read(LOCAL_EXTRACT)),"no_secret_scan_sha256":sha(members["no-secret-scan.txt"]),
          "prior_host_artifact_sha256":prior["artifact_sha256"],"focused_cases":exact_cases(members,preview,AI),
          "paid_provider_execution_claim":False,"general_cloud_authorization_claim":False},
    }
