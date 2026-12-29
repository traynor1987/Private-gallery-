"""Read-only verification of the published Build 111 and protected Build 112 APKs."""

import json
import subprocess
from urllib.error import HTTPError

from novaos_build100_baseline import APK, CHECKSUM, METADATA, digest_file
from novaos_build100_evidence import unique_receipt_object
from novaos_build100_intake import is_sha, require
from novaos_build101_release_assets import check_published_release, expected_metadata, regular
from novaos_build112_rehearsal_pins import PUBLISHED_BASELINE as BASELINE_SOURCE, BASELINE_SHA256
from verify_code80_apk_identity import inspect

BASELINE_CODE = 111
TAG = "v2.6.8"
PUBLISHED_RELEASE = 501076889
PUBLISHED_ASSETS = {
    APK: (959285089, 223676464, BASELINE_SHA256),
    CHECKSUM: (959286790, 94, "8d92951bf3a8167337b6b9e09d9afc4e35658c29b3d811c7ecb0d8dc7224e658"),
    METADATA: (959286839, 249, "e5c1d18a8ffa55be17751c9bc6ce7b86b13781aba773fc352a9e8119d24f9c71"),
}
CODE = 112
VERSION = "2.6.9"
CANDIDATE_TAG = f"v{VERSION}"


def published_release(release, ref):
    check_published_release(release, ref, tag=TAG, source=BASELINE_SOURCE, release_id=PUBLISHED_RELEASE,
                            asset_pins=PUBLISHED_ASSETS, code=BASELINE_CODE)


def baseline_state(api):
    published_release(api.get("releases/latest"), api.get(f"git/ref/tags/{TAG}"))


def verify_apk(apk, tools, digest, *, baseline=False):
    require(regular(apk) and is_sha(digest, 64), "Expected regular APK and pinned SHA-256")
    if baseline:
        require(digest == BASELINE_SHA256, "Unexpected Build 111 hash")
    code, version = (BASELINE_CODE, TAG[1:]) if baseline else (CODE, VERSION)
    require(inspect(apk, tools, code, version, signature_min_sdk=24) == digest,
            "APK differs from the measured upgrade")
    subprocess.run([str(tools / "zipalign"), "-c", "-P", "16", "4", str(apk)], check=True)
    return digest


def verify_assets(folder, tools, digest, *, baseline=False, extras=()):
    require(not folder.is_symlink() and {p.name for p in folder.iterdir()} == set(PUBLISHED_ASSETS) | set(extras)
            and all(regular(folder / name) for name in extras), "Unexpected updater inventory")
    for name, (_, size, expected) in PUBLISHED_ASSETS.items():
        path = folder / name
        require(regular(path), "Missing regular updater asset")
        if baseline:
            require(path.stat().st_size == size and digest_file(path) == expected, "Build 111 asset differs")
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
            require(error.code == 404 and json.loads(error.read(4097), object_pairs_hook=unique_receipt_object)
                    .get("message") == "Not Found", "Could not establish free Build 112 tag")
        return
    raise ValueError("Build 112 tag already exists")


def inspect_candidate(apk, tools):
    return inspect(apk, tools, CODE, VERSION, signature_min_sdk=24)
