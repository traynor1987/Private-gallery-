"""Validate exact-origin Actions artifacts and populated Build 101 to 102 receipts."""

from hashlib import sha256
from io import BytesIO
import json
from pathlib import PurePosixPath
from stat import S_IFMT, S_IFREG
from zipfile import ZipFile

from novaos_build100_admission import REPO_ID, same_repository
from novaos_build100_evidence import ArtifactPin, positive_int, unique_receipt_object, verify_upload_log
from novaos_build100_intake import is_sha, require
from novaos_build102_release_assets import BASELINE_CODE, BASELINE_SHA256, CODE
from novaos_security_shard_evidence import original_attempt_jobs
from rehearse_in_app_update85 import CERTIFICATE, PACKAGE

RECEIPT = "receipt.json"
PHASES = {
    "seed": ("seed", BASELINE_CODE), "default_before": ("verifySelectedDefaultHome", BASELINE_CODE),
    "default_upgrade": ("verifySelectedDefaultHome", CODE), "default_restart": ("verifySelectedDefaultHome", CODE),
    "verify": ("verify", CODE), "after_restart": ("verify", CODE),
}
REHEARSAL_JOB = "Build 102 receipt-only populated rehearsal"
PRODUCTION_JOB = "Build 102 signed upgrade"
SIGN_STEPS = {
    "Recheck the owner approval and exact unsigned inputs", "Sign with the original production certificate",
    "Authenticate and verify the exact unsigned preparation artifact",
    "Verify both signed payloads match the prepared bytes and original certificate",
    "Exercise populated Build 101 to 102 update", "Remove disposable key, APK and device files",
}
REHEARSAL_UPLOAD = "Retain only the populated rehearsal receipt"
PRODUCTION_UPLOAD = "Retain only verified production inputs"
REHEARSAL_ARTIFACT = "novaos-build102-rehearsal-receipt"
PRODUCTION_ARTIFACT = "novaos-build102-verified-production"


def parse(raw):
    return json.loads(raw, object_pairs_hook=unique_receipt_object)


def page_items(page, field):
    rows = page[field]
    require(isinstance(rows, list) and page["total_count"] == len(rows) <= 100, f"Incomplete GitHub {field} inventory")
    require(all(positive_int(row.get("id")) for row in rows) and len({row["id"] for row in rows}) == len(rows),
            f"Missing or duplicate identity in GitHub {field} inventory")
    return rows


def paged_items(api, endpoint, field, **query):
    rows = []
    total = None
    for page_number in range(1, 11):
        response = api.get(endpoint, per_page=100, page=page_number, **query)
        if total is None:
            total = response["total_count"]
        batch = response[field]
        require(type(total) is int and 0 <= total <= 1000 and response["total_count"] == total
                and isinstance(batch, list) and len(batch) == min(100, total - len(rows)),
                f"Incomplete paginated GitHub {field} inventory")
        rows.extend(batch)
        if len(rows) == total:
            require(all(positive_int(row.get("id")) for row in rows) and len({row["id"] for row in rows}) == total,
                    f"Missing or duplicate identity in GitHub {field} inventory")
            return rows
    raise ValueError(f"GitHub {field} inventory exceeds the bounded collection")


def check_job(row, run, attempt, name, steps):
    require(row.get("name") == name and positive_int(row.get("id"))
            and row.get("run_id") == run["id"] and row.get("run_attempt") == attempt
            and row.get("head_sha") == run["head_sha"] and row.get("head_branch") == run["head_branch"]
            and row.get("status") == "completed" and row.get("conclusion") == "success", f"Wrong or failed Actions job: {name}")
    for mandatory in steps:
        records = [step for step in row["steps"] if step["name"] == mandatory]
        require(len(records) == 1 and records[0].get("status") == "completed"
                and records[0].get("conclusion") == "success", f"Missing or unsuccessful Actions step: {mandatory}")
    return row


def attempt_jobs(api, run):
    attempts = run["run_attempt"]
    require(type(attempts) is int and 1 <= attempts <= 51, "Invalid Actions attempt count")
    pages = {}
    for attempt in range(1, attempts + 1):
        page = api.get(f"actions/runs/{run['id']}/attempts/{attempt}/jobs", per_page=100)
        page_items(page, "jobs")
        pages[attempt] = page
    return {attempt: page["jobs"] for attempt, page in original_attempt_jobs(run, pages).items()}


def latest_job(api, run, name, steps, *, inventory=None):
    observed = None
    jobs = attempt_jobs(api, run) if inventory is None else inventory
    for attempt, rows in jobs.items():
        matches = [row for row in rows if row["name"] == name]
        require(len(matches) <= 1, f"Duplicate job {name} in attempt {attempt}")
        if matches:
            observed = matches[0], attempt
    require(observed is not None, f"No Actions job named {name}")
    return check_job(observed[0], run, observed[1], name, steps)


def verified_run(api, run_id, workflow_id, workflow, source, tree, branch, event, *, running=False):
    run = api.get(f"actions/runs/{run_id}")
    if workflow_id is None:
        workflow_id = run.get("workflow_id")
        require(positive_int(workflow_id), "Missing GitHub workflow registration identity")
    registration = api.get(f"actions/workflows/{workflow_id}")
    require(registration.get("id") == workflow_id and registration.get("state") == "active"
            and registration.get("path") == workflow, "Actions workflow registration differs from its audited identity")
    require(run.get("id") == run_id and run.get("workflow_id") == workflow_id and run.get("path") in (workflow, f"{workflow}@refs/heads/{branch}")
            and run.get("head_sha") == source and run.get("head_commit", {}).get("tree_id") == tree
            and run.get("head_branch") == branch and run.get("event") == event
            and all(same_repository(run.get(field)) for field in ("repository", "head_repository")),
            "Actions run differs from the exact source, tree, workflow or repository")
    require((run.get("status") == "in_progress" if running else
             run.get("status") == "completed" and run.get("conclusion") == "success"),
            "Actions run is in the wrong state or failed")
    return run


def authenticated_archive(api, run, job, pin, name, upload_step, limit, *, exact_catalog=False):
    catalog = paged_items(api, f"actions/runs/{run['id']}/artifacts", "artifacts")
    matching = [row for row in catalog if row["name"] == name]
    require(len(matching) == 1 and (not exact_catalog or len(catalog) == 1), f"Unexpected artifact inventory for {name}")
    meta = matching[0]
    fields = ("id", "name", "expired", "digest", "size_in_bytes", "workflow_run")
    individual = api.get(f"actions/artifacts/{pin.artifact}")
    require(all(meta.get(k) == individual.get(k) for k in fields), f"Artifact record changed: {name}")
    owner = meta["workflow_run"]
    require(meta["id"] == pin.artifact and meta["expired"] is False and meta["digest"] == f"sha256:{pin.sha256}"
            and type(meta["size_in_bytes"]) is int and 0 < meta["size_in_bytes"] <= limit
            and owner.get("id") == run["id"] and owner.get("head_sha") == run["head_sha"]
            and owner.get("head_branch") == run["head_branch"]
            and owner.get("repository_id") == owner.get("head_repository_id") == REPO_ID,
            f"Artifact provenance differs: {name}")
    raw = api.download(f"actions/artifacts/{pin.artifact}/zip", limit=limit)
    require(len(raw) == meta["size_in_bytes"] and sha256(raw).hexdigest() == pin.sha256, f"Artifact bytes differ: {name}")
    log = api.download(f"actions/jobs/{job['id']}/logs", limit=32 << 20).decode("utf-8")
    verify_upload_log(job, log, upload_step, name, pin, len(raw))
    require(api.get(f"actions/runs/{run['id']}") == run and api.get(f"actions/artifacts/{pin.artifact}") == individual,
            f"Actions provenance changed during {name} verification")
    return raw, meta


def artifact(api, run, job, pin, name, upload_step, members, limit, *, exact_catalog=False, extra_members=False, validate_archive=None):
    raw, _ = authenticated_archive(api, run, job, pin, name, upload_step, limit, exact_catalog=exact_catalog)
    with ZipFile(BytesIO(raw)) as archive:
        entries = archive.infolist()
        names = {entry.filename for entry in entries}
        require(len(entries) == len(names) and (members <= names if extra_members else members == names)
                and all(not PurePosixPath(entry.filename).is_absolute() and ".." not in PurePosixPath(entry.filename).parts
                        and "\\" not in entry.filename and S_IFMT(entry.external_attr >> 16) in (0, S_IFREG)
                        and not entry.is_dir() for entry in entries)
                and sum(entry.file_size for entry in entries) <= limit, f"Unexpected contents in {name}")
        data = {member: archive.read(member) for member in members}
    if validate_archive is not None:
        validate_archive(raw)
    return data


def verify_upgrade(receipt, authority, *, run_id, source, stage):
    fields = {"schema", "result", "stage", "run_id", "source", "tree", "controls", "controls_tree", "owner_id",
              "intent_sha256", "owner_commit", "owner_tree", "technical_audit_sha256", "security_evidence_sha256", "audit", "baseline_sha256",
              "certificate_sha256", "candidate_sha256", "instrumentation_sha256", "compiled_fixture_sha256",
              "packaging", "updater", "phases", "downgrade", "after_downgrade", "rehearsal", "signing_inputs"}
    require(isinstance(receipt, dict) and receipt.keys() == fields and type(receipt.get("schema")) is int
            and receipt["schema"] == 1 and receipt.get("result") == "PASS" and receipt.get("stage") == stage
            and receipt.get("run_id") == run_id and receipt.get("source") == source
            and receipt.get("tree") == authority["tree"] and receipt.get("controls") == authority["controls"]
            and receipt.get("controls_tree") == authority["controls_tree"]
            and receipt.get("owner_id") == authority["owner_id"] and receipt.get("owner_commit") == authority["owner_commit"]
            and receipt.get("owner_tree") == authority["owner_tree"]
            and receipt.get("intent_sha256") == authority["intent_sha256"]
            and receipt.get("technical_audit_sha256") == authority["technical_audit_sha256"]
            and receipt.get("security_evidence_sha256") == authority["security_evidence_sha256"]
            and receipt.get("baseline_sha256") == BASELINE_SHA256 and receipt.get("certificate_sha256") == CERTIFICATE,
            "Upgrade receipt differs from Build 102 authorization or original certificate")
    apk, fixture = receipt["candidate_sha256"], receipt["instrumentation_sha256"]
    require(all(is_sha(receipt.get(key), 64) for key in (
        "candidate_sha256", "instrumentation_sha256", "compiled_fixture_sha256"))
        and len({apk, fixture, receipt["compiled_fixture_sha256"], BASELINE_SHA256}) == 4,
        "Missing or reused signed inputs")
    inputs = receipt["signing_inputs"]
    require(isinstance(inputs, dict)
            and inputs.keys() == {"unsigned_apk_sha256", "compiled_fixture_sha256", "signed_apk_sha256", "signed_fixture_sha256"}
            and is_sha(inputs["unsigned_apk_sha256"], 64) and inputs["unsigned_apk_sha256"] != apk
            and inputs["compiled_fixture_sha256"] == receipt["compiled_fixture_sha256"]
            and inputs["signed_apk_sha256"] == apk and inputs["signed_fixture_sha256"] == fixture,
            "Upgrade receipt does not bind the prepared unsigned and exact original-key signed APKs")
    require(receipt["packaging"] == {"tor": True, "ocr": True, "backup_exclusions": True},
            "Release packaging checks are incomplete")
    require(receipt.get("updater") == {
        "schema": 1, "baseline_code": BASELINE_CODE, "candidate_code": CODE, "installed_code": CODE,
        "result": "PASS", "source": source, "apk_sha256": apk, "transport": "controlled-loopback",
        "baseline_application": "authentic-unmodified", "discovery": "PASS", "download_and_verification": "PASS",
        "android_installer": "confirmed", "live_github_discovery": "requires_postpublication_confirmation",
    }, "Rehearsal must exercise the authentic Build 101 updater and the exact signed Build 102 APK")
    require(set(receipt["phases"]) == set(PHASES), "Missing populated upgrade phases")
    for label, (method, code) in PHASES.items():
        phase = receipt["phases"][label]
        installed = {"app_sha256": BASELINE_SHA256 if code == BASELINE_CODE else apk,
                     "instrumentation_sha256": fixture, "version_code": code}
        require(phase.keys() == {"test", "before", "after", "transcript_sha256"} and phase.get("test") == f"{PACKAGE}.upgrade.UpgradeFixtureTest#{method}"
                and phase.get("before") == phase.get("after") == installed
                and is_sha(phase.get("transcript_sha256"), 64), f"Wrong installed bytes or test witness in {label}")
    require(receipt.get("downgrade") == "INSTALL_FAILED_VERSION_DOWNGRADE"
            and receipt.get("after_downgrade") == {"app_sha256": apk, "instrumentation_sha256": fixture, "version_code": CODE},
            "Downgrade rejection did not retain the signed Build 102 installation")
    return apk
