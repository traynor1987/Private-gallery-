"""Host-only tests for authenticated Build 112 mixed-origin and preparation evidence."""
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
import novaos_build112_rehearsal_inputs as inputs
import novaos_build112_rehearsal_pins as pins
import novaos107_rehearsal_artifact as archives
from novaos_build100_evidence import ArtifactPin

ROOT = Path(__file__).resolve().parents[2]
EVIDENCE = ROOT / "docs/novaos2/release-controls/build112-preparation"


class ExactMixedOriginEvidence(unittest.TestCase):
    def setUp(self):
        self.raw = (EVIDENCE / "hosted-receipt.json").read_bytes()

    def test_actual_mixed_origin_receipt(self):
        record = inputs.verify_mixed_receipt(self.raw)
        normal, recovery = record["normal"], record["recovery"]
        self.assertEqual((normal["product_and_scope"]["product_source"], normal["product_and_scope"]["product_tree"]),
                         (pins.CANDIDATE, pins.CANDIDATE_TREE))
        self.assertEqual((record["inventory"]["unique_android"], record["inventory"]["unique_jvm"]), (1729, 1346))
        self.assertEqual((record["inventory"]["retained_android"], record["inventory"]["recovered_android"]), (1499, 230))
        self.assertEqual([row["attempt"] for row in normal["retained"]], [1,2,1,1,1,1,2])
        self.assertEqual(record["decision"], "PASS_EVIDENCE_ONLY")
        self.assertFalse(record["normal_aggregate_pass"])
        self.assertFalse(record["production_authorization"])
        self.assertEqual(recovery["execution"]["source"], pins.RECOVERY_SOURCE)
        self.assertNotEqual(recovery["execution"]["source"], normal["source"])

    def test_byte_changes_rejected(self):
        for raw in (self.raw + b" ", self.raw.replace(b'PASS_EVIDENCE_ONLY', b'FAIL_EVIDENCE_ONLY', 1)):
            with self.subTest(length=len(raw)), self.assertRaises(ValueError):
                inputs.verify_mixed_receipt(raw)

    def test_semantic_changes_rejected_even_with_changed_digest_pin(self):
        edits = (
            lambda r: r.update(decision="PASS"),
            lambda r: r.update(scope="NORMAL_CERTIFICATION"),
            lambda r: r.update(normal_aggregate_pass=True),
            lambda r: r.update(normal_aggregate_artifact=18178007953),
            lambda r: r.update(production_authorization=True),
            lambda r: r["normal"]["product_and_scope"].update(product_source="0"*40),
            lambda r: r["normal"]["product_and_scope"].update(product_tree="0"*40),
            lambda r: r["normal"].update(latest_attempt=1),
            lambda r: r["normal"].update(aggregate_conclusion="success"),
            lambda r: r["inventory"].update(unique_android=1710),
            lambda r: r["inventory"].update(unique_jvm=1291),
            lambda r: r["normal"]["retained"][1].update(attempt=1),
            lambda r: r["normal"]["retained"][1].update(job_id=r["normal"]["retained"][0]["job_id"]),
            lambda r: r["normal"]["original_failed_shard8_attempts"][0].update(conclusion="success"),
            lambda r: r["recovery"]["execution"].update(attempt=2),
            lambda r: r["recovery"].update(execution_plan_scope="NORMAL_CERTIFICATION"),
            lambda r: r["recovery"]["app_and_test_payload_proof"].update(scope="NORMAL_CERTIFICATION"),
            lambda r: r["recovery"]["compiled_test_class_proof"].update(scope="NORMAL_CERTIFICATION"),
            lambda r: r["live_read_only_proof"]["run_attempts"][0].update(conclusion="success"),
            lambda r: r["live_read_only_proof"]["artifacts"][0].update(job_id=1),
            lambda r: r["live_read_only_proof"].update(original_aggregate_attempt1_conclusion="success"),
            lambda r: r["correction"].update(source="0"*40),
        )
        for index, edit in enumerate(edits):
            record = json.loads(self.raw)
            edit(record)
            bad = json.dumps(record).encode()
            with self.subTest(index=index), patch.multiple(inputs, MIXED_RECEIPT=hashlib.sha256(bad).hexdigest(),
                                                           MIXED_RECEIPT_BYTES=len(bad)), self.assertRaises(ValueError):
                inputs.verify_mixed_receipt(bad)

    def test_failed_normal_and_recovered_origin_are_never_normal_certification(self):
        record = inputs.verify_mixed_receipt(self.raw)
        normal, recovery = record["normal"], record["recovery"]
        self.assertEqual(normal["conclusion"], "failure")
        self.assertEqual(normal["aggregate_conclusion"], "failure")
        self.assertEqual([x["conclusion"] for x in normal["original_failed_shard8_attempts"]], ["failure", "failure"])
        self.assertEqual([x["attempt"] for x in normal["original_failed_shard8_attempts"]], [1, 2])
        self.assertEqual(recovery["execution"]["attempt"], 1)
        self.assertEqual(recovery["execution_plan_scope"], "SHARD8_RECOVERY_EXECUTION_NOT_CERTIFICATION")
        self.assertIsNone(record["normal_aggregate_artifact"])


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
        self.assertEqual(result["identity"]["versionCode"], 112)
        for pair in ((raw + b" ", producer), (raw, producer + b" ")):
            with self.assertRaises(ValueError):
                inputs.verify_app_receipt(*pair)

    def test_actual_fixture(self):
        raw = (EVIDENCE / "fixture-inputs.json").read_bytes()
        result = inputs.verify_fixture_receipt(raw)
        self.assertEqual(result["instrumentation_sha256"], pins.FIXTURE_SHA256)
        self.assertEqual(result["baseline"], pins.BASELINE)
        self.assertEqual(result["prior_109_fixture_sha256"], pins.FIXTURE_109_SHA256)
        self.assertEqual(result["prior_111_fixture_sha256"], pins.FIXTURE_111_SHA256)
        self.assertEqual(result["baseline_product"], pins.BASELINE_PRODUCT)
        with self.assertRaises(ValueError):
            inputs.verify_fixture_receipt(raw + b" ")

    def test_exact_unsigned_package_contract(self):
        raw = (EVIDENCE / "unsigned-package-receipt.json").read_bytes()
        producer = (EVIDENCE / "producer-reuse.json").read_bytes()
        edits = (
            lambda r: r["identity"].update(signed=True),
            lambda r: r["identity"].update(versionCode=110),
            lambda r: r["identity"].update(versionName="2.6.7"),
            lambda r: r["checks"].remove("lint"),
            lambda r: r["identity"].update(merged_manifest_contract_sha256="0"*64),
            lambda r: r["identity"].update(source_manifest_declarations_checked=76),
        )
        for index, edit in enumerate(edits):
            record = json.loads(raw)
            edit(record)
            bad = json.dumps(record).encode()
            with self.subTest(index=index), patch.object(inputs, "APP_RECEIPT", hashlib.sha256(bad).hexdigest()), self.assertRaises(ValueError):
                inputs.verify_app_receipt(bad, producer)

    def test_changed_producer_contract_even_with_matching_digest(self):
        raw = (EVIDENCE / "unsigned-package-receipt.json").read_bytes()
        for key, wrong in (("run", 1), ("artifact_id", 1), ("scope", "NORMAL_CERTIFICATION"),
                           ("bundle_sha256", "0"*64), ("source", "0"*40), ("wrapper", "0"*40)):
            producer = json.loads((EVIDENCE / "producer-reuse.json").read_bytes())
            producer[key] = wrong
            bad = json.dumps(producer).encode()
            with self.subTest(key=key), patch.object(inputs, "PRODUCER_RECEIPT", hashlib.sha256(bad).hexdigest()), self.assertRaises(ValueError):
                inputs.verify_app_receipt(raw, bad)

    def test_changed_fixture_provenance_even_with_matching_digest(self):
        for key, wrong in (("baseline_product", "0"*40), ("baseline_tree", "0"*40),
                           ("source", "0"*40), ("prior_111_fixture_sha256", "0"*64),
                           ("fixture_sha256", "0"*64), ("instrumentation_sha256", "0"*64)):
            record = json.loads((EVIDENCE / "fixture-inputs.json").read_bytes())
            record[key] = wrong
            bad = json.dumps(record).encode()
            with self.subTest(key=key), patch.object(inputs, "FIXTURE_RECEIPT", hashlib.sha256(bad).hexdigest()), self.assertRaises(ValueError):
                inputs.verify_fixture_receipt(bad)

    def test_wrong_baseline_fixture_even_with_matching_digest(self):
        record = json.loads((EVIDENCE / "fixture-inputs.json").read_bytes())
        record["baseline"] = "0"*40
        bad = json.dumps(record).encode()
        with patch.object(inputs, "FIXTURE_RECEIPT", hashlib.sha256(bad).hexdigest()), self.assertRaises(ValueError):
            inputs.verify_fixture_receipt(bad)


class MetadataProvenance(unittest.TestCase):
    def test_wrong_archive_metadata_rejected(self):
        run = {"id": pins.MIXED_RUN, "head_sha": pins.MIXED_SOURCE, "head_branch": pins.MIXED_BRANCH}
        identity, name, digest, size = pins.MIXED_ARTIFACT, inputs.MIXED_NAME, pins.MIXED_ARCHIVE, pins.MIXED_ARCHIVE_SIZE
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


class OriginAntiReplay(unittest.TestCase):
    def setUp(self):
        self.owner = {"type": "User", "login": "traynor1987", "id": 16270479}
        repo = {"id": 1374324372, "full_name": "traynor1987/Private-gallery-"}
        self.run = {"id": pins.NORMAL_RUN, "workflow_id": pins.NORMAL_WORKFLOW_ID, "path": pins.NORMAL_WORKFLOW,
                    "head_sha": pins.NORMAL_SOURCE, "head_commit": {"tree_id": pins.NORMAL_TREE},
                    "head_branch": pins.NORMAL_BRANCH, "event": "push", "status": "completed",
                    "conclusion": "failure", "run_attempt": 2, "actor": self.owner, "triggering_actor": self.owner,
                    "repository": repo, "head_repository": repo}
        self.workflow = {"id": pins.NORMAL_WORKFLOW_ID, "path": pins.NORMAL_WORKFLOW, "state": "active"}

    def api(self, mapping):
        class Fake:
            def get(self, path):
                return mapping[path]
        return Fake()

    def failed_origin(self, run):
        api = self.api({f"actions/runs/{pins.NORMAL_RUN}": run,
                        f"actions/workflows/{pins.NORMAL_WORKFLOW_ID}": self.workflow})
        return inputs.origin_run(api, pins.NORMAL_RUN, pins.NORMAL_WORKFLOW_ID, pins.NORMAL_WORKFLOW,
                                 pins.NORMAL_SOURCE, pins.NORMAL_TREE, pins.NORMAL_BRANCH, 2, "failure")

    def test_failed_origin_must_remain_failed(self):
        self.assertEqual(self.failed_origin(self.run), self.run)
        for key, value in (("conclusion", "success"), ("head_sha", "0"*40), ("run_attempt", 3),
                           ("head_commit", {"tree_id": "0"*40})):
            with self.subTest(key=key), self.assertRaises(ValueError):
                self.failed_origin({**self.run, key: value})

    def test_failed_origin_cannot_change_owner_or_repository(self):
        for key, value in (("actor", {**self.owner, "id": 1}), ("triggering_actor", {**self.owner, "login": "other"}),
                           ("head_repository", {"id": 1, "full_name": "other/repo"})):
            with self.subTest(key=key), self.assertRaises(ValueError):
                self.failed_origin({**self.run, key: value})

    def test_recovery_rerun_rejected(self):
        fake = {"run_attempt": 2, "actor": self.owner, "triggering_actor": self.owner}
        with patch.object(inputs, "verified_run", return_value=fake), self.assertRaises(ValueError):
            inputs.origin_run(None, pins.RECOVERY_RUN, pins.RECOVERY_WORKFLOW_ID, pins.RECOVERY_WORKFLOW,
                              pins.RECOVERY_SOURCE, pins.RECOVERY_TREE, pins.RECOVERY_BRANCH, 1, "success")

    def test_original_attempt_cannot_be_relabelled(self):
        path = f"actions/runs/{pins.NORMAL_RUN}/attempts/1"
        first = {**self.run, "run_attempt": 1}
        self.assertEqual(inputs.original_attempt(self.api({path: first}), self.run, 1, "failure"), first)
        for key, value in (("run_attempt", 2), ("conclusion", "success"), ("head_sha", "0"*40),
                           ("actor", {**self.owner, "id": 1})):
            with self.subTest(key=key), self.assertRaises(ValueError):
                inputs.original_attempt(self.api({path: {**first, key: value}}), self.run, 1, "failure")

    def test_origin_job_cannot_be_swapped_or_relabelled(self):
        job_id = pins.NORMAL_RETRY_AGG_JOB
        name = "Aggregate Android 17 security shards"
        step = "Authenticate and aggregate security evidence"
        job = {"id": job_id, "name": name, "run_id": pins.NORMAL_RUN, "run_attempt": 2,
               "head_sha": pins.NORMAL_SOURCE, "head_branch": pins.NORMAL_BRANCH,
               "status": "completed", "conclusion": "failure",
               "steps": [{"name": step, "status": "completed", "conclusion": "failure"}]}
        def authenticate(live, listed):
            with patch.object(inputs, "paged_items", return_value=listed):
                return inputs.origin_job(self.api({f"actions/jobs/{job_id}": live}), self.run, 2,
                                         job_id, name, "failure", {step: "failure"})
        self.assertEqual(authenticate(job, [job]), job)
        for live, listed in (({**job, "run_attempt": 1}, [job]), (job, [job, job]),
                             ({**job, "conclusion": "success"}, [job]),
                             ({**job, "steps": [{**job["steps"][0], "conclusion": "success"}]}, [job])):
            with self.subTest(live=live, listed=listed), self.assertRaises(ValueError):
                authenticate(live, listed)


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
