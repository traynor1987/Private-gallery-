"""Host-only tests for authenticated Build 110 V4 and preparation inputs."""
import hashlib
import json
from io import BytesIO
from pathlib import Path
import sys
import unittest
import warnings
from unittest.mock import patch
from zipfile import ZipFile, ZipInfo

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import novaos_build110_rehearsal_inputs as inputs
import novaos_build110_rehearsal_pins as pins
import novaos107_rehearsal_artifact as archives
from novaos_build100_evidence import ArtifactPin

ROOT = Path(__file__).resolve().parents[2]
EVIDENCE = ROOT / "docs/novaos2/release-controls/build110-preparation"


class ExactV4Certification(unittest.TestCase):
    def setUp(self):
        self.raw = (EVIDENCE / "certification-receipt.json").read_bytes()

    def test_actual_v4_certification(self):
        record = inputs.verify_certification_receipt(self.raw)
        self.assertEqual((record["product_source"], record["product_tree"]),
                         (pins.CANDIDATE, pins.CANDIDATE_TREE))
        self.assertEqual((record["android_cases"], record["jvm_cases"]), (1680, 1260))
        self.assertEqual([row["attempt"] for row in record["shards"]], [2,2,1,2,2,1,1,1])

    def test_byte_changes_rejected(self):
        for raw in (self.raw + b" ", self.raw.replace(b'"PASS"', b'"FAIL"', 1)):
            with self.subTest(length=len(raw)), self.assertRaises(ValueError):
                inputs.verify_certification_receipt(raw)

    def test_semantic_changes_rejected_even_with_changed_digest_pin(self):
        edits = (
            lambda r: r.update(product_source="0"*40),
            lambda r: r.update(product_tree="0"*40),
            lambda r: r.update(attempt=1),
            lambda r: r.update(android_cases=1679),
            lambda r: r.update(jvm_cases=1259),
            lambda r: r["shards"][0].update(attempt=1),
            lambda r: r["attempt_history"][0]["shards"][0].update(conclusion="failure"),
            lambda r: r["fixtures"].update(backup_restart_boundaries=7),
            lambda r: r["prepare"].update(artifact_id=17979975790),
        )
        for index, edit in enumerate(edits):
            record = json.loads(self.raw)
            edit(record)
            bad = json.dumps(record).encode()
            with self.subTest(index=index), patch.multiple(inputs, CERT_RECEIPT=hashlib.sha256(bad).hexdigest(),
                                                           CERT_RECEIPT_BYTES=len(bad)), self.assertRaises(ValueError):
                inputs.verify_certification_receipt(bad)

    def test_all_original_failures_are_not_certified(self):
        history = inputs.certification_history()
        failures = {name for name, _, outcome in history[1] if outcome == "failure"}
        reruns = {name for name, _, outcome in history[2] if outcome == "success"}
        self.assertEqual(failures, reruns)
        self.assertEqual(failures, {"Android 17 security shard " + str(number) for number in (1, 2, 4, 5)})
        self.assertEqual(len(history[1]), 8)


class ExactPreparation(unittest.TestCase):
    def test_complete_pins(self):
        inputs.require_complete_pinset()

    def test_pending_pins_reject_before_preparation_api_access(self):
        class NoAPI:
            def get(self, *args, **kwargs):
                raise AssertionError("must fail before calling GitHub")
        with patch.object(inputs, "APP_ARTIFACT", None), self.assertRaisesRegex(ValueError, "not been authenticated"):
            inputs.preparation(NoAPI())

    def test_replayed_preparation_is_rejected(self):
        # A separately authenticated successful one-shot run cannot be swapped
        # for a rerun, even by the owner.
        with patch.object(inputs, "require_complete_pinset"), patch.object(
                inputs, "verified_run", return_value={"run_attempt": 2}), self.assertRaisesRegex(
                ValueError, "first exact owner run"):
            inputs.preparation(None)

    def test_actual_app_and_producer(self):
        raw = (EVIDENCE / "unsigned-package-receipt.json").read_bytes()
        producer = (EVIDENCE / "producer-reuse.json").read_bytes()
        result = inputs.verify_app_receipt(raw, producer)
        self.assertEqual(result["identity"]["sha256"], pins.APP_SHA256)
        self.assertTrue(result["apk_retained"])
        self.assertEqual(result["identity"]["versionCode"], 110)
        for pair in ((raw + b" ", producer), (raw, producer + b" ")):
            with self.assertRaises(ValueError):
                inputs.verify_app_receipt(*pair)

    def test_actual_fixture(self):
        raw = (EVIDENCE / "fixture-inputs.json").read_bytes()
        result = inputs.verify_fixture_receipt(raw)
        self.assertEqual(result["instrumentation_sha256"], pins.FIXTURE_SHA256)
        self.assertEqual(result["baseline"], pins.BASELINE)
        self.assertEqual(result["prior_109_fixture_sha256"], pins.FIXTURE_109_SHA256)
        with self.assertRaises(ValueError):
            inputs.verify_fixture_receipt(raw + b" ")

    def test_exact_unsigned_package_contract(self):
        raw = (EVIDENCE / "unsigned-package-receipt.json").read_bytes()
        producer = (EVIDENCE / "producer-reuse.json").read_bytes()
        edits = (
            lambda r: r["identity"].update(signed=True),
            lambda r: r["identity"].update(versionCode=109),
            lambda r: r["identity"].update(versionName="2.6.6"),
            lambda r: r["checks"].remove("lint"),
            lambda r: r["identity"].update(merged_manifest_contract_sha256="0"*64),
            lambda r: r["identity"].update(source_manifest_declarations_checked=73),
        )
        for index, edit in enumerate(edits):
            record = json.loads(raw)
            edit(record)
            bad = json.dumps(record).encode()
            with self.subTest(index=index), patch.object(inputs, "APP_RECEIPT", hashlib.sha256(bad).hexdigest()), self.assertRaises(ValueError):
                inputs.verify_app_receipt(bad, producer)

    def test_wrong_baseline_fixture_even_with_matching_digest(self):
        record = json.loads((EVIDENCE / "fixture-inputs.json").read_bytes())
        record["baseline"] = "0"*40
        bad = json.dumps(record).encode()
        with patch.object(inputs, "FIXTURE_RECEIPT", hashlib.sha256(bad).hexdigest()), self.assertRaises(ValueError):
            inputs.verify_fixture_receipt(bad)


class MetadataProvenance(unittest.TestCase):
    def test_wrong_archive_metadata_rejected(self):
        run = {"id": pins.CERT_RUN, "head_sha": pins.CERT_SOURCE, "head_branch": pins.CERT_BRANCH}
        identity, name, digest, size = pins.CERT_AGG_ARTIFACT, "novaos-security-aggregate-attempt-2", pins.CERT_AGG_ARCHIVE, pins.CERT_AGG_ARCHIVE_SIZE
        meta = {"id": identity, "name": name, "digest": "sha256:" + digest,
                "size_in_bytes": size, "expired": False, "workflow_run":
                {"id": run["id"], "head_sha": run["head_sha"], "head_branch": run["head_branch"],
                 "repository_id": 1374324372, "head_repository_id": 1374324372}}
        class API:
            def __init__(self, record):
                self.record = record
            def get(self, path):
                if path != f"actions/artifacts/{identity}":
                    raise AssertionError("unexpected endpoint")
                return self.record
        self.assertEqual(inputs.verify_artifact_metadata(API(meta), run, identity, name, digest, size, catalog=[meta]), meta)
        wrongs = ({**meta, "expired": True}, {**meta, "size_in_bytes": size+1}, {**meta, "digest": "sha256:"+"0"*64},
                  {**meta, "workflow_run": {**meta["workflow_run"], "head_repository_id": 1}},
                  {**meta, "workflow_run": {**meta["workflow_run"], "head_branch": "wrong"}})
        for bad in wrongs:
            with self.assertRaises(ValueError):
                inputs.verify_artifact_metadata(API(bad), run, identity, name, digest, size)
        with self.assertRaises(ValueError):
            inputs.verify_artifact_metadata(API(meta), run, identity, name, digest, size, catalog=[meta, meta])


class StrictArchiveLayout(unittest.TestCase):
    def test_reject_unexpected_path_symlink_or_excess_expanded_bytes(self):
        def archive(entries):
            buffer = BytesIO()
            with ZipFile(buffer, "w") as z:
                for name, data in entries:
                    z.writestr(name, data)
            return buffer.getvalue()

        name = "receipt.json"
        pin = ArtifactPin(1, 1, 2, 3, "0"*64)
        valid = archive([(name, b"abc")])
        with patch.object(archives, "authenticated_archive", return_value=(valid, {})):
            self.assertEqual(archives.artifact(None, {}, {}, pin, "archive", "upload", {name}, 4), {name: b"abc"})
        symlink = ZipInfo(name)
        symlink.create_system = 3
        symlink.external_attr = 0o120777 << 16
        with warnings.catch_warnings():
            warnings.simplefilter("ignore", UserWarning)
            duplicate = archive([(name, b"a"), (name, b"b")])
        invalid = (duplicate, archive([("../receipt.json", b"abc")]), archive([(name, b"abc"), ("extra", b"x")]),
                   archive([(symlink, b"abc")]), archive([(name, b"abcde")]))
        for data in invalid:
            with patch.object(archives, "authenticated_archive", return_value=(data, {})), self.assertRaises(ValueError):
                archives.artifact(None, {}, {}, pin, "archive", "upload", {name}, 4)




if __name__ == "__main__":
    unittest.main()
