from pathlib import Path
import sys
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from verify_novaos115_background_manifest import verify_additions

class ManifestDeltaTest(unittest.TestCase):
    BASE='<manifest xmlns:android="http://schemas.android.com/apk/res/android"><uses-permission android:name="android.permission.INTERNET"/><application><activity android:name=".Existing" android:exported="false"/></application></manifest>'
    PERM='<uses-permission android:name="android.permission.RUN_USER_INITIATED_JOBS"/>'
    SERVICE='<service android:name=".core.update.NovaUpdateTransferJob" android:permission="android.permission.BIND_JOB_SERVICE" android:exported="false"/>'
    ACT='<activity android:name=".core.photointelligence.PhotoDeviceBackgroundActivity" android:exported="false" android:label="@string/app_name"/>'
    WHOLE_ACT='<activity android:name=".core.photointelligence.PhotoWholeGalleryActivity" android:exported="false" android:label="@string/app_name"/>'
    WHOLE_JOB='<service android:name=".core.photointelligence.PhotoWholeGalleryJob" android:permission="android.permission.BIND_JOB_SERVICE" android:exported="false"/>'
    def candidate(self):return self.BASE.replace("<application>",self.PERM+"<application>").replace("</application>",self.SERVICE+self.ACT+self.WHOLE_ACT+self.WHOLE_JOB+"</application>")
    def test_exact_delta(self):self.assertTrue(verify_additions(self.BASE,self.candidate()))
    def test_no_export_broad_or_unrelated_change(self):
        a=self.candidate()
        for b in (a.replace(self.SERVICE,self.SERVICE.replace('exported="false"','exported="true"')),
                  a.replace(self.ACT,self.ACT.replace('exported="false"','exported="true"')),
                  a.replace(self.PERM,self.PERM+'<uses-permission android:name="android.permission.READ_SMS"/>'),
                  a.replace('android:name=".Existing"','android:name=".Existing2"'),
                  a.replace(self.WHOLE_ACT,self.WHOLE_ACT.replace('exported="false"','exported="true"')),
                  a.replace(self.WHOLE_JOB,self.WHOLE_JOB.replace('exported="false"','exported="true"')),
                  a.replace(self.WHOLE_JOB,""),a.replace(self.WHOLE_ACT,self.WHOLE_ACT+self.WHOLE_ACT),
                  a.replace(self.ACT,self.ACT+self.ACT),a.replace(self.SERVICE,""),
                  a.replace('android.permission.BIND_JOB_SERVICE','android.permission.INTERNET')):
            with self.subTest(b=b),self.assertRaises(ValueError):verify_additions(self.BASE,b)
if __name__=="__main__":unittest.main()
