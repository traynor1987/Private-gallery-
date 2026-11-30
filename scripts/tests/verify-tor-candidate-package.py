"""Tie the tested emulator APK to the candidate built on both native runners."""
import hashlib
import json
import os
from pathlib import Path
import zipfile

inputs = Path(os.environ['RUNNER_TEMP']) / 'candidate-input'
expected = (inputs / 'candidate-provenance-first/libtor-x86_64.sha256').read_text().strip()
apk = Path('app/build/outputs/apk/debug/app-debug.apk')
with zipfile.ZipFile(apk) as package:
    actual = hashlib.sha256(package.read('lib/x86_64/libtor.so')).hexdigest()
    assert actual == expected, (actual, expected)
receipt = Path('app/build/candidate/identity.json')
receipt.parent.mkdir(parents=True, exist_ok=True)
receipt.write_text(json.dumps({
    'commit': os.environ['GITHUB_SHA'],
    'candidate_build_run': os.environ['BUILD_RUN'],
    'candidate_aar_sha256': hashlib.sha256((inputs / 'tor-candidate.aar').read_bytes()).hexdigest(),
    'apk_sha256': hashlib.sha256(apk.read_bytes()).hexdigest(),
    'emulator_libtor_sha256': actual,
}, indent=2))
print(receipt.read_text())
