import copy
import json
import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
from novaos_build106_rehearsal_evidence import validate_receipt, read_receipt, PIN

FIXTURE = pathlib.Path(__file__).with_name("build106-aggregate-receipt.fixture.json")

class RehearsalEvidenceTest(unittest.TestCase):
    def test_real_aggregate_receipt(self):
        self.assertEqual(read_receipt(FIXTURE.read_bytes())["android_cases"], 1452)

    def reject(self, change):
        receipt = json.loads(FIXTURE.read_bytes())
        change(receipt)
        with self.assertRaises(ValueError):
            validate_receipt(receipt)

    def test_rejects_wrong_product(self):
        self.reject(lambda r: r.update(product_source="0"*40))

    def test_rejects_wrong_overlay(self):
        self.reject(lambda r: r.update(source=r["product_source"]))

    def test_rejects_missing_shard(self):
        self.reject(lambda r: r["shards"].pop())

    def test_rejects_duplicate_shard(self):
        self.reject(lambda r: r["shards"][0].update(shard=2))

    def test_rejects_wrong_retry(self):
        self.reject(lambda r: r["shards"][5].update(attempt=1))

    def test_rejects_undercoverage(self):
        self.reject(lambda r: r.update(jvm_cases=927))

    def test_rejects_wrong_digest(self):
        self.reject(lambda r: r["shards"][0].update(artifact_digest="sha256:"+"0"*64))

    def test_rejects_missing_protected_tor(self):
        self.reject(lambda r: r["fixtures"]["tor_origin_completed_gets"].clear())

    def test_rejects_wrong_focused_release(self):
        self.reject(lambda r: r["focused_preview"]["unsigned_release"].update(apk_sha256="0"*64))

    def test_rejects_duplicate_json_key(self):
        with self.assertRaises(ValueError):
            read_receipt(b'{"schema":1,"schema":1}')

    def test_rejects_any_byte_change(self):
        with self.assertRaises(ValueError):
            read_receipt(FIXTURE.read_bytes()+b" ")
