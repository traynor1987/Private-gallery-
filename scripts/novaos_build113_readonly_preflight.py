"""Build 113 isolated read-only release readiness; cannot authorize signing or publication."""
import hashlib
from io import BytesIO
import json
import os
import re
import time
from urllib.error import HTTPError
from zipfile import ZipFile

from collect_novaos_whats_up_pr_first import GitHub, ref
from novaos_build104_admission import protected_controls
from novaos_build100_evidence import ArtifactPin, verify_upload_log, unique_receipt_object

REPO_ID = 1374324372
PRODUCT = "13d4b78edb06244cdb654b8061a9ac16323f5fd9"
TREE = "29cda9f4fa685f9a3411fb7c51c04c6de0e3140f"
BASE = "b472fab5f4f08e296be440b969fd5d8c25e39d3e"
CONTROLS = "ee9fe50cbcae7a1063a845927ca9b4a531a6b9bf"
HARNESS = "2fac5669a9305df7e4ba24b8013846f89bfd0aa2"
CERT = 53128974300
APK_SHA = "b5614951681db3dbdcd997f9d4d8acae01cc714a8816678d4b1c0082d75a6e83"
PINS = {
    1: (2, 18402801571, "db63ce8545ae35ddbf1b1d5a8e963c42818e0c76dfbb4703ee1fc343038cada9"),
    3: (1, 18398534313, "c1387261f35633bae89448463d73e44d1a09ff3e9bee76ef893cb8857a7636b8"),
    4: (1, 18399807191, "4c61eefe86a6f57a3dc678871e53869a93c10ccadb68762a3ea69cdbfd7fe823"),
    5: (1, 18400410773, "4f092b5fd1c71666eb682c836a90ee8ca03e6dbe3f353c23ca8158aba9ecc434"),
    6: (1, 18399337932, "b95186ac97d4d294bd54387e7692bc4d40ed57ce17cb779b2a39d376e8c61538"),
    7: (1, 18400496792, "fb9b7e0bd95885f0cbd737de5ddee2e0bb7220187bc30e138723d5fddf9a850b"),
    8: (1, 18399922073, "488d3c178e339da8910fd550d1a1fe1d561a7b8e3d18a27e9b07b17979990224"),
}

def need(test, message):
    if not test:
        raise ValueError(message)

def sha(data):
    return hashlib.sha256(data).hexdigest()

def exact_job(api, job_id, run, source, attempt, name):
    j = api.get(f"actions/jobs/{job_id}")
    need(j["id"] == job_id and j["run_id"] == run and j["head_sha"] == source
         and j["run_attempt"] == attempt and j["name"] == name
         and j["status"] == "completed" and j["conclusion"] == "success", "Wrong or unsuccessful job")
    return j

def artifact(api, aid, run, source, name, digest=None, cap=512 << 20):
    a = api.get(f"actions/artifacts/{aid}")
    w = a["workflow_run"]
    need(a["id"] == aid and a["name"] == name and a["expired"] is False
         and w["id"] == run and w["head_sha"] == source
         and w["repository_id"] == REPO_ID and w["head_repository_id"] == REPO_ID
         and re.fullmatch(r"sha256:[a-f0-9]{64}", a["digest"])
         and (digest is None or a["digest"] == "sha256:" + digest)
         and 0 < a["size_in_bytes"] <= cap, "Wrong, expired or oversized artifact")
    return a

def download(api, a):
    raw = api.download(f"actions/artifacts/{a['id']}/zip", limit=a["size_in_bytes"])
    need(len(raw) == a["size_in_bytes"] and "sha256:" + sha(raw) == a["digest"], "Artifact bytes do not match")
    return raw

def json_member(raw, basename, limit=1 << 20):
    with ZipFile(BytesIO(raw)) as z:
        names = z.namelist()
        need(len(names) == len(set(names)), "Duplicate archive members")
        matches = [x for x in names if x.rsplit("/",1)[-1] == basename]
        need(len(matches) == 1 and z.getinfo(matches[0]).file_size <= limit, "Missing or oversized receipt")
        return json.loads(z.read(matches[0]), object_pairs_hook=unique_receipt_object)

def live(api):
    ref(api, "main", BASE)
    ref(api, "build-113-stability", PRODUCT)
    ref(api, "release-controls/novaos-build101", CONTROLS)
    p = api.get("pulls/158")
    need(p["id"] == 6178556017 and p["state"] == "open" and p["merged"] is False
         and p["head"]["sha"] == PRODUCT and p["base"]["sha"] == BASE
         and p["head"]["repo"]["id"] == REPO_ID and p["base"]["repo"]["id"] == REPO_ID,
         "Candidate or baseline moved")
    need(api.get(f"git/commits/{PRODUCT}")["tree"]["sha"] == TREE, "Candidate tree differs")
    for endpoint in ("git/ref/tags/v2.6.10", "releases/tags/v2.6.10"):
        try:
            api.get(endpoint)
        except HTTPError as e:
            need(e.code == 404, "Unable to establish absence of release/tag")
        else:
            raise ValueError("Version 2.6.10 is already tagged or published")
    with open("docs/novaos2/release-controls/build104-active-policy.json", encoding="utf-8") as stream:
        policy = json.load(stream, object_pairs_hook=unique_receipt_object)
    protected_controls(api, policy, CONTROLS)

def preparation(api):
    r = 53138548595
    s = "f6fb1f94a47dc0acc10971bead9d9d0a34b149d7"
    exact_job(api, 164550870365, r, s, 1, "Exact previously verified unsigned package custody")
    a = artifact(api, 18401982163, r, s, "novaos113-retained-unsigned-apk-attempt-1",
                 "082a145aec72d1cc75690c05ea275eb9851291d0dbb8a3e56e2ad2d1c5bbace2")
    raw = download(api, a)
    with ZipFile(BytesIO(raw)) as z:
        names = z.namelist()
        need(len(names) == 1 and names[0].rsplit("/", 1)[-1] == "unsigned-113.apk"
             and z.getinfo(names[0]).file_size == 224352548, "Wrong unsigned package")
        h = hashlib.sha256()
        with z.open(names[0]) as f:
            for chunk in iter(lambda: f.read(1 << 20), b""):
                h.update(chunk)
        need(h.hexdigest() == APK_SHA, "APK SHA-256 differs")
    del raw
    a = artifact(api, 18401921452, r, s, "novaos113-retained-unsigned-metadata-attempt-1",
                 "1d8e4239b5e4f2f723aa124f723f90f963af71442f0af3e3217a3e222a10def3")
    receipt = json_member(download(api, a), "unsigned-package-receipt.json")
    identity = receipt["identity"]
    need(receipt["product_commit"] == PRODUCT and receipt["apk_retained"] is True
         and identity["signed"] is False and identity["sha256"] == APK_SHA
         and identity["versionCode"] == 113 and identity["versionName"] == "2.6.10"
         and identity["package"] == "uk.co.traynor.privategallery", "Wrong unsigned receipt")
    exact_job(api, 164531968992, 53132499649, "dc56ae96d5d15cfb4fa6dc0df8157f2adb4dc7d2", 1,
              "Compile exact Build 112 populated-upgrade instrumentation")
    a = artifact(api, 18398833096, 53132499649, "dc56ae96d5d15cfb4fa6dc0df8157f2adb4dc7d2",
                 "novaos113-rehearsal-fixture-attempt-1",
                 "05c0910befad41f51b3b7b681d9a93b32ce9eb970cd2a5245ce0e6542ca3c840")
    download(api, a)
    exact_job(api, 164518695024, 53128260368, "700be050d23715f5438a748076e824b33460455a", 1, "host-review")
    a = artifact(api, 18396938137, 53128260368, "700be050d23715f5438a748076e824b33460455a",
                 "novaos113-protected-harness-host-review-metadata",
                 "8a5e388994f01e7871b30dd02248c3dc4a806035db766f7eb58b1bfd52fae0c8")
    download(api, a)
    for n, (attempt, aid, digest) in PINS.items():
        artifact(api, aid, CERT, HARNESS, f"novaos-security-shard-{n}-attempt-{attempt}", digest)
    print("READINESS: baseline, existing controls, package and fixture checked; not release authorization", flush=True)

def validate_aggregate(receipt):
    need(receipt["schema"] == 1 and receipt["decision"] == "PASS" and receipt["attempt"] == 3
         and receipt["product_source"] == PRODUCT and receipt["product_tree"] == TREE
         and receipt["android_cases"] == 1735 and receipt["jvm_cases"] == 1362
         and receipt["prepare"]["artifact_id"] == 18398575785
         and receipt["prepare"]["artifact_digest"] in (
             "0850220e58e565a76f6560e6f60130975fa776dea2f819c223f0e364cfe3fbe4",
             "sha256:0850220e58e565a76f6560e6f60130975fa776dea2f819c223f0e364cfe3fbe4"),
         "Wrong certification receipt or inventory")
    rows = receipt["shards"]
    need(len(rows) == 8 and {row["shard"] for row in rows} == set(range(1,9)), "Incomplete shard set")
    for row in rows:
        n = row["shard"]
        if n in PINS:
            attempt, aid, digest = PINS[n]
            need((row["attempt"], row["artifact_id"], row["artifact_digest"]) ==
                 (attempt, aid, "sha256:" + digest), "A passing shard was replaced")
        else:
            need(row["attempt"] == 3, "Shard 2 must pass on the exact current retry")
    return rows

def complete(api):
    deadline = time.monotonic() + 45 * 60
    while True:
        r = api.get(f"actions/runs/{CERT}")
        need(r["id"] == CERT and r["head_sha"] == HARNESS and r["workflow_id"] == 447771784
             and r["head_branch"] == "review/novaos-build113-certified-security-v1"
             and r["run_attempt"] == 3 and r["event"] == "push", "Unexpected certification identity")
        if r["status"] == "completed":
            need(r["conclusion"] == "success", "Certification did not pass; no release admission")
            break
        need(time.monotonic() < deadline, "Certification wait expired")
        time.sleep(60)
    jobs = api.get(f"actions/runs/{CERT}/attempts/3/jobs", per_page=100)
    matches = [j for j in jobs["jobs"] if j["name"] == "Aggregate Android 17 security shards"]
    need(len(matches) == 1, "Missing exact aggregate job")
    job = exact_job(api, matches[0]["id"], CERT, HARNESS, 3, "Aggregate Android 17 security shards")
    catalog = api.get(f"actions/runs/{CERT}/artifacts", per_page=100)
    name = "novaos-security-aggregate-attempt-3"
    matches = [a for a in catalog["artifacts"] if a["name"] == name]
    need(catalog["total_count"] == len(catalog["artifacts"]) and len(matches) == 1, "Missing or ambiguous aggregate")
    a = artifact(api, matches[0]["id"], CERT, HARNESS, name, cap=64 << 20)
    raw = download(api, a)
    log = api.download(f"actions/jobs/{job['id']}/logs", limit=16 << 20).decode("utf-8")
    pin = ArtifactPin(CERT, 3, job["id"], a["id"], a["digest"].split(":")[1])
    verify_upload_log(job, log, "Retain aggregate evidence", name, pin, len(raw))
    receipt = json_member(raw, "receipt.json")
    for row in validate_aggregate(receipt):
        n = row["shard"]
        artifact(api, row["artifact_id"], CERT, HARNESS, f"novaos-security-shard-{n}-attempt-{row['attempt']}",
                 row["artifact_digest"].split(":")[1])
        exact_job(api, row["job_id"], CERT, HARNESS, row["attempt"], f"Android 17 security shard {n}")
    live(api)
    print(json.dumps({"status":"READ_ONLY_EVIDENCE_VERIFIED_NO_RELEASE_AUTHORITY",
                      "product":PRODUCT,"tree":TREE,"aggregate_artifact":a["id"],
                      "aggregate_zip_sha256":sha(raw),"aggregate_job":job["id"],
                      "android_cases":1735,"jvm_cases":1362,"apk_sha256":APK_SHA}, sort_keys=True), flush=True)

def main():
    api = GitHub(os.environ["GH_TOKEN"])
    live(api)
    preparation(api)
    complete(api)

if __name__ == "__main__":
    main()
