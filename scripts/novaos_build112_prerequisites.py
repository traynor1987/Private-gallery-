"""Build112: preserve original bounded source review and authenticated qualification, not certification."""
from hashlib import sha256
import json
from pathlib import Path
from novaos_build112_scope import require, unique
ROOT=Path("docs/novaos112/build112-protected-receipts")
BOUNDARY=ROOT/"boundary.json"
PREVIEW=ROOT/"preview.json"
SOURCE_REVIEW=Path("docs/novaos112/qualification/source-review-6035995e.json")
QUALIFICATION_PIN=Path("docs/novaos112/certification-staging/qualification-receipts.json")
PRIOR=Path("docs/novaos111/build111-protected-receipts/boundary.json")
def digest(raw): return sha256(raw).hexdigest()
def parse(raw): return json.loads(raw,object_pairs_hook=unique)
def bound(repo,path,git):
    target=repo/path
    require(target.is_file() and not target.is_symlink(),"Missing reviewed record: "+str(path))
    raw=target.read_bytes()
    require(0<len(raw)<64*1024*1024 and raw==git(repo,"show",f"HEAD:{path}"),"Record differs from frozen Git: "+str(path))
    return raw
def local_scope_receipts(repo,scope,git):
    boundary=bound(repo,BOUNDARY,git)
    preview=bound(repo,PREVIEW,git)
    require(digest(boundary)==scope["boundary_review_sha256"] and digest(preview)==scope["preview_review_sha256"],"Wrong reviewed scope receipts")
    b=parse(boundary)
    source=scope["product_source"]; tree=scope["product_tree"]
    require(b["schema"]==1 and b["source"]==source and b["source_tree"]==tree,"Wrong exact source boundary")
    raw=bound(repo,SOURCE_REVIEW,git)
    require(digest(raw)==b["source_review_sha256"]=="86746717f3776260b9ae540a72acc7760f8bbf4aa6cfedd8f33fbb758fbe670d","Wrong independent source review")
    r=parse(raw)
    require(r["candidate"]["commit"]==source and r["candidate"]["tree"]==tree and r["status"]=="SOURCE_ONLY_INDEPENDENT_REVIEW_QUALIFICATION_ADMISSION_RECOMMENDED_NOT_CERTIFIED","Independent source review mismatch")
    require(len(r["changedEntries"])==92 and len(r["unchangedProtectedEntries"])==79,"Source inventory incomplete")
    for path,row in {**{p:x["product"] for p,x in r["changedEntries"].items()},**r["unchangedProtectedEntries"]}.items():
        require(row is not None and not Path(path).is_absolute() and ".." not in Path(path).parts and git(repo,"rev-parse",f"{source}:{path}").decode().strip()==row["sha"],"Source review Git blob changed: "+path)
    prior=bound(repo,PRIOR,git)
    require(digest(prior)==b["prior_boundary_sha256"]=="21b1206001626408da2de94dcf00f020c9d236963a6fdda92b2ec8c7d7da1621","Prior independent boundary changed")
    domains=parse(prior)["domains"]
    require(set(b["prior_domain_paths"])=={x["domain"] for x in domains},"Missing prior boundary domain")
    for domain in domains:
        rows=b["prior_domain_paths"][domain["domain"]]
        require(set(rows)=={x["path"] for x in domain["reviewed_paths"]},"Incomplete prior domain paths")
        for old in domain["reviewed_paths"]:
            path=old["path"]; current=rows[path]
            require(git(repo,"rev-parse",f"{source}:{path}").decode().strip()==current,"Reviewed domain Git blob changed: "+path)
            if current!=old["git_blob_sha"]:
                require(path in r["changedEntries"] and r["changedEntries"][path]["product"]["sha"]==current,"Unreviewed domain delta: "+path)
    m=b["manifest_evidence"]
    import xml.etree.ElementTree as ET
    def canon(node):
        return node.tag,sorted(node.attrib.items()),(node.text or "").strip(),sorted((canon(c) for c in node),key=repr)
    old=bound(repo,ROOT/"expected-decoded-manifest-111-witness.xml",git)
    new=bound(repo,ROOT/"expected-decoded-manifest-112.xml",git)
    require(all(b"<!DOCTYPE" not in x.upper() and b"<!ENTITY" not in x.upper() for x in (old,new)),"Unsafe witness XML")
    require(digest(old)==m["previous_decoded_sha256"]=="a428616cef05a84c6c08b606f58bc252042e20be3dade4cce0b061a9b19d6edb"
            and digest(new)==m["expected_manifest_sha256"]=="575ce2b6365d9490811d075cd94865c9504b902e3a948146095889ec455a7eff"
            and digest(repr(canon(ET.fromstring(old))).encode())=="40971532e1c534f188329c2bca070ba6c410eabb87288701dfd1349875d9551a"
            and digest(repr(canon(ET.fromstring(new))).encode())==m["actual_merged_contract_sha256_from_unsigned_receipt"]=="46308f11dc63d01c32af26389513946c509e6febdef748538b901cfdf726b156"
            and m["exact_candidate_raw_independently_decoded"] is False and m["source_declarations_checked"]==77,"Wrong actual merged manifest witness")
    expected=parse(preview)
    require(expected=={"status":"REVIEWED_EXACT_BUILD112_PREREQUISITES_NOT_CERTIFICATION","product_source":source,"product_tree":tree,"qualification_validator_sha256":digest(bound(repo,Path("scripts/novaos_build112_qualification_receipts.py"),git)),"qualification_pin_sha256":digest(bound(repo,QUALIFICATION_PIN,git))},"Wrong qualification review")
    return {"boundary":b,"preview":expected}
def authenticate_precertification(api,collector,owner,repo,scope,local):
    from novaos_build112_qualification_receipts import authenticate
    from novaos_build100_intake import git
    qualified=authenticate(api,collector,owner,parse(bound(repo,QUALIFICATION_PIN,git)))
    require(len(qualified["development"]["android_cases"])==134 and len(qualified["focused"]["android_cases"])==32 and len(qualified["focused"]["jvm_cases"])==13 and qualified["release"]["signed"] is False,"Incomplete exact qualification")
    m=local["boundary"]["manifest_evidence"]
    require(qualified["release"]["identity"]["merged_manifest_contract_sha256"]==m["actual_merged_contract_sha256_from_unsigned_receipt"]
            and qualified["release"]["identity"]["expected_manifest_sha256"]==m["expected_manifest_sha256"],"Authenticated package differs from reviewed witness")
    return {"scope":"AUTHENTICATED_BUILD112_PRECERTIFICATION_NOT_CERTIFICATION","protected_scope":scope,**qualified,"boundaries":local["boundary"],"full_security_prerequisite_satisfied":True}
