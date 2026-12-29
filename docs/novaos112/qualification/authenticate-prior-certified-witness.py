#!/usr/bin/env python3
"""Reauthenticate the exact already-certified Build 111 historical manifest witness.
The original short-lived V23 archives expired; this does NOT claim a fresh V23 retrieval.
Both original digests and the independently accepted witness remain mandatory.
"""
from hashlib import sha256
import io,json,os,stat
from pathlib import Path
from zipfile import ZipFile
from collect_novaos_whats_up_pr_first import GitHub
import collect_novaos_security_shards as c
from novaos_release_dispatch import owner
import importlib.util
root=Path("docs/novaos107/protected-lane-draft")
spec=importlib.util.spec_from_file_location("manifest_evidence",root/"manifest-evidence.py")
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
def need(ok,msg):
    if not ok: raise ValueError(msg)
def digest(b):return sha256(b).hexdigest()
def parse(b):return json.loads(b,object_pairs_hook=m.unique)
def authenticated(api,run_id,wrapper,tree,branch,workflow,attempt,job_id,job_name,steps,name,upload,artifact_id,size,sha):
    run=c.owner_run(api,run_id,wrapper,tree,branch,workflow,completed=True)
    need(run["run_attempt"]==attempt and all(owner(run.get(k)) for k in ("actor","triggering_actor")),"Wrong exact owner run or attempt")
    j=c.successful(c.jobs(api,run,attempt)["jobs"],job_name,set(steps))
    need(j["id"]==job_id,"Wrong exact job")
    a=c.artifact_for(c.pages(api,f"actions/runs/{run_id}/artifacts","artifacts"),name)
    need(a["id"]==artifact_id and a["size_in_bytes"]==size and a["digest"]=="sha256:"+sha,"Wrong exact retained receipt")
    raw,_=c.authenticate_artifact(api,run,j,a,name,upload)
    need(len(raw)==size and digest(raw)==sha and api.get(f"actions/runs/{run_id}")==run,"Artifact or run changed")
    return raw
def exact_members(raw,expected):
    with ZipFile(io.BytesIO(raw)) as z:
        rows=z.infolist()
        need(len(rows)==len(expected) and {x.filename for x in rows}==set(expected),"Wrong receipt members")
        need(all(not x.is_dir() and not x.flag_bits&1 and stat.S_IFMT(x.external_attr>>16) in (0,stat.S_IFREG) and 0<x.file_size<=262144 for x in rows),"Unsafe receipt entry")
        result={x.filename:z.read(x) for x in rows}
    return result
def main():
    api=GitHub(os.environ.pop("GH_TOKEN",""))
    prior={"artifact":{"id":18034489013,"members":{"android17-sdk.json":{"sha256":"26996353f2706c3b58ef78282f48d66ed8925c0ac6eb4846e4003c771f21f9e8","size":217},"cleanup.txt":{"sha256":"564a66bb98e1ba74b50437f53bffd53c4d23a3e02f9bb940d7bf8844c3194f26","size":49},"producer-reuse.json":{"sha256":"a20ac3747ed5d2e9b9ecc16de3dbe36c7a739f28a0a552ceed3d822661158510","size":529},"provenance.txt":{"sha256":"e0667d32b115c1ba13bbccc1011ffc84fe5a8153ccaf20df01f949ebfbed450e","size":2016},"unsigned-package-receipt.json":{"sha256":"638f21e62819b406cab37103e5aa3798768c96319db759948ff54dd6faaa6511","size":1023},"unsigned-preflight-auth.json":{"sha256":"2ede8a3a52eac70ac65f7eb7cdc405659a2d160d0ad4bacc1b43067dade4f82b","size":1738},"voice-manifest-receipt.json":{"sha256":"6c036ab3a04ce8677c5972043092337136f703e4a15cfbf2e9d015c3e9ba632b","size":663}},"name":"novaos111-unsigned-v5-package-attempt-1","producer_job":161602789423,"sha256":"2370e603abb34d9ed2ee71da46f50724baf7ff9b865a8fb5a5632ab6877d83a3","size":4313,"upload":"Retain exact bounded manifest text evidence"},"attempt":1,"branch":"diagnostic/novaos111-unsigned-v5-equivalent","conclusion":"success","job":[{"conclusion":"success","id":161602789423,"name":"Exact reviewed unsigned production-equivalent package","steps":[{"conclusion":"success","name":"Set up job"},{"conclusion":"success","name":"Run actions/checkout@11d5960a326750d5838078e36cf38b85af677262"},{"conclusion":"success","name":"Admit exact owner push and temporary qualification scope"},{"conclusion":"success","name":"Run actions/setup-java@b6effb05e454b25005698d916606bdc6ffcbf961"},{"conclusion":"success","name":"Run actions/cache/restore@0057852bfaa89a56745cba8c7296529d2fc39830"},{"conclusion":"success","name":"Prepare pinned Android 17 toolchain"},{"conclusion":"success","name":"Authenticate prior independent manifest witnesses, exact voice manifest delta and admitted producer"},{"conclusion":"success","name":"Verify the pinned Tesseract model before compilation"},{"conclusion":"success","name":"Verify exact unsigned production-equivalent APK"},{"conclusion":"success","name":"Dispose of runner-local admitted binaries"},{"conclusion":"success","name":"Retain exact bounded manifest text evidence"},{"conclusion":"success","name":"Post Run actions/setup-java@b6effb05e454b25005698d916606bdc6ffcbf961"},{"conclusion":"success","name":"Post Run actions/checkout@11d5960a326750d5838078e36cf38b85af677262"},{"conclusion":"success","name":"Complete job"}]}],"parents":["4b013c94dd9a36e9f020c875e4bbbed926a2c334"],"run":52257416745,"workflow":".github/workflows/novaos111-unsigned-production-equivalent.yml","workflow_id":470892128,"wrapper":"988586925b9f3c4c6783f4408f107600f38c7d3d","wrapper_delta":{".github/scripts/novaos111_unsigned_production_equivalent.sh":["added","b4e0e124c3fd6cda5ffb7e5d04d1cbcde5a54597"],".github/workflows/novaos111-unsigned-production-equivalent.yml":["added","d305183fb3d80300e802f2f81b020af68a59d4db"],"docs/novaos107/protected-lane-draft/authenticate-v23-package-review.py":["added","9b4733ec94ae76be4b5377aa0b667f8b4f7e4ddf"],"docs/novaos107/protected-lane-draft/expected-decoded-manifest.xml":["added","8c668288fbd77d0659af5fb39eb012fff1aebdaf"],"docs/novaos107/protected-lane-draft/manifest-evidence.py":["added","11c1aa2e5f4eb6fac182dda0e0c80a3083f713c8"],"docs/novaos107/protected-lane-draft/resource-link-mapping.json":["added","aea267f60e9955765c33af8a6c6283f6d610b448"],"docs/novaos107/protected-lane-draft/v23-package-review-pin.json":["added","bad722ffea29bdc1a5d35b12eb9df9ba8c1dc0c6"],"docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merge-receipt.json":["added","814055d7ad5ae6ff38ef42f7d1d9531758f52da5"],"docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merged-manifest.xml":["added","216ee0f49a065fc0e5c585404c7d74203aeb22b0"],"docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/manifest-input-receipt.json":["added","05a87778b914aa1fe982f02fc4b52836e086eba4"],"docs/novaos108/protected-admission-draft/expected-decoded-manifest-108.xml":["added","62731d15152cd3dc0bb953f7426925143f10d625"],"docs/novaos109/qualification/expected-decoded-manifest-109.xml":["added","3d9da9fff64f1ed99885ddbb8516a403d26a8537"],"docs/novaos110/qualification/expected-decoded-manifest-110.xml":["added","3cba77fcdc4642cead8999330d7aedcda549b41b"],"docs/novaos111/qualification/expected-decoded-manifest-111.xml":["added","20e691682c4067942f282e3104715284a1e5fe0f"],"scripts/qualification-producer-pin.json":["added","0222b42219ce78e48473048dc7742fef9f6cd947"],"scripts/qualification_input_bundle.py":["added","072b3e3d3d9207a8be8f3df943dd6fcd9f6425a2"],"scripts/qualification_producer_receipt.py":["added","60520492b9e5bde1b34ac40a09e61fbd9077c644"]},"wrapper_tree":"c327d7ada68aee7aa51cb7aba89e301e7ce23572"}
    raw=authenticated(api,prior["run"],prior["wrapper"],prior["wrapper_tree"],prior["branch"],prior["workflow"],1,prior["artifact"]["producer_job"],prior["job"][0]["name"],[s["name"] for s in prior["job"][0]["steps"]],prior["artifact"]["name"],prior["artifact"]["upload"],prior["artifact"]["id"],prior["artifact"]["size"],prior["artifact"]["sha256"])
    rows=exact_members(raw,prior["artifact"]["members"])
    need(all(len(rows[n])==v["size"] and digest(rows[n])==v["sha256"] for n,v in prior["artifact"]["members"].items()),"Prior independent package receipt member differs")
    pre=parse(rows["unsigned-preflight-auth.json"]);package=parse(rows["unsigned-package-receipt.json"])
    pin=parse(m.read(root/"v23-package-review-pin.json"))
    need(pre["status"]=="independently-reviewed-preflight-bytes-authenticated" and pre["raw_run"]==pin["raw"]["run"] and pre["decoded_run"]==pin["decoded"]["run"] and pre["raw_artifact_sha256"]==pin["raw"]["sha"] and pre["decoded_artifact_sha256"]==pin["decoded"]["sha"] and pre["members"]==pin["raw"]["members"] and pre["decoded_members"]==pin["decoded"]["members"],"Original authenticated witness provenance changed")
    blobs={n:m.read(root/"v23-reviewed-manifest-evidence"/n) for n in m.NAMES}
    need(all(digest(v)==pre["members"][n] for n,v in blobs.items()),"Tracked raw witness differs from authenticated original")
    m.validate(blobs)
    need(digest(m.read(root/"expected-decoded-manifest.xml"))==pre["decoded_manifest_sha256"]==pre["decoded_members"]["decoded-resource-manifest.xml"] and digest(m.read(root/"resource-link-mapping.json"))==pre["decoded_members"]["resource-link-mapping.json"],"Decoded witness or resource mapping changed")
    old_producer=parse(rows["producer-reuse.json"])
    new_producer=parse(m.read(Path("scripts/qualification-producer-pin.json")))
    need(old_producer["bundle_sha256"]==new_producer["bundle_sha256"]=="9d87bf7006cd13b20a9574604c7e0010624570d23d4377c5f83878add18a0055","Admitted input bytes changed")
    agg=authenticated(api,52283861172,"52b79152cc74eb1025e12704c2d432d7b96d51d2","0532e2770184720448ff5777eef10fcda0a49588","review/novaos-build111-certified-security-v4",".github/workflows/novaos-security-shards.yml",3,161757681265,"Aggregate Android 17 security shards",["Authenticate and aggregate security evidence","Retain aggregate evidence"],"novaos-security-aggregate-attempt-3","Retain aggregate evidence",18053461984,13128,"1f6b198c1dfef38ba89d55ba11ce5ae8e8aaffeca7ce10c2b49a1904e260aef9")
    cert=parse(exact_members(agg,{"receipt.json"})["receipt.json"])
    need(cert["decision"]=="PASS" and cert["product_source"]=="4b013c94dd9a36e9f020c875e4bbbed926a2c334" and cert["product_tree"]=="98dac4bf01a4f76cd72c18fa08472427fe307af8" and cert["android_cases"]==1710 and cert["jvm_cases"]==1291 and {x["shard"] for x in cert["shards"]}==set(range(1,9)) and cert["qualification_pin_sha256"]=="196b0790eda17d15ef58c581cdb42b260e397046d75fbfd7f350173ff07913e9","Prior certification continuity missing")
    need(cert["focused_preview"]["full_security_prerequisite_satisfied"] is True and cert["focused_preview"]["release"]=={"identity":package["identity"],"signed":False},"Prior certified package receipt differs")
    need(package["product_commit"]==cert["product_source"] and package["apk_retained"] is False and package["identity"]["signed"] is False,"Wrong unsigned prior package")
    print(json.dumps({**pre,"status":"prior-certified-authenticated-witness-reused-not-fresh-original-retrieval","prior_unsigned_run":prior["run"],"prior_unsigned_artifact":prior["artifact"]["id"],"prior_unsigned_sha256":prior["artifact"]["sha256"],"prior_certification_run":52283861172,"prior_certification_artifact":18053461984,"prior_certification_sha256":"1f6b198c1dfef38ba89d55ba11ce5ae8e8aaffeca7ce10c2b49a1904e260aef9"},sort_keys=True))
if __name__=="__main__":main()
