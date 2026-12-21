"""Bounded semantic linkage for five Build 107 domains, after origin checks.

These facts are derived from already-authenticated preview/package members
and frozen Git source. They are not a substitute for those origin checks,
for live inherited browser/VPN tests, or for remaining domain evidence.
"""
import hashlib
import json
from novaos107_standard_receipt import BOUNDARIES, require, unique

SUPPORTED=frozenset({"main-release-manifest","inherited-browser-vpn",
    "effective-test-edition-isolation","model-runtime-notices","no-production-signing-publication"})
PENDING=tuple(sorted(set(BOUNDARIES)-SUPPORTED))
BROWSER_PATHS=("app/src/main/java/uk/co/traynor/privategallery/core/browser",
 "app/src/main/java/uk/co/traynor/privategallery/core/vpn","app/libs")

def sha(raw):
    require(type(raw) is bytes and bool(raw),"Missing semantic evidence bytes")
    return hashlib.sha256(raw).hexdigest()

def parse(raw):
    return json.loads(raw,object_pairs_hook=unique)

def canonical(value):
    return json.dumps(value,sort_keys=True,separators=(",",":"),allow_nan=False)

def member_hashes(members,names):
    require(all(n in members for n in names),"Missing authenticated domain member")
    return {n:sha(members[n]) for n in names}

def derive(repo,scope,static_facts,preview,members,release,release_members,admission,engineering,runtime,git):
    """Use only verified origin outputs; never authenticate on bare booleans.

    Caller invokes the independent preview and package origin/content validators
    before this helper, and local_scope_receipts has already linked all evidence
    files to the independent scope digest. This adds content-specific matching.
    """
    source,tree=scope["product_source"],scope["product_tree"]
    require(preview["scope"]=="PARTIAL_QUALIFICATION_CONTENT_ONLY" and
            (preview["source"],preview["tree"])==(source,tree) and
            preview["full_security_prerequisite_satisfied"] is False and
            preview["actual_restricted_manifest"] is True and
            preview["exact_model_runtime_and_notice_package_bytes"] is True,
            "Wrong authenticated focused preview for domain facts")
    require(release["scope"]=="AUTHENTICATED_UNSIGNED_PACKAGE_ONLY" and
            release["result"]["signed"] is False and
            "no-signer" in release["result"]["checks"],
            "Missing authenticated unsigned package proof")
    require(sha(admission)==scope["model_admission_sha256"] and
            parse(admission)["runtime"]["aar_sha256"]==scope["runtime_aar_sha256"] and
            parse(runtime)["aar_sha256"]==scope["runtime_aar_sha256"] and
            parse(admission)["approval"]["review_receipt_sha256"]==sha(engineering),
            "Wrong canonical domain model/runtime/notice pins")
    require(static_facts["scope"]=="SOURCE_MANIFEST_STRUCTURE_ONLY_NOT_EFFECTIVE_APK_OR_CERTIFICATION",
            "Wrong static source manifest evidence")
    # Compare actual immutable Git sources, not a caller-supplied PASS value.
    delta=git(repo,"diff","--raw","--no-abbrev","--no-renames","-z",
              scope["baseline_source"],source,"--",*BROWSER_PATHS)
    require(delta==b"","Inherited browser/VPN/library source changed")
    identity={"product_source":source,"product_tree":tree}
    result={
      "main-release-manifest":static_facts,
      "inherited-browser-vpn":{**identity,"scope":"INHERITED_BROWSER_VPN_LIBRARY_SOURCE_CONTINUITY_ONLY",
         "baseline_source":scope["baseline_source"],"baseline_tree":scope["baseline_tree"],
         "unchanged_paths":list(BROWSER_PATHS),"runtime_test_claim":False},
      "effective-test-edition-isolation":{**identity,"scope":"AUTHENTICATED_RESTRICTED_APK_MANIFEST_ONLY",
         "preview_artifact_sha256":preview["artifact_sha256"],"members":member_hashes(members,(
           "rehearsal-effective-manifest.xml","rehearsal-manifest-check.txt","rehearsal-package.json"))},
      "model-runtime-notices":{**identity,"scope":"AUTHENTICATED_APPROVED_MODEL_RUNTIME_NOTICE_PACKAGE_ONLY",
         "preview_artifact_sha256":preview["artifact_sha256"],"release_artifact_sha256":release["artifact_sha256"],
         "admission_sha256":sha(admission),"engineering_sha256":sha(engineering),"runtime_pin_sha256":sha(runtime),
         "runtime_aar_sha256":scope["runtime_aar_sha256"],
         "preview_members":member_hashes(members,("producer-reuse.json","runtime-evidence.txt","semantic.json",
           "sensitive.json","debug-package.json","rehearsal-package.json")),
         "release_members":member_hashes(release_members,("unsigned-producer-reuse.json","unsigned-package-receipt.json"))},
      "no-production-signing-publication":{**identity,"scope":"AUTHENTICATED_QUALIFICATION_JOBS_UNSIGNED_OR_DEBUG_ONLY",
         "preview_artifact_sha256":preview["artifact_sha256"],"release_artifact_sha256":release["artifact_sha256"],
         "preview_members":member_hashes(members,("debug-app-signer.txt","debug-test-signer.txt",
           "rehearsal-unsigned.txt","cleanup.txt")),
         "release_members":member_hashes(release_members,("unsigned-package-receipt.json",)),
         "other_run_or_global_claim":False}
    }
    package=parse(release_members["unsigned-package-receipt.json"])
    require(package["identity"]["signed"] is False and package["apk_retained"] is False and
            package["status"]=="unsigned-candidate-verified-not-retained",
            "Unsigned candidate package retention or signer differs")
    require(release_members["unsigned-producer-reuse.json"]==members["producer-reuse.json"],
            "Unsigned package producer reuse differs")
    require(set(result)==SUPPORTED,"Unsupported semantic domain inventory")
    return result

def verify_reviewed(expected,evidence):
    """Existing independently linked evidence files must equal derived facts."""
    require(set(expected)==SUPPORTED and set(evidence)==set(BOUNDARIES),"Wrong domain evidence inventory")
    for domain,facts in expected.items():
        require(canonical(parse(evidence[domain]))==canonical(facts),
                "Reviewed domain facts differ from derived verified facts: "+domain)
    return {"scope":"BOUNDED_DOMAIN_CONTENT_ONLY_NOT_CERTIFICATION",
            "verified_domains":sorted(SUPPORTED),"pending_domains":list(PENDING),
            "inherited_browser_vpn_runtime_test_claim":False,
            "full_security_prerequisite_satisfied":False}

def verify_all_reviewed(expected, remaining, evidence):
    """Authenticate nine bounded pre-certification facts, never full runtime acceptance."""
    require(set(expected)==SUPPORTED and set(remaining)==set(PENDING)
            and set(evidence)==set(BOUNDARIES),"Incomplete or overlapping pre-cert domain inventory")
    for key,row in remaining.items():
        require(row.get("standard_lane_dynamic_tests_required") is True and
                row.get("full_domain_runtime_accepted") is False,
                "Remaining domain attempted to assert final runtime acceptance: "+key)
    all_facts={**expected,**remaining}
    require(set(all_facts)==set(BOUNDARIES),"Wrong complete pre-cert domain inventory")
    for key,facts in all_facts.items():
        require(canonical(parse(evidence[key]))==canonical(facts),
                "Reviewed domain facts differ from derived verified facts: "+key)
    return {"scope":"COMPLETE_PRECERT_DOMAIN_FACTS_NOT_CERTIFICATION",
            "verified_domains":sorted(all_facts),"pending_domains":[],
            "standard_lane_dynamic_tests_required":True,
            "full_security_prerequisite_satisfied":False}
