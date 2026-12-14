from io import BytesIO
from unittest import TestCase
from unittest.mock import Mock, patch
from urllib.error import HTTPError
from pathlib import Path

import novaos_build104_signing_inputs as transfer
import novaos_build104_recover_publication as recovery


def error(status):
    return HTTPError("https://api.github.com", status, "test", {}, BytesIO(b'{"message":"Not Found"}'))


ROW = {"name": transfer.INPUT_ARTIFACT, "id": 15, "workflow_run": {"id": 19}}
EMPTY = {"total_count": 0, "artifacts": []}


class Cleanup(TestCase):
    def test_delayed_get_and_catalog(self):
        api = Mock()
        api.get.side_effect = [ROW, error(503), error(404), {"total_count": 1, "artifacts": [ROW]}, error(404), EMPTY]
        delays = []
        transfer.removed(api, 15, 19, sleep=delays.append)
        self.assertEqual(delays, [1, 2, 4])

    def test_bounded_exhaustion(self):
        api = Mock()
        api.get.return_value = ROW
        delays = []
        with self.assertRaisesRegex(ValueError, "unconfirmed"):
            transfer.removed(api, 15, 19, sleep=delays.append)
        self.assertEqual(sum(delays), 31)
        self.assertEqual(api.get.call_count, 6)

    def test_permissions_and_wrong_identity_stop(self):
        for item in (error(403), dict(ROW, id=16)):
            api = Mock()
            api.get.side_effect = [item]
            with self.assertRaises(ValueError):
                transfer.removed(api, 15, 19, sleep=self.fail)
            self.assertEqual(api.get.call_count, 1)

    def test_never_delete_another_runs_artifact(self):
        api = Mock()
        api.get.return_value = dict(ROW, digest="sha256:" + "a"*64)
        with patch.object(transfer.subprocess, "run") as remove, self.assertRaises(ValueError):
            transfer.delete(api, 18, "a"*40, 15, "a"*64)
        remove.assert_not_called()


class Recovery(TestCase):
    def test_exact_approval(self):
        raw = b"recover 11 22 33 " + b"a"*64 + b" 44 0"
        pin, temp, draft = recovery.parse_recovery(raw)
        self.assertEqual((pin.run, pin.attempt, pin.job, pin.artifact, temp, draft), (11, 1, 22, 33, 44, 0))
        for bad in (raw + b" extra", raw.replace(b"44", b"33"), raw.replace(b"11", b"0"), raw[:-2]):
            with self.assertRaises(ValueError):
                recovery.parse_recovery(bad)

    def test_no_signer_or_build_in_recovery(self):
        text = Path("docs/novaos2/release-controls/build104-recovery.template.yml").read_text()
        self.assertEqual(text, Path(recovery.RECOVERY_WORKFLOW).read_text())
        for forbidden in ("PRIVATE_GALLERY_SIGNING", "assembleRelease", "prepare_unsigned", "apksigner sign", "gradlew"):
            self.assertNotIn(forbidden, text)
        self.assertIn(recovery.RECOVERY_MARKER, text)
        self.assertIn("verify_live_build84.py", text)

    def test_publication_requires_the_exact_predecessor_and_does_not_issue_writes(self):
        for identity in (dict(tag="v2.3.0", version_code=104), dict(tag="v2.3.0"), dict(tag="v2.2.1", version_code=104)):
            with self.subTest(identity=identity), patch.object(recovery.stable, "strict_write") as write:
                with self.assertRaisesRegex(ValueError, "stable predecessor"):
                    recovery.stable.publish(identity, Path("unused"))
                write.assert_not_called()

    def test_delayed_tag_reads_do_not_repeat_push(self):
        with patch.object(recovery.stable, "verify_tag", side_effect=[False, False, False, True]), \
                patch.object(recovery.stable.subprocess, "run") as push, patch.object(recovery.stable.time, "sleep") as sleep:
            recovery.stable.ensure_tag(dict(tag="v2.3.0", version_code=104, source="b"*40))
            self.assertEqual(push.call_count, 1)
            self.assertEqual([call.args[0] for call in sleep.call_args_list], [1, 2])

    def test_catalog_read_retries_transient_only(self):
        api = Mock()
        api.get.side_effect = [error(404), error(502), error(404), EMPTY]
        delays = []
        transfer.removed(api, 15, 19, sleep=delays.append)
        self.assertEqual(delays, [1])
