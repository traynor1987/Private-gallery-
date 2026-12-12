"""Read-only verification of the published Build 102 and the Build 103 candidate."""

import json
import subprocess
from urllib.error import HTTPError

from novaos_build100_baseline import APK, CHECKSUM, METADATA, digest_file
from novaos_build100_evidence import unique_receipt_object
from novaos_build100_intake import is_sha, require
from novaos_build101_release_assets import check_published_release, expected_metadata, regular
from verify_code80_apk_identity import inspect

BASELINE_CODE = 102
TAG = "v2.2.0"
PUBLISHED_SOURCE = "2a1fc6bffb86ab89005394c9ab0db31e51b1e931"
PUBLISHED_RELEASE = 479510827
PUBLISHED_ASSETS = {
    APK: (870288249, 153794647, "3830aa2755567f9492c539acdec4b75f761c72251ea44cda8bb40169c8689edb"),
    CHECKSUM: (870288519, 94, "aa79637ef991b1c41a7e79bfbc4bd5a761a5b4fa43d84b733f075a61c0f631e9"),
    METADATA: (870288563, 249, "51724969e3b8ba660cb42422a2eaed8f0a6619ddcb6f0176e280b0f7a0c5818d"),
}
PUBLISHED_SHA256 = PUBLISHED_ASSETS[APK][2]
BASELINE_SOURCE = PUBLISHED_SOURCE
BASELINE_SHA256 = PUBLISHED_SHA256
CODE = 103
VERSION = "2.2.1"
CANDIDATE_TAG = f"v{VERSION}"


def published_release(release, ref):
    check_published_release(release, ref, tag=TAG, source=PUBLISHED_SOURCE, release_id=PUBLISHED_RELEASE,
                            asset_pins=PUBLISHED_ASSETS, code=BASELINE_CODE)


def baseline_state(api):
    published_release(api.get("releases/latest"), api.get(f"git/ref/tags/{TAG}"))


def verify_apk(apk, tools, digest, *, baseline=False):
    require(regular(apk) and is_sha(digest, 64), "Expected regular APK and pinned SHA-256")
    if baseline:
        require(digest == PUBLISHED_SHA256, "Unexpected Build 102 hash")
    code, version = (BASELINE_CODE, TAG[1:]) if baseline else (CODE, VERSION)
    # Preserve Build 102's v2 check alongside v3. The app itself must still require API 37.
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
            require(path.stat().st_size == size and digest_file(path) == expected, "Build 102 asset differs")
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
                    "Could not establish free Build 103 tag")
            return
    raise ValueError("Build 103 tag already exists")


def inspect_candidate(apk, tools):
    return inspect(apk, tools, CODE, VERSION, signature_min_sdk=24)
