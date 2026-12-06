"""Offline identity checks for the published Build 99 baseline of Build 100.

The caller supplies authenticated GitHub metadata and local public release files.
There is no network, deployment, APK installation, or signing in this module.
"""
import hashlib
import json
from pathlib import Path
import subprocess

from verify_code79_baseline import RECEIPT
from verify_code80_apk_identity import inspect


REPOSITORY = "traynor1987/Private-gallery-"
BASELINE_TAG = "v2.0.0"
BASELINE_CODE = 99
BASELINE_SOURCE = "d71feefd11e0d0472bb852b8b1541700c67df03c"
BASELINE_RELEASE_ID = 470417188
BASELINE_SIZE = 152_778_515
BASELINE_SHA256 = "9acc365f66d256ba43debf15683c3d4be240dd9cd022ed3d61c35811244c5bee"
CANDIDATE_TAG = "v2.1.0"
CANDIDATE_CODE = 100

APK = "private-gallery-release.apk"
CHECKSUM = APK + ".sha256"
METADATA = "private-gallery-release.metadata.json"
BASELINE_ASSETS = {
    APK: (837123756, BASELINE_SHA256),
    CHECKSUM: (837123754, "571370bbd15d4579520c77d51bc07b14e081f37c1afff6af83760dcf4bddacb8"),
    METADATA: (837123757, "df7f82520a5275f062b8f5c1b7ef9b2a6dac84bd8edd07ab1da07dcf57e61fd0"),
}


def updater_identity(candidate):
    """Select the one proposed Build 100 updater route."""
    if (
        candidate.get("tag") != CANDIDATE_TAG
        or type(candidate.get("version_code")) is not int
        or candidate["version_code"] != CANDIDATE_CODE
        or type(candidate.get("baseline_code")) is not int
        or candidate["baseline_code"] != BASELINE_CODE
        or candidate.get("baseline_sha256") != BASELINE_SHA256
    ):
        raise ValueError("Expected the exact Build 99 to Build 100 updater route")
    return BASELINE_TAG[1:], BASELINE_CODE


def verify_baseline_release(release, tag_ref):
    """Check a GitHub latest release and tag snapshot before any publication."""
    tag_object = tag_ref.get("object")
    if (
        not isinstance(tag_object, dict)
        or release.get("id") != BASELINE_RELEASE_ID
        or release.get("tag_name") != BASELINE_TAG
        or release.get("draft") is not False
        or release.get("prerelease") is not False
        or tag_ref.get("ref") != f"refs/tags/{BASELINE_TAG}"
        or tag_object.get("type") != "commit"
        or tag_object.get("sha") != BASELINE_SOURCE
    ):
        raise ValueError("The production baseline is not the pinned Build 99 release and tag")
    assets = release.get("assets")
    if not isinstance(assets, list) or len(assets) != len(BASELINE_ASSETS):
        raise ValueError("Expected the three pinned Build 99 release assets")
    seen = set()
    for asset in assets:
        if not isinstance(asset, dict):
            raise ValueError("Invalid Build 99 release asset metadata")
        name = asset.get("name")
        expected = BASELINE_ASSETS.get(name)
        if name in seen or not expected:
            raise ValueError("Unexpected or duplicate Build 99 release asset")
        asset_id, checksum = expected
        if (
            asset.get("id") != asset_id
            or asset.get("state") != "uploaded"
            or asset.get("digest") != "sha256:" + checksum
            or asset.get("browser_download_url")
            != f"https://github.com/{REPOSITORY}/releases/download/{BASELINE_TAG}/{name}"
            or (name == APK and asset.get("size") != BASELINE_SIZE)
        ):
            raise ValueError(f"Build 99 release asset differs: {name}")
        seen.add(name)


def digest_file(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def verify_baseline_assets(folder: Path, tools: Path) -> str:
    """Verify local copies of all three public assets and the APK identity."""
    for name, (_, digest) in BASELINE_ASSETS.items():
        asset = folder / name
        if asset.is_symlink() or not asset.is_file() or digest_file(asset) != digest:
            raise ValueError(f"Build 99 baseline file is missing or differs: {name}")
    apk = folder / APK
    if apk.stat().st_size != BASELINE_SIZE or inspect(apk, tools, BASELINE_CODE, BASELINE_TAG[1:]) != BASELINE_SHA256:
        raise ValueError("Build 99 APK differs from its original-key identity")
    expected_metadata = {
        "package": RECEIPT["package"],
        "versionName": BASELINE_TAG[1:],
        "versionCode": BASELINE_CODE,
        "apkSha256": BASELINE_SHA256,
        "certificateSha256": RECEIPT["original_certificate_sha256"],
    }
    if json.loads((folder / METADATA).read_text()) != expected_metadata:
        raise ValueError("Build 99 metadata differs from the pinned APK identity")
    if (folder / CHECKSUM).read_text().strip() != f"{BASELINE_SHA256}  {APK}":
        raise ValueError("Build 99 checksum differs from the pinned APK")
    subprocess.run([str(tools / "zipalign"), "-c", "-P", "16", "4", str(apk)], check=True)
    return BASELINE_SHA256
