from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
import no_binary_witness as w

class WitnessTests(unittest.TestCase):
    def setUp(self):
        self.tmp = TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.app = self.root / "app.fixture"; self.app.write_bytes(b"synthetic-app")
        self.test = self.root / "test.fixture"; self.test.write_bytes(b"synthetic-instrumentation")
        self.record = dict(w.FIXED, **{k:"a"*64 for k in w.SHA_FIELDS},
                           **{k:"b"*40 for k in w.COMMIT_FIELDS},
                           run_id=123, prepare_job_id=456)
        for p, prefix in ((self.app,"app"), (self.test,"instrumentation")):
            self.record[prefix+"_size"] = p.stat().st_size
            self.record[prefix+"_sha256"] = sha256(p.read_bytes()).hexdigest()
        self.raw = w.canonical(self.record)
    def check(self, raw=None, expected=None, app=None, test=None):
        return w.check_local_rebuild(self.raw if raw is None else raw,
                                     self.raw if expected is None else expected,
                                     self.app if app is None else app,
                                     self.test if test is None else test)
    def test_same_original_and_bytes(self):
        self.assertIsNone(self.check())
    def test_changed_app_and_instrumentation(self):
        for p in (self.app,self.test):
            original = p.read_bytes()
            for changed in (b"short", b"X"*len(original)):
                p.write_bytes(changed)
                with self.assertRaises(ValueError): self.check()
            p.write_bytes(original)
    def test_other_origin_or_scope_cannot_repin(self):
        for key, other in (("run_id",124),("prepare_job_id",457),("source","c"*40),
                           ("signer_sha256","e"*64),("canonical_plan_sha256","f"*64)):
            modified = w.canonical(dict(self.record, **{key:other}))
            with self.assertRaises(ValueError): self.check(raw=modified)
    def test_unknown_duplicate_or_noncanonical_refused(self):
        for raw in (w.canonical(dict(self.record, extra="text")),
                    self.raw[:-2]+b',"run_id":123}\n', self.raw+b"\n", b" "*9000):
            with self.assertRaises(ValueError):self.check(raw=raw)
    def test_types_and_fixed_attempt(self):
        for key,val in (("run_id",True),("prepare_attempt",2),("owner_id",1),
                        ("app_size",0),("admission_sha256","0"*64),
                        ("repository","other/repo"),("app_sha256","A"*64)):
            with self.assertRaises(ValueError):self.check(raw=w.canonical(dict(self.record,**{key:val})))
    def test_symlink_refused(self):
        p=self.root/"link";p.symlink_to(self.app)
        with self.assertRaises(OSError):self.check(app=p)

if __name__ == "__main__": unittest.main()
