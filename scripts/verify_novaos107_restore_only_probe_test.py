"""Synthetic ZIP and manifest contract only; no actual APK or model."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile
from verify_novaos107_restore_only_probe import check, check_apk, PACKAGE, verify_variant_lint
from run_novaos107_restore_only_probe import test_manifest

def manifest(package=PACKAGE, version="2.6.0-Restore-Only", extra=""):
    return f"""<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{package}" android:versionCode="107" android:versionName="{version}">
    {extra}
    <uses-feature android:name="android.hardware.telephony" android:required="false"/>
    <application android:allowBackup="false" android:debuggable="false">
    <activity android:name="uk.co.traynor.privategallery.MainActivity" android:exported="false"/>
    <activity android:name=".TestEditionLauncherActivity" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity>
    <activity android:name=".launcher.NovaLauncherActivity" android:exported="false"/>
    <provider android:name=".FixtureProvider" android:exported="false" android:authorities="{package}.fixture"/>
    </application></manifest>"""

class RestoreOnlyContract(unittest.TestCase):
    def setUp(self):
        self.tmp=TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.root=Path(self.tmp.name)
    def test_distinct_restricted_manifest(self):
        p=self.root/"manifest.xml";p.write_text(manifest());check(p)
        for text in (manifest().replace('android:required="false"', 'android:required="true"'),
                     manifest().replace('<uses-feature android:name="android.hardware.telephony" android:required="false"/>', ''),
                     manifest(extra='<uses-feature android:name="android.hardware.telephony" android:required="false"/>'),
                     manifest(extra='<uses-permission android:name="android.permission.READ_PHONE_STATE"/>'),
                     manifest("uk.co.traynor.privategallery.testedition"),manifest(version="2.6.0-Test-Edition"),
                     manifest(extra='<uses-permission android:name="android.permission.INTERNET"/>')):
            p.write_text(text)
            with self.assertRaises(AssertionError):check(p)
    def test_unexpected_exports_and_launcher_alias_refused(self):
        p=self.root/"manifest.xml"
        for element in ('<activity-alias android:name=".Unknown" android:exported="true"/>', '<receiver android:name=".Unknown" android:exported="true"/>', '<provider android:name=".Unknown" android:exported="true" android:authorities="'+PACKAGE+'.x"/>', '<service android:name=".VpnOwnershipService" android:exported="false"/>'):
            p.write_text(manifest().replace("</application>",element+"</application>"))
            with self.assertRaises(AssertionError):check(p)
        p.write_text(manifest().replace("android.intent.category.LAUNCHER","android.intent.category.DEFAULT"))
        with self.assertRaises(AssertionError):check(p)
    def test_restore_overlay_preserves_rehearsal_removals(self):
        root=Path(__file__).resolve().parents[1]
        rehearsal=(root/"app/src/rehearsalEdition/AndroidManifest.xml").read_text()
        restore=(root/"app/src/restoreEdition/AndroidManifest.xml").read_text()
        self.assertNotIn("android.hardware.telephony", rehearsal)
        self.assertEqual(restore, rehearsal.replace("  <application>", '  <uses-feature android:name="android.hardware.telephony" android:required="false" />\n  <application>'))
        gradle=(root/"app/build.gradle.kts").read_text()
        self.assertIn('manifest.srcFile("src/restoreEdition/AndroidManifest.xml")', gradle)
    def test_instrumentation_identity(self):
        p=self.root/"manifest.xml"
        text=f'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{PACKAGE}.test"><instrumentation android:targetPackage="{PACKAGE}" android:name="androidx.test.runner.AndroidJUnitRunner"/></manifest>'
        p.write_text(text);test_manifest(p)
        p.write_text(text.replace(PACKAGE,"uk.co.traynor.privategallery.testedition"))
        with self.assertRaises(ValueError):test_manifest(p)
    def apk(self,extra=None,dex=b"synthetic dex"):
        p=self.root/"fixture.apk"
        with ZipFile(p,"w") as z:
            z.writestr("classes.dex",dex)
            if extra:z.writestr(extra,b"x")
        return p
    def test_model_free_zip(self):
        self.assertEqual(len(check_apk(self.apk())),64)
    def test_model_runtime_payload_denied(self):
        for name in ("assets/photointelligence/licenses/notice.txt","lib/arm64-v8a/libonnxruntime.so","assets/example.onnx","assets/eng.traineddata"):
            with self.assertRaises(ValueError):check_apk(self.apk(name))
        with self.assertRaises(ValueError):check_apk(self.apk(dex=b"prefix Lai/onnxruntime/OrtSession;suffix"))
    def test_lint_policy_does_not_accept_unrelated_failure(self):
        p=self.root/"lint.xml";log=self.root/"lint.log"
        log.write_text("> Task :app:assembleRestoreEdition\n> Task :app:lintRestoreEdition FAILED\n")
        p.write_text('<issues><issue severity="Error" id="NotificationPermission" message="POST_NOTIFICATIONS missing"><location file="/app/src/main/GuardianNotificationListener.kt"/></issue></issues>')
        verify_variant_lint(p,log,1)
        p.write_text('<issues><issue severity="Error" id="Unknown" message="unknown"><location file="/app/src/main/Bad.kt"/></issue><issue severity="Error" id="NotificationPermission" message="POST_NOTIFICATIONS missing"><location file="/app/src/main/NativeMessagingNotification.kt"/></issue></issues>')
        with self.assertRaises(AssertionError) as rejected:verify_variant_lint(p,log,1)
        self.assertIn("Unknown", str(rejected.exception))
        self.assertIn("NativeMessagingNotification.kt", str(rejected.exception))
        p.write_text('<issues><issue severity="Error" id="ProtectedPermissions" message="protected"><location file="/app/src/restoreEdition/AndroidManifest.xml" line="3"/></issue></issues>'.replace('file="/app/src/', 'file="/runner/app/src/'))
        verify_variant_lint(p,log,1)
        p.write_text(p.read_text().replace("restoreEdition","rehearsalEdition"))
        with self.assertRaises(AssertionError) as rejected:verify_variant_lint(p,log,1)
        self.assertIn("app/src/rehearsalEdition/AndroidManifest.xml", str(rejected.exception))
        self.assertIn("'3'", str(rejected.exception))
        log.write_text("> Task :app:assembleRestoreEdition FAILED\n")
        with self.assertRaises(AssertionError):verify_variant_lint(p,log,1)
    def test_bad_zip_path_denied(self):
        with self.assertRaises(ValueError):check_apk(self.apk("../unsafe"))

if __name__=="__main__":
    unittest.main()
