"""Inactive exact V23 prerequisite integration.

No workflow activation or approval. Both original artifacts must be authenticated
by the standard collector; a partial result must not admit certification.
"""
from hashlib import sha256
from pathlib import Path
from novaos107_standard_receipt import require, linked_record, link_boundary_only, BOUNDARIES, unique
from novaos_build107_scope_evidence import verify_frozen_source
from novaos107_v23_domain_review import verify as verify_domains
from novaos107_v23_semantic_boundaries import verify_static_records, verify_authenticated_domains
import novaos107_v23_focused_receipt as focused
import novaos107_v23_package_receipt as package
import json

REVIEW=Path("docs/novaos107/build107-protected-receipts")

def digest(raw):
    return sha256(raw).hexdigest()

def parse(raw):
    return json.loads(raw, object_pairs_hook=unique)

def read_git_bound(repo,path,git):
    target=repo/path
    require(target.is_file() and not target.is_symlink(), "Missing reviewed receipt: "+str(path))
    raw=target.read_bytes()
    require(0<len(raw)<=64*1024*1024 and raw==git(repo,"show",f"HEAD:{path}"),
            "Receipt differs from frozen overlay Git blob: "+str(path))
    return raw

def local_scope_receipts(repo,scope,git):
    require((scope["product_source"],scope["product_tree"])==(focused.PIN["source"],focused.PIN["tree"]),
            "Not exact V23 protected scope")
    facts=verify_frozen_source(repo,scope,git)
    reviewed_domains=verify_domains(repo,scope,git)
    boundary=read_git_bound(repo,REVIEW/"boundary.json",git)
    evidence={k:read_git_bound(repo,REVIEW/"boundary"/(k+".json"),git) for k in BOUNDARIES}
    link_boundary_only(boundary,scope,evidence)
    verify_static_records(repo,scope,git,facts,reviewed_domains,evidence,parse)
    preview=read_git_bound(repo,REVIEW/"preview.json",git)
    pin=linked_record(preview,scope,"preview_review_sha256",
                      ("focused_artifact_sha256","release_origin_sha256","decoded_manifest_sha256"))
    require(pin["focused_artifact_sha256"]==focused.PIN["artifact_digest"]
            and pin["decoded_manifest_sha256"]==package.EXPECTED_MANIFEST,
            "Wrong exact V23 focused or decoded manifest binding")
    release=read_git_bound(repo,REVIEW/"release-origin.json",git)
    xml=read_git_bound(repo,REVIEW/"release-expected-decoded-manifest.xml",git)
    require(digest(release)==pin["release_origin_sha256"] and digest(xml)==pin["decoded_manifest_sha256"],
            "Wrong exact independently pinned release evidence")
    release_pin=parse(release)
    require(release_pin.get("status")=="INDEPENDENTLY_REVIEWED_EXACT_UNSIGNED_PACKAGE",
            "Actual successful independently reviewed package mandatory")
    return {"facts":facts,"reviewed_domains":reviewed_domains,"boundary":boundary,"evidence":evidence,"preview":pin,
            "release_pin":release_pin,"expected_decoded":xml}

def authenticate_precertification(api,collector,owner,repo,scope,local):
    result,members=focused.authenticate(api,collector,owner,repo,scope)
    require(len(result["android_cases"])==21 and len(result["jvm_cases"])==13
            and result["full_security_prerequisite_satisfied"] is False,
            "Wrong exact focused qualification evidence")
    release=package.authenticate(api,collector,owner,local["release_pin"],scope,members,local["expected_decoded"])
    require(release["scope"]=="AUTHENTICATED_UNSIGNED_PACKAGE_ONLY"
            and release["signed"] is False and release["full_security_prerequisite_satisfied"] is False,
            "Wrong exact unsigned package evidence")
    domains=verify_authenticated_domains(result,members,release,local["expected_decoded"])
    return {"scope":"AUTHENTICATED_BUILD107_PRECERTIFICATION_NOT_CERTIFICATION",
            "protected_scope":scope,"focused":result,"release":release,"boundaries":domains,
            "full_security_prerequisite_satisfied":True}
