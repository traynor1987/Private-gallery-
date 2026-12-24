"""Fail-closed Build108 prerequisite integration. Actual certification still requires all eight shards."""
from hashlib import sha256
import json
from pathlib import Path
from novaos_build108_scope import require, unique, HEX64
from novaos_build108_v4_origin import authenticate as authenticate_v4

ROOT = Path("docs/novaos108/build108-protected-receipts")
V4_PIN = Path("docs/novaos108/protected-certification-migration/v4-origin.json")
QUALIFICATION_PIN = ROOT / "exact-qualification-pins.json"
BOUNDARY = ROOT / "boundary.json"
PREVIEW = ROOT / "preview.json"
DOMAINS = {
    "AI-local-authority-no-paid", "effective-test-edition-isolation",
    "encrypted-backup-compatibility", "guardian-camera-sms-notification",
    "inherited-browser-vpn", "main-release-manifest", "model-runtime-notices",
    "no-production-signing-publication", "recovery",
}

def digest(raw):
    return sha256(raw).hexdigest()

def bound(repo, path, git):
    target = repo / path
    require(target.is_file() and not target.is_symlink(), "Missing frozen reviewed record: " + str(path))
    raw = target.read_bytes()
    require(0 < len(raw) < 64 * 1024 * 1024 and raw == git(repo, "show", f"HEAD:{path}"),
            "Record differs from frozen Git: " + str(path))
    return raw

def parse(raw):
    return json.loads(raw, object_pairs_hook=unique)

def local_scope_receipts(repo, scope, git):
    boundary = bound(repo, BOUNDARY, git)
    preview = bound(repo, PREVIEW, git)
    require(digest(boundary) == scope["boundary_review_sha256"]
            and digest(preview) == scope["preview_review_sha256"],
            "Unreviewed Build108 boundary or prerequisite binding")
    records = parse(boundary)
    require(records["schema"] == 1 and records["source"] == scope["product_source"]
            and records["source_tree"] == scope["product_tree"]
            and len(records["domains"]) == len(DOMAINS)
            and {item["domain"] for item in records["domains"]} == DOMAINS,
            "Missing exact independent domain review")
    allowed = {
        "AI-local-authority-no-paid": "pass-bounded-source-delta",
        "effective-test-edition-isolation": "pass-bounded-source-delta",
        "encrypted-backup-compatibility": "pass-bounded-source-delta",
        "guardian-camera-sms-notification": "pass-bounded-source-delta",
        "inherited-browser-vpn": "pass-no-domain-source-delta",
        "main-release-manifest": "pass-expected-witness-actual-merged",
        "model-runtime-notices": "pass-no-domain-source-delta",
        "no-production-signing-publication": "pass-bounded-observed-receipt",
        "recovery": "pass-bounded-source-delta",
    }
    for item in records["domains"]:
        name = item["domain"]
        require(item["status"] == allowed[name] and bool(item["reviewed_paths"])
                and bool(item["review"]), "Incomplete independent domain: " + name)
        for row in item["reviewed_paths"]:
            path, expected = row["path"], row["git_blob_sha"]
            require(path and not Path(path).is_absolute() and ".." not in Path(path).parts
                    and git(repo, "rev-parse", f"{scope['product_source']}:{path}").decode().strip() == expected,
                    "Reviewed product domain Git blob changed: " + path)
    m = records["manifest_evidence"]
    require(m["independently_accepted_expected_witness"] is True
            and m["independently_verified_exact_version_only_transform"] is True
            and m["exact_candidate_raw_independently_decoded"] is False
            and m["original_authenticated_raw_run"] == 50925198627
            and m["original_authenticated_decoded_run"] == 50935020157
            and m["original_raw_artifact_sha256"] == "ea54910e53fd1442dd2e619ed6b62b1102e810ee81b7f4432763667d6202c0eb"
            and m["original_decoded_artifact_sha256"] == "312d42593d879a62b0ad749de19ca58b0e1165e2b33c55b8043ee02f344985e6"
            and m["source_declarations_checked"] == 74,
            "Independent expected manifest witness and original origins mandatory")
    import xml.etree.ElementTree as ET
    old = bound(repo, ROOT / "expected-decoded-manifest-107-witness.xml", git)
    new = bound(repo, ROOT / "expected-decoded-manifest-108.xml", git)
    def canon(node):
        return node.tag, sorted(node.attrib.items()), (node.text or "").strip(), sorted((canon(c) for c in node), key=repr)
    require(all(b"<!DOCTYPE" not in x.upper() and b"<!ENTITY" not in x.upper() for x in (old,new)),
            "Unsafe expected manifest XML")
    require(digest(old) == m["previous_decoded_sha256"]
            and digest(new) == m["expected_version_only_sha256"]
            and digest(repr(canon(ET.fromstring(old))).encode()) == m["previous_canonical_contract_sha256"]
            and digest(repr(canon(ET.fromstring(new))).encode()) ==
                m["independently_reproduced_expected_canonical_sha256"] ==
                m["actual_merged_contract_sha256_from_unsigned_receipt"],
            "Expected witness differs from independently reviewed canonical actual merged contract")
    expected = parse(preview)
    require(expected == {
        "status": "INDEPENDENTLY_REVIEWED_EXACT_BUILD108_PREREQUISITES",
        "product_source": scope["product_source"], "product_tree": scope["product_tree"],
        "v4_pin_sha256": digest(bound(repo, V4_PIN, git)),
        "v4_validator_sha256": digest(bound(repo, Path("scripts/novaos_build108_v4_origin.py"), git)),
        "qualification_pin_sha256": digest(bound(repo, QUALIFICATION_PIN, git)),
    }, "Wrong frozen prerequisite review")
    return {"boundary": records, "preview": expected}

def authenticate_precertification(api, collector, owner, repo, scope, local):
    from novaos_build108_qualification_receipts import authenticate
    v4 = authenticate_v4(api, collector, owner, scope)
    qualified = authenticate(api, collector, owner, repo, scope)
    require(v4["scope"] == "AUTHENTICATED_BUILD108_SOURCE_ONLY_DIAGNOSTIC"
            and len(v4["android_cases"]) == 36
            and v4["full_security_prerequisite_satisfied"] is False,
            "Wrong exact V4 evidence")
    require(qualified["scope"] == "AUTHENTICATED_BUILD108_PREREQUISITE_RECEIPTS_ONLY_NOT_CERTIFICATION"
            and len(qualified["focused"]["android_cases"]) == 21
            and len(qualified["focused"]["jvm_cases"]) == 13
            and qualified["release"]["signed"] is False
            and qualified["full_security_prerequisite_satisfied"] is False,
            "Incomplete exact model and unsigned qualification evidence")
    require(qualified["release"]["identity"]["merged_manifest_contract_sha256"] ==
            local["boundary"]["manifest_evidence"]["actual_merged_contract_sha256_from_unsigned_receipt"]
            and qualified["release"]["identity"]["expected_manifest_sha256"] ==
            local["boundary"]["manifest_evidence"]["expected_version_only_sha256"],
            "Authenticated actual merged package differs from independently reviewed expected witness")
    return {"scope": "AUTHENTICATED_BUILD108_PRECERTIFICATION_NOT_CERTIFICATION",
            "protected_scope": scope, "v4": v4, "focused": qualified["focused"],
            "release": qualified["release"], "boundaries": local["boundary"],
            "full_security_prerequisite_satisfied": True}
