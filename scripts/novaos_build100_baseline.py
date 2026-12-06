"""Offline identity checks for the published Build 99 baseline of Build 100.

The caller supplies GitHub-shaped metadata and local public release files.
This module cannot authenticate where a supplied snapshot was collected.
"""
import hashlib
import json
from pathlib import Path
import subprocess

from verify_code79_baseline import RECEIPT
from verify_code80_apk_identity import inspect


REPOSITORY = "traynor1987/Private-gallery-"
API = f"https://api.github.com/repos/{REPOSITORY}"
LATEST_RELEASE_URL = f"{API}/releases/latest"
BASELINE_TAG = "v2.0.0"
BASELINE_CODE = 99
BASELINE_SOURCE = "d71feefd11e0d0472bb852b8b1541700c67df03c"
BASELINE_RELEASE_ID = 470417188
BASELINE_SIZE = 152_778_515
BASELINE_SHA256 = "9acc365f66d256ba43debf15683c3d4be240dd9cd022ed3d61c35811244c5bee"
CANDIDATE_TAG = "v2.1.0"
CANDIDATE_CODE = 100
BASELINE_TAG_URL = f"{API}/git/ref/tags/{BASELINE_TAG}"
CANDIDATE_TAG_URL = f"{API}/git/ref/tags/{CANDIDATE_TAG}"
REF_DOCUMENTATION = "https://docs.github.com/rest/git/refs#get-a-reference"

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


def observed_get(observation, url, status, label):
    if (
        not isinstance(observation, dict)
        or set(observation) != {"method", "url", "status", "response", "observed_at"}
        or observation["method"] != "GET"
        or observation["url"] != url
        or type(observation["status"]) is not int
        or observation["status"] != status
        or not isinstance(observation["response"], dict)
        or not isinstance(observation["observed_at"], str)
    ):
        raise ValueError(f"Expected the exact {label} GET observation with HTTP {status}")
    return observation["response"]


def verify_latest_baseline_release(observation, tag_ref):
    """Bind the pinned baseline to the supplied observation for the stable endpoint."""
    release = observed_get(observation, LATEST_RELEASE_URL, 200, "Build 99 latest stable endpoint")
    verify_baseline_release(release, tag_ref)


def verify_release_observations(latest_release, baseline_tag_ref, candidate_tag_ref):
    """Check supplied responses from the three exact GitHub endpoints."""
    tag = observed_get(baseline_tag_ref, BASELINE_TAG_URL, 200, "Build 99 tag endpoint")
    missing = observed_get(candidate_tag_ref, CANDIDATE_TAG_URL, 404, "Build 100 tag endpoint")
    if (
        not missing.keys() <= {"message", "documentation_url", "status"}
        or missing.get("message") != "Not Found"
        or missing.get("status", "404") != "404"
        or missing.get("documentation_url", REF_DOCUMENTATION) not in (
            REF_DOCUMENTATION, "https://docs.github.com/en/rest/git/refs#get-a-reference",
        )
    ):
        raise ValueError("Expected a GitHub Not Found response for the exact Build 100 tag")
    verify_latest_baseline_release(latest_release, tag)


def verify_baseline_release(release, tag_ref):
    """Check the pinned Build 99 release and tag metadata."""
    tag_object = tag_ref.get("object") if isinstance(tag_ref, dict) else None
    if (
        not isinstance(tag_object, dict)
        or type(release.get("id")) is not int
        or release["id"] != BASELINE_RELEASE_ID
        or release.get("tag_name") != BASELINE_TAG
        or release.get("draft") is not False
        or release.get("prerelease") is not False
        or tag_ref.get("ref") != f"refs/tags/{BASELINE_TAG}"
        or tag_ref.get("url") != f"{API}/git/refs/tags/{BASELINE_TAG}"
        or tag_object.get("type") != "commit"
        or tag_object.get("sha") != BASELINE_SOURCE
        or tag_object.get("url") != f"{API}/git/commits/{BASELINE_SOURCE}"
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
            type(asset.get("id")) is not int
            or asset["id"] != asset_id
            or asset.get("state") != "uploaded"
            or asset.get("digest") != "sha256:" + checksum
            or asset.get("browser_download_url")
            != f"https://github.com/{REPOSITORY}/releases/download/{BASELINE_TAG}/{name}"
            or (name == APK and (type(asset.get("size")) is not int or asset["size"] != BASELINE_SIZE))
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
