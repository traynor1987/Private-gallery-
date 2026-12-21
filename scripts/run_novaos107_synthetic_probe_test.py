"""Host-only fail-closed effective manifest fixtures; never package or activate a role."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from xml.etree import ElementTree as ET
from run_novaos107_synthetic_probe import verify_manifest,PACKAGE,contact_failure_fingerprint,CASES,FOCUSED_CASES
def manifest(test=False, extra="", components="", protection="signature"):
    package=PACKAGE+(".test" if test else "")
    permission=package+".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
    instrumentation=('<instrumentation android:name="androidx.test.runner.AndroidJUnitRunner" android:targetPackage="'+PACKAGE+'"/>') if test else ""
    harness="" if test else '<activity android:name="androidx.activity.ComponentActivity" android:exported="false"/>'
    return f'''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{package}" android:versionCode="107" android:versionName="2.6.0-Synthetic-Only">
    <permission android:name="{permission}" android:protectionLevel="{protection}"/>
    <uses-permission android:name="{permission}"/>
    {extra}{instrumentation}<application android:allowBackup="false" android:debuggable="true">{harness}{components}</application></manifest>'''
class SyntheticManifestTests(unittest.TestCase):
    def setUp(self):
        self.tmp=TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.path=Path(self.tmp.name)/"manifest.xml"
    def check(self,text,test=False):
        self.path.write_text(text);verify_manifest(self.path,test)
    def test_minimal_and_signature_permission(self):
        for level in ("signature","0x2","0x00000002","2"):
            self.check(manifest(protection=level));self.check(manifest(True,protection=level),True)
        for level in ("normal","dangerous","signatureOrSystem","0x12"):
            with self.assertRaises(ValueError):self.check(manifest(protection=level))
        with self.assertRaises(ValueError):self.check(manifest(extra='<uses-permission android:name="android.permission.INTERNET"/>'))
        with self.assertRaises(ValueError):self.check(manifest().replace('<permission android:name="'+PACKAGE+'.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" android:protectionLevel="signature"/>',''))
    def test_reorder_tasks_removed_and_never_admitted(self):
        root=Path(__file__).resolve().parents[1]
        overlay=ET.parse(root/"app/src/synthetic107Journey/AndroidManifest.xml").getroot()
        a="{http://schemas.android.com/apk/res/android}"
        tools="{http://schemas.android.com/tools}"
        self.assertEqual(len(overlay),2)
        self.assertEqual(overlay[0].tag,"uses-permission")
        self.assertEqual(overlay[0].attrib,{a+"name":"android.permission.REORDER_TASKS",tools+"node":"remove"})
        app=overlay.find("application")
        self.assertEqual(app.attrib,{})
        self.assertEqual(len(app),3)
        self.assertEqual({c.get(a+"name") for c in app},{"androidx.test.core.app.InstrumentationActivityInvoker$"+x for x in ("BootstrapActivity","EmptyActivity","EmptyFloatingActivity")})
        for node in app:
            self.assertEqual(node.tag,"activity")
            self.assertEqual(node.attrib,{a+"name":node.get(a+"name"),a+"exported":"true",tools+"node":"mergeOnlyAttributes"})
            self.assertEqual(len(node),0)
        gradle=(root/"app/build.gradle.kts").read_text()
        self.assertIn('manifest.srcFile("src/synthetic107Journey/AndroidManifest.xml")',gradle)
        for test in (False,True):
            with self.assertRaises(ValueError):
                self.check(manifest(test,extra='<uses-permission android:name="android.permission.REORDER_TASKS"/>'),test)
        # Actual V2 test APK had no dynamic declaration/permission; a permissionless
        # test APK with the same exact instrumentation is accepted.
        dynamic=PACKAGE+".test.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        permissionless=manifest(True).replace('<permission android:name="'+dynamic+'" android:protectionLevel="signature"/>','').replace('<uses-permission android:name="'+dynamic+'"/>','')
        self.check(permissionless,True)
    def test_unknown_and_implicit_export_refused(self):
        for test in (False,True):
            for c in ('<provider android:name=".Fixture" android:exported="true" android:authorities="'+PACKAGE+'.fixture"/>',
                      '<activity android:name=".Fixture" android:exported="true"/>','<activity android:name=".Fixture"><intent-filter><action android:name="android.intent.action.MAIN"/></intent-filter></activity>',
                      '<service android:name=".NativeSmsQuickReplyService" android:exported="false"/>','<receiver android:name=".Fixture" android:exported="yes"/>'):
                with self.assertRaises(ValueError):self.check(manifest(test,components=c),test)
    def test_exact_upstream_harness_only(self):
        for suffix in ("BootstrapActivity","EmptyActivity","EmptyFloatingActivity"):
            c='<activity android:name="androidx.test.core.app.InstrumentationActivityInvoker$'+suffix+'" android:exported="true"/>'
            self.check(manifest(True,components=c),True)
            for contents in ('<action android:name="android.intent.action.MAIN"/>',
                             '<action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/>',
                             '<action android:name="android.intent.action.VIEW"/>',
                             '<data android:scheme="https"/>'):
                bad=c.replace('/>','><intent-filter>'+contents+'</intent-filter></activity>')
                with self.assertRaises(ValueError):self.check(manifest(True,components=bad),True)
                with self.assertRaises(ValueError):self.check(manifest(True,components=bad.replace('android:exported="true"','android:exported="false"')),True)
            for invalid_export in (c.replace('android:exported="true"','android:exported="false"'),c.replace(' android:exported="true"','')):
                with self.assertRaises(ValueError):self.check(manifest(True,components=invalid_export),True)
            with self.assertRaises(ValueError):self.check(manifest(components=c))
            with self.assertRaises(ValueError):self.check(manifest(True,components=c.replace('/>',' android:permission="android.permission.DUMP"/>')),True)
    def test_contact_fingerprint_excludes_all_messages_unlisted_files_and_free_text(self):
        raw = ("INSTRUMENTATION_STATUS: stack=java.lang.IllegalStateException: PRIVATE_MARKER\n"
               "\tat uk.co.traynor.privategallery.novaos2.NovaContactReview107UiTest.oneExactSearchIsExplicitAndCannotBeRetargeted(NovaContactReview107UiTest.kt:117)\n"
               "\tat androidx.compose.ui.test.TextActionsKt.performTextInput(TextActions.kt:40)\n"
               "\tat unknown.Person.PRIVATE_MARKER(NovaContactReview107UiTest.kt:12)\n"
               "\tat uk.co.traynor.privategallery.novaos2.X.Y(PrivateFile.kt:99)\n"
               "\tat uk.co.traynor.privategallery.novaos2.X.Y(NovaUtilityContacts.kt:1) PRIVATE_MARKER\n")
        rows=contact_failure_fingerprint(raw)
        self.assertEqual(rows,[
            "uk.co.traynor.privategallery.novaos2.NovaContactReview107UiTest.oneExactSearchIsExplicitAndCannotBeRetargeted(NovaContactReview107UiTest.kt:117)",
            "androidx.compose.ui.test.TextActionsKt.performTextInput(TextActions.kt:40)"])
        self.assertEqual(len(contact_failure_fingerprint(raw*20)),12)
        calendar="\tat uk.co.traynor.privategallery.home2.NovaCalendarConsent107UiTest.askOnceHourAndDenyAreRealLocalProviderReviewBoundaries(NovaCalendarConsent107UiTest.kt:70)\n"
        self.assertEqual(contact_failure_fingerprint(calendar),["uk.co.traynor.privategallery.home2.NovaCalendarConsent107UiTest.askOnceHourAndDenyAreRealLocalProviderReviewBoundaries(NovaCalendarConsent107UiTest.kt:70)"])
        self.assertIn("uk.co.traynor.privategallery.home2.NovaCalendarSyntheticIsolationTest#realProviderStaysHiddenAndAndroidPermissionAbsent",CASES)
        self.assertIn("uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#incomingVisibleBodyWaitsForExactPersistedReadThenOffersWithoutRetoggle",CASES)
        self.assertIn("uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#selectedNotificationPaneRequiresAuthenticationAndSeparateReviewAndTransfer",CASES)
        usage="\tat uk.co.traynor.privategallery.novaos2.NovaUsageReview107UiTest.changingPeriodAndClearingReviewRequireNewExplicitRead(NovaUsageReview107UiTest.kt:35)\n"
        self.assertEqual(contact_failure_fingerprint(usage),["uk.co.traynor.privategallery.novaos2.NovaUsageReview107UiTest.changingPeriodAndClearingReviewRequireNewExplicitRead(NovaUsageReview107UiTest.kt:35)"])
        self.assertEqual(FOCUSED_CASES,["uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryRequiresExactSavedOrdinarySourceAndNoDraftOrReplay","uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDialogIsExplicitAndKeepsSavedNoteAndTasksUnchanged","uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSavedSourceChangesWhileVisible","uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenNotebookProtectionChangesWhileVisible","uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenDraftAppearsWhileVisible","uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSpaceRetiresWhileVisible"])
        self.assertEqual(len(CASES),57)
        self.assertEqual(len(set(CASES)),57)
if __name__=="__main__":unittest.main()
