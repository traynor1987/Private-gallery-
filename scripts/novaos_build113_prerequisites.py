"""Build 113 scope and qualification binding; inactive until independently reviewed."""

from hashlib import sha256
import json
from pathlib import Path
import xml.etree.ElementTree as ET
from novaos_build113_scope import require, unique

ROOT = Path("docs/novaos113/build113-protected-receipts")
BOUNDARY = ROOT / "boundary.json"
PREVIEW = ROOT / "preview.json"
SOURCE_REVIEW = Path("docs/novaos113/qualification/source-review-13d4b78e.json")
QUALIFICATION_PIN = Path("docs/novaos113/certification-staging/qualification-receipts.json")
QUALIFICATION_VALIDATOR = Path("scripts/novaos_build113_qualification_receipts.py")
PRIOR = Path("docs/novaos112/build112-protected-receipts/boundary.json")
PRIOR_SOURCE = Path("docs/novaos112/qualification/source-review-6035995e.json")
PRIOR_BOUNDARY_SHA = "ed3aee5e0e856615a5cf5b91824c9f05908cc701222e7f7ad2044e8a1e9ac780"
PRIOR_SOURCE_SHA = "86746717f3776260b9ae540a72acc7760f8bbf4aa6cfedd8f33fbb758fbe670d"
OLD_MANIFEST_RAW = "575ce2b6365d9490811d075cd94865c9504b902e3a948146095889ec455a7eff"
OLD_MANIFEST_CONTRACT = "46308f11dc63d01c32af26389513946c509e6febdef748538b901cfdf726b156"
NEW_MANIFEST_RAW = "58c97d3557745f0c439ad42094c5046b623e6fbc9a6fe2ae2a0e08ea44c10850"
NEW_MANIFEST_CONTRACT = "2e8cd1fc0cd9aad556fc4f1e9d3680960ade938e60ce2083590aa2ddf18adc93"
PROTECTED_SCOPE_STATUS = "REVIEWED_EXACT_BUILD113_PREREQUISITES_NOT_CERTIFICATION"
SOURCE_STATUS = "SOURCE_ONLY_INDEPENDENT_REVIEW_QUALIFICATION_ADMISSION_RECOMMENDED_NOT_CERTIFIED"
BOUNDARY_STATUS = "REVIEWED_EXACT_BUILD113_SOURCE_BOUNDARY_NOT_CERTIFIED"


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
    require(len(rows) % 2 == 0 and len(rows) == 156, "Unexpected product delta size")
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
            and r.get("candidate") == {"commit": product, "tree": tree, "versionCode": 113, "versionName": "2.6.10"}
            and r.get("rawProductDeltaSha256") == scope["product_delta_sha256"],
            "Missing independent source review or exact identity")
    changed = exact_changed_paths(repo, git, baseline, product)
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
    prior_protected = {p: v["sha"] for p, v in prior_source["unchangedProtectedEntries"].items()}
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
    require(set(r["unchangedProtectedEntries"]) == unchanged and len(unchanged) == 112,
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
    old = bound(repo, ROOT / "expected-decoded-manifest-112-witness.xml", git)
    new = bound(repo, ROOT / "expected-decoded-manifest-113.xml", git)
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
    from novaos_build113_qualification_receipts import authenticate
    from novaos_build100_intake import git
    raw = bound(repo, QUALIFICATION_PIN, git)
    qualified = authenticate(api, collector, owner, parse(raw),
                             reviewed_pin_sha256=scope["qualification_pin_sha256"], raw=raw)
    require(len(qualified["focused"]["android_cases"]) == 177
            and len(qualified["risk"]["android_cases"]) == 3
            and qualified["release"]["signed"] is False, "Incomplete exact qualification")
    m = local["boundary"]["manifest_evidence"]
    identity = qualified["release"]["identity"]
    require(identity["merged_manifest_contract_sha256"] == m["actual_merged_contract_sha256_from_unsigned_receipt"]
            and identity["expected_manifest_sha256"] == m["expected_manifest_sha256"]
            and identity["source_manifest_declarations_checked"] == m["source_declarations_checked"],
            "Authenticated package differs from reviewed actual witness")
    return {"scope": "AUTHENTICATED_BUILD113_PRECERTIFICATION_NOT_CERTIFICATION", "protected_scope": scope,
            **qualified, "boundaries": local["boundary"], "full_security_prerequisite_satisfied": True}
