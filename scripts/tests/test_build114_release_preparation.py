import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from hashlib import sha256
from io import BytesIO
from zipfile import ZipFile
from novaos_build114_release_preparation import read_exact,unzip,check_run,PRESERVATION,REPOSITORY,OWNER

class Preparation(unittest.TestCase):
    def test_hash_and_size(self):
        with TemporaryDirectory() as d:
            p=Path(d)/"artifact";p.write_bytes(b"123")
            self.assertEqual(read_exact(p,3,sha256(b"123").hexdigest()),b"123")
            for n,h in [(4,sha256(b"123").hexdigest()),(3,"0"*64)]:
                with self.assertRaises(ValueError): read_exact(p,n,h)
    def test_inventory_and_bound(self):
        b=BytesIO()
        with ZipFile(b,"w") as z:z.writestr("x",b"abc")
        self.assertEqual(unzip(b.getvalue(),{"x"},3),{"x":b"abc"})
        for names,limit in [({"y"},3),({"x"},2)]:
            with self.assertRaises(ValueError):unzip(b.getvalue(),names,limit)
    def test_owner_run_gate(self):
        rid,w,src,branch,*_=PRESERVATION
        r=dict(id=rid,workflow_id=w,head_sha=src,head_branch=branch,event="push",
          repository={"id":REPOSITORY},head_repository={"id":REPOSITORY},actor={"id":OWNER},
          triggering_actor={"id":OWNER},run_attempt=1,status="completed",conclusion="success")
        check_run(r,PRESERVATION,success=True)
        for k,v in [("head_sha","0"*40),("run_attempt",2),("conclusion","failure"),("triggering_actor",{"id":0})]:
            with self.assertRaises(ValueError):check_run({**r,k:v},PRESERVATION,success=True)
