"""Exact-source Build 114 scope; never authorizes admission itself."""
from hashlib import sha256
import json
import os
from pathlib import Path, PurePosixPath
import re
import stat

# Exact reviewed source and qualification receipt digest.
REVIEW_SHA256 = "8626520617525130c77f20161face74439d917d8846a8fcadd0f24cdee3cba4e"
BASELINE = "13d4b78edb06244cdb654b8061a9ac16323f5fd9"
BRANCH = "review/novaos-build114-certified-security-v1"
REVIEW = Path("docs/novaos114/build114-protected-scope.json")
ADMISSION = Path("docs/novaos107/photo-model-release-admission.json")
RUNTIME_PIN_RECORD = Path("docs/novaos107/owned-runtime-production-pins.json")
HEX40 = re.compile(r"[0-9a-f]{40}")
HEX64 = re.compile(r"[0-9a-f]{64}")
REQUIRED_FIELDS = {"schema", "baseline_source", "baseline_tree", "product_source", "product_tree",
                   "product_delta_sha256", "model_admission_sha256", "required_inventory_sha256", "runtime_aar_sha256",
                   "boundary_review_sha256", "preview_review_sha256", "build114_inventory_sha256", "build114_partition_sha256", "qualification_pin_sha256", "overlay_paths"}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def unique(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, "Duplicate scope key")
        result[key] = value
    return result


def approved_review(raw, digest=REVIEW_SHA256):
    require(HEX64.fullmatch(digest), "Build 114 has no independently reviewed frozen-source scope")
    require(sha256(raw).hexdigest() == digest, "Build 114 scope digest mismatch")
    record = json.loads(raw, object_pairs_hook=unique)
    require(isinstance(record, dict) and set(record) == REQUIRED_FIELDS
            and type(record["schema"]) is int and record["schema"] == 1
            and record["baseline_source"] == BASELINE
            and record["baseline_tree"] == "29cda9f4fa685f9a3411fb7c51c04c6de0e3140f"
            and record["product_source"] == "1bc8af6488ab8e867715de33c0d8501969922a1d"
            and record["product_tree"] == "edc03a40b182d2265e87fd67f1b861004414c3bf", "Unexpected Build 114 scope fields")
    require(all(isinstance(record[k], str) and HEX40.fullmatch(record[k])
                for k in ("baseline_tree", "product_source", "product_tree")), "Invalid Git identity")
    require(all(isinstance(record[k], str) and HEX64.fullmatch(record[k])
                for k in REQUIRED_FIELDS if k.endswith("_sha256")), "Invalid review digest")
    paths = record["overlay_paths"]
    require(isinstance(paths, list) and paths and all(isinstance(p, str) and p and not PurePosixPath(p).is_absolute() and ".." not in PurePosixPath(p).parts and str(PurePosixPath(p)) == p for p in paths)
            and paths == sorted(set(paths)), "Invalid exact overlay paths")
    # Overlay may modify test harness, documentation, scripts and exactly one workflow,
    # but not source, dependencies, Android manifests or release signing configuration.
    require(all(p.startswith(("scripts/", "docs/novaos107/", "docs/novaos111/", "docs/novaos112/", "docs/novaos113/", "docs/novaos114/", "docs/novaos109/", "docs/novaos108/", "docs/novaos2/review/",
                              "tests/"))
                or p == ".github/workflows/novaos-security-shards.yml" for p in paths),
            "Protected overlay includes product or unrelated workflow paths")
    require(not any(p.startswith("scripts/photointelligence/") or p in {
                str(ADMISSION), str(RUNTIME_PIN_RECORD), "docs/novaos107/build107-required-coverage-inventory.json",
                "docs/novaos113/certification-preparation/expected-coverage.json"
                } for p in paths), "Overlay cannot change approved product model or coverage pins")
    return record


def readiness():
    require(HEX64.fullmatch(REVIEW_SHA256), "Build 114 scope remains intentionally unbound")
    require(os.environ.get("NOVAOS_BUILD114_SCOPE_SHA256") == REVIEW_SHA256
            and os.environ.get("NOVAOS_BUILD114_SECURITY_REVIEW_SHA256") == REVIEW_SHA256,
            "Independent scope approval pin mismatch")


def parse_changed_paths(raw):
    # Git -z emits exact filenames terminated by NUL, not the text \\0.
    # Never strip any filename character or accept ambiguous/incomplete output.
    require(raw.endswith(b"\0"), "Unterminated overlay path inventory")
    paths = raw[:-1].decode().split("\0")
    require(all(paths), "Empty overlay path in inventory")
    return paths


def verify_runtime_scope(record, admission, pin_raw, product_pin_raw, canonical_aar):
    """Bind the already-reviewed runtime record; never establish its approval."""
    runtime = admission.get("runtime")
    require(isinstance(runtime, dict), "Canonical runtime missing")
    selection = runtime.get("owned_source")
    require(isinstance(selection, dict)
            and selection.get("kind") == "novaos-owned-two-abi-v6-reviewed",
            "Canonical runtime is not the reviewed owned-source candidate")
    require(pin_raw == product_pin_raw
            and selection.get("review_record_sha256") == sha256(pin_raw).hexdigest(),
            "Owned-runtime record changed from the accepted product")
    pin = json.loads(pin_raw, object_pairs_hook=unique)
    require(isinstance(pin, dict) and type(pin.get("schema")) is int
            and pin["schema"] == 1 and pin.get("status") == "reviewed",
            "Owned-runtime record is not reviewed")
    require(isinstance(canonical_aar, str) and HEX64.fullmatch(canonical_aar)
            and record.get("runtime_aar_sha256") == runtime.get("aar_sha256")
            == pin.get("aar_sha256") == canonical_aar,
            "Scope, admission and exact runtime AAR pins differ")


def verify_clean_checkout(repo, git):
    # Keep the complete fail-closed cleanliness guard, but distinguish tracked
    # changes from generated/untracked files so a CI failure is actionable.
    for label, args in (
        ("Tracked source changed", ("diff", "--name-only", "-z", "HEAD", "--")),
        ("Untracked source files", ("ls-files", "--others", "--exclude-standard", "-z")),
    ):
        raw = git(repo, *args)
        require(not raw, f"{label}: {parse_changed_paths(raw) if raw else []}")


def _local_scope_records(repo, source, tree):
    """Validate frozen Git/receipt bytes; never authenticate an external artifact."""
    readiness()
    from novaos_build100_intake import git
    # Canonical verifier imports its sibling as a top-level module; use the
    # same checkout-local resolution as novaos_build107_package_receipt.
    import sys
    sys.path.insert(0, str(repo / "scripts/photointelligence"))
    try:
        from stage_packaged_models import admission_pins
        from verify_packaged_models import AAR_SHA256
    finally:
        sys.path.pop(0)
    from verify_novaos107_retained_inventory import PIN, RECORD
    require(HEX40.fullmatch(source) and HEX40.fullmatch(tree)
            and os.environ.get("NOVAOS_BUILD114_SOURCE") == source
            and os.environ.get("NOVAOS_BUILD114_TREE") == tree, "Unreviewed final source or tree")
    raw = git(repo, "show", f"HEAD:{REVIEW}")
    require((repo / REVIEW).read_bytes() == raw, "Scope differs from checked-in record")
    record = approved_review(raw, REVIEW_SHA256)
    product = record["product_source"]
    require((product,record["product_tree"]) == ("1bc8af6488ab8e867715de33c0d8501969922a1d","edc03a40b182d2265e87fd67f1b861004414c3bf"), "Unexpected exact Build114 product")
    require(git(repo, "rev-parse", "HEAD", "HEAD^{tree}", "HEAD^@").decode().splitlines()
            == [source, tree, product], "Expected single reviewed product parent")
    require(git(repo, "rev-parse", f"{BASELINE}^{{tree}}", f"{product}^{{tree}}").decode().splitlines()
            == [record["baseline_tree"], record["product_tree"]], "Unexpected product or baseline tree")
    require(git(repo, "merge-base", BASELINE, product).decode().strip() == BASELINE,
            "Not descended from preserved Build 113")
    delta = git(repo, "diff", "--raw", "--no-abbrev", "--no-renames", "-z", BASELINE, product)
    require(sha256(delta).hexdigest() == record["product_delta_sha256"], "Product delta mismatch")
    changed = parse_changed_paths(git(repo, "diff", "--no-renames", "--name-only", "-z", product, source))
    require(sorted(changed) == record["overlay_paths"], "Unreviewed overlay")
    verify_clean_checkout(repo, git)
    admission = (repo / ADMISSION).read_bytes()
    require(admission == git(repo, "show", f"{product}:{ADMISSION}")
            and sha256(admission).hexdigest() == record["model_admission_sha256"], "Model admission changed")
    admission_record = json.loads(admission, object_pairs_hook=unique)
    admission_pins(admission_record)
    verify_runtime_scope(record, admission_record, (repo / RUNTIME_PIN_RECORD).read_bytes(),
                         git(repo, "show", f"{product}:{RUNTIME_PIN_RECORD}"), AAR_SHA256)
    require(record["required_inventory_sha256"] == PIN and sha256(RECORD.read_bytes()).hexdigest() == PIN,
            "Retained inventory changed")
    from novaos_build114_coverage import PIN as COVERAGE_PIN, RECORD as COVERAGE_RECORD, PARTITION, PARTITION_HASH
    from novaos_build114_qualification_receipts import PIN as RECEIPT_RECORD, PIN_SHA256 as RECEIPT_PIN
    require(record["build114_inventory_sha256"] == COVERAGE_PIN == sha256(COVERAGE_RECORD.read_bytes()).hexdigest(), "Build114 exact coverage changed")
    require(record["build114_partition_sha256"] == PARTITION_HASH == sha256(PARTITION.read_bytes()).hexdigest(), "Build114 exact partition changed")
    require(record["qualification_pin_sha256"] == RECEIPT_PIN == sha256((repo / RECEIPT_RECORD).read_bytes()).hexdigest(), "Build114 qualification pin changed")
    from novaos_build114_prerequisites import local_scope_receipts
    local = local_scope_receipts(repo, record, git)
    # This canonical shape is shared by collector, plan, package verifier and
    # every recipient. The additional values are derived from checked-out Git
    # and the independently pinned scope bytes; no caller-supplied overrides.
    canonical = {**record, "sha256": sha256(raw).hexdigest(), "source": source, "tree": tree}
    return canonical, local


def check_local_authenticated_receipt(canonical, path):
    """Local consistency only, AFTER the collector authenticated origin.

    This does not establish external origin: the standard prepare collector
    and each input recipient must independently authenticate the complete
    prerequisite before this function is used. A partial preview is never
    accepted as full qualification.
    """
    path = Path(path)
    require(path.is_file() and not path.is_symlink(), "Missing collector prerequisite receipt")
    fd = os.open(path, os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0))
    with os.fdopen(fd, "rb") as stream:
        info = os.fstat(stream.fileno())
        require(stat.S_ISREG(info.st_mode) and 0 < info.st_size <= 5_000_000,
                "Invalid collector receipt size")
        raw = stream.read(info.st_size + 1)
        require(len(raw) == info.st_size, "Collector receipt changed while reading")
    receipt = json.loads(raw, object_pairs_hook=unique)
    require(type(receipt) is dict and receipt.get("full_security_prerequisite_satisfied") is True,
            "Collector prerequisite is not complete")
    # JSON canonicalization also distinguishes booleans from integer fields.
    encode = lambda value: json.dumps(value, sort_keys=True, separators=(",", ":"), allow_nan=False)
    require(encode(receipt.get("protected_scope")) == encode(canonical),
            "Collector receipt scope differs from frozen scope")
    return canonical


def scope_pin(repo, source, tree, *, authenticated_preview):
    """Local-only check of frozen scope and the preceding collector receipt."""
    canonical, _ = _local_scope_records(repo, source, tree)
    return check_local_authenticated_receipt(canonical, authenticated_preview)


def authenticate_scope(api, repo, run, source, tree, event):
    readiness()
    from novaos_build100_admission import same_repository
    from novaos_release_dispatch import owner
    require(all(owner(identity) for identity in (run.get("actor"), run.get("triggering_actor"), event.get("sender")))
            and same_repository(event.get("repository")) and event.get("ref") == f"refs/heads/{BRANCH}"
            and event.get("after") == source and event.get("deleted") is False and event.get("forced") is False
            and type(run.get("run_attempt")) is int and 1 <= run["run_attempt"] <= 51
            and run.get("head_sha") == source
            and run.get("head_branch") == BRANCH and run.get("event") == "push"
            and event.get("created") is True and event.get("before") == "0" * 40,
            "Build 114 requires authenticated original owner branch creation and owner retry")
    observed = api.get(f"git/commits/{source}")
    require(observed.get("sha") == source and observed.get("tree", {}).get("sha") == tree,
            "Hosted final identity differs")
    return _local_scope_records(repo, source, tree)


if __name__ == "__main__":
    readiness()
    from novaos_build100_intake import git
    repo = Path.cwd()
    source, tree = git(repo, "rev-parse", "HEAD", "HEAD^{tree}").decode().splitlines()
    import sys
    if sys.argv[1:] == ["--collector-bootstrap"]:
        # Only pre-authentication local checks; no prerequisite is claimed here.
        canonical, _ = _local_scope_records(repo, source, tree)
        label = "LOCAL_PREAUTHENTICATION_ONLY"
    else:
        require(len(sys.argv) == 1, "Unexpected scope invocation")
        canonical = scope_pin(repo, source, tree, authenticated_preview=repo / "app/build/full99/focused-preview.json")
        label = "LOCAL_STATIC_CONSISTENCY_ONLY"
    print(json.dumps({"scope": label, "protected_scope": canonical}, sort_keys=True))


