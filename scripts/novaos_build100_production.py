"""Post-merge Build 100 authorization and protected release receipts."""

import argparse
from functools import partial
from hashlib import sha256
from io import BytesIO
import json
import os
from pathlib import Path
import shutil
import subprocess
from zipfile import ZipFile

from collect_novaos_whats_up_pr_first import GitHub, canonical, opened_record, ref
from novaos_build100_admission import same_repository
from novaos_build100_baseline import (
    APK, BASELINE_SHA256, BASELINE_TAG, CANDIDATE_TAG, CHECKSUM, METADATA, REPOSITORY,
    verify_baseline_release,
)
from novaos_build100_evidence import positive_int, unique_receipt_object
from novaos_build100_hosted_intake import (
    AUDIT_BINDINGS, BRANCH, MARKER as REHEARSAL_MARKER, OWNER_ID, OWNER_LOGIN, REF, REPO_ID,
    STAGE as REHEARSAL_STAGE, STAGED_CONTROLS, WORKFLOW_ID as REHEARSAL_ID,
    WORKFLOW_PATH as REHEARSAL_WORKFLOW, owner, parents, verify_audit, verify_branch_rules, write_receipt,
)
from novaos_build100_intake import changed_paths, commit_tree, git, is_sha, require, tree_entries
from novaos_build100_manual_audit import diff_sha256, timestamp
from novaos_build100_protected_evidence import (
    CI_BRANCH, MAIN, PR_BRANCH, PR_ID, PR_NUMBER, SOURCE, TREE, collect,
)
from novaos_build99_rehearsal import CERTIFICATE
from rehearse_in_app_update85 import PACKAGE
from verify_code80_apk_identity import inspect
import publish_verified_novaos as stable

WORKFLOW = ".github/workflows/novaos-build100-publication.yml"
WORKFLOW_ID = 443076034
TEMPLATE = "docs/novaos2/release-controls/hosted-publication.template.yml"
PRODUCTION = "production_signing"
PUBLICATION = "publication"
PRODUCTION_MARKER = ".novaos-build100-production-authorization.json"
PUBLICATION_MARKER = ".novaos-build100-publication-authorization.json"
PRODUCTION_JOB = "Build 100 protected production signing"
PRODUCTION_ARTIFACT = "novaos-build100-verified-production"
ASSET_NAMES = {APK, CHECKSUM, METADATA, "notes.md"}
REHEARSAL = {
    "run": 48415562298, "artifact": 16340014478,
    "sha256": "dd15ada521ae75edd836771464bf6b6b7a1e00e1853d31f6969073e190c0b8e4",
    "commit": "04bf17808380a47efc4569d37bacd5142947a51b",
}
REHEARSED_APK = "a76c25203c5f19bf688e896a174787d322396313bf53fb2603b6a0f9ca14ac4c"
PRODUCTION_STEPS = {
    "Authorize exact merged source and protected rehearsal",
    "Prepare authentic Build 99 and compile the upgrade fixture",
    "Recheck production authority before signer access",
    "Verify original certificate and build production inputs",
    "Exercise populated upgrade with the production APK",
    "Stage only the verified production output",
    "Retain verified production publication inputs",
    "Remove disposable key and APK material",
}
REHEARSAL_STEPS = {
    "Authenticate the owner marker, recorded audit and successful unsigned evidence",
    "Prepare the authentic Build 99 baseline and compiled fixture without signing access",
    "Recheck owner, audit, evidence and pristine signer inputs",
    "Verify the original certificate and sign the exact rehearsal inputs",
    "Rehearse the populated Build 99 to 100 in-app update on Android 17",
    "Retain only the successful Build 100 rehearsal receipt",
    "Remove all disposable key, APK and device verification files",
}
PHASES = {
    "seed": ("seed", 99), "default_before": ("verifySelectedDefaultHome", 99),
    "default_upgrade": ("verifySelectedDefaultHome", 100), "default_restart": ("verifySelectedDefaultHome", 100),
    "verify": ("verify", 100), "after_restart": ("verify", 100),
}


def parse(raw):
    return json.loads(raw, object_pairs_hook=unique_receipt_object)


def run_record(api, run_id, sha, workflow, workflow_id, status, *, attempt=1):
    run = api.get(f"actions/runs/{run_id}")
    require(all(run.get(k) == v for k, v in {
        "id": run_id, "head_sha": sha, "head_branch": BRANCH, "workflow_id": workflow_id,
        "path": workflow, "event": "push", "run_attempt": attempt, "status": status,
    }.items()) and owner(run.get("actor")) and owner(run.get("triggering_actor"))
            and all(same_repository(run.get(key)) for key in ("repository", "head_repository"))
            and (status != "completed" or run.get("conclusion") == "success"),
            "Run lacks exact owner, attempt and workflow provenance")
    return run


def verify_job(api, run_id, name, mandatory):
    result = api.get(f"actions/runs/{run_id}/attempts/1/jobs", per_page=100, page=1)
    jobs = result["jobs"]
    require(result["total_count"] == len(jobs), "Incomplete release job inventory")
    selected = [job for job in jobs if job["name"] == name]
    require(len(selected) == 1 and selected[0]["conclusion"] == "success"
            and all(job["conclusion"] == "skipped" for job in jobs if job["name"] != name),
            f"{name} was not the sole successful release job")
    steps = {s["name"] for s in selected[0]["steps"] if s["conclusion"] == "success"}
    require(mandatory <= steps, f"Missing mandatory successful steps: {sorted(mandatory - steps)}")


def read_marker(repo, sha, parent, path):
    before, after = (tree_entries(repo, commit_tree(repo, x)) for x in (parent, sha))
    require(parents(repo, sha) == [parent] and changed_paths(before, after) == {path}
            and path not in before and after[path].startswith("100644 blob "),
            "Authorization must add only its new marker above the exact prior commit")
    raw = git(repo, "show", f"{sha}:{path}")
    require(len(raw) <= 4096, "Oversized release marker")
    return parse(raw), sha256(raw).hexdigest()


def invocation(api, repo, mode):
    env = os.environ
    event = parse(Path(env["GITHUB_EVENT_PATH"]).read_bytes())
    head, parent = env["GITHUB_SHA"], event["before"]
    attempt = int(env["GITHUB_RUN_ATTEMPT"])
    require(is_sha(head) and is_sha(parent) and env.get("GITHUB_ACTIONS") == "true"
            and env.get("RUNNER_ENVIRONMENT") == "github-hosted" and env.get("GITHUB_REPOSITORY") == REPOSITORY
            and env.get("GITHUB_REPOSITORY_ID") == str(REPO_ID) and env.get("GITHUB_REF") == REF
            and env.get("GITHUB_EVENT_NAME") == "push" and attempt >= 1 and (mode == PUBLICATION or attempt == 1)
            and env.get("GITHUB_ACTOR") == OWNER_LOGIN and env.get("GITHUB_ACTOR_ID") == str(OWNER_ID)
            and env.get("GITHUB_TRIGGERING_ACTOR") == OWNER_LOGIN
            and env.get("GITHUB_WORKFLOW_REF") == f"{REPOSITORY}/{WORKFLOW}@{REF}"
            and env.get("GITHUB_WORKFLOW_SHA") == head and git(repo, "rev-parse", "HEAD").decode().strip() == head
            and same_repository(event.get("repository")) and event.get("ref") == REF and event.get("after") == head
            and all(event.get(key) is False for key in ("forced", "created", "deleted"))
            and owner(event.get("sender")) and event.get("head_commit", {}).get("id") == head
            and ("[novaos-build100-production-authorization]" if mode == PRODUCTION
                 else "[novaos-build100-publication-authorization]") in event.get("head_commit", {}).get("message", ""),
            "Expected a real authenticated owner release push and allowed attempt")
    ref(api, BRANCH, head)
    verify_branch_rules(api)
    workflow = api.get(f"actions/workflows/{WORKFLOW_ID}")
    require(workflow.get("id") == WORKFLOW_ID and workflow.get("path") == WORKFLOW
            and workflow.get("state") == "active", "Registered publication workflow differs")
    run = run_record(api, int(env["GITHUB_RUN_ID"]), head, WORKFLOW, WORKFLOW_ID, "in_progress", attempt=attempt)
    return head, parent, run


def verify_merge(repo, api, merge, opening=None):
    require(is_sha(merge) and parents(repo, merge) == [MAIN, SOURCE]
            and commit_tree(repo, merge) == TREE and commit_tree(repo, SOURCE) == TREE,
            "Production source must be the exact normal PR #117 merge and tested tree")
    ref(api, "main", merge)
    ref(api, PR_BRANCH, SOURCE)
    ref(api, CI_BRANCH, SOURCE)
    pr = api.get(f"pulls/{PR_NUMBER}")
    require(pr.get("id") == PR_ID and pr.get("number") == PR_NUMBER and pr.get("state") == "closed"
            and pr.get("merged") is True and owner(pr.get("merged_by")) and pr.get("merge_commit_sha") == merge
            and pr["head"]["sha"] == SOURCE and pr["head"]["ref"] == PR_BRANCH and pr["base"]["ref"] == "main"
            and all(same_repository(pr[side].get("repo")) for side in ("head", "base")),
            "GitHub does not attest the authenticated owner merge of exact PR #117")
    if opening is not None:
        require({k: v for k, v in opening.items() if k != "observed_at"} ==
                dict(number=PR_NUMBER, id=PR_ID, source=SOURCE, tree=TREE, main=MAIN, created_at=pr["created_at"])
                and timestamp(opening["observed_at"], "original PR opening") < timestamp(pr["merged_at"], "merge"),
                "The merged PR does not bind the preserved historical opening")


def verify_production_marker(api, repo, head, controls, run):
    marker, digest = read_marker(repo, head, controls, PRODUCTION_MARKER)
    reviewed = tree_entries(repo, commit_tree(repo, controls))
    require(git(repo, "merge-base", REHEARSAL["commit"], controls).decode().strip() == REHEARSAL["commit"]
            and reviewed.get(WORKFLOW) == reviewed.get(TEMPLATE)
            and reviewed.get(WORKFLOW, "").startswith("100644 blob "),
            "Production controls do not preserve the reviewed workflow or rehearsal ancestry")
    product = changed_paths(tree_entries(repo, commit_tree(repo, MAIN)), tree_entries(repo, TREE))
    require(not product & changed_paths(tree_entries(repo, commit_tree(repo, MAIN)), reviewed),
            "Production controls alter a frozen product path")
    expected = {
        "schema": 2, "stage": PRODUCTION, "pull_request": PR_NUMBER, "pull_request_id": PR_ID,
        "source": SOURCE, "tree": TREE, "rehearsal": REHEARSAL, "controls_commit": controls,
        "controls_tree": commit_tree(repo, controls),
        "controls_patch_sha256": diff_sha256(repo, STAGED_CONTROLS, controls),
    }
    require(marker == {**expected, **{key: marker[key] for key in
            ("merge", "audit_pr", "audit_comment_id", "audit_report_sha256")}}
            and is_sha(marker["merge"]) and is_sha(marker["audit_report_sha256"], 64)
            and positive_int(marker["audit_pr"]) and marker["audit_pr"] != PR_NUMBER
            and positive_int(marker["audit_comment_id"]), "Production marker differs from the exact release bindings")
    audit = verify_audit(api, marker, timestamp(run["created_at"], "production owner push"))
    verify_merge(repo, api, marker["merge"])
    return marker, digest, audit


def download_artifact(api, run_id, head, spec, name, names):
    page = api.get(f"actions/runs/{run_id}/artifacts", per_page=100, page=1)
    require(page["total_count"] == len(page["artifacts"]) == 1, "Unexpected release artifact inventory")
    meta = page["artifacts"][0]
    expected = {"id": spec["artifact"], "name": name, "digest": "sha256:" + spec["sha256"], "expired": False}
    require(all(meta.get(key) == value for key, value in expected.items())
            and meta["workflow_run"]["id"] == run_id and meta["workflow_run"]["head_sha"] == head
            and meta["workflow_run"]["head_branch"] == BRANCH
            and meta["workflow_run"]["repository_id"] == meta["workflow_run"]["head_repository_id"] == REPO_ID
            and 0 < meta["size_in_bytes"] <= 256 << 20, "Artifact does not bind the exact successful run")
    raw = api.download(f"actions/artifacts/{meta['id']}/zip", limit=256 << 20)
    require(len(raw) == meta["size_in_bytes"] and sha256(raw).hexdigest() == spec["sha256"],
            "Downloaded release archive differs from GitHub digest")
    with ZipFile(BytesIO(raw)) as archive:
        members = archive.infolist()
        require(len(members) == len(names) and {member.filename for member in members} == names
                and sum(member.file_size for member in members) <= 256 << 20,
                "Release archive contains unexpected paths or size")
        return {name: archive.read(name) for name in names}


def verify_upgrade(receipt, *, source, evidence):
    candidate, fixture = receipt["candidate_sha256"], receipt["instrumentation_sha256"]
    require(receipt["result"] == "PASS" and receipt["source"] == source and receipt["tree"] == TREE
            and all(is_sha(pin, 64) for pin in (candidate, fixture, receipt["compiled_fixture_sha256"]))
            and receipt["baseline_sha256"] == BASELINE_SHA256 and receipt["certificate_sha256"] == CERTIFICATE
            and receipt["verification_artifacts"] == evidence
            and receipt["packaging"]["tor"] and receipt["packaging"]["ocr"],
            "Populated upgrade receipt differs from exact release identity or evidence")
    expected_update = {
        "baseline_code": 99, "candidate_code": 100, "installed_code": 100, "result": "PASS",
        "source": source, "apk_sha256": candidate, "transport": "controlled-loopback",
        "baseline_application": "authentic-unmodified", "discovery": "PASS",
        "download_and_verification": "PASS", "android_installer": "confirmed",
    }
    require(all(receipt["updater"].get(key) == value for key, value in expected_update.items()),
            "Populated upgrade did not use the exact signed APK and updater")
    require(set(receipt["phases"]) == set(PHASES), "Missing populated upgrade phases")
    for label, (method, code) in PHASES.items():
        phase = receipt["phases"][label]
        installed = {"app_sha256": BASELINE_SHA256 if code == 99 else candidate,
                     "instrumentation_sha256": fixture, "version_code": code}
        require(phase["test"] == f"{PACKAGE}.upgrade.UpgradeFixtureTest#{method}"
                and phase["before"] == phase["after"] == installed and is_sha(phase["transcript_sha256"], 64),
                f"Wrong installed package or test witness in {label}")
    require(receipt["after_downgrade"] == {"app_sha256": candidate, "instrumentation_sha256": fixture, "version_code": 100},
            "Downgrade did not retain the signed Build 100 installation")
    return candidate


def verify_rehearsal(api, repo, evidence):
    run_id, head = REHEARSAL["run"], REHEARSAL["commit"]
    run = run_record(api, run_id, head, REHEARSAL_WORKFLOW, REHEARSAL_ID, "completed")
    verify_job(api, run_id, "Build 100 receipt-only protected rehearsal", REHEARSAL_STEPS)
    controls, = parents(repo, head)
    marker, digest = read_marker(repo, head, controls, REHEARSAL_MARKER)
    audit = verify_audit(api, marker, timestamp(run["created_at"], "rehearsal owner push"))
    raw = download_artifact(api, run_id, head, REHEARSAL, "novaos-build100-rehearsal-receipt", {"receipt.json"})
    receipt = parse(raw["receipt.json"])
    require(all(receipt.get(k) == v for k, v in {
        "stage": REHEARSAL_STAGE, "run_id": run_id, "marker_commit": head, "marker_sha256": digest,
        "controls_commit": controls, "controls_tree": commit_tree(repo, controls), "audit": audit,
    }.items()) and verify_upgrade(receipt, source=SOURCE, evidence=evidence) == REHEARSED_APK,
            "Receipt is not the accepted original-key rehearsal")


def production_intake(api, repo):
    head, controls, run = invocation(api, repo, PRODUCTION)
    marker, digest, audit = verify_production_marker(api, repo, head, controls, run)
    opening = opened_record(os.environ.get("NOVAOS_WHATS_UP_OPENING", ""),
                            os.environ.get("NOVAOS_WHATS_UP_OPENING_SHA256", ""))
    merge = marker["merge"]
    evidence = collect(api, repo, opening, verify_live=lambda api, opening: verify_merge(repo, api, merge, opening))
    verify_rehearsal(api, repo, evidence["artifacts"])
    require(invocation(api, repo, PRODUCTION)[:2] == (head, controls)
            and verify_production_marker(api, repo, head, controls, run) == (marker, digest, audit),
            "Owner, merge or audit changed during production verification")
    return {
        "stage": PRODUCTION, "decision": "production_inputs_verified", "signer_custody": "existing_repository_signer",
        "run_id": run["id"], "marker_commit": head, "marker_sha256": digest, "controls_commit": controls,
        "controls_tree": marker["controls_tree"], "build_source": merge, "audit": audit, "rehearsal": REHEARSAL,
        "evidence": evidence,
    }


def verify_production_receipt(receipt, *, source, evidence, head, marker_digest, controls, tree, run_id, audit):
    require(all(receipt.get(k) == v for k, v in {
        "stage": PRODUCTION, "run_id": run_id, "marker_commit": head, "marker_sha256": marker_digest,
        "controls_commit": controls, "controls_tree": tree, "audit": audit, "rehearsal": REHEARSAL,
    }.items()), "Production receipt differs from its owner authorization")
    return verify_upgrade(receipt, source=source, evidence=evidence)


def release_metadata(apk_hash):
    return {"package": PACKAGE, "versionName": "2.1.0", "versionCode": 100,
            "apkSha256": apk_hash, "certificateSha256": CERTIFICATE}


def verify_assets(folder, tools, apk_hash):
    require(parse((folder / METADATA).read_bytes()) == release_metadata(apk_hash)
            and (folder / CHECKSUM).read_text().strip() == f"{apk_hash}  {APK}"
            and (folder / "notes.md").read_text().strip(), "Updater manifest, checksum or release notes differ")
    require(inspect(folder / APK, tools, 100, "2.1.0") == apk_hash, "Assets differ from the tested production APK")
    subprocess.run([str(tools / "zipalign"), "-c", "-P", "16", "4", str(folder / APK)], check=True)


def stage_output(root, tools):
    intake = parse((root / "intake.json").read_bytes())
    receipt = parse((root / "receipt.json").read_bytes())
    apk_hash = verify_production_receipt(receipt, source=intake["build_source"], evidence=intake["evidence"]["artifacts"],
                                        head=intake["marker_commit"], marker_digest=intake["marker_sha256"],
                                        controls=intake["controls_commit"], tree=intake["controls_tree"],
                                        run_id=intake["run_id"], audit=intake["audit"])
    require(inspect(root / "candidate.apk", tools, 100, "2.1.0") == apk_hash,
            "Production artifact differs from the APK tested in the populated upgrade")
    out = root / "publication"
    out.mkdir(mode=0o700)
    shutil.copyfile(root / "candidate.apk", out / APK)
    shutil.copyfile(root / "receipt.json", out / "receipt.json")
    (out / CHECKSUM).write_text(f"{apk_hash}  {APK}\n")
    write_receipt(out / METADATA, release_metadata(apk_hash))
    (out / "notes.md").write_text("NovaOS 2.1.0 Build 100 brings the What's Up launcher experience.\n")
    verify_assets(out, tools, apk_hash)


def verify_publication_state(api, candidate, assets):
    expected = {name: "sha256:" + stable.digest(assets / name) for name in stable.ASSETS}
    tag_exists = stable.verify_tag(candidate, allow_missing=True)
    latest = api.get("releases/latest")
    release = stable.find_release(CANDIDATE_TAG)
    if latest["tag_name"] == CANDIDATE_TAG:
        require(tag_exists and release is not None and release["id"] == latest["id"]
                and latest["draft"] is False and latest["prerelease"] is False,
                "A different Build 100 release is already public")
        stable.check_remote_assets(latest, expected)
        baseline = api.get(f"releases/tags/{BASELINE_TAG}")
    else:
        baseline = latest
        if release is not None:
            require(tag_exists and release["draft"] is True and release["prerelease"] is False,
                    "Existing Build 100 release is not the verified draft")
            stable.check_remote_assets(release, expected, allow_partial=True)
    verify_baseline_release(baseline, api.get(f"git/ref/tags/{BASELINE_TAG}"))


def publish(api, repo, root, tools):
    head, production, publication_run = invocation(api, repo, PUBLICATION)
    request, _ = read_marker(repo, head, production, PUBLICATION_MARKER)
    expected = {"schema": 1, "stage": PUBLICATION, "production_commit": production}
    require(request == {**expected, **{key: request[key] for key in ("run", "artifact", "sha256")}}
            and positive_int(request["run"]) and positive_int(request["artifact"]) and is_sha(request["sha256"], 64),
            "Publication must bind one exact production run and archive")
    run_id = request["run"]
    production_run = run_record(api, run_id, production, WORKFLOW, WORKFLOW_ID, "completed")
    verify_job(api, run_id, PRODUCTION_JOB, PRODUCTION_STEPS)
    controls, = parents(repo, production)
    marker, marker_digest, audit = verify_production_marker(api, repo, production, controls, production_run)
    merge = marker["merge"]
    data = download_artifact(api, run_id, production, request, PRODUCTION_ARTIFACT, {*ASSET_NAMES, "receipt.json"})
    receipt = parse(data["receipt.json"])
    apk_hash = receipt["candidate_sha256"]
    require(is_sha(apk_hash, 64), "Missing signed APK digest in the exact production receipt")
    assets = root / "assets"
    assets.mkdir(mode=0o700)
    for name in ASSET_NAMES:
        (assets / name).write_bytes(data[name])
    verify_assets(assets, tools, apk_hash)
    candidate = {"tag": CANDIDATE_TAG, "version_code": 100, "baseline_code": 99,
                 "baseline_sha256": BASELINE_SHA256, "source": merge, "apk_sha256": apk_hash}
    opening = opened_record(os.environ.get("NOVAOS_WHATS_UP_OPENING", ""),
                            os.environ.get("NOVAOS_WHATS_UP_OPENING_SHA256", ""))
    evidence = collect(api, repo, opening, verify_live=lambda api, opening: verify_merge(repo, api, merge, opening),
                       verify_release=lambda api: verify_publication_state(api, candidate, assets))
    verify_rehearsal(api, repo, evidence["artifacts"])
    verify_production_receipt(receipt, source=merge, evidence=evidence["artifacts"], head=production,
                              marker_digest=marker_digest, controls=controls, tree=marker["controls_tree"],
                              run_id=run_id, audit=audit)

    def guard():
        require(invocation(api, repo, PUBLICATION)[:2] == (head, production)
                and run_record(api, run_id, production, WORKFLOW, WORKFLOW_ID, "completed") == production_run,
                "Publication or its pinned production run changed")
        require(verify_production_marker(api, repo, production, controls, production_run) == (marker, marker_digest, audit)
                and timestamp(production_run["updated_at"], "production completed")
                < timestamp(publication_run["created_at"], "publication authorized"), "Production receipt or approval changed")
        verify_publication_state(api, candidate, assets)

    guard()
    stable.ensure_tag(candidate)
    print(stable.publish(candidate, assets, before_promote=guard))
    write_receipt(root / "candidate.json", candidate)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("authorize", "recheck", "stage", "publish"))
    parser.add_argument("root", type=Path)
    args = parser.parse_args()
    try:
        tools = Path(os.environ["ANDROID_HOME"]) / "build-tools" / "36.0.0" if args.operation in ("stage", "publish") else None
        if args.operation == "stage":
            stage_output(args.root, tools)
            return
        api = GitHub(os.environ.get("GH_TOKEN", ""))
        if args.operation == "publish":
            publish(api, Path.cwd(), args.root, tools)
        else:
            intake = production_intake(api, Path.cwd())
            path = args.root / "intake.json"
            if args.operation == "authorize":
                write_receipt(path, intake)
            else:
                prior = parse(path.read_bytes())
                intake["evidence"].pop("verified_through_utc")
                prior["evidence"].pop("verified_through_utc")
                require(prior == intake, "At-use production inputs changed")
    except (OSError, KeyError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
        parser.exit(1, f"Build 100 release gate failed: {error}\n")


if __name__ == "__main__":
    main()
