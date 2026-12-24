"""Authenticate the two original Build108 prerequisite receipts, never certification."""
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
import stat
import subprocess
from zipfile import ZipFile
from xml.etree import ElementTree as ET

REVIEW = Path("docs/novaos108/build108-protected-receipts")
PIN_SHA = "e7edf62fb399573cfe9d00b36223d28262bc37a4ecb4acf5020dd52147998d91"
SOURCE = "aed34ee7e3f69e29cf5372e7761b76591979e696"
TREE = "96ca2e0f25061e0c64db6eb1883190ae0e6073be"
EXPECTED_OLD = "a34ce929e497b6ae9702aec83aea829d6682b9b0d5f2e0038fbeb63536faec86"
EXPECTED_NEW = "4e1f81b186006985ef355835877ca970957289d9d4530c8cf7009bfeaf5d3c57"
CONTRACT = "bac0dcc51bdbe830f6d489fa283eff382e44170f1ff2d496289f91610304d491"

def need(ok, message):
    if not ok:
        raise ValueError(message)

def sha(raw):
    return sha256(raw).hexdigest()

def unique(pairs):
    result = {}
    for key, val in pairs:
        need(key not in result, "Duplicate receipt key")
        result[key] = val
    return result

def parse(raw):
    return json.loads(raw, object_pairs_hook=unique)

def git_bound(repo, path):
    repo = Path(repo)
    file = repo / path
    need(file.is_file() and not file.is_symlink(), "Missing reviewed receipt: " + str(path))
    raw = file.read_bytes()
    original = subprocess.check_output(["git", "-C", str(repo), "show", f"HEAD:{path.as_posix()}"])
    need(raw == original and 0 < len(raw) < 100_000, "Receipt differs from frozen Git blob")
    return raw

def pin_record(raw):
    need(sha(raw) == PIN_SHA, "Reviewed Build108 receipt pin changed")
    pin = parse(raw)
    need((pin["source"], pin["tree"]) == (SOURCE, TREE), "Wrong pin product")
    return pin

def verify_manifest(old, new):
    need(sha(old) == EXPECTED_OLD and sha(new) == EXPECTED_NEW, "Wrong expected manifest bytes")
    need(old.count(b'android:versionCode="107"') == 1 and old.count(b'android:versionName="2.6.0"') == 1,
         "Ambiguous version attributes")
    need(old.replace(b'android:versionCode="107"', b'android:versionCode="108"').replace(
         b'android:versionName="2.6.0"', b'android:versionName="2.6.5"') == new,
         "New manifest witness is not the exact version-only transformation")

def exact_delta(api, child, tree, delta):
    obj = api.get(f"git/commits/{child}")
    need(obj.get("sha") == child and obj.get("tree", {}).get("sha") == tree
         and [p.get("sha") for p in obj.get("parents", [])] == [SOURCE],
         "Wrong single exact-source Git derivative")
    compared = api.get(f"compare/{SOURCE}...{child}")
    files = compared.get("files")
    need(compared.get("status") == "ahead" and compared.get("ahead_by") == 1
         and compared.get("behind_by") == 0 and compared.get("total_commits") == 1
         and isinstance(files, list) and len(files) == len(delta)
         and all(not f.get("previous_filename") for f in files)
         and {f.get("filename"): [f.get("status"), f.get("sha")] for f in files} == delta,
         "Exact-source derivative file identity changed")

def authenticate_original(api, collector, owner, pin):
    exact_delta(api, pin["wrapper"], pin["wrapper_tree"], pin["wrapper_delta"])
    run = collector.owner_run(api, pin["run"], pin["wrapper"], pin["wrapper_tree"],
                              pin["branch"], pin["workflow"], completed=True)
    need(run.get("workflow_id") == pin["workflow_id"] and run.get("run_attempt") == 1
         and all(owner(run.get(k)) for k in ("actor", "triggering_actor")), "Wrong owner or original run")
    jobs = collector.jobs(api, run, 1)["jobs"]
    need(len(jobs) == 1, "Unexpected receipt job inventory")
    job = collector.successful(jobs, pin["job_name"], set(pin["steps"]))
    catalog = collector.pages(api, f"actions/runs/{pin['run']}/artifacts", "artifacts")
    need(catalog["total_count"] == 1, "Unexpected receipt artifact inventory")
    artifact = collector.artifact_for(catalog, pin["artifact_name"])
    need(job["id"] == pin["job"] and artifact["id"] == pin["artifact"]
         and artifact["size_in_bytes"] == pin["artifact_size"]
         and artifact["digest"] == "sha256:" + pin["artifact_digest"], "Wrong exact receipt identity")
    payload, authenticated = collector.authenticate_artifact(
        api, run, job, artifact, pin["artifact_name"], pin["upload"])
    need((authenticated.run, authenticated.attempt, authenticated.job, authenticated.artifact, authenticated.sha256)
         == (pin["run"], 1, pin["job"], pin["artifact"], pin["artifact_digest"]), "Wrong authenticated artifact")
    need(api.get(f"actions/runs/{pin['run']}") == run, "Original run changed during authentication")
    return payload

def verified_members(payload, pin):
    need(type(payload) is bytes and len(payload) == pin["artifact_size"]
         and sha(payload) == pin["artifact_digest"], "Exact reviewed receipt archive changed")
    with ZipFile(BytesIO(payload)) as z:
        infos = z.infolist()
        names = [i.filename for i in infos]
        need(len(names) == len(set(names)) == len(pin["member_sha256"]) and
             set(names) == set(pin["member_sha256"]) == set(pin["member_sizes"]),
             "Wrong receipt member inventory")
        need(all(not i.is_dir() and not (i.flag_bits & 1) and
                 (i.external_attr >> 16 & 0o170000) in (0, stat.S_IFREG) and
                 i.file_size == pin["member_sizes"][i.filename] for i in infos),
             "Unsafe receipt ZIP member")
        members = {n: z.read(n) for n in names}
    need({n: sha(b) for n, b in members.items()} == pin["member_sha256"], "Receipt member bytes changed")
    lines = members["provenance.txt"].decode("utf-8").splitlines()
    need(dict(s.split("=", 1) for s in lines if "=" in s) == pin["provenance"]
         and {s.split("  ")[1]: s.split("  ")[0] for s in lines if "  " in s} == pin["input_sha256"]
         and len(lines) == len(pin["provenance"]) + len(pin["input_sha256"]),
         "Receipt provenance changed")
    need(members["cleanup.txt"] == b"runner-local binaries and source inputs disposed\n", "Cleanup not attested")
    return members

def reviewed_cases(members, pin, name, count):
    actual = parse(members[name])
    need(actual == pin[name] and actual["count"] == count
         and actual["errors"] == actual["failures"] == actual["skipped"] == 0
         and len(actual["cases"]) == len(set(actual["cases"])) == count, "Wrong focused test inventory")
    return actual

def origin(pin):
    return {"run_id": pin["run"], "job_id": pin["job"], "artifact_id": pin["artifact"],
            "artifact_digest": "sha256:" + pin["artifact_digest"], "source": SOURCE, "tree": TREE,
            "wrapper": pin["wrapper"], "full_security_prerequisite_satisfied": False}

def verify_content(focused_payload, release_payload, pin, old_manifest, new_manifest):
    verify_manifest(old_manifest, new_manifest)
    fpin, rpin = pin["runs"]["focused"], pin["runs"]["release"]
    f, r = verified_members(focused_payload, fpin), verified_members(release_payload, rpin)
    need(f["producer-reuse.json"] == r["producer-reuse.json"] and
         parse(f["producer-reuse.json"]) == pin["producer_reuse"], "Admitted producer evidence mismatch")
    android = reviewed_cases(f, fpin, "android-inventory.json", 21)
    jvm = reviewed_cases(f, fpin, "jvm-inventory.json", 13)
    rows = []
    for name, digest in jvm["report_sha256"].items():
        need(sha(f[name]) == digest and b"<!DOCTYPE" not in f[name], "Unexpected JVM XML")
        suite = ET.fromstring(f[name])
        cases = suite.findall("testcase")
        need(suite.tag == "testsuite" and int(suite.attrib["tests"]) == len(cases)
             and all(suite.attrib[k] == "0" for k in ("failures", "errors", "skipped"))
             and all(not c.findall("failure") and not c.findall("error") and not c.findall("skipped") for c in cases),
             "Unsuccessful JVM evidence")
        rows.extend(c.get("classname") + "#" + c.get("name") for c in cases)
    need(sorted(rows) == sorted(jvm["cases"]), "JVM XML differs from inventory")
    signer = f["debug-app-signer.txt"]
    need(signer == f["debug-test-signer.txt"] and b"CN=Android Debug" in signer
         and b"cc450ea8135d215c7e8044a2626ed05cc6b20917bff33f5e93791c4b2c408a54" in signer
         and b"No V1 signature material or APK signing block" in f["rehearsal-unsigned.txt"]
         and b"actual_release_lint=NOT_RUN_EXISTING_CREDENTIAL_GATE" in f["lint-scope.txt"],
         "Wrong debug signer, unsigned restricted rehearsal, or lint scope")
    release = parse(r["unsigned-package-receipt.json"])
    transform = parse(r["version-only-manifest-receipt.json"])
    preflight = parse(r["unsigned-preflight-auth.json"])
    need(release == rpin["unsigned-package-receipt.json"] and transform == rpin["version-only-manifest-receipt.json"]
         and preflight == rpin["unsigned-preflight-auth.json"], "Wrong reviewed package evidence")
    identity = release["identity"]
    need(release["product_commit"] == SOURCE and release["derivative_commit"] == pin["derivative"]["commit"]
         and release["apk_retained"] is False and identity["signed"] is False
         and identity["versionCode"] == 108 and identity["versionName"] == "2.6.5"
         and identity["package"] == "uk.co.traynor.privategallery"
         and identity["expected_manifest_sha256"] == EXPECTED_NEW
         and identity["merged_manifest_contract_sha256"] == CONTRACT
         and identity["source_manifest_declarations_checked"] == 74 and len(release["checks"]) == 11
         and "lint" in release["checks"] and "no-signer" in release["checks"]
         and transform["independent_exact_108_review_claimed"] is False
         and transform["prior_manifest_sha256"] == preflight["decoded_manifest_sha256"] == EXPECTED_OLD
         and transform["expected_manifest_sha256"] == EXPECTED_NEW, "Wrong scoped unsigned package")
    return {"scope": "AUTHENTICATED_BUILD108_PREREQUISITE_RECEIPTS_ONLY_NOT_CERTIFICATION",
            "focused": {**origin(fpin), "scope": fpin["provenance"]["scope"], "android_cases": android["cases"],
                        "jvm_cases": jvm["cases"], "production_signer_used": False, "actual_release_lint_run": False},
            "release": {**origin(rpin), "scope": "AUTHENTICATED_UNSIGNED_PACKAGE_ONLY", "signed": False,
                        "apk_retained": False, "apk_sha256": identity["sha256"], "identity": identity,
                        "checks": release["checks"], "manifest_transform": transform},
            "producer_reuse": pin["producer_reuse"], "full_security_prerequisite_satisfied": False}

def authenticate(api, collector, owner, repo, scope):
    need((scope["product_source"], scope["product_tree"]) == (SOURCE, TREE), "Not exact Build108 scope")
    pin = pin_record(git_bound(repo, REVIEW / "exact-qualification-pins.json"))
    old_manifest = git_bound(repo, REVIEW / "expected-decoded-manifest-107-witness.xml")
    new_manifest = git_bound(repo, REVIEW / "expected-decoded-manifest-108.xml")
    product = api.get(f"git/commits/{SOURCE}")
    need(product.get("sha") == SOURCE and product.get("tree", {}).get("sha") == TREE, "Wrong product tree")
    derivative = pin["derivative"]
    exact_delta(api, derivative["commit"], derivative["tree"], derivative["delta"])
    focused = authenticate_original(api, collector, owner, pin["runs"]["focused"])
    release = authenticate_original(api, collector, owner, pin["runs"]["release"])
    return verify_content(focused, release, pin, old_manifest, new_manifest)
