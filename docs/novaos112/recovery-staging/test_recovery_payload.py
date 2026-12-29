import tempfile, unittest
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED, ZIP_STORED
from recovery_payload import compare, compare_test
class TestPayload(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory(); self.addCleanup(self.temp.cleanup)
        self.a=Path(self.temp.name)/'old.apk'; self.b=Path(self.temp.name)/'new.apk'
        self.entries={'AndroidManifest.xml':b'manifest','classes.dex':b'code','assets/models/x':b'model','META-INF/services/x':b'provider'}
        self.write(self.a)
    def write(self,p,entries=None,method=ZIP_DEFLATED,comment=b''):
        with ZipFile(p,'w',compression=method) as z:
            for k,v in (entries if entries is not None else self.entries).items(): z.writestr(k,v)
            z.comment=comment
    def test_same_payload_different_container(self):
        self.write(self.b,comment=b'container changed'); self.assertEqual(compare(self.a,self.b),4)
    def test_every_payload_change_rejected(self):
        for k in self.entries:
            with self.subTest(k=k):
                self.write(self.b,{**self.entries,k:b'changed'})
                with self.assertRaises(ValueError): compare(self.a,self.b)
    def test_added_removed_or_unsafe_rejected(self):
        for d in [{**self.entries,'extra':b'new'},{k:v for k,v in self.entries.items() if k!='assets/models/x'},{**self.entries,'../escape':b'bad'}]:
            self.write(self.b,d)
            with self.assertRaises(ValueError): compare(self.a,self.b)
    def test_compression_method_change_rejected(self):
        self.write(self.b,method=ZIP_STORED)
        with self.assertRaises(ValueError): compare(self.a,self.b)
    def test_test_payload_requires_dex_only_change(self):
        self.write(self.b,comment=b'other signer')
        with self.assertRaises(ValueError): compare_test(self.a,self.b)
        self.write(self.b,{**self.entries,'classes.dex':b'corrected code'})
        self.assertEqual(compare_test(self.a,self.b),['classes.dex'])
        self.write(self.b,{**self.entries,'classes.dex':b'corrected code','assets/models/x':b'other'})
        with self.assertRaises(ValueError): compare_test(self.a,self.b)
if __name__=='__main__': unittest.main()
