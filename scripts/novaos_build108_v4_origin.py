"""Authenticated Build108 V4 source-only diagnostic; not release/certification approval."""
import hashlib, json, re, stat
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

PIN = json.loads((Path(__file__).resolve().parents[1] / "docs/novaos108/protected-certification-migration/v4-origin.json").read_text())
MEMBERS = {
    "provenance.txt", "android17-sdk.json", "android17-sdk-source.properties", "debug-apk-sha256.txt",
    "app-debug.apk.debug-certs.txt", "app-debug-androidTest.apk.debug-certs.txt",
    "effective-debug-manifest-sha256.txt", "version-code.txt", "version-name.txt",
    "network-scope.txt", "android-inventory.json",
}
HEX64 = re.compile(r"[a-f0-9]{64}")

def need(ok, message):
    if not ok:
        raise ValueError(message)

def sha(raw):
    return hashlib.sha256(raw).hexdigest()

def unique(pairs):
    result = {}
    for key, value in pairs:
        need(key not in result, "Duplicate JSON field")
        result[key] = value
    return result

def parse(raw):
    return json.loads(raw, object_pairs_hook=unique)

def unpack(payload):
    with ZipFile(BytesIO(payload)) as archive:
        entries = archive.infolist()
        need(len(entries) == len(MEMBERS) and {entry.filename for entry in entries} == MEMBERS,
             "Missing, duplicate, or unexpected V4 metadata")
        need(all(not entry.is_dir() and not (entry.flag_bits & 1)
                 and stat.S_IFMT(entry.external_attr >> 16) in (0, stat.S_IFREG)
                 and 0 < entry.file_size <= 131072 for entry in entries)
             and sum(entry.file_size for entry in entries) <= 262144, "Invalid V4 metadata member")
        return {entry.filename:archive.read(entry) for entry in entries}

def verify_members(members):
    p = PIN
    need(set(members) == MEMBERS, "Unexpected V4 files")
    expected = sorted(p["expected_cases"])
    need(len(expected) == len(set(expected)) == 36, "Unexpected pinned inventory")
    report = parse(members["android-inventory.json"])
    canonical = {"scope":"SYNTHETIC_DEBUG_DIAGNOSTIC_ONLY", "expected":expected,
                 "observed":[{"case":case,"status":"pass"} for case in expected],
                 "count":36, "required_count":36, "exact":True, "pass":True}
    need(json.dumps(report,sort_keys=True) == json.dumps(canonical,sort_keys=True),
         "V4 missing, duplicated, failed, skipped, or unexpected Android test")
    provenance = ("scope=SOURCE_ONLY_DEBUG_DIAGNOSTIC_NO_MODEL_RELEASE_CERTIFICATION\n"
                  f"product={p['source']}\nproduct_tree={p['tree']}\nworkflow_commit={p['wrapper']}\n"
                  f"run={p['run']}\nattempt=1\n")
    need(members["provenance.txt"] == provenance.encode(), "Wrong V4 product provenance")
    need(members["version-code.txt"] == b"108\n" and members["version-name.txt"] == b"2.6.5-TEST-ONLY\n",
         "Wrong V4 debug package version")
    need(members["network-scope.txt"] == b"fresh emulated device; airplane-mode on; wifi/data off; no API credentials\n",
         "Unexpected V4 network scope")
    apk_lines = members["debug-apk-sha256.txt"].decode().splitlines()
    apk_paths = ["app/build/outputs/apk/debug/app-debug.apk",
                 "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"]
    need(len(apk_lines)==2 and all(re.fullmatch(r"[a-f0-9]{64}  "+re.escape(path), line)
         for line,path in zip(apk_lines,apk_paths)) and apk_lines[0][:64] != apk_lines[1][:64], "Wrong V4 APK hashes")
    certs = []
    for name in ("app-debug.apk.debug-certs.txt","app-debug-androidTest.apk.debug-certs.txt"):
        cert = members[name].decode()
        match = re.fullmatch(
            r"V2 Signer: certificate DN: C=US, O=Android, CN=Android Debug\n"
            r"V2 Signer: certificate SHA-256 digest: ([a-f0-9]{64})\n"
            r"V2 Signer: certificate SHA-1 digest: [a-f0-9]{40}\n"
            r"V2 Signer: certificate MD5 digest: [a-f0-9]{32}\n", cert)
        need(match is not None, "Wrong single V2 debug signer inventory")
        certs.append(match.group(1))
    need(certs[0]==certs[1], "App and instrumentation signer differ")
    lines = members["effective-debug-manifest-sha256.txt"].decode().splitlines()
    need(len(lines)==2 and all(re.fullmatch(r"[a-f0-9]{64}  /[^\n]+/"+re.escape(name),line)
          for line,name in zip(lines,("app-debug.apk.manifest.xml","app-debug-androidTest.apk.manifest.xml"))),
         "Wrong debug manifest digest inventory")
    sdk = parse(members["android17-sdk.json"])
    properties = members["android17-sdk-source.properties"]
    need(type(sdk) is dict and sdk == {
        "api_level": 37, "reported_api_level": "37.1", "minor_api_level": 1,
        "platform": "android-37.1", "metadata_sha256": sha(properties), "preview": False,
    }, "Wrong Android SDK metadata")
    need(b"AndroidVersion.ApiLevel=37.1\n" in properties
         and b"AndroidVersion.PreviewSdkInt=0\n" in properties,
         "Wrong Android SDK source properties")
    return {"scope":"AUTHENTICATED_BUILD108_SOURCE_ONLY_DIAGNOSTIC",
            "product":p["source"],"tree":p["tree"],"android_cases":expected,
            "artifact_sha256":p["artifact_digest"],"full_security_prerequisite_satisfied":False}

def verify_content(payload):
    p = PIN
    need(type(payload) is bytes and len(payload)==p["artifact_size"] and sha(payload)==p["artifact_digest"],
         "Wrong exact V4 artifact")
    return verify_members(unpack(payload))

def authenticate(api, collector, owner, scope):
    p = PIN
    need((scope["product_source"],scope["product_tree"])==(p["source"],p["tree"]),
         "Wrong exact Build108 scoped source")
    product=api.get(f"git/commits/{p['source']}")
    wrapper=api.get(f"git/commits/{p['wrapper']}")
    need(product.get("sha")==p["source"] and product.get("tree",{}).get("sha")==p["tree"]
         and wrapper.get("sha")==p["wrapper"] and wrapper.get("tree",{}).get("sha")==p["wrapper_tree"]
         and [x.get("sha") for x in wrapper.get("parents",[])]==[p["source"]],"Wrong V4 Git objects")
    comparison=api.get(f"compare/{p['source']}...{p['wrapper']}")
    files=comparison.get("files")
    need(comparison.get("status")=="ahead" and comparison.get("ahead_by")==1
         and comparison.get("behind_by")==0 and comparison.get("total_commits")==1
         and type(files) is list and len(files)==len(p["wrapper_blobs"])
         and all(x.get("status")=="added" and not x.get("previous_filename") for x in files)
         and {x.get("filename"):x.get("sha") for x in files}==p["wrapper_blobs"], "Wrong V4 wrapper delta")
    run=collector.owner_run(api,p["run"],p["wrapper"],p["wrapper_tree"],p["branch"],p["workflow"],completed=True)
    need(run["workflow_id"]==p["workflow_id"] and run["run_attempt"]==1
         and all(owner(run.get(k)) for k in ("actor","triggering_actor")), "Wrong V4 authenticated owner run")
    job=collector.successful(collector.jobs(api,run,1)["jobs"],p["job_name"],set(p["steps"]))
    artifact=collector.artifact_for(collector.pages(api,f"actions/runs/{p['run']}/artifacts","artifacts"),p["artifact_name"])
    need(job["id"]==p["job"] and artifact["id"]==p["artifact"]
         and artifact["size_in_bytes"]==p["artifact_size"]
         and artifact["digest"]=="sha256:"+p["artifact_digest"], "Wrong V4 artifact identity")
    payload,_=collector.authenticate_artifact(api,run,job,artifact,p["artifact_name"],p["upload"])
    result=verify_content(payload)
    need(api.get(f"actions/runs/{p['run']}")==run, "V4 run changed during authentication")
    return result
