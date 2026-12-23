"""Exact V23 focused qualification receipt; no certification admission by itself."""
from pathlib import Path
import hashlib,json
import novaos107_qualified_preview_metadata as content
PIN={
  "source": "d1833589e5601be50ca503d6ca79424d26bfd96c",
  "tree": "79eff505cc205ab8d2f2ea688327dd6e2a60c364",
  "wrapper": "139c8337ef4bc5f5b8a00bcb60e0aa0542358905",
  "wrapper_tree": "8d6773e438fb2251cd8f6c6597f25d3e65274f91",
  "wrapper_blobs": {
    ".github/scripts/novaos107_qualified_focused_preview.sh": "786774ecaa976d4924386723f5054f308c102728",
    ".github/scripts/novaos107_v23_reviewed_unsigned_isolated_resolution.sh": "2602ba2d8ed7f53c8c3652287b8cbd5a148cd1c6",
    ".github/workflows/novaos107-qualified-focused-preview.yml": "4540a109f353dcdd3bbf707e88629f82d664c1c3",
    ".github/workflows/novaos107-v23-reviewed-unsigned-isolated-resolution.yml": "f0075a895e3fec4b2b20f174687c76a97b846b5e",
    "docs/novaos107/post-v14-corrective-focus-v4-evidence.json": "d8d44a3bccacb78ac07fb907d299d5339c8b4935",
    "docs/novaos107/protected-lane-draft/authenticate-v23-package-review.py": "9b4733ec94ae76be4b5377aa0b667f8b4f7e4ddf",
    "docs/novaos107/protected-lane-draft/expected-decoded-manifest.xml": "8c668288fbd77d0659af5fb39eb012fff1aebdaf",
    "docs/novaos107/protected-lane-draft/manifest-evidence.py": "11c1aa2e5f4eb6fac182dda0e0c80a3083f713c8",
    "docs/novaos107/protected-lane-draft/resource-link-mapping.json": "aea267f60e9955765c33af8a6c6283f6d610b448",
    "docs/novaos107/protected-lane-draft/v23-package-review-pin.json": "bad722ffea29bdc1a5d35b12eb9df9ba8c1dc0c6",
    "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merge-receipt.json": "814055d7ad5ae6ff38ef42f7d1d9531758f52da5",
    "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merged-manifest.xml": "216ee0f49a065fc0e5c585404c7d74203aeb22b0",
    "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/manifest-input-receipt.json": "05a87778b914aa1fe982f02fc4b52836e086eba4",
    "scripts/qualification-producer-pin.json": "0222b42219ce78e48473048dc7742fef9f6cd947",
    "scripts/qualification_input_bundle.py": "072b3e3d3d9207a8be8f3df943dd6fcd9f6425a2",
    "scripts/qualification_producer_receipt.py": "60520492b9e5bde1b34ac40a09e61fbd9077c644"
  },
  "run": 51343243126,
  "workflow_id": 462553585,
  "job": 158619639261,
  "artifact": 17670216074,
  "artifact_size": 47244,
  "artifact_digest": "cc87b4d845797dbad04670bd39280db3f04d64e1395522e338b06db3b6b3888f",
  "artifact_name": "novaos107-corrected-qualified-preview-metadata-attempt-1",
  "branch": "diagnostic/novaos107-corrected-precertification-v3-once",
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
    "provenance.txt": "6c0792c7a81ff28c109d12b7e9bd058dfc882e9c0cbcee95e2d8ab5bfa46a544",
    "producer-reuse.json": "a20ac3747ed5d2e9b9ecc16de3dbe36c7a739f28a0a552ceed3d822661158510",
    "android17-sdk.json": "26996353f2706c3b58ef78282f48d66ed8925c0ac6eb4846e4003c771f21f9e8",
    "runtime-evidence.txt": "c71078744be22d6b007dda1edfb3a5373d36f7798b9a0e69ad82626133efee31",
    "semantic.json": "29c6bd4c211760965909c70daddf530ffe74a6565218191ba017a3dd04510275",
    "sensitive.json": "519b4b2ab6c774aad4362102dc5ccd829f99864215893f578bb242c60d41df0a",
    "semantic.python-versions.txt": "53c24acd850642189c8231330e3327e9644d818c90b9e0362d76a7519faed2fa",
    "sensitive.python-versions.txt": "87eb124c90e5f61eaea04967dd1f17c8674a52300e7296cce99f09e709fae8ee",
    "model-host.txt": "eef3c372d743862c5c5dc4bda66e3526d61379cc7917ba7f5bb91b5bbf81e226",
    "no-secret-scan.txt": "c55f0809d9896bc39c75e113ad318fcb2b86dfefaacfe0727c99efaa39490e9f",
    "manifest-input-receipt.json": "370736982f1741536196f37fd9945e1d3c1ad7eb7c377383db34a198dd9104d7",
    "candidate-merge-receipt.json": "de46b207384b01723c2687ddb7f3ac00e05679b558436bf3dc884c4f8c08c24e",
    "candidate-merged-manifest.xml": "5ebf9e8d2ceea24c8d5bd6bf6b2722ce8ad0113c630b30f64b36a5889728bfa3",
    "debug-package.json": "3888cc09e0ea0a671cfea77210f4ea54cb689b54a1a645d72bce9199b31b40c6",
    "debug-apk-sha256.txt": "372e3d4469a9865cca464a773ef9f456cbb2d601f0567c74a1144d40728e990b",
    "debug-app-signer.txt": "6ecb7f19fe6a055a9f516d78f4eb53015e884273f7736cd3a3a0f33f8f354161",
    "debug-test-signer.txt": "6ecb7f19fe6a055a9f516d78f4eb53015e884273f7736cd3a3a0f33f8f354161",
    "android-inventory.json": "c08525b3fc12f91c9c18043f4fa3c8d3d2b841e8f9fa5ccab3c8e94f4e99b90e",
    "jvm-inventory.json": "c7a247623a61060b4b5928b0879fc345d235bd4833e92c8521506bfae4fffa0c",
    "jvm-TEST-uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest.xml": "72e36fb0d612ab208c53cf55e39b91a04bd59f14c762631d5c2152e1fee466fb",
    "jvm-TEST-uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest.xml": "f5c34978356a51091aaa35e148bef3c1f0f17c3ee1b02abfeafa370d79d085a1",
    "jvm-TEST-uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest.xml": "c097308b7fb59fdae94538d9c4fbb87c85a36bc1b8d8a149aeeb9a82863cf49f",
    "home-health.txt": "e27fda325bd8acf357f1da3381854707fd72ca0388458e66ec77fdc2492983e3",
    "device/sdk.txt": "b58a3da5fde2680191877ec88a1aa7d06927cc3b30cdf0d0db8c39b488891576",
    "device/android-release.txt": "54183f4323f377b737433a1e98229ead0fdc686f93bab057ecb612daa94002b5",
    "rehearsal-package.json": "0858279bda9137979097037dcac84eadcb7b765f6fc5dfb1463abc21d3c1b66f",
    "device/build-fingerprint.txt": "c48dc581bd2abfaa3f122516d4d554c23b64a2ae633ecdde68fc16be6b7b7afd",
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
