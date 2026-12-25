import hashlib,json,os,subprocess,zipfile,io
from pathlib import Path
from tempfile import TemporaryDirectory
repo="traynor1987/Private-gallery-"
def api(path):
    return subprocess.check_output(["gh","api",f"repos/{repo}/{path}"])
def obj(path):
    return json.loads(api(path))
def sha(data):
    return hashlib.sha256(data).hexdigest()
source="aed34ee7e3f69e29cf5372e7761b76591979e696"
tree="96ca2e0f25061e0c64db6eb1883190ae0e6073be"
base="d1833589e5601be50ca503d6ca79424d26bfd96c"
base_tree="79eff505cc205ab8d2f2ea688327dd6e2a60c364"
pins=[
 ("app",51690898256,159788797631,17811522883,"4edc4d41bdc8c019c48f3e87ee9dcd20f2f5017d","7ba19090b60e1f4a19a20835f07b565572ba936a","diagnostic/novaos108-protected-rehearsal-app-once","novaos108-rehearsal-app-attempt-1","a7a6baa9c08bf1055ac3e796c25d889425977c514176efee1ae14ec9142104bf",103446740),
 ("text",51690898256,159788797631,17811443167,"4edc4d41bdc8c019c48f3e87ee9dcd20f2f5017d","7ba19090b60e1f4a19a20835f07b565572ba936a","diagnostic/novaos108-protected-rehearsal-app-once","novaos108-rehearsal-package-metadata-attempt-1","b8586f2e10941bdcaf12c01717312cf56347b8b797e4d3b408b8fd4554dbf149",4304),
 ("fixture",51691162331,159789662296,17811283443,"831d33bb1959e61be573b9621254c9fdd8fc10c2","6811da3b6c39bd232bd21e403f9719896280427f","diagnostic/novaos108-rehearsal-fixture-once","novaos108-rehearsal-fixture-attempt-1","a3b2f7aae95f31856d1f39e7b95f7b16f28cec2d0b7c7744969411996eb2c460",4889539),
 ("security",51684236810,159778836797,17808309501,"9034f0c14a4dc0028840f736e5ebea5216295fe2","53caf2573b14fff896e2790ee181bc3ea53fb07e",None,"novaos108-recovery-aggregate-attempt-1","250801f1e9b50ea9c1edd68fb600bcfdb0e95c0fc92cdc9273f84b6282d3350b",None)]
data={}
out={}
for key,run,job,artifact,head,head_tree,branch,name,digest,size in pins:
    r=obj(f"actions/runs/{run}")
    j=obj(f"actions/jobs/{job}")
    a=obj(f"actions/artifacts/{artifact}")
    assert r["id"]==run and r["run_attempt"]==1 and r["conclusion"]=="success" and r["head_sha"]==head and r["event"]=="push"
    assert r["actor"]["id"]==r["triggering_actor"]["id"]==16270479
    assert j["id"]==job and j["run_id"]==run and j["conclusion"]=="success" and j["head_sha"]==head
    assert obj(f"git/commits/{head}")["tree"]["sha"]==head_tree
    assert a["id"]==artifact and a["name"]==name and a["digest"]=="sha256:"+digest and a["expired"] is False
    assert a["workflow_run"]["id"]==run and a["workflow_run"]["head_sha"]==head and a["workflow_run"]["repository_id"]==a["workflow_run"]["head_repository_id"]==1374324372
    if branch: assert a["workflow_run"]["head_branch"]==r["head_branch"]==branch
    if size: assert a["size_in_bytes"]==size
    raw=api(f"actions/artifacts/{artifact}/zip")
    assert len(raw)==a["size_in_bytes"] and sha(raw)==digest
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        names=z.namelist()
        assert len(names)==len(set(names)) and all(not n.startswith("/") and ".." not in Path(n).parts for n in names)
        assert sum(i.file_size for i in z.infolist())<300_000_000
        data[key]={n:z.read(n) for n in names}
    out[key]={"run":run,"job":job,"artifact":artifact,"archive":digest,"source":head,"tree":head_tree,"members":{n:{"sha256":sha(v),"size":len(v)} for n,v in data[key].items()}}
app=data["app"];txt=data["text"];fixture=data["fixture"];security=data["security"]
assert set(app)=={"nova107-rehearsal-app/app-unsigned.apk","nova107-unsigned-package-evidence/unsigned-package-receipt.json","nova107-unsigned-package-evidence/producer-reuse.json"}
assert set(txt)=={"unsigned-package-receipt.json","unsigned-preflight-auth.json","version-only-manifest-receipt.json","provenance.txt","producer-reuse.json","android17-sdk.json","cleanup.txt"}
assert set(fixture)=={"android17-sdk-source.properties","android17-sdk.json","compiled-instrumentation.apk","fixture-inputs.json"}
assert set(security)=={"receipt.json"}
for n in ("unsigned-package-receipt.json","producer-reuse.json"):
    assert txt[n]==app["nova107-unsigned-package-evidence/"+n]
r=json.loads(txt["unsigned-package-receipt.json"]);i=r["identity"];apk=app["nova107-rehearsal-app/app-unsigned.apk"]
assert r["product_commit"]==source and r["derivative_commit"]=="ca1a446d7e7aee5a50a8875fa7a0fc5054c2b688"
assert r["apk_retained"] is True and r["status"]=="unsigned-candidate-verified-for-rehearsal"
assert r["checks"]==["compile","lint","classpath-and-assets","merged-manifest","unsigned-zip","no-signer","backup-exclusions","pinned-model-and-runtime","Tor-native","OCR-two-64-bit-ABI","16KiB-alignment"]
assert i["sha256"]==sha(apk) and i["bytes"]==len(apk) and i["versionCode"]==108 and i["versionName"]=="2.6.5" and i["signed"] is False and i["package"]=="uk.co.traynor.privategallery"
assert i["expected_manifest_sha256"]=="4e1f81b186006985ef355835877ca970957289d9d4530c8cf7009bfeaf5d3c57"
f=json.loads(fixture["fixture-inputs.json"])
assert f["source"]==source and f["tree"]==tree and f["baseline"]==base and f["baseline_tree"]==base_tree and f["decision"]=="COMPILED" and f["prior_107_fixture_sha256"]=="24fbabee059c7ee16bed43944262c302b169cd96e57d9691fd682b89aa51cd9d" and f["instrumentation_sha256"]==sha(fixture["compiled-instrumentation.apk"])
s=json.loads(security["receipt.json"])
assert (s["decision"],s["product_source"],s["product_tree"],s["android_cases"],s["jvm_cases"])==("PASS",source,tree,1661,1229) and [x["shard"] for x in s["shards"]]==list(range(1,9))
print("AUTHENTICATED_INPUTS_ONLY "+json.dumps({**out,"app_identity":i,"fixture_identity":f},sort_keys=True),flush=True)
release=obj("releases/latest")
tag=obj("git/ref/tags/v2.6.0")
assert release["tag_name"]=="v2.6.0" and release["draft"] is False and release["prerelease"] is False
assert tag["ref"]=="refs/tags/v2.6.0"
ref=tag["object"]
print("BASELINE_TAG_REFERENCE "+json.dumps(ref,sort_keys=True),flush=True)
if ref["type"]=="tag":
    tag_record=obj(f"git/tags/{ref['sha']}")
    assert tag_record["sha"]==ref["sha"] and tag_record["tag"]=="v2.6.0"
    ref=tag_record["object"]
    print("BASELINE_TAG_TARGET "+json.dumps(ref,sort_keys=True),flush=True)
print("LIVE_RELEASE_METADATA "+json.dumps({"id":release["id"],"tag":release["tag_name"],"assets":[{k:x[k] for k in ("name","id","size","digest")} for x in release["assets"]]},sort_keys=True),flush=True)
assert ref["type"]=="commit" and ref["sha"]=="ab722d69e95fd9d50c4ec5528220b352e3e8af"
assert obj("git/commits/"+ref["sha"])["tree"]["sha"]==base_tree
assets={x["name"]:{k:x[k] for k in ("id","size","digest")} for x in release["assets"]}
assert assets["private-gallery-release.apk"]["digest"]=="sha256:ec461912f11ddc82731dc784318e81cf3ea7811b27943a2eef08d93c12dafa89"
out["baseline"]={"source":ref["sha"],"tree":base_tree,"release_id":release["id"],"assets":assets}
out["app_identity"]=i
out["fixture_identity"]=f
out["decision"]="PASS_READ_ONLY_INPUT_PINS"
print(json.dumps(out,sort_keys=True))
