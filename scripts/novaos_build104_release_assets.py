"""Read-only verification of the published Build 103 and the Build 104 candidate."""

import json
import subprocess
from urllib.error import HTTPError

from novaos_build100_baseline import APK, CHECKSUM, METADATA, digest_file
from novaos_build100_evidence import unique_receipt_object
from novaos_build100_intake import is_sha, require
from novaos_build101_release_assets import check_published_release, expected_metadata, regular
from verify_code80_apk_identity import inspect

BASELINE_CODE = 103
TAG = "v2.2.1"
PUBLISHED_SOURCE = "1aff12f455dd05a3a678491ac2ead9ec12f04141"
PUBLISHED_RELEASE = 479938429
PUBLISHED_ASSETS = {
    APK: (872257916, 153974871, "35221c73b7e1293596c2e28c0675f37f7f43acb6ff9dd33bf9a83d673b2a46d3"),
    CHECKSUM: (872258108, 94, "c7d54ed3fc55958e1193c197a342e56fde5900ce47e0b700b7cf6a47a479a5d1"),
    METADATA: (872258130, 249, "e212d5f9b392dc66bb6e7c77637b953c5879d149d4245d7680eba51eb6dc8017"),
}
PUBLISHED_SHA256 = PUBLISHED_ASSETS[APK][2]
BASELINE_SOURCE = PUBLISHED_SOURCE
BASELINE_SHA256 = PUBLISHED_SHA256
CODE = 104
VERSION = "2.3.0"
CANDIDATE_TAG = f"v{VERSION}"


def published_release(release, ref):
    check_published_release(release, ref, tag=TAG, source=PUBLISHED_SOURCE, release_id=PUBLISHED_RELEASE,
                            asset_pins=PUBLISHED_ASSETS, code=BASELINE_CODE)


def baseline_state(api):
    published_release(api.get("releases/latest"), api.get(f"git/ref/tags/{TAG}"))


def verify_apk(apk, tools, digest, *, baseline=False):
    require(regular(apk) and is_sha(digest, 64), "Expected regular APK and pinned SHA-256")
    if baseline:
        require(digest == PUBLISHED_SHA256, "Unexpected Build 103 hash")
    code, version = (BASELINE_CODE, TAG[1:]) if baseline else (CODE, VERSION)
    # Preserve Build 103's v2 check alongside v3. The app itself must still require API 37.
    require(inspect(apk, tools, code, version, signature_min_sdk=24) == digest,
            "APK differs from the measured upgrade")
    subprocess.run([str(tools / "zipalign"), "-c", "-P", "16", "4", str(apk)], check=True)
    return digest


def verify_assets(folder, tools, digest, *, baseline=False, extras=()):
    require(not folder.is_symlink() and {p.name for p in folder.iterdir()} == set(PUBLISHED_ASSETS) | set(extras) and all(regular(folder / name) for name in extras),
            "Unexpected updater inventory")
    for name, (_, size, expected) in PUBLISHED_ASSETS.items():
        path = folder / name
        require(regular(path), "Missing regular updater asset")
        if baseline:
            require(path.stat().st_size == size and digest_file(path) == expected, "Build 103 asset differs")
    code, version = (BASELINE_CODE, TAG[1:]) if baseline else (CODE, VERSION)
    metadata = json.loads((folder / METADATA).read_bytes(), object_pairs_hook=unique_receipt_object)
    require(metadata == expected_metadata(digest, version, code) and type(metadata["versionCode"]) is int,
            "Updater metadata differs from the measured APK")
    require((folder / CHECKSUM).read_text().strip() == f"{digest}  {APK}", "Updater checksum differs")
    return verify_apk(folder / APK, tools, digest, baseline=baseline)


def require_unused_tag(api):
    try:
        api.get(f"git/ref/tags/{CANDIDATE_TAG}")
    except HTTPError as error:
        with error:
            require(error.code == 404 and json.loads(error.read(4097), object_pairs_hook=unique_receipt_object).get("message") == "Not Found",
                    "Could not establish free Build 104 tag")
            return
    raise ValueError("Build 104 tag already exists")


def inspect_candidate(apk, tools):
    return inspect(apk, tools, CODE, VERSION, signature_min_sdk=24)
