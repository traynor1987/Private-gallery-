from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
import tarfile
import unittest
from eigen_headers import inventory, status_eigen

class Tests(unittest.TestCase):
    def setUp(self):
        temp=TemporaryDirectory(); self.addCleanup(temp.cleanup); self.root=Path(temp.name)
        self.archive=self.root/'src.tar.gz'; self.include=self.root/'include'
        with tarfile.open(self.archive,'w:gz') as tar:
            for name,data in [('Eigen/Core',b'original'),('unsupported/Eigen/Foo',b'foo')]:
                item=tarfile.TarInfo('src/'+name);item.size=len(data);tar.addfile(item,BytesIO(data))
        for prefix in ('','eigen3/'):
            for name,data in [('Eigen/Core',b'original'),('unsupported/Eigen/Foo',b'foo')]:
                file=self.include/(prefix+name);file.parent.mkdir(parents=True,exist_ok=True);file.write_bytes(data)
    def test_exact_two_copies(self):
        x=inventory(self.archive,self.include)
        self.assertEqual(x['unchanged_both_copies'],2);self.assertEqual(x['differences'],[])
    def test_modified_missing_and_unmapped(self):
        (self.include/'Eigen/Core').write_bytes(b'changed')
        (self.include/'eigen3/unsupported/Eigen/Foo').unlink()
        (self.include/'Eigen/New').write_bytes(b'new')
        x=inventory(self.archive,self.include)
        self.assertEqual(x['unchanged_both_copies'],0);self.assertEqual(len(x['differences']),3)
        self.assertIsNone(x['differences'][1]['upstream_sha256'])
    def test_symlink_and_unexpected_file_refused(self):
        bad=self.include/'other.h';bad.write_text('bad')
        with self.assertRaises(ValueError):inventory(self.archive,self.include)
        bad.unlink();bad.symlink_to(self.include/'Eigen/Core')
        with self.assertRaises(ValueError):inventory(self.archive,self.include)
    def test_status_exact_identity(self):
        status=self.root/'status';status.write_text('Package: eigen3\nVersion: 3.4.0\nPort-Version: 5\nArchitecture: x64-android\nAbi: example\nStatus: install ok installed\n')
        self.assertEqual(status_eigen(status,'x64-android'),'example')
        with self.assertRaises(ValueError):status_eigen(status,'arm64-android')
if __name__=='__main__':unittest.main()
