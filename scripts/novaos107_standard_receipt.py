"""INACTIVE Build 107 receipt-linkage scaffold for the original shared-input lane.

Owner-reviewed scope/admission and content-specific boundary/preview checks are
external prerequisites. No approval record, workflow, package producer, release,
or certification entrypoint. This module only checks links and preview origin.
"""
from hashlib import sha256
import json
from pathlib import PurePosixPath
import re

HEX40 = re.compile(r"[a-f0-9]{40}")
HEX64 = re.compile(r"[a-f0-9]{64}")
SCOPE_BINDINGS = ("baseline_source", "baseline_tree", "product_source",
                  "product_tree", "product_delta_sha256", "model_admission_sha256",
                  "required_inventory_sha256", "runtime_aar_sha256")
BOUNDARIES = (
    "main-release-manifest", "effective-test-edition-isolation",
    "encrypted-backup-compatibility", "guardian-camera-sms-notification",
    "inherited-browser-vpn", "recovery", "ai-local-authority-no-paid",
    "model-runtime-notices", "no-production-signing-publication",
)
PREVIEW_DIGESTS = ("artifact_sha256", "app_sha256", "instrumentation_sha256",
                   "model_package_receipt_sha256", "android_inventory_sha256",
                   "jvm_inventory_sha256", "release_preview_sha256")
PREVIEW_IDS = ("workflow_id", "run_id", "job_id", "artifact_id", "artifact_size")
PREVIEW_TEXT = ("branch", "workflow_path", "job_name", "artifact_name", "upload_step")

def require(condition, message):
    if not condition:
        raise ValueError(message)

def unique(pairs):
    result = {}
    for name, value in pairs:
        require(name not in result, "Duplicate review field")
        result[name] = value
    return result

def hex_value(value, pattern):
    return isinstance(value, str) and pattern.fullmatch(value) is not None and set(value) != {"0"}

def linked_record(raw, scope, field, extra):
    require(type(raw) is bytes and 0 < len(raw) <= 1024 * 1024, "Review record size")
    expected = scope.get(field)
    require(hex_value(expected, HEX64) and sha256(raw).hexdigest() == expected,
            "Not the exact independently pinned review receipt")
    record = json.loads(raw, object_pairs_hook=unique)
    require(type(record) is dict and set(record) == {"schema", "build", *SCOPE_BINDINGS, *extra}
            and type(record["schema"]) is int and record["schema"] == 1
            and type(record["build"]) is int and record["build"] == 107, "Review schema mismatch")
    for key in SCOPE_BINDINGS:
        require(hex_value(record[key], HEX64 if key.endswith("_sha256") else HEX40)
                and record[key] == scope.get(key), "Review belongs to another frozen scope: " + key)
    return record

def link_boundary_only(raw, scope, evidence_bytes):
    """Check exact digest and complete domain linkage, never semantic PASS."""
    record = linked_record(raw, scope, "boundary_review_sha256", ("domains",))
    domains = record["domains"]
    require(type(domains) is dict and set(domains) == set(BOUNDARIES)
            and type(evidence_bytes) is dict and set(evidence_bytes) == set(BOUNDARIES),
            "Missing or extra independent boundary domains")
    for key in BOUNDARIES:
        row = domains[key]
        raw_evidence = evidence_bytes[key]
        require(type(row) is dict and set(row) == {"decision", "evidence_sha256"}
                and row["decision"] == "PASS" and hex_value(row["evidence_sha256"], HEX64)
                and type(raw_evidence) is bytes and 0 < len(raw_evidence) <= 64 * 1024 * 1024
                and sha256(raw_evidence).hexdigest() == row["evidence_sha256"],
                "Unlinked or nonpassing boundary evidence: " + key)
    # Caller must still implement real domain-specific validation.
    return None

def parse_preview_pin(raw, scope):
    extra = (*PREVIEW_DIGESTS, *PREVIEW_IDS, *PREVIEW_TEXT, "attempt", "required_steps",
             "wrapper_source", "wrapper_tree", "wrapper_blobs","producer_reuse_sha256", "release_origin_sha256")
    record = linked_record(raw, scope, "preview_review_sha256", extra)
    require(type(record["attempt"]) is int and record["attempt"] == 1, "Original preview attempt only")
    require(all(type(record[k]) is int and 0 < record[k] < 2**63 for k in PREVIEW_IDS),
            "Invalid preview identity")
    require(all(hex_value(record[k], HEX64) for k in (*PREVIEW_DIGESTS,"producer_reuse_sha256", "release_origin_sha256"))
            and record["app_sha256"] != record["instrumentation_sha256"], "Invalid package or report digest")
    require(all(type(record[k]) is str and 0 < len(record[k]) <= 200
                and not any(ord(c) < 32 or ord(c) == 127 for c in record[k]) for k in PREVIEW_TEXT),
            "Invalid reviewed preview name")
    path = PurePosixPath(record["workflow_path"])
    require(path.parts[:2] == (".github","workflows") and len(path.parts) == 3
            and path.suffix in (".yml",".yaml") and str(path) == record["workflow_path"]
            and record["branch"] != "main", "Unexpected focused workflow location")
    require(hex_value(record["wrapper_source"],HEX40) and hex_value(record["wrapper_tree"],HEX40)
            and record["wrapper_source"]!=record["product_source"]
            and record["wrapper_tree"]!=record["product_tree"], "Expected distinct reviewed preview wrapper")
    blobs=record["wrapper_blobs"]
    allowed={record["workflow_path"], ".github/scripts/novaos107_qualified_focused_preview.sh",
             "scripts/qualification_producer_receipt.py","scripts/qualification_input_bundle.py",
             "scripts/qualification-producer-pin.json","docs/novaos107/protected-lane-draft/manifest-evidence.py"}
    require(type(blobs) is dict and set(blobs)==allowed
            and all(hex_value(v,HEX40) for v in blobs.values()),"Wrong reviewed preview wrapper blob inventory")
    steps = record["required_steps"]
    require(type(steps) is list and all(type(s) is str and 0 < len(s) <= 200 for s in steps)
            and steps == sorted(set(steps)) and record["upload_step"] in steps and len(steps) >= 2,
            "Missing exact reviewed step identities")
    return record

def authenticate_preview_origin_only(api, collector, owner, raw, scope, *, reviewed_step_floor):
    """Reuse standard collector's API+artifact verification; return bytes, not PASS.

    reviewed_step_floor must become an exact literal set from the real reviewed
    final workflow. Caller must still verify actual model-native APK package,
    release/manifest/test/backup proof and exact reports. No default usable floor.
    """
    pin = parse_preview_pin(raw, scope)
    require(type(reviewed_step_floor) is frozenset and len(reviewed_step_floor) >= 2
            and reviewed_step_floor == set(pin["required_steps"]), "Independent required preview steps absent")
    # The workflow executes at a one-child wrapper, not the product commit.
    # Verify both hosted Git objects, sole parent, and the exact reviewed wrapper
    # additions. This binds the product without treating a different tree as it.
    product=api.get(f"git/commits/{pin['product_source']}")
    wrapper=api.get(f"git/commits/{pin['wrapper_source']}")
    require(product.get("sha")==pin["product_source"] and product.get("tree",{}).get("sha")==pin["product_tree"],
            "Hosted product Git identity differs")
    require(wrapper.get("sha")==pin["wrapper_source"] and wrapper.get("tree",{}).get("sha")==pin["wrapper_tree"]
            and [p.get("sha") for p in wrapper.get("parents",[])]==[pin["product_source"]],
            "Hosted preview wrapper must have exact single product parent")
    delta=api.get(f"compare/{pin['product_source']}...{pin['wrapper_source']}")
    require(delta.get("status")=="ahead" and delta.get("ahead_by")==1 and delta.get("behind_by")==0
            and delta.get("total_commits")==1,
            "Preview wrapper comparison is not one child")
    files=delta.get("files")
    require(type(files) is list and len(files)==len(pin["wrapper_blobs"]),"Incomplete wrapper delta")
    observed_blobs={}
    for row in files:
        name=row.get("filename")
        require(type(name) is str and name not in observed_blobs and row.get("status")=="added"
                and not row.get("previous_filename"),"Preview wrapper changed unexpected source path")
        observed_blobs[name]=row.get("sha")
    require(observed_blobs==pin["wrapper_blobs"],"Hosted wrapper additions differ from exact reviewed blobs")
    run = collector.owner_run(api, pin["run_id"], pin["wrapper_source"], pin["wrapper_tree"],
                              pin["branch"], pin["workflow_path"], completed=True)
    require(run["workflow_id"] == pin["workflow_id"] and run["run_attempt"] == 1
            and all(owner(run.get(k)) for k in ("actor", "triggering_actor")),
            "Preview is not original authenticated owner run")
    rows = collector.jobs(api, run, 1)["jobs"]
    catalog = collector.pages(api, f"actions/runs/{run['id']}/artifacts", "artifacts")
    job = collector.successful(rows, pin["job_name"], set(pin["required_steps"]))
    observed = collector.artifact_for(catalog, pin["artifact_name"])
    require(job["id"] == pin["job_id"] and observed["id"] == pin["artifact_id"]
            and observed["size_in_bytes"] == pin["artifact_size"]
            and observed["digest"] == "sha256:" + pin["artifact_sha256"],
            "Not the independently reviewed exact preview artifact")
    payload, _ = collector.authenticate_artifact(api, run, job, observed, pin["artifact_name"], pin["upload_step"])
    require(type(payload) is bytes and len(payload) == pin["artifact_size"]
            and sha256(payload).hexdigest() == pin["artifact_sha256"], "Preview bytes differ")
    require(api.get(f"actions/runs/{run['id']}") == run, "Preview changed during authentication")
    return payload


def authenticate_partial_preview_content(api, collector, owner, raw, scope, *,
                                         reviewed_step_floor, admission_raw,
                                         engineering_receipt, runtime_pin, return_members=False):
    """Bind independently pinned focused preview content to its actual origin.

    Focused JVM and Android digests both bind exact authenticated report members.
    Unsigned release and domain semantics are separate reviewed pre-certification
    evidence. The complete JVM inventory is produced in standard certification prepare.
    """
    import novaos107_qualified_preview_metadata as content
    pin = parse_preview_pin(raw, scope)
    require(type(admission_raw) is bytes
            and sha256(admission_raw).hexdigest()==scope["model_admission_sha256"],
            "Canonical model admission differs from exact scope")
    admission=content.parse(admission_raw)
    require(runtime_pin.get("aar_sha256")==scope["runtime_aar_sha256"],
            "Runtime supplied differs from exact scope")
    payload=authenticate_preview_origin_only(
        api,collector,owner,raw,scope,reviewed_step_floor=reviewed_step_floor)
    result=content.verify_partial(
        payload,source=pin["product_source"],tree=pin["product_tree"],
        wrapper=pin["wrapper_source"],run=pin["run_id"],admission=admission,
        engineering_receipt=engineering_receipt,runtime_pin=runtime_pin,
        expected_artifact_sha256=pin["artifact_sha256"],producer_reuse_sha256=pin["producer_reuse_sha256"])
    members=content.archive(payload)
    checksums=members["debug-apk-sha256.txt"].decode().splitlines()
    expected={
       pin["app_sha256"]+"  app/build/outputs/apk/debug/app-debug.apk",
       pin["instrumentation_sha256"]+"  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"}
    require(len(checksums)==2 and set(checksums)==expected,
            "Exact preview application/instrumentation APK checksums differ")
    # The independently reviewed model package digest means the raw actual
    # debug-package.json receipt; rehearsal is verified in verify_partial.
    for field,name in (("model_package_receipt_sha256","debug-package.json"),
                       ("android_inventory_sha256","android-inventory.json"),
                       ("jvm_inventory_sha256","jvm-inventory.json")):
        require(sha256(members[name]).hexdigest()==pin[field],
                "Exact preview member digest differs: "+name)
    require(result["scope"]=="PARTIAL_QUALIFICATION_CONTENT_ONLY"
            and result["full_security_prerequisite_satisfied"] is False,
            "Focused preview must never admit the protected lane")
    return (result, members) if return_members else result

def authenticate_complete_preview(*args,**kwargs):
    """Refuse until genuine reviewed release and remaining boundary evidence is available."""
    authenticate_partial_preview_content(*args,**kwargs)
    raise ValueError("Full protected prerequisite still requires authentic release-equivalent and boundary semantic validation")

if __name__ == "__main__":
    raise SystemExit("INACTIVE: authentic final receipts and semantic validation required")

