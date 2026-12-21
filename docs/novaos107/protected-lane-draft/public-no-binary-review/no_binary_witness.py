"""INACTIVE design-only supplemental witness validation.

This module cannot authorize a release, signing, a workflow, admission, or any
artifact. It accepts only an already independently authenticated expected
witness supplied by a future reviewed caller. No packaging/installation/CLI.
"""
import hashlib
import json
import os
import re
import stat

MAX_WITNESS = 8192
SCHEMA = "novaos107-public-no-binary-rebuild-witness-draft-v1"
REPO = "traynor1987/Private-gallery-"
SHA_FIELDS = {
    "scope_sha256", "security_review_sha256", "admission_sha256",
    "runtime_aar_sha256", "required_inventory_sha256", "canonical_plan_sha256",
    "canonical_prepare_evidence_sha256", "model_package_receipt_sha256",
    "toolchain_sha256", "baseline_sha256", "discovery_sha256",
    "app_sha256", "instrumentation_sha256", "signer_sha256",
    "ocr_sha256", "compose_seed_manifest_sha256",
}
COMMIT_FIELDS = {"source", "tree", "product_source", "product_tree"}
POSITIVE_FIELDS = {"run_id", "prepare_job_id", "app_size", "instrumentation_size"}
FIXED = {"schema": SCHEMA, "repository": REPO, "repository_id": 1374324372,
         "owner_id": 16270479, "prepare_attempt": 1,
         "branch": "review/novaos-build107-certified-security",
         "scope": "DRAFT_NO_BINARY_TRANSPORT_NOT_ADMISSION_OR_CERTIFICATION"}

def require(condition, message):
    if not condition:
        raise ValueError(message)

def unique(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, "Duplicate witness field")
        result[key] = value
    return result

def parse(raw):
    require(type(raw) is bytes and 0 < len(raw) <= MAX_WITNESS, "Witness size")
    record = json.loads(raw.decode("ascii"), object_pairs_hook=unique)
    require(type(record) is dict and set(record) == set(FIXED) | SHA_FIELDS | COMMIT_FIELDS | POSITIVE_FIELDS,
            "Exact witness schema required")
    for key, expected in FIXED.items():
        require(type(record[key]) is type(expected) and record[key] == expected, "Wrong " + key)
    for fields, width in ((SHA_FIELDS, 64), (COMMIT_FIELDS, 40)):
        for key in fields:
            value = record[key]
            require(type(value) is str and re.fullmatch("[0-9a-f]{" + str(width) + "}", value) is not None
                    and value != "0" * width, "Invalid " + key)
    for key in POSITIVE_FIELDS:
        require(type(record[key]) is int and 0 < record[key] <= 2**63-1, "Invalid " + key)
    # One canonical encoding only. No arbitrary text, binary blobs or extra metadata.
    require(raw == canonical(record), "Noncanonical witness")
    return record

def canonical(record):
    return (json.dumps(record, sort_keys=True, separators=(",", ":"), ensure_ascii=True) + "\n").encode("ascii")

def local_file(path, expected_size, expected_hash):
    # Local runner only; this is a byte check, not signature or format validation.
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    with os.fdopen(fd, "rb") as stream:
        info = os.fstat(stream.fileno())
        require(stat.S_ISREG(info.st_mode) and info.st_size == expected_size, "Wrong local file size/type")
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
        after = os.fstat(stream.fileno())
        require((info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns, info.st_ctime_ns) ==
                (after.st_dev, after.st_ino, after.st_size, after.st_mtime_ns, after.st_ctime_ns),
                "Local input changed during verification")
        require(digest == expected_hash, "Local rebuilt input differs")

def check_local_rebuild(raw, authenticated_expected_raw, app, instrumentation):
    """Byte equality only; API origin and admission must already be verified independently."""
    record = parse(raw)
    parse(authenticated_expected_raw)
    require(raw == authenticated_expected_raw, "Not original independently authenticated prepare witness")
    local_file(app, record["app_size"], record["app_sha256"])
    local_file(instrumentation, record["instrumentation_size"], record["instrumentation_sha256"])
    return None

if __name__ == "__main__":
    raise SystemExit("INACTIVE DRAFT: no activation or authorization entrypoint")
