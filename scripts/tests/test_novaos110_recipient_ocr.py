from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from warnings import catch_warnings, simplefilter
from zipfile import ZipFile
import novaos110_recipient_ocr as ocr


class RecipientOcrTests(unittest.TestCase):
    def test_exact_missing_duplicate_and_corrupt(self):
        model = b"synthetic model bytes"
        digest = sha256(model).hexdigest()
        with TemporaryDirectory() as directory:
            apk = Path(directory) / "app.apk"
            for entries, accepted in [
                ([(ocr.MEMBER, model)], True),
                ([("not-the-model", model)], False),
                ([(ocr.MEMBER, model), (ocr.MEMBER, model)], False),
                ([(ocr.MEMBER, b"x" * len(model))], False),
                ([(ocr.MEMBER, model + b"x")], False),
            ]:
                with catch_warnings():
                    simplefilter("ignore", UserWarning)
                    with ZipFile(apk, "w") as archive:
                        for name, data in entries:
                            archive.writestr(name, data)
                if accepted:
                    self.assertEqual(ocr.verified_model(apk, size=len(model), digest=digest), model)
                else:
                    with self.assertRaises(ValueError):
                        ocr.verified_model(apk, size=len(model), digest=digest)

    def test_failed_validation_never_writes_and_existing_file_not_overwritten(self):
        with TemporaryDirectory() as directory:
            output = Path(directory) / "cache"
            with patch.object(ocr, "verified_model", side_effect=ValueError("wrong identity")):
                with self.assertRaises(ValueError):
                    ocr.stage("unused", output)
            self.assertFalse(output.exists())
            with patch.object(ocr, "verified_model", return_value=b"verified"):
                ocr.stage("unused", output)
                with self.assertRaises(FileExistsError):
                    ocr.stage("unused", output)
            self.assertEqual(output.read_bytes(), b"verified")

    def test_runner_keeps_original_task_and_apk_hashes(self):
        runner = Path("scripts/run_novaos_security_connected.sh").read_text()
        self.assertNotIn("-x :app:prepareEvidence179Model", runner)
        self.assertIn('export EVIDENCE179_MODEL_CACHE="$ocr_tmp/eng.traineddata"', runner)
        self.assertEqual(runner.count('sha256sum --check "$out/debug-inputs.sha256"'), 2)
        self.assertLess(runner.index('sha256sum --check'), runner.index('novaos110_recipient_ocr.py'))
        self.assertLess(runner.index('novaos110_recipient_ocr.py'), runner.index('./gradlew'))
