"""Read-only verification of the published Build 113 and protected Build 114 APKs."""

import json
import subprocess
from urllib.error import HTTPError

from novaos_build100_baseline import APK, CHECKSUM, METADATA, digest_file
from novaos_build100_evidence import unique_receipt_object
from novaos_build100_intake import is_sha, require
from novaos_build101_release_assets import check_published_release, expected_metadata, regular
from novaos_build114_rehearsal_pins import PUBLISHED_BASELINE as BASELINE_SOURCE, BASELINE_SHA256
from verify_code80_apk_identity import inspect

BASELINE_CODE = 113
TAG = "v2.6.10"
PUBLISHED_RELEASE = 506643551
PUBLISHED_ASSETS = {
    APK: (984602789, 224364592, BASELINE_SHA256),
    CHECKSUM: (984603548, 94, "a6b6a500576f2e5f1d15e0ce861947363c593f2b5df34a5199fa93bc23ac112c"),
    METADATA: (984603606, 250, "51de14052ea0447c5d44a4e5a9415c8a8f471dd74e1968ef3fca606fe03643a5"),
}
CODE = 114
VERSION = "2.6.11"
CANDIDATE_TAG = f"v{VERSION}"


def published_release(release, ref):
    check_published_release(release, ref, tag=TAG, source=BASELINE_SOURCE, release_id=PUBLISHED_RELEASE,
                            asset_pins=PUBLISHED_ASSETS, code=BASELINE_CODE)


def baseline_state(api):
    published_release(api.get("releases/latest"), api.get(f"git/ref/tags/{TAG}"))


def verify_apk(apk, tools, digest, *, baseline=False):
    require(regular(apk) and is_sha(digest, 64), "Expected regular APK and pinned SHA-256")
    if baseline:
        require(digest == BASELINE_SHA256, "Unexpected Build 113 hash")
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
            require(path.stat().st_size == size and digest_file(path) == expected, "Build 113 asset differs")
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
                    .get("message") == "Not Found", "Could not establish free Build 114 tag")
        return
    raise ValueError("Build 114 tag already exists")


def inspect_candidate(apk, tools):
    return inspect(apk, tools, CODE, VERSION, signature_min_sdk=24)
