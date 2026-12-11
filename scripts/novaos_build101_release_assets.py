"""Verify the original-key Build 100 baseline and exact Build 101 updater assets."""

import json
from pathlib import Path
import subprocess
from urllib.error import HTTPError

from novaos_build100_baseline import APK, CHECKSUM, METADATA, REPOSITORY, digest_file
from novaos_build100_evidence import unique_receipt_object
from novaos_build100_intake import require
from rehearse_in_app_update85 import CERTIFICATE, PACKAGE
from verify_code80_apk_identity import inspect

BASELINE_TAG = "v2.1.0"
BASELINE_SOURCE = "95390f48bd753b1b1c519fee8b002aa146bd7151"
BASELINE_RELEASE = 475962754
BASELINE_CODE = 100
BASELINE_SHA256 = "75e5fe355eb41c417472ec3c6b98dc08755e45edb391fcc01087dc64672fcb56"
BASELINE_ASSETS = {
    APK: (857752920, 152794903, BASELINE_SHA256),
    CHECKSUM: (857752918, 94, "220bfecd9e15617bf437214e16a91a601b2a5b81266b352e78b79e76fd79e517"),
    METADATA: (857752921, 249, "60197cfedea86dd60bd98ecedbde101b91f38bebcf6fe22c7a7c97faa1e3ed81"),
}
VERSION = "2.1.1"
CODE = 101
TAG = f"v{VERSION}"


def url(tag, name):
    return f"https://github.com/{REPOSITORY}/releases/download/{tag}/{name}"


def expected_metadata(digest, version, code):
    return {"package": PACKAGE, "versionName": version, "versionCode": code,
            "apkSha256": digest, "certificateSha256": CERTIFICATE}


def baseline_release(release, ref):
    require(ref.get("ref") == f"refs/tags/{BASELINE_TAG}" and ref.get("object", {}).get("type") == "commit"
            and ref["object"].get("sha") == BASELINE_SOURCE, "Published Build 100 tag differs")
    require(release.get("id") == BASELINE_RELEASE and release.get("tag_name") == BASELINE_TAG
            and release.get("draft") is False and release.get("prerelease") is False,
            "Original stable Build 100 release differs")
    assets = release["assets"]
    require(len(assets) == len(BASELINE_ASSETS) and {asset.get("name") for asset in assets} == BASELINE_ASSETS.keys(),
            "Published Build 100 must have its three original updater assets")
    for asset in assets:
        name = asset["name"]
        identity, size, digest = BASELINE_ASSETS[name]
        require(asset.get("id") == identity and asset.get("size") == size and asset.get("state") == "uploaded"
                and asset.get("digest") == f"sha256:{digest}" and asset.get("browser_download_url") == url(BASELINE_TAG, name),
                f"Published Build 100 {name} differs")


def baseline_state(api, *, require_latest=True):
    endpoint = "releases/latest" if require_latest else f"releases/{BASELINE_RELEASE}"
    baseline_release(api.get(endpoint), api.get(f"git/ref/tags/{BASELINE_TAG}"))


def require_unused_tag(api):
    try:
        api.get(f"git/ref/tags/{TAG}")
    except HTTPError as error:
        with error:
            if error.code == 404:
                payload = json.loads(error.read(4097), object_pairs_hook=unique_receipt_object)
                require(payload.get("message") == "Not Found", "Unexpected Build 101 tag response")
                return
        raise
    raise ValueError("Build 101 tag is already allocated")


def regular(path):
    return path.is_file() and not path.is_symlink()


def inspect_candidate(apk: Path, tools: Path) -> str:
    # API 37 prefers v3 when both schemes are present. Starting signature
    # verification at API 24 checks v2 as well without changing APK badging.
    return inspect(apk, tools, CODE, VERSION, signature_min_sdk=24)


def verify_assets(folder: Path, tools: Path, digest, *, baseline=False):
    version, code = (BASELINE_TAG[1:], BASELINE_CODE) if baseline else (VERSION, CODE)
    for name in BASELINE_ASSETS:
        path = folder / name
        require(regular(path), f"Missing regular updater asset {name}")
        if baseline:
            _, size, expected = BASELINE_ASSETS[name]
            require(path.stat().st_size == size and digest_file(path) == expected, f"Build 100 asset differs: {name}")
    require(json.loads((folder / METADATA).read_bytes(), object_pairs_hook=unique_receipt_object)
            == expected_metadata(digest, version, code), "Updater metadata differs from the signed APK")
    require((folder / CHECKSUM).read_text().strip() == f"{digest}  {APK}", "Updater checksum differs")
    apk = folder / APK
    signed_hash = inspect(apk, tools, code, version) if baseline else inspect_candidate(apk, tools)
    require(signed_hash == digest, "Signed APK differs from the measured upgrade")
    subprocess.run([str(tools / "zipalign"), "-c", "-P", "16", "4", str(folder / APK)], check=True)
    return digest
