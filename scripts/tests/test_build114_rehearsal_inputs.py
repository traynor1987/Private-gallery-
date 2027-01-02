"""Host-only tests of exact retained custody and fail-closed final admission."""
import io,json,unittest
from unittest.mock import patch
from hashlib import sha256
from zipfile import ZipFile
from novaos_build114_rehearsal_inputs import *

class Inputs(unittest.TestCase):
    def test_incomplete_certification_blocks(self):
        with patch.dict(require_complete_pinset.__globals__, {"CERT_ATTEMPT":None}):
            with self.assertRaises(ValueError):require_complete_pinset()
    def test_nested_archive_mismatch(self):
        data=io.BytesIO()
        with ZipFile(data,"w") as z:z.writestr("unsigned-114.apk",b"not real")
        b=data.getvalue()
        self.assertEqual(read_original_archive(b,len(b),sha256(b).hexdigest(),{"unsigned-114.apk"},100),
                         {"unsigned-114.apk":b"not real"})
        for length,digest,names in [(len(b),"0"*64,{"unsigned-114.apk"}),(len(b)+1,sha256(b).hexdigest(),{"unsigned-114.apk"}),(len(b),sha256(b).hexdigest(),{"different"})]:
            with self.assertRaises(ValueError):read_original_archive(b,length,digest,names,100)
    def test_preservation_receipt_wrong_chain_fails_before_unpack(self):
        data={"18429700810.zip":b"x","18428878301.zip":b"y","preservation-receipt.json":b'{"signed":true}'}
        with self.assertRaises(ValueError):preserved_application(data)
    def test_fixture_receipt_digest_rejects_substitution(self):
        with self.assertRaises(ValueError):verify_fixture_receipt(b'{}')
    def test_original_apk_and_fixture_hashes_are_distinct(self):
        self.assertEqual(len({APP_SHA256,FIXTURE_SHA256,BASELINE_SHA256}),3)

if __name__=="__main__":unittest.main()
