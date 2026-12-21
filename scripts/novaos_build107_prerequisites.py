"""Executable Build 107 verification; all required receipts remain fail-closed.

No workflow activation or review approval. The normal collector authenticates
the original preview run/job/artifact and exact source; local scope validates
static source boundaries against actual product Git blobs. Full qualification
requires exact focused JVM, independently reviewed release and domain evidence;
full JVM remains mandatory output of standard certification prepare.
"""
from hashlib import sha256
import json
from pathlib import Path
import re
from xml.etree import ElementTree as ET

from novaos107_standard_receipt import (require, linked_record, link_boundary_only,
    authenticate_partial_preview_content, BOUNDARIES)
from novaos107_source_manifest_boundary import verify as verify_source_manifests, FILES
from novaos107_qualified_preview_metadata import actual_manifest

REVIEW=Path("docs/novaos107/build107-protected-receipts")
ADMISSION=Path("docs/novaos107/photo-model-release-admission.json")
ENGINEERING=Path("docs/novaos107/photo-model-attribution-review/final-qualification-notice-engineering-receipt.json")
RUNTIME=Path("docs/novaos107/owned-runtime-production-pins.json")
PRODUCT="aa51b3ae8709ebbb1d8a100d296e1c18a390d39a"
PRODUCT_TREE="9ef0e27af040aaec84fa1bfaa14caed56abd32de"
RELEASE_DERIVATIVE="799a1b713c107163f93e6278f05e18a84d20952c"
ANDROID="{http://schemas.android.com/apk/res/android}"
RELEASE_CHECKS=["compile","lint","classpath-and-assets","merged-manifest","unsigned-zip","no-signer",
    "backup-exclusions","pinned-model-and-runtime","Tor-native","OCR-two-64-bit-ABI","16KiB-alignment"]
PREVIEW_STEPS=frozenset({
    "Admit exact owner push and temporary qualification scope",
    "Prepare pinned Android 17 toolchain",
    "Retrieve exact independently reviewed admitted producer artifact",
    "Separately assess unsigned release-equivalent manifest using the same inputs",
    "Build exact model-equipped debug pair and verify approved bytes",
    "Run twenty-one exact model vault backup external-return and owner permission journeys",
    "Check unsigned restricted model-equipped archive and scoped lint",
    "Dispose of runner-local APKs models native and source inputs",
    "Retain only exact preview text metadata"})

def sha(raw):return sha256(raw).hexdigest()

def parse(raw):
    from novaos107_standard_receipt import unique
    return json.loads(raw,object_pairs_hook=unique)

def read_git_bound(repo,path,git):
    candidate=repo/path
    require(candidate.is_file() and not candidate.is_symlink(),"Missing reviewed receipt: "+str(path))
    raw=candidate.read_bytes()
    require(raw==git(repo,"show",f"HEAD:{path}"),"Receipt differs from frozen overlay Git blob: "+str(path))
    require(0<len(raw)<=64*1024*1024,"Reviewed receipt size bound")
    return raw

def verify_static(repo,record,git):
    require((record["product_source"],record["product_tree"])==(PRODUCT,PRODUCT_TREE),
            "This reviewed manifest boundary belongs to exact PRODUCT")
    old={v:git(repo,"show",f"{record['baseline_source']}:app/src/{v}/AndroidManifest.xml") for v in FILES}
    new={v:git(repo,"show",f"{record['product_source']}:app/src/{v}/AndroidManifest.xml") for v in FILES}
    facts=verify_source_manifests(old,new)
    for v in FILES:
        require((repo/f"app/src/{v}/AndroidManifest.xml").read_bytes()==new[v],
                "Overlay changed actual product manifest")
    pkg="app/src/main/java/uk/co/traynor/privategallery"
    require(not git(repo,"diff","--name-only",record["baseline_source"],record["product_source"],"--",
                    f"{pkg}/core/browser",f"{pkg}/core/vpn","app/libs"),
            "Inherited browser/VPN/library boundary changed")
    release=ET.fromstring(new["release"]).find("application")
    require(release is not None and all(n.get(ANDROID+"enabled")=="false" for n in release),
            "Release SMS-role components must start disabled")
    for cls,permission in (("NativeSmsDeliveryReceiver","BROADCAST_SMS"),("NativeMmsNoticeReceiver","BROADCAST_WAP_PUSH")):
        rows=[n for n in release.findall("receiver") if n.get(ANDROID+"name")==".core.messaging."+cls]
        require(len(rows)==1 and rows[0].get(ANDROID+"permission")=="android.permission."+permission,
                "Release delivery receiver lost platform authority")
    return facts

def local_scope_receipts(repo,record,git):
    """Real static checks and exact checked-in reviewed receipts, no API claims."""
    facts=verify_static(repo,record,git)
    boundary=read_git_bound(repo,REVIEW/"boundary.json",git)
    evidence={k:read_git_bound(repo,REVIEW/"boundary"/(k+".json"),git) for k in BOUNDARIES}
    link_boundary_only(boundary,record,evidence)
    preview=read_git_bound(repo,REVIEW/"preview.json",git)
    from novaos107_standard_receipt import parse_preview_pin
    pin=parse_preview_pin(preview,record)
    release_origin=read_git_bound(repo,REVIEW/"release-origin.json",git)
    expected_decoded=read_git_bound(repo,REVIEW/"release-expected-decoded-manifest.xml",git)
    from novaos107_release_sidecar import parse_pin
    parse_pin(release_origin,record,pin["release_origin_sha256"])
    # Independent review must bind actual static evidence, not arbitrary PASS.
    require(parse(evidence["main-release-manifest"])==json.loads(json.dumps(facts)),
            "Main/release source manifest review does not equal actual frozen Git facts")
    return {"facts":facts,"boundary":boundary,"evidence":evidence,"preview":preview,
            "release_origin":release_origin,"expected_decoded":expected_decoded}

def canonical_node(node):
    return (node.tag,sorted(node.attrib.items()),(node.text or "").strip(),
            sorted((canonical_node(child) for child in node),key=repr))

def verify_unsigned_candidate(package_raw,merge_raw,ordered_raw,xml_raw,decoded_xml_raw,scope):
    """Actual release-equivalent candidate receipt schema from guardian runner.

    Caller authenticates exact original owner/package and preflight job artifacts
    first. This verifies their content; it never accepts a signed Release task.
    """
    p,m,o=map(parse,(package_raw,merge_raw,ordered_raw))
    require(o.get("schema")==1 and o.get("status")=="ordered-inputs-only-not-merged"
            and o.get("product_commit")==scope["product_source"],"Wrong ordered release input receipt")
    require(m.get("schema")==1 and m.get("status")=="manifest-only-review-required-not-packaged"
            and m.get("product_commit")==scope["product_source"] and m.get("candidate_commit")==RELEASE_DERIVATIVE
            and m.get("release_input_receipt_sha256")==sha(ordered_raw)
            and m.get("merged_manifest_sha256")==sha(xml_raw) and m.get("manifest_bytes")==len(xml_raw)
            and m.get("apk_generated") is False,"Wrong exact release manifest preflight")
    require(set(p)=={"status","product_commit","derivative_commit","identity","runtime_aar_sha256","checks","apk_retained"}
            and p["status"]=="unsigned-candidate-verified-not-retained" and p["product_commit"]==scope["product_source"]
            and p["derivative_commit"]==RELEASE_DERIVATIVE and p["runtime_aar_sha256"]==scope["runtime_aar_sha256"]
            and p["checks"]==RELEASE_CHECKS and p["apk_retained"] is False,"Wrong unsigned release-equivalent package receipt")
    i=p["identity"]
    require(set(i)=={"sha256","bytes","package","versionCode","versionName","merged_manifest_contract_sha256",
                 "expected_manifest_sha256","source_manifest_declarations_checked","native_abis","signed"}
            and type(i["bytes"]) is int and i["bytes"]>0 and re.fullmatch(r"[0-9a-f]{64}",i["sha256"])
            and i["package"]=="uk.co.traynor.privategallery" and i["versionCode"]==107 and i["versionName"]=="2.6.0"
            and i["signed"] is False and i["native_abis"]==["arm64-v8a","armeabi-v7a","x86","x86_64"]
            and type(i["source_manifest_declarations_checked"]) is int and i["source_manifest_declarations_checked"]>0
            and i["expected_manifest_sha256"]==sha(decoded_xml_raw),"Wrong release-equivalent APK identity")
    require(0<len(xml_raw)<5_000_000 and b"<!DOCTYPE" not in xml_raw.upper() and b"<!ENTITY" not in xml_raw.upper(),
            "Unsafe merged manifest")
    require(0<len(decoded_xml_raw)<5_000_000 and b"<!DOCTYPE" not in decoded_xml_raw.upper()
            and b"<!ENTITY" not in decoded_xml_raw.upper(),"Unsafe separately reviewed decoded manifest")
    preflight=ET.fromstring(xml_raw)
    require(preflight.tag=="manifest" and preflight.get("package")==i["package"],"Wrong raw preflight manifest")
    root=ET.fromstring(decoded_xml_raw); app=root.find("application")
    require(root.tag=="manifest" and root.get("package")==i["package"] and root.get(ANDROID+"versionCode")=="107"
            and root.get(ANDROID+"versionName")=="2.6.0" and app is not None
            and app.get(ANDROID+"allowBackup")=="false" and app.get(ANDROID+"debuggable","false")=="false"
            and app.get(ANDROID+"testOnly","false")=="false","Wrong actual reviewed merged release identity")
    require(i["merged_manifest_contract_sha256"]==sha(repr(canonical_node(root)).encode()),
            "Actual package manifest contract differs from reviewed full merge")
    return {"apk_sha256":i["sha256"],"merged_manifest_sha256":sha(xml_raw),"decoded_manifest_sha256":sha(decoded_xml_raw),"signed":False,"checks":RELEASE_CHECKS}

def authenticate_precertification(api,collector,owner,repo,scope,local):
    """Authenticate actual model-equipped preview. No substituted V14 or compile-only data."""
    admission=(repo/ADMISSION).read_bytes()
    engineering=parse((repo/ENGINEERING).read_bytes());runtime=parse((repo/RUNTIME).read_bytes())
    require(sha((repo/ENGINEERING).read_bytes())==parse(admission)["approval"]["review_receipt_sha256"],
            "Wrong exact engineering review receipt")
    result,members=authenticate_partial_preview_content(api,collector,owner,local["preview"],scope,
            reviewed_step_floor=PREVIEW_STEPS,admission_raw=admission,engineering_receipt=engineering,runtime_pin=runtime,return_members=True)
    require(result["scope"]=="PARTIAL_QUALIFICATION_CONTENT_ONLY","Wrong preview scope")
    from novaos107_focused_jvm import CASES
    jvm=result["focused_jvm"]
    require(jvm["scope"]=="EXACT_FOCUSED_JVM_ONLY" and jvm["focused_jvm_cases"]==sorted(CASES) and
            jvm["full_jvm_claim"] is False,"Wrong exact-source focused JVM evidence")
    from novaos107_standard_receipt import parse_preview_pin
    from novaos107_release_sidecar import authenticate, verify_links
    pin=parse_preview_pin(local["preview"],scope)
    # Validate actual source-manifest preflight members, not just the preview job's success.
    import importlib.util
    spec=importlib.util.spec_from_file_location("nova107_manifest_evidence",repo/"docs/novaos107/protected-lane-draft/manifest-evidence.py")
    manifest=importlib.util.module_from_spec(spec); spec.loader.exec_module(manifest)
    manifest.validate({name:members[name] for name in manifest.NAMES})
    release_pin,release_members=authenticate(api,collector,owner,local["release_origin"],scope,pin["release_origin_sha256"])
    release=verify_links(release_pin,release_members,pin,members,local["expected_decoded"],scope,verify_unsigned_candidate)
    require(release["scope"]=="AUTHENTICATED_UNSIGNED_PACKAGE_ONLY","Wrong release sidecar scope")
    from novaos107_v19_jvm_prior import authenticate as authenticate_prior_jvm
    prior=authenticate_prior_jvm(api,collector,owner,scope)
    require(prior["scope"]=="V19_FOCUSED_JVM_PRIOR_EVIDENCE_ONLY" and
            prior["full_security_prerequisite_satisfied"] is False and prior["focused_jvm_cases"]==13,
            "Wrong focused JVM prior evidence")
    from novaos107_domain_semantics import derive, verify_all_reviewed
    from novaos107_remaining_domain_semantics import derive_remaining
    from novaos_build100_intake import git
    expected=derive(repo,scope,local["facts"],result,members,release,release_members,admission,
                    (repo/ENGINEERING).read_bytes(),(repo/RUNTIME).read_bytes(),git)
    remaining=derive_remaining(repo,scope,result,members,release,release_members,
                              local["expected_decoded"],prior,git)
    domains=verify_all_reviewed(expected,remaining,local["evidence"])
    require(domains["scope"]=="COMPLETE_PRECERT_DOMAIN_FACTS_NOT_CERTIFICATION" and
            domains["verified_domains"]==sorted(BOUNDARIES) and domains["pending_domains"]==[] and
            domains["full_security_prerequisite_satisfied"] is False and
            domains["standard_lane_dynamic_tests_required"] is True,
            "Wrong complete independently reviewed pre-cert domain facts")
    # Only eligibility to run the normal lane: no certification, runtime acceptance,
    # or full JVM claim. The existing shared prepare executes full testDebugUnitTest
    # and the retained plan, all original eight shards and aggregate must pass.
    return {"scope":"AUTHENTICATED_PRECERTIFICATION_ONLY","protected_scope":scope,
            "full_security_prerequisite_satisfied":True,"full_jvm_completed":False,
            "normal_certification_pending":True,"focused_preview":result,
            "unsigned_release":release,"historical_focused_jvm":prior,"domains":domains}
