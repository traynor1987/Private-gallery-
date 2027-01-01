"""Build 114 scope and qualification binding; inactive until independently reviewed."""

from hashlib import sha256
import json
from pathlib import Path
import xml.etree.ElementTree as ET
from novaos_build114_scope import require, unique

ROOT = Path("docs/novaos114/build114-protected-receipts")
BOUNDARY = ROOT / "boundary.json"
PREVIEW = ROOT / "preview.json"
SOURCE_REVIEW = Path("docs/novaos114/qualification/source-review-1bc8af64.json")
QUALIFICATION_PIN = Path("docs/novaos114/certification-staging/qualification-receipts.json")
QUALIFICATION_VALIDATOR = Path("scripts/novaos_build114_qualification_receipts.py")
PRIOR = Path("docs/novaos113/build113-protected-receipts/boundary.json")
PRIOR_SOURCE = Path("docs/novaos113/qualification/source-review-13d4b78e.json")
PRIOR_BOUNDARY_SHA = "65fda45834c46e7733159b1d72f2e5ae346dada89a524ce9d55a86d434a1c929"
PRIOR_SOURCE_SHA = "8fa25b8953f91dea61ce7c3992f2980dd04479af045b66a3e2dd02e39dda2ab2"
OLD_MANIFEST_RAW = "58c97d3557745f0c439ad42094c5046b623e6fbc9a6fe2ae2a0e08ea44c10850"
OLD_MANIFEST_CONTRACT = "2e8cd1fc0cd9aad556fc4f1e9d3680960ade938e60ce2083590aa2ddf18adc93"
NEW_MANIFEST_RAW = "8a589eaabc9ff4bc971395d53d6e5d49cd68eb548e6de1dcca2aa5b0628baca5"
NEW_MANIFEST_CONTRACT = "74f1961ab0770e1226bdb7b6fcfe7ed999ce4bd093c3d6418e6ee6176560b115"
PROTECTED_SCOPE_STATUS = "REVIEWED_EXACT_BUILD114_PREREQUISITES_NOT_CERTIFICATION"
SOURCE_STATUS = "SOURCE_ONLY_INDEPENDENT_REVIEW_QUALIFICATION_ADMISSION_RECOMMENDED_NOT_CERTIFIED"
BOUNDARY_STATUS = "REVIEWED_EXACT_BUILD114_SOURCE_BOUNDARY_NOT_CERTIFIED"


def digest(raw):
    return sha256(raw).hexdigest()


def parse(raw):
    return json.loads(raw, object_pairs_hook=unique)


def bound(repo, path, git):
    target = repo / path
    require(target.is_file() and not target.is_symlink(), "Missing reviewed record: " + str(path))
    raw = target.read_bytes()
    require(0 < len(raw) < 64 * 1024 * 1024 and raw == git(repo, "show", f"HEAD:{path}"),
            "Record differs from frozen Git: " + str(path))
    return raw


def exact_changed_paths(repo, git, baseline, product):
    raw = git(repo, "diff", "--no-renames", "--name-status", "-z", baseline, product)
    require(raw.endswith(b"\0"), "Invalid exact product diff")
    rows = raw[:-1].decode().split("\0")
    require(len(rows) % 2 == 0 and len(rows) == 126, "Unexpected product delta size")
    changed = {}
    for marker, path in zip(rows[::2], rows[1::2]):
        require(marker in {"A", "M"} and path and not Path(path).is_absolute()
                and ".." not in Path(path).parts and path not in changed, "Unexpected product path")
        changed[path] = {"A": "added", "M": "modified"}[marker]
    return changed


def verify_source_boundary(repo, scope, r, prior, prior_source, git):
    baseline, product, tree = scope["baseline_source"], scope["product_source"], scope["product_tree"]
    require(r.get("schema") == 1 and r.get("status") == SOURCE_STATUS
            and type(r.get("independentReview")) is dict and r["independentReview"].get("approved") is True
            and isinstance(r["independentReview"].get("reviewer"), str) and bool(r["independentReview"]["reviewer"].strip())
            and r.get("baseline") == {"commit": baseline, "tree": scope["baseline_tree"]}
            and r.get("candidate") == {"commit": product, "tree": tree, "versionCode": 114, "versionName": "2.6.11"}
            and r.get("rawProductDeltaSha256") == scope["product_delta_sha256"],
            "Missing independent source review or exact identity")
    changed = exact_changed_paths(repo, git, baseline, product)
    delta = git(repo, "diff", "--raw", "--no-abbrev", "--no-renames", "-z", baseline, product)
    require(digest(delta) == r["rawProductDeltaSha256"], "Unreviewed raw source mode or blob change")
    mode_rows = delta[:-1].decode().split("\0")
    require(len(mode_rows) == 126, "Unexpected raw source mode inventory")
    observed_modes = {path: meta.split()[:2] for meta, path in zip(mode_rows[::2], mode_rows[1::2])}
    observed_modes = {path: [m[0].removeprefix(":"), m[1]] for path,m in observed_modes.items()}
    require(observed_modes == r["changedModes"], "Wrong exact source mode inventory")
    require(set(r["changedEntries"]) == set(changed), "Incomplete exact source review delta")
    for path, status in changed.items():
        row = r["changedEntries"][path]
        require(type(row) is dict and set(row) == {"status", "baseline_blob", "product_blob"}
                and row["status"] == status and git(repo, "rev-parse", f"{product}:{path}").decode().strip() == row["product_blob"],
                "Wrong reviewed product blob: " + path)
        if status == "modified":
            require(git(repo, "rev-parse", f"{baseline}:{path}").decode().strip() == row["baseline_blob"],
                    "Wrong prior product blob: " + path)
        else:
            require(row["baseline_blob"] is None, "Unexpected prior blob for added path: " + path)
    domains = prior["prior_domain_paths"]
    require(set(r["priorDomainPaths"]) == set(domains), "Missing protected prior domain")
    # Preserve every prior protected path, not just a candidate-selected subset.
    prior_protected = {p: v["product_blob"] for p, v in prior_source["unchangedProtectedEntries"].items()}
    for domain, rows in domains.items():
        require(set(r["priorDomainPaths"][domain]) == set(rows), "Incomplete prior domain: " + domain)
        for path, previous in rows.items():
            if path in prior_protected:
                require(prior_protected[path] == previous, "Inconsistent historical boundary: " + path)
            prior_protected[path] = previous
            current = r["priorDomainPaths"][domain][path]
            require(git(repo, "rev-parse", f"{product}:{path}").decode().strip() == current,
                    "Protected domain blob changed from review: " + path)
            if current != previous:
                require(path in changed and r["changedEntries"][path]["baseline_blob"] == previous
                        and r["changedEntries"][path]["product_blob"] == current,
                        "Unreviewed prior security domain delta: " + path)
    unchanged = set(prior_protected) - set(changed)
    require(set(r["unchangedProtectedEntries"]) == unchanged and len(unchanged) == 115,
            "Incomplete carried prior protected paths")
    for path in unchanged:
        previous = prior_protected[path]
        row = r["unchangedProtectedEntries"][path]
        require(row == {"baseline_blob": previous, "product_blob": previous}
                and git(repo, "rev-parse", f"{baseline}:{path}").decode().strip() == previous
                and git(repo, "rev-parse", f"{product}:{path}").decode().strip() == previous,
                "Unchanged protected Git blob mismatch: " + path)
    return r


def canonical_manifest(raw):
    require(b"<!DOCTYPE" not in raw.upper() and b"<!ENTITY" not in raw.upper(), "Unsafe manifest XML")
    def canon(node):
        return node.tag, sorted(node.attrib.items()), (node.text or "").strip(), sorted((canon(c) for c in node), key=repr)
    return digest(repr(canon(ET.fromstring(raw))).encode())


def local_scope_receipts(repo, scope, git):
    boundary = bound(repo, BOUNDARY, git)
    preview = bound(repo, PREVIEW, git)
    require(digest(boundary) == scope["boundary_review_sha256"]
            and digest(preview) == scope["preview_review_sha256"], "Wrong reviewed scope receipts")
    b = parse(boundary)
    source, tree = scope["product_source"], scope["product_tree"]
    require(b.get("schema") == 1 and b.get("status") == BOUNDARY_STATUS
            and b.get("source") == source and b.get("source_tree") == tree, "Wrong exact reviewed source boundary")
    raw = bound(repo, SOURCE_REVIEW, git)
    require(digest(raw) == b["source_review_sha256"], "Wrong independent source review")
    prior = bound(repo, PRIOR, git)
    prior_source = bound(repo, PRIOR_SOURCE, git)
    require(digest(prior) == b["prior_boundary_sha256"] == PRIOR_BOUNDARY_SHA
            and digest(prior_source) == b["prior_source_review_sha256"] == PRIOR_SOURCE_SHA,
            "Prior independent boundary changed")
    review = verify_source_boundary(repo, scope, parse(raw), parse(prior), parse(prior_source), git)
    require(b["prior_domain_paths"] == review["priorDomainPaths"], "Boundary differs from independent source review")
    m = b["manifest_evidence"]
    old = bound(repo, ROOT / "expected-decoded-manifest-113-witness.xml", git)
    new = bound(repo, ROOT / "expected-decoded-manifest-114.xml", git)
    require(digest(old) == m["previous_decoded_sha256"] == OLD_MANIFEST_RAW
            and digest(new) == m["expected_manifest_sha256"] == NEW_MANIFEST_RAW
            and canonical_manifest(old) == OLD_MANIFEST_CONTRACT
            and canonical_manifest(new) == m["actual_merged_contract_sha256_from_unsigned_receipt"] == NEW_MANIFEST_CONTRACT
            and m["exact_candidate_raw_independently_decoded"] is False and m["source_declarations_checked"] == 77,
            "Wrong actual reviewed merged manifest witness")
    expected = parse(preview)
    require(expected == {"status": PROTECTED_SCOPE_STATUS, "product_source": source, "product_tree": tree,
                        "qualification_validator_sha256": digest(bound(repo, QUALIFICATION_VALIDATOR, git)),
                        "qualification_pin_sha256": digest(bound(repo, QUALIFICATION_PIN, git))},
            "Wrong qualification review")
    return {"boundary": b, "preview": expected}


def authenticate_precertification(api, collector, owner, repo, scope, local):
    from novaos_build114_qualification_receipts import authenticate
    from novaos_build100_intake import git
    raw = bound(repo, QUALIFICATION_PIN, git)
    qualified = authenticate(api, collector, owner, parse(raw),
                             reviewed_pin_sha256=scope["qualification_pin_sha256"], raw=raw)
    require(len(qualified["focused"]["android_cases"]) == 188
            and len(qualified["risk"]["android_cases"]) == 3
            and qualified["release"]["signed"] is False, "Incomplete exact qualification")
    m = local["boundary"]["manifest_evidence"]
    identity = qualified["release"]["identity"]
    require(identity["merged_manifest_contract_sha256"] == m["actual_merged_contract_sha256_from_unsigned_receipt"]
            and identity["expected_manifest_sha256"] == m["expected_manifest_sha256"]
            and identity["source_manifest_declarations_checked"] == m["source_declarations_checked"],
            "Authenticated package differs from reviewed actual witness")
    return {"scope": "AUTHENTICATED_BUILD114_PRECERTIFICATION_NOT_CERTIFICATION", "protected_scope": scope,
            **qualified, "boundaries": local["boundary"], "full_security_prerequisite_satisfied": True}

