import hashlib, io, json, os, pathlib, tarfile, tempfile, unittest
import recipient_source_preflight as p
class PreflightTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory(); self.root=pathlib.Path(self.tmp.name)
        self.archive=self.root/'source.tar.gz'; self.expected={'COPYING.MPL2':hashlib.sha256(b'license\n').hexdigest()}
    def tearDown(self): self.tmp.cleanup()
    def tar(self, entries):
        with tarfile.open(self.archive,'w:gz') as t:
            for name,body,kind in entries:
                info=tarfile.TarInfo(name)
                if kind=='file':
                    info.size=len(body); t.addfile(info,io.BytesIO(body))
                elif kind=='link':
                    info.type=tarfile.SYMTYPE; info.linkname=body; t.addfile(info)
                else:
                    info.type=tarfile.FIFOTYPE; t.addfile(info)
        b=self.archive.read_bytes()
        return hashlib.sha256(b).hexdigest(),hashlib.sha512(b).hexdigest()
    def check(self, pins):
        return p.verify_archive(self.archive,pins[0],pins[1],'eigen-test',self.expected)
    def test_exact_archive_read_only(self):
        a=self.tar([('eigen-test/COPYING.MPL2',b'license\n','file'),('eigen-test/src/a.h',b'code','file')])
        before=self.archive.read_bytes(); r=self.check(a)
        self.assertEqual(r['copying_sha256'],self.expected); self.assertEqual(r['regular_file_count'],2)
        self.assertEqual(self.archive.read_bytes(),before); self.assertEqual(list(self.root.iterdir()),[self.archive])
    def test_wrong_digest(self):
        a=self.tar([('eigen-test/COPYING.MPL2',b'license\n','file')]); self.assertRaises(ValueError,self.check,('0'*64,a[1]))
        self.assertRaises(ValueError,self.check,(a[0],'0'*128))
    def test_missing_copying(self):
        a=self.tar([('eigen-test/src/a',b'code','file')]); self.assertRaises(ValueError,self.check,a)
    def test_wrong_copying(self):
        a=self.tar([('eigen-test/COPYING.MPL2',b'other','file')]); self.assertRaises(ValueError,self.check,a)
    def test_duplicate(self):
        a=self.tar([('eigen-test/COPYING.MPL2',b'license\n','file')]*2); self.assertRaises(ValueError,self.check,a)
    def test_traversal(self):
        for bad in ('../x','/root/x','eigen-test/../x','other-root/x','eigen-test//x','eigen-test/a\\b'):
            a=self.tar([('eigen-test/COPYING.MPL2',b'license\n','file'),(bad,b'bad','file')])
            self.assertRaises(ValueError,self.check,a)
    def test_safe_link_no_follow(self):
        a=self.tar([('eigen-test/COPYING.MPL2',b'license\n','file'),('eigen-test/alias','COPYING.MPL2','link')])
        self.assertEqual(self.check(a)['link_count'],1)
    def test_unsafe_link(self):
        a=self.tar([('eigen-test/COPYING.MPL2',b'license\n','file'),('eigen-test/alias','../escape','link')])
        self.assertRaises(ValueError,self.check,a)
    def test_special_file(self):
        a=self.tar([('eigen-test/COPYING.MPL2',b'license\n','file'),('eigen-test/fifo',b'','special')])
        self.assertRaises(ValueError,self.check,a)
    def test_license_link_refused(self):
        a=self.tar([('eigen-test/COPYING.MPL2','src/a','link'),('eigen-test/src/a',b'license\n','file')])
        self.assertRaises(ValueError,self.check,a)
    def test_notice_exact_missing_modified_symlink(self):
        n=self.root/'notice.txt'; n.write_bytes(b'abc'); expected=hashlib.sha256(b'abc').hexdigest()
        self.assertEqual(p.verify_notice(self.root,'notice.txt',expected),expected)
        self.assertRaises(ValueError,p.verify_notice,self.root,'notice.txt','0'*64)
        self.assertRaises((ValueError,OSError),p.verify_notice,self.root,'missing.txt',expected)
        n.unlink(); (self.root/'real').write_bytes(b'abc'); n.symlink_to(self.root/'real')
        self.assertRaises((ValueError,OSError),p.verify_notice,self.root,'notice.txt',expected)
        self.assertRaises(ValueError,p.verify_notice,self.root,'../notice.txt',expected)
    def test_archive_symlink_refused(self):
        a=self.tar([('eigen-test/COPYING.MPL2',b'license\n','file')]); other=self.root/'real'; self.archive.rename(other); self.archive.symlink_to(other)
        self.assertRaises((ValueError,OSError),self.check,a)
if __name__=='__main__': unittest.main()
