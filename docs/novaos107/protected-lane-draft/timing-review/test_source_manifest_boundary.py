import unittest
from source_manifest_boundary import verify,ANDROID,TOOLS

BASE='<manifest xmlns:android="'+ANDROID[1:-1]+'" xmlns:tools="'+TOOLS[1:-1]+'"><application/></manifest>'
COMPANION='<service android:name=".core.companion.CompanionOutsideService" android:exported="false" android:stopWithTask="true" android:foregroundServiceType="specialUse"><property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="Explicit temporary floating Nova shortcut in selected media apps"/></service>'
from source_manifest_boundary import PERMISSIONS,COMPONENTS
PERMS=''.join('<uses-permission android:name="android.permission.'+p+'" tools:node="remove"/>' for p in PERMISSIONS)
COMPONENT=''.join('<'+t+' android:name="'+p+'" tools:node="remove"/>' for t,ps in COMPONENTS.items() for p in ps)
def fixture():
 old={k:BASE.encode() for k in ('main','release','debug','rehearsalEdition')}
 new=dict(old,main=BASE.replace('<application/>','<application>'+COMPANION+'</application>').encode(),
          rehearsalEdition=BASE.replace('<application/>',PERMS+'<application>'+COMPONENT+'</application>').encode())
 return old,new

class Boundaries(unittest.TestCase):
 def test_exact_structural_delta(self):
  self.assertIn("NOT_EFFECTIVE_APK",verify(*fixture())["scope"])
 def test_reject_new_permission(self):
  o,n=fixture();n["main"]=n["main"].replace(b"<application>",b'<uses-permission android:name="android.permission.INTERNET"/><application>')
  with self.assertRaises(ValueError):verify(o,n)
 def test_reject_export(self):
  o,n=fixture();n["main"]=n["main"].replace(b'android:exported="false"',b'android:exported="true"')
  with self.assertRaises(ValueError):verify(o,n)
 def test_reject_missing_marker(self):
  o,n=fixture();n["rehearsalEdition"]=n["rehearsalEdition"].replace(b'android.permission.READ_SMS', b'android.permission.INTERNET')
  with self.assertRaises(ValueError):verify(o,n)
 def test_reject_release_change(self):
  o,n=fixture();n["release"]+=b" "
  with self.assertRaises(ValueError):verify(o,n)
