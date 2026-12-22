"""Exact V23 focused qualification receipt; no certification admission by itself."""
from pathlib import Path
import hashlib,json
import novaos107_qualified_preview_metadata as content
PIN={
  "source": "45bfd6d3bd332e8a409dfa043df01da1d93296b7",
  "tree": "26d23deb7f6bae282ef942ae458c528e7f7ebfdd",
  "wrapper": "971167d7b41a6e524a2126cbcd7c79364a9b6904",
  "wrapper_tree": "5d9d3354591774fef8b55fb7861ed77dc0578ab4",
  "wrapper_blobs": {
    ".github/scripts/novaos107_qualified_focused_preview.sh": "b0a70ab13b6ef1f0372e7b4f4f5b3c3abbc2ba9a",
    ".github/workflows/novaos107-qualified-focused-preview.yml": "b95e639c4363dd9d3cef2e7004f8367dab5e0209",
    "docs/novaos107/protected-lane-draft/manifest-evidence.py": "11c1aa2e5f4eb6fac182dda0e0c80a3083f713c8",
    "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merge-receipt.json": "814055d7ad5ae6ff38ef42f7d1d9531758f52da5",
    "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merged-manifest.xml": "216ee0f49a065fc0e5c585404c7d74203aeb22b0",
    "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/manifest-input-receipt.json": "05a87778b914aa1fe982f02fc4b52836e086eba4",
    "scripts/qualification-producer-pin.json": "0222b42219ce78e48473048dc7742fef9f6cd947",
    "scripts/qualification_input_bundle.py": "072b3e3d3d9207a8be8f3df943dd6fcd9f6425a2",
    "scripts/qualification_producer_receipt.py": "60520492b9e5bde1b34ac40a09e61fbd9077c644"
  },
  "run": 50927712193,
  "workflow_id": 462553585,
  "job": 157211919621,
  "artifact": 17494479585,
  "artifact_size": 47239,
  "artifact_digest": "4ae651ea154bd59c6dcc47c5223995972fccdcd08da7831970bfb4b24d6d56b2",
  "artifact_name": "novaos107-qualified-focused-preview-metadata-attempt-1",
  "branch": "diagnostic/novaos107-qualified-focused-preview-v23-reuse-once",
  "workflow": ".github/workflows/novaos107-qualified-focused-preview.yml",
  "job_name": "Exact admitted focused qualification preview",
  "steps": [
    "Admit exact owner push and temporary qualification scope",
    "Prepare pinned Android 17 toolchain",
    "Retrieve exact independently reviewed admitted producer artifact",
    "Separately assess unsigned release-equivalent manifest using the same inputs",
    "Build exact model-equipped debug pair and verify approved bytes",
    "Run twenty-one exact model vault backup external-return and owner permission journeys",
    "Check unsigned restricted model-equipped archive and scoped lint",
    "Dispose of runner-local APKs models native and source inputs",
    "Retain only exact preview text metadata"
  ],
  "upload": "Retain only exact preview text metadata",
  "member_sha256": {
    "provenance.txt": "4ee0553bc1f9992c5d22d4c4214fa1fbbbea62af490675b0a6af297c67ed442b",
    "producer-reuse.json": "a20ac3747ed5d2e9b9ecc16de3dbe36c7a739f28a0a552ceed3d822661158510",
    "android17-sdk.json": "26996353f2706c3b58ef78282f48d66ed8925c0ac6eb4846e4003c771f21f9e8",
    "runtime-evidence.txt": "c71078744be22d6b007dda1edfb3a5373d36f7798b9a0e69ad82626133efee31",
    "semantic.json": "29c6bd4c211760965909c70daddf530ffe74a6565218191ba017a3dd04510275",
    "sensitive.json": "519b4b2ab6c774aad4362102dc5ccd829f99864215893f578bb242c60d41df0a",
    "semantic.python-versions.txt": "53c24acd850642189c8231330e3327e9644d818c90b9e0362d76a7519faed2fa",
    "sensitive.python-versions.txt": "87eb124c90e5f61eaea04967dd1f17c8674a52300e7296cce99f09e709fae8ee",
    "model-host.txt": "e5244e1dc135a8c3acd7edcfa00fc8f683faf29b232885905dcf2f90aa7cb88a",
    "no-secret-scan.txt": "c55f0809d9896bc39c75e113ad318fcb2b86dfefaacfe0727c99efaa39490e9f",
    "manifest-input-receipt.json": "370736982f1741536196f37fd9945e1d3c1ad7eb7c377383db34a198dd9104d7",
    "candidate-merge-receipt.json": "de46b207384b01723c2687ddb7f3ac00e05679b558436bf3dc884c4f8c08c24e",
    "candidate-merged-manifest.xml": "5ebf9e8d2ceea24c8d5bd6bf6b2722ce8ad0113c630b30f64b36a5889728bfa3",
    "debug-package.json": "5c0e1324dc5f1f3760ce0cf0aa7ba9ee32c9a352a47b39df50a53321bb80443e",
    "debug-apk-sha256.txt": "ee5b02985df193d0feee25f16675dcc82ed925115cc5c79b9d5d034470ef3a62",
    "debug-app-signer.txt": "34c9e9ca5d67fed01bceda8c8031037d1129526423dd1d00858e81665b5ceace",
    "debug-test-signer.txt": "34c9e9ca5d67fed01bceda8c8031037d1129526423dd1d00858e81665b5ceace",
    "android-inventory.json": "c08525b3fc12f91c9c18043f4fa3c8d3d2b841e8f9fa5ccab3c8e94f4e99b90e",
    "jvm-inventory.json": "d4a89a0c47fe746d877559fc769676903496f479bb5175473decff0dcac9e6e8",
    "jvm-TEST-uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest.xml": "b2a9c4a7d3a25135f36723cb62c4d73ff53d34c1b17476f5b01650e6649a1a0a",
    "jvm-TEST-uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest.xml": "bd1877b0b2a42e21c1ee6716b920e7cea4cf81c83fbd6ae8601faa20dbb5454c",
    "jvm-TEST-uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest.xml": "96ff129b53dd0e21ec6af3be5253fa5c7838b4a29d7df30e091a1ebece0ff12b",
    "home-health.txt": "954b1018910e19699e469a8cbad9a263718557b3a750872c73b51770415cb154",
    "device/sdk.txt": "b58a3da5fde2680191877ec88a1aa7d06927cc3b30cdf0d0db8c39b488891576",
    "device/android-release.txt": "54183f4323f377b737433a1e98229ead0fdc686f93bab057ecb612daa94002b5",
    "device/build-fingerprint.txt": "c48dc581bd2abfaa3f122516d4d554c23b64a2ae633ecdde68fc16be6b7b7afd",
    "rehearsal-package.json": "60018801a7c700601f5165e180ad3f86f1144c05c403b73f92c8f58ecfb9cd1d",
    "rehearsal-unsigned.txt": "6c159094f8d923da9ce2558eb702ada3e07fcdaa8c6f4d622d35a718eff1e0a5",
    "rehearsal-effective-manifest.xml": "e65fc89aa8cc348b1387e4107874b3c393feeec30de88e549edf496be312f45e",
    "rehearsal-manifest-check.txt": "9af7c0b1849fa35d9a3fcf7730a73f73fbc2ed4e5b0886f35789da8a9b7cd8da",
    "rehearsal-lint-check.txt": "26bce1c65ec7c011802a5e5ef4743a6a5c09c5927dbba115aa7e341151023fe2",
    "lint-scope.txt": "6ac158ab165c17c4fea77686b63283596eb711a780133ef730b3518f955ba9b8",
    "cleanup.txt": "564a66bb98e1ba74b50437f53bffd53c4d23a3e02f9bb940d7bf8844c3194f26"
  }
}
ADMISSION="docs/novaos107/photo-model-release-admission.json"
ENGINEERING="docs/novaos107/photo-model-attribution-review/final-qualification-notice-engineering-receipt.json"
RUNTIME="docs/novaos107/owned-runtime-production-pins.json"
def need(ok,m):
    if not ok: raise ValueError(m)
def sha(raw): return hashlib.sha256(raw).hexdigest()
def verify_content(payload,repo):
    p=PIN
    need(type(payload) is bytes and len(payload)==p["artifact_size"] and sha(payload)==p["artifact_digest"],"Wrong exact V23 focused artifact")
    m=content.archive(payload)
    need({n:sha(v) for n,v in m.items()}==p["member_sha256"],"Exact focused member digest changed")
    admission=(repo/ADMISSION).read_bytes(); eng=(repo/ENGINEERING).read_bytes(); runtime=(repo/RUNTIME).read_bytes()
    a=content.parse(admission)
    need(sha(admission)=="86b4c7c60d1f0cdbe25285f7f8b225d20fe296f7c52fc3180e125465d8b00d94" and sha(runtime)=="c83d587d07f37a072b6edcbb8344ede8fa3713fc779dcab52116d6dbeb65ed07" and sha(eng)==a["approval"]["review_receipt_sha256"],"Wrong approved model/runtime/notice inputs")
    result=content.verify_partial(payload,source=p["source"],tree=p["tree"],wrapper=p["wrapper"],run=p["run"],admission=a,engineering_receipt=content.parse(eng),runtime_pin=content.parse(runtime),expected_artifact_sha256=p["artifact_digest"],producer_reuse_sha256=p["member_sha256"]["producer-reuse.json"])
    need(len(result["android_cases"])==21 and len(result["jvm_cases"])==13 and result["full_security_prerequisite_satisfied"] is False,"Wrong focused scope")
    return result,m
def authenticate(api,collector,owner,repo,scope):
    p=PIN
    need((scope["product_source"],scope["product_tree"])==(p["source"],p["tree"]),"Not exact V23 scoped source")
    product=api.get(f"git/commits/{p['source']}"); wrapper=api.get(f"git/commits/{p['wrapper']}")
    need(product.get("sha")==p["source"] and product.get("tree",{}).get("sha")==p["tree"] and wrapper.get("sha")==p["wrapper"] and wrapper.get("tree",{}).get("sha")==p["wrapper_tree"] and [x.get("sha") for x in wrapper.get("parents",[])]==[p["source"]],"Wrong exact focused Git objects")
    d=api.get(f"compare/{p['source']}...{p['wrapper']}")
    f=d.get("files")
    need(d.get("status")=="ahead" and d.get("ahead_by")==1 and d.get("behind_by")==0 and d.get("total_commits")==1 and isinstance(f,list) and len(f)==len(p["wrapper_blobs"]) and all(x.get("status")=="added" and not x.get("previous_filename") for x in f) and {x.get("filename"):x.get("sha") for x in f}==p["wrapper_blobs"],"Unexpected focused wrapper delta")
    r=collector.owner_run(api,p["run"],p["wrapper"],p["wrapper_tree"],p["branch"],p["workflow"],completed=True)
    need(r["workflow_id"]==p["workflow_id"] and r["run_attempt"]==1 and all(owner(r.get(k)) for k in ("actor","triggering_actor")),"Wrong original owner run")
    j=collector.successful(collector.jobs(api,r,1)["jobs"],p["job_name"],set(p["steps"]))
    a=collector.artifact_for(collector.pages(api,f"actions/runs/{p['run']}/artifacts","artifacts"),p["artifact_name"])
    need(j["id"]==p["job"] and a["id"]==p["artifact"] and a["size_in_bytes"]==p["artifact_size"] and a["digest"]=="sha256:"+p["artifact_digest"],"Wrong exact focused artifact identity")
    payload,_=collector.authenticate_artifact(api,r,j,a,p["artifact_name"],p["upload"])
    result,m=verify_content(payload,repo)
    need(api.get(f"actions/runs/{p['run']}")==r,"Focused run changed")
    return result,m
