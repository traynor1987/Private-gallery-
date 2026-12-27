"""Inactive Build 107 release-equivalent sidecar authentication.

Authenticates the independently reviewed *original* unsigned package job and
metadata, never an APK, and does not grant certification or signing authority.
"""
from hashlib import sha256, sha1
import io
import json
from zipfile import ZipFile

from novaos107_standard_receipt import require, unique, hex_value, HEX40, HEX64

BRANCH = "diagnostic/novaos107-v20-unsigned-package-reuse-once"
WORKFLOW = ".github/workflows/novaos107-v20-unsigned-package-reuse.yml"
JOB = "package"
ARTIFACT = "novaos107-v20-unsigned-candidate-metadata-attempt-1"
UPLOAD = "Retain exact unsigned package text receipts only"
STEPS = frozenset({
    "Admit exact reviewed package-only wrapper and prior qualification",
    "Prepare pinned Android and Compose tooling",
    "Authenticate exact prior review, reuse admitted inputs and verify unsigned candidate",
    UPLOAD,
})
D = "docs/novaos107/protected-lane-draft/"
PATHS = frozenset({WORKFLOW, *(D + p for p in (
    "manifest-evidence.py", "verify-reviewed-manifest.py", "test-manifest-evidence.py",
    "run-package.sh", "manifest-review-pin.json", "expected-decoded-manifest.xml",
    "package-reuse.workflow.yml", "UNSIGNED-PACKAGE-REUSE.md")),
    "scripts/qualification_producer_receipt.py", "scripts/qualification_input_bundle.py",
    "scripts/qualification-producer-pin.json"})
MEMBERS = frozenset({"unsigned-package-receipt.json", "unsigned-preflight-auth.json",
                     "unsigned-producer-reuse.json", "nova107-package-sdk.json"})
MAX_BYTES = 5_000_000

def digest(raw):
    return sha256(raw).hexdigest()

def parse(raw):
    return json.loads(raw, object_pairs_hook=unique,
                      parse_constant=lambda _: (_ for _ in ()).throw(ValueError("Nonfinite JSON")))

def parse_pin(raw, scope, expected_digest):
    require(type(raw) is bytes and 0 < len(raw) <= MAX_BYTES and
            hex_value(expected_digest, HEX64) and digest(raw) == expected_digest,
            "Unsigned release origin pin missing or changed")
    p = parse(raw)
    require(type(p) is dict and set(p) == {
        "schema", "product_source", "product_tree", "wrapper_source", "wrapper_tree",
        "wrapper_blobs", "run_id", "workflow_id", "job_id", "artifact_id",
        "artifact_size", "artifact_sha256", "attempt", "member_sha256"},
        "Wrong unsigned sidecar review schema")
    require(type(p["schema"]) is int and p["schema"] == 1 and type(p["attempt"]) is int
            and p["attempt"] == 1, "Only original reviewed attempt")
    require(all(hex_value(p[k], HEX40) for k in
                ("product_source","product_tree","wrapper_source","wrapper_tree"))
            and (p["product_source"], p["product_tree"]) ==
            (scope["product_source"], scope["product_tree"])
            and p["wrapper_source"] != p["product_source"]
            and p["wrapper_tree"] != p["product_tree"], "Wrong reviewed unsigned product/wrapper")
    require(type(p["wrapper_blobs"]) is dict and set(p["wrapper_blobs"]) == PATHS
            and all(hex_value(v, HEX40) for v in p["wrapper_blobs"].values()),
            "Unexpected reviewed wrapper paths")
    require(all(type(p[k]) is int and 0 < p[k] < 2**63 for k in
                ("run_id","workflow_id","job_id","artifact_id","artifact_size"))
            and p["artifact_size"] <= MAX_BYTES and hex_value(p["artifact_sha256"], HEX64),
            "Wrong reviewed package artifact identifiers")
    require(type(p["member_sha256"]) is dict and set(p["member_sha256"]) == MEMBERS
            and all(hex_value(v, HEX64) for v in p["member_sha256"].values()),
            "Incomplete reviewed package metadata digests")
    return p

def archive(raw, p):
    require(type(raw) is bytes and len(raw) == p["artifact_size"]
            and digest(raw) == p["artifact_sha256"], "Unsigned sidecar transport mismatch")
    with ZipFile(io.BytesIO(raw)) as z:
        out = {}; total = 0
        for info in z.infolist():
            n = info.filename
            require(n == info.orig_filename and n in MEMBERS and n not in out and
                    not info.is_dir() and ((info.external_attr >> 16) & 0o170000) in (0,0o100000)
                    and 0 < info.file_size <= MAX_BYTES, "Unsafe unsigned metadata member")
            total += info.file_size
            require(total <= MAX_BYTES, "Expanded unsigned metadata exceeds bound")
            b = z.read(info)
            require(len(b) == info.file_size and digest(b) == p["member_sha256"][n],
                    "Unsigned metadata digest mismatch")
            out[n] = b
        require(set(out) == MEMBERS, "Missing unsigned metadata")
        return out

def authenticate(api, collector, owner, raw_pin, scope, expected_pin_digest):
    p = parse_pin(raw_pin, scope, expected_pin_digest)
    product = api.get("git/commits/" + p["product_source"])
    wrapper = api.get("git/commits/" + p["wrapper_source"])
    require(product.get("sha") == p["product_source"] and product.get("tree",{}).get("sha") == p["product_tree"]
            and wrapper.get("sha") == p["wrapper_source"] and wrapper.get("tree",{}).get("sha") == p["wrapper_tree"]
            and [r.get("sha") for r in wrapper.get("parents",[])] == [p["product_source"]],
            "Wrong hosted unsigned product/wrapper identity")
    delta = api.get("compare/" + p["product_source"] + "..." + p["wrapper_source"])
    files = delta.get("files")
    require(delta.get("status") == "ahead" and delta.get("ahead_by") == 1 and delta.get("behind_by") == 0
            and delta.get("total_commits") == 1 and type(files) is list and len(files) == len(PATHS)
            and all(r.get("status") == "added" and not r.get("previous_filename") for r in files)
            and {r.get("filename"):r.get("sha") for r in files} == p["wrapper_blobs"],
            "Unsigned wrapper changed reviewed product")
    run = collector.owner_run(api,p["run_id"],p["wrapper_source"],p["wrapper_tree"],BRANCH,WORKFLOW,completed=True)
    require(run["workflow_id"] == p["workflow_id"] and run["run_attempt"] == 1 and
            all(owner(run.get(k)) for k in ("actor","triggering_actor")), "Wrong original unsigned owner run")
    job = collector.successful(collector.jobs(api,run,1)["jobs"],JOB,STEPS)
    catalog = collector.pages(api,f"actions/runs/{p['run_id']}/artifacts","artifacts")
    observed = collector.artifact_for(catalog,ARTIFACT)
    require(job["id"] == p["job_id"] and observed["id"] == p["artifact_id"]
            and observed["size_in_bytes"] == p["artifact_size"]
            and observed["digest"] == "sha256:" + p["artifact_sha256"], "Wrong exact unsigned artifact")
    raw,_ = collector.authenticate_artifact(api,run,job,observed,ARTIFACT,UPLOAD)
    members = archive(raw,p)
    require(api.get(f"actions/runs/{p['run_id']}") == run, "Unsigned run changed during authentication")
    return p,members

def verify_links(p, members, preview_pin, preview_members, expected_decoded, scope, verify_unsigned):
    # Compare real authenticated prior preview members with the sidecar's independently
    # reauthenticated manifest and model reuse receipts. No log-derived PASS flags.
    names = ("manifest-input-receipt.json","candidate-merge-receipt.json","candidate-merged-manifest.xml")
    expected = {"status":"independently-reviewed-preflight-bytes-authenticated",
                "run":preview_pin["run_id"],"artifact_sha256":preview_pin["artifact_sha256"],
                "members":{n:digest(preview_members[n]) for n in names}}
    require(parse(members["unsigned-preflight-auth.json"]) == expected,
            "Unsigned package does not bind the actual prior manifest receipt")
    require(members["unsigned-producer-reuse.json"] == preview_members["producer-reuse.json"],
            "Unsigned package did not use the same authenticated model producer")
    require(digest(members["unsigned-package-receipt.json"]) == preview_pin["release_preview_sha256"],
            "Unsigned package receipt differs from independent preview review")
    require(sha1(b"blob "+str(len(expected_decoded)).encode()+b"\0"+expected_decoded).hexdigest() == p["wrapper_blobs"][D+"expected-decoded-manifest.xml"],
            "Reviewed expected decoded manifest differs from hosted package wrapper")
    sdk = parse(members["nova107-package-sdk.json"])
    require(type(sdk) is dict and bool(sdk), "Missing toolchain evidence")
    result = verify_unsigned(members["unsigned-package-receipt.json"],
                             *(preview_members[n] for n in (names[1],names[0],names[2])),
                             expected_decoded,scope)
    return {"scope":"AUTHENTICATED_UNSIGNED_PACKAGE_ONLY","run":p["run_id"],
            "artifact_sha256":p["artifact_sha256"],"result":result}
