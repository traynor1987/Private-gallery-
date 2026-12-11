"""Read-only APK and updater verification for the protected 101 to 102 path."""
import json
import subprocess

from novaos_build100_baseline import APK, CHECKSUM, METADATA, digest_file
from novaos_build100_evidence import unique_receipt_object
from novaos_build100_intake import is_sha, require
from novaos_build101_release_assets import (
    CODE as PREVIOUS_CODE, VERSION as PREVIOUS_VERSION, PUBLISHED_ASSETS,
    PUBLISHED_SHA256, expected_metadata, regular,
)
from novaos_build102_upgrade import CODE, VERSION
from verify_code80_apk_identity import inspect


def verify_apk(apk, tools, digest, *, baseline=False):
    require(regular(apk) and is_sha(digest, 64), "Expected regular APK and pinned SHA-256")
    if baseline:
        require(digest == PUBLISHED_SHA256, "Unexpected Build 101 hash")
    code, version = (PREVIOUS_CODE, PREVIOUS_VERSION) if baseline else (CODE, VERSION)
    # Preserve Build 101's v2 check alongside v3. The app itself must still require API 37.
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
            require(path.stat().st_size == size and digest_file(path) == expected, "Build 101 asset differs")
    code, version = (PREVIOUS_CODE, PREVIOUS_VERSION) if baseline else (CODE, VERSION)
    metadata = json.loads((folder / METADATA).read_bytes(), object_pairs_hook=unique_receipt_object)
    require(metadata == expected_metadata(digest, version, code) and type(metadata["versionCode"]) is int,
            "Updater metadata differs from the measured APK")
    require((folder / CHECKSUM).read_text().strip() == f"{digest}  {APK}", "Updater checksum differs")
    return verify_apk(folder / APK, tools, digest, baseline=baseline)


BASELINE_CODE = PREVIOUS_CODE
BASELINE_SHA256 = PUBLISHED_SHA256
TAG = "v2.2.0"
from novaos_build101_release_assets import PUBLISHED_SOURCE as BASELINE_SOURCE, published_release


def baseline_state(api):
    published_release(api.get("releases/latest"), api.get("git/ref/tags/v2.1.1"))


def require_unused_tag(api):
    from urllib.error import HTTPError
    try:
        api.get(f"git/ref/tags/{TAG}")
    except HTTPError as error:
        with error:
            require(error.code == 404 and json.loads(error.read(4097)).get("message") == "Not Found",
                    "Could not establish free Build 102 tag")
            return
    raise ValueError("Build 102 tag already exists")


def inspect_candidate(apk, tools):
    return inspect(apk, tools, CODE, VERSION, signature_min_sdk=24)
