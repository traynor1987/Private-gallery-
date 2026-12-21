"""Synthetic pre-cert domain fixtures; never an authenticated product result."""
import json
import unittest
from unittest.mock import Mock
import novaos107_remaining_domain_semantics as d
from verify_backup_exclusions import DOMAINS

def encoded(x):return json.dumps(x,sort_keys=True).encode()

MAIN=b'''<manifest xmlns:android="http://schemas.android.com/apk/res/android"><uses-permission android:name="android.permission.CAMERA"/><application android:allowBackup="false" android:fullBackupContent="false" android:dataExtractionRules="@xml/data_extraction_rules">
 <service android:name=".core.guardian.GuardianPhoneScreeningService" android:exported="true" android:permission="android.permission.BIND_SCREENING_SERVICE"/>
 <service android:name=".core.guardian.GuardianNotificationListener" android:exported="false" android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"/>
 <service android:name=".core.guardian.GuardianCloudJob" android:exported="false" android:permission="android.permission.BIND_JOB_SERVICE"/>
 <service android:name=".core.companion.CompanionOutsideService" android:exported="false"/>
 </application></manifest>'''
RELEASE=b'''<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application>
 <receiver android:name=".core.messaging.NativeSmsDeliveryReceiver" android:exported="true" android:enabled="false" android:permission="android.permission.BROADCAST_SMS"/>
 <receiver android:name=".core.messaging.NativeMmsNoticeReceiver" android:exported="true" android:enabled="false" android:permission="android.permission.BROADCAST_WAP_PUSH"/>
 </application></manifest>'''
RULE="app/src/main/res/xml/data_extraction_rules.xml"

class RemainingDomains(unittest.TestCase):
    def setUp(self):
        self.scope={"product_source":"a"*40,"product_tree":"b"*40}
        all_cases=sorted(d.PREFIX+c for c in (*d.BACKUP,*d.GUARDIAN,*d.RETURN,*d.AI))
        self.preview={"scope":"PARTIAL_QUALIFICATION_CONTENT_ONLY","source":"a"*40,"tree":"b"*40,
          "full_security_prerequisite_satisfied":False,"actual_restricted_manifest":True,
          "android_cases":all_cases,"artifact_sha256":"c"*64}
        self.members={"android-inventory.json":encoded({"cases":all_cases,"count":len(all_cases),
          "failures":0,"errors":0,"skipped":0}),"no-secret-scan.txt":b"PASS: no tracked secret material detected\n",
          "rehearsal-effective-manifest.xml":b"authenticated restricted manifest fixture"}
        self.decoded=b"reviewed decoded manifest fixture"
        self.release={"scope":"AUTHENTICATED_UNSIGNED_PACKAGE_ONLY","artifact_sha256":"d"*64,
          "result":{"signed":False,"checks":["backup-exclusions"],"decoded_manifest_sha256":d.sha(self.decoded)}}
        self.release_members={"unsigned-package-receipt.json":encoded({"identity":{"signed":False},"apk_retained":False})}
        self.prior={"scope":"V19_FOCUSED_JVM_PRIOR_EVIDENCE_ONLY","reuse_product_source":"a"*40,
           "reuse_product_tree":"b"*40,"focused_jvm_cases":13,"full_security_prerequisite_satisfied":False,
           "artifact_sha256":"e"*64}
        x="".join(f'<exclude domain="{v}" path="."/>' for v in sorted(DOMAINS))
        rule=("<data-extraction-rules><cloud-backup>"+x+"</cloud-backup><device-transfer>"+x+
              "</device-transfer></data-extraction-rules>").encode()
        self.files={d.MAIN:MAIN,d.RELEASE:RELEASE,RULE:rule,
           **{p:p.encode() for p in (d.RECOVERY,d.GUARDIAN_CAPTURE,d.CAMERA_CHECK,d.LOCAL_EXTRACT)}}
        def git(repo,*args):
            if args[0]=="ls-tree":return (RULE+"\0").encode()
            if args[0]=="show":return self.files[args[1].split(":",1)[1]]
            raise AssertionError("Unexpected Git call")
        self.git=Mock(side_effect=git)

    def derive(self):
        return d.derive_remaining(".",self.scope,self.preview,self.members,self.release,
          self.release_members,self.decoded,self.prior,self.git)

    def test_four_bounded_facts_not_runtime_acceptance(self):
        rows=self.derive()
        self.assertEqual(set(rows),{"encrypted-backup-compatibility","guardian-camera-sms-notification",
                                   "recovery","ai-local-authority-no-paid"})
        for row in rows.values():
            self.assertIs(row["standard_lane_dynamic_tests_required"],True)
            self.assertIs(row["full_domain_runtime_accepted"],False)
        self.assertFalse(rows["ai-local-authority-no-paid"]["paid_provider_execution_claim"])

    def test_backup_exclusion_drift(self):
        self.files[RULE]=b"<data-extraction-rules/>"
        with self.assertRaisesRegex(ValueError,"rules changed"):self.derive()

    def test_source_role_drift(self):
        self.files[d.RELEASE]=RELEASE.replace(b'android:enabled="false"',b'android:enabled="true"',1)
        with self.assertRaisesRegex(ValueError,"Release role enabled"):self.derive()

    def test_missing_focused_case_nonpassing_and_bad_scan(self):
        inv=json.loads(self.members["android-inventory.json"])
        inv["cases"].pop();inv["count"]-=1;self.preview["android_cases"]=inv["cases"]
        self.members["android-inventory.json"]=encoded(inv)
        with self.assertRaisesRegex(ValueError,"Missing exact focused"):self.derive()
        inv["failures"]=1;self.members["android-inventory.json"]=encoded(inv)
        with self.assertRaisesRegex(ValueError,"Android cases"):self.derive()
        self.members["no-secret-scan.txt"]=b"not verified"
        with self.assertRaisesRegex(ValueError,"no-secret"):self.derive()

    def test_unbound_origin_receipts_refused(self):
        self.prior["reuse_product_source"]="wrong"
        with self.assertRaisesRegex(ValueError,"focused host evidence"):self.derive()
        self.prior["reuse_product_source"]=self.scope["product_source"]
        self.release["result"]["signed"]=True
        with self.assertRaisesRegex(ValueError,"unsigned backup"):self.derive()

if __name__=="__main__":unittest.main()
