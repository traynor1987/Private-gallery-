"""Offline PR-first binding checks. Inputs still require a trusted collector."""
from hashlib import sha256
import json

from novaos_build100_admission import API, check_ci_chronology, same_repository, timestamp
from novaos_build100_evidence import (
    ArtifactPin, positive_int, precise_step_output, timestamp_interval, unique_receipt_object,
    verify_upload_log,
)
from novaos_build100_intake import changed_paths, commit_tree, is_sha, require, tree_entries
from novaos_build100_whats_up import parents

PRODUCT_BASE = "4e42f19377dc78099bfb9d4e9e28cbe29cae14bd"
BASE = "af6be6b97cefc2d4389f7be0cb6b965d1b18e32a"
BASE_TREE = "bb84fc9756803c45437700da502455b54fe50846"
BASE_HEAD = "6ebf4ae8ef35137c713355fd2c979933feb9c0a1"
V2_BASE = "ffa89f4405dcb7d78bbf5b14d6c7b40e950ce43b"
V2_BASE_TREE = "f20238fa918c9e0eb348a02f0f6e14a24d1dfae7"
V2_BASE_HEAD = "9aa761a00e5db08481ac42bddb3d1bbe6d932253"
V3_BASE = "32fb97aab3ed7adae66ee254c730228741feec39"
V3_BASE_TREE = "b7b980e83fb53e353a4b11e9c6e7fb3c77558453"
V3_BASE_HEAD = "cdfc2006e2b11d16b33ca22efd1ed99ca3a3b337"
V4_BASE = "41433205a5fd3650cdfda5f5876ad53b71e22601"
V4_BASE_TREE = "8679886518b85e87966cdbae36cfb843487defd8"
V4_BASE_HEAD = "fc5265a59f76c5e408ffd8c4895afad3a35843a7"
V5_BASE = "91a73fc0fad3087facdb4f48be56a4343de7e5c2"
V5_BASE_TREE = "725bb859724851a50f037a5f3f6fb8384c1741eb"
V5_BASE_HEAD = "28a41396abed90115911085478c230776b8d7e68"
V6_BASE = "6b87908ab2afdf94e3e34464cefd6740689ca984"
V6_BASE_TREE = "335e8b0cee09f34877ccd877de1687ded155a528"
V6_BASE_HEAD = "88aca060a6c3969a536812078ff072d370d4b079"
V7_BASE = "4eb9914fd33d0d9d8e8e13d177bc8cd3d1380b49"
V7_BASE_TREE = "629c09fed84e921b6e8a714291de2933ffd953a4"
V7_BASE_HEAD = "8418309157e256bbaef5cae0f0edb3842a1e30bc"
V8_BASE = "9551395476b7106e91754bbb8fca63162e435f88"
V8_BASE_TREE = "3079ced6bbbfdb6131f86e9caac6bdf2cde8e9f0"
V8_BASE_HEAD = "13e9fe81ce56f79362f410dc5e01d5d9925db5e7"
V9_BASE = "21c501399a88d9058e57e9cba3c554d8332991b4"
V9_BASE_TREE = "a3d49b08ffa17c98f0cb5e814c1501bca7a5af6e"
V9_BASE_HEAD = "5d924ee101936e3b4b0bc0c2248fc4937a9c75e6"
V10_BASE = "7eb961cc21f7ef106c6fc0203e88651e99aa0376"
V10_BASE_TREE = "5160e6752cbd3bc3382c657d77131390888ee498"
V10_BASE_HEAD = "204fe6573417109c3a679c85b2f8e248356db205"
FIXTURE_BASE = "c8cea93bf1aaff44fc4a4bfca2737a6ea39dd1d1"
FIXTURE_TREE = "c574665a632a1734593fad2975040f4fe0dc3169"
FIXTURE_HEAD = "02481d3f5d9060d1f6507e70c1a7a0c86ed8a15d"
FIXTURE_PATH = "app/src/androidTest/java/uk/co/traynor/privategallery/core/evidence/EvidenceOwnedRoute179Test.kt"
FIXTURE_ENTRY = "100644 blob 3e7680f1c40d1fe227f0b78fc8bbc6b42eecb560"
LAUNCHER_TEST = "app/src/androidTest/java/uk/co/traynor/privategallery/launcher/WhatsUpLauncherTest.kt"
LAUNCHER_TEST_ENTRY = "100644 blob e6790f75413a766fbc1aa2f51c0354b8f1ad1cfc"
RETIRED_CANDIDATES = {
    "832039cf5ad200bb5a855f3b59154bca0a533f91",
    "966bc9d1ddb21b22b517b080029036751668de4e",
    "5b25b8e2099381987a243e927b2acdc3d17b8920",
    "8592332bc05b2851c112325712e90e92f32d685c",
    "77b15036f8accdf1059f39c5ea9cc19e4a1021f3",
    "5040c54b0a884e500c334ba77ba5617e3988019e",
    "37ad86723922369f232a9563d1ad99b7b67c3c1a",
    "7450dd0c4f20fa658fdbc0e34cde73dad8dabd63",
    "26b45bb7b37c56d6e4672a30e11ec1b2116f8383",
    "da80a4f037d30d0d93c7e2008cc3883afd05af0c",
    "dda07dbcc76c5db1571c6a285b72d8b9f3bed9c7",
    "d7c8957b5033c29c3c1ebd3f7df30658b4d850a7",
}
RETIRED_RUNS = {
    47819734677, 47819734722, 47832634635, 47832634134, 47847958235, 47847958189,
    47880623185, 47880623125, 47913055681, 47913055709,
    47953459281, 47953459368, 47985205297, 48026030170,
    48048315769, 48048315887,
    48061428993, 48061429116,
    48134115878, 48134115871,
    48145252235, 48145252340,
    48160315251, 48160315226, 48316152139, 48319157349,
}
ENGINEERING = "781dbb2eeb74add3e3636cad6afe56067864dc03"
ENGINEERING_TREE = "a008a23f80be61c09eddf6e5d2584b753625b350"
PR_BRANCH = "review/novaos100-whats-up-production-v11"
CI_BRANCH = "review/novaos100-whats-up-pr-first-checks-v11"
CI_REF = "refs/heads/" + CI_BRANCH
REPO_ID = 1374324372
FOCUSED_PATH = ".github/workflows/novaos100-whats-up-focused.yml"
FULL_PATH = ".github/workflows/novaos100-whats-up-full.yml"
PREREQUISITE = "Exact-source What’s Up focused prerequisite"
PREREQUISITE_STEP = "Require the exact focused Android 17 run"
REPRODUCE = "final_four / reproduce"
COMPARE = "focused_regressions / API 37 candidate-prepared"
FULL = "Full Android 17 security"
DEBUG = "Populated Build 99 to 100 debug upgrade"
WORKFLOWS = {FOCUSED_PATH: 444094952, FULL_PATH: 444094956}
INVENTORY = {FOCUSED_PATH: {"verify"}, FULL_PATH: {PREREQUISITE, REPRODUCE, COMPARE, FULL, DEBUG}}
UPLOAD = "Run actions/upload-artifact@v4"
COMPOSE_SEED_ARTIFACT = "novaos100-v5-compose-seed"
COMPOSE_SEED_UPLOAD = "Upload verified same-run Compose plugin seed"
SUPPLEMENTAL_FULL_ARTIFACTS = {"build99-final-four-verified", "build99-comparison-candidate-prepared",
                               COMPOSE_SEED_ARTIFACT}
ARTIFACTS = {
    "focused": (FOCUSED_PATH, "verify", UPLOAD, "novaos100-whats-up-focused-evidence"),
    "full": (FULL_PATH, FULL, "Upload What’s Up full security evidence", "novaos100-whats-up-full-evidence"),
    "debug": (FULL_PATH, DEBUG, UPLOAD, "novaos100-whats-up-debug-upgrade-evidence"),
}


def after(earlier, later, label):
    """Require non-overlapping UTC precision intervals."""
    _, ceiling = timestamp_interval(earlier, label)
    floor, _ = timestamp_interval(later, label)
    require(ceiling <= floor, f"Unproved chronological order: {label}")


def verify_source(repo, *, controls, merge, controls_tree, controls_paths, source, tree):
    """Require independently pinned controls and preserve the exact product overlay."""
    require(all(is_sha(value) for value in (controls, merge, controls_tree, source, tree)),
            "Missing frozen source or controls pins")
    require(commit_tree(repo, BASE) == commit_tree(repo, BASE_HEAD) == BASE_TREE
            and parents(repo, BASE) == [PRODUCT_BASE, BASE_HEAD]
            and parents(repo, BASE_HEAD) == [PRODUCT_BASE],
            "The accepted PR #95 anchor differs from the independently reviewed controls")
    require(commit_tree(repo, V2_BASE) == commit_tree(repo, V2_BASE_HEAD) == V2_BASE_TREE
            and parents(repo, V2_BASE) == [BASE, V2_BASE_HEAD]
            and parents(repo, V2_BASE_HEAD) == [BASE],
            "The accepted PR #97 anchor differs from the independently reviewed controls")
    require(commit_tree(repo, V3_BASE) == commit_tree(repo, V3_BASE_HEAD) == V3_BASE_TREE
            and parents(repo, V3_BASE) == [V2_BASE, V3_BASE_HEAD]
            and parents(repo, V3_BASE_HEAD) == [V2_BASE],
            "The accepted PR #99 anchor differs from the independently reviewed controls")
    require(commit_tree(repo, V4_BASE) == commit_tree(repo, V4_BASE_HEAD) == V4_BASE_TREE
            and parents(repo, V4_BASE) == [V3_BASE, V4_BASE_HEAD]
            and parents(repo, V4_BASE_HEAD) == [V3_BASE],
            "The accepted PR #101 anchor differs from the independently reviewed controls")
    require(commit_tree(repo, V5_BASE) == commit_tree(repo, V5_BASE_HEAD) == V5_BASE_TREE
            and parents(repo, V5_BASE) == [V4_BASE, V5_BASE_HEAD]
            and parents(repo, V5_BASE_HEAD) == [V4_BASE],
            "The accepted PR #103 anchor differs from the independently reviewed controls")
    require(commit_tree(repo, V6_BASE) == commit_tree(repo, V6_BASE_HEAD) == V6_BASE_TREE
            and parents(repo, V6_BASE) == [V5_BASE, V6_BASE_HEAD]
            and parents(repo, V6_BASE_HEAD) == [V5_BASE],
            "The accepted PR #105 anchor differs from the independently reviewed controls")
    require(commit_tree(repo, V7_BASE) == commit_tree(repo, V7_BASE_HEAD) == V7_BASE_TREE
            and parents(repo, V7_BASE) == [V6_BASE, V7_BASE_HEAD]
            and parents(repo, V7_BASE_HEAD) == [V6_BASE],
            "The accepted PR #107 anchor differs from the independently reviewed controls")
    require(commit_tree(repo, V8_BASE) == commit_tree(repo, V8_BASE_HEAD) == V8_BASE_TREE
            and parents(repo, V8_BASE) == [V7_BASE, V8_BASE_HEAD]
            and parents(repo, V8_BASE_HEAD) == [V7_BASE],
            "The accepted PR #109 anchor differs from the independently reviewed controls")
    require(commit_tree(repo, V9_BASE) == commit_tree(repo, V9_BASE_HEAD) == V9_BASE_TREE
            and parents(repo, V9_BASE) == [V8_BASE, V9_BASE_HEAD]
            and parents(repo, V9_BASE_HEAD) == [V8_BASE],
            "The accepted PR #111 anchor differs from the independently reviewed controls")
    require(commit_tree(repo, V10_BASE) == commit_tree(repo, V10_BASE_HEAD) == V10_BASE_TREE
            and parents(repo, V10_BASE) == [V9_BASE, V10_BASE_HEAD]
            and parents(repo, V10_BASE_HEAD) == [V9_BASE],
            "The accepted PR #113 anchor differs from the independently reviewed controls")
    require(commit_tree(repo, FIXTURE_BASE) == commit_tree(repo, FIXTURE_HEAD) == FIXTURE_TREE
            and parents(repo, FIXTURE_BASE) == [V10_BASE, FIXTURE_HEAD]
            and parents(repo, FIXTURE_HEAD) == [V10_BASE_HEAD],
            "The accepted PR #115 fixture merge differs from the reviewed ancestry or tree")
    baseline = tree_entries(repo, FIXTURE_TREE)
    require(baseline.get(FIXTURE_PATH) == FIXTURE_ENTRY
            and changed_paths(tree_entries(repo, V10_BASE_TREE), baseline) == {FIXTURE_PATH},
            "The accepted PR #115 merge must contain only the reviewed fixture")
    require(source not in RETIRED_CANDIDATES | {ENGINEERING} and parents(repo, controls) == [FIXTURE_BASE]
            and parents(repo, merge) == [FIXTURE_BASE, controls] and parents(repo, source) == [merge],
            "Wrong controls or candidate ancestry")
    require(commit_tree(repo, controls) == commit_tree(repo, merge) == controls_tree
            and commit_tree(repo, source) == tree, "Wrong independently pinned source tree")
    change = tree_entries(repo, controls_tree)
    engineering = tree_entries(repo, ENGINEERING_TREE)
    candidate = tree_entries(repo, tree)
    product_base = tree_entries(repo, PRODUCT_BASE)
    product = changed_paths(product_base, engineering)
    require(all(baseline.get(path) == product_base.get(path) for path in product),
            "The accepted controls anchor altered previously reviewed product paths")
    require(controls_paths and not controls_paths & product
            and changed_paths(baseline, change) == controls_paths,
            "Controls delta differs from independent scope")
    require(LAUNCHER_TEST in product, "The launcher test must be part of the original reviewed overlay")
    expected = {path: engineering.get(path) for path in product}
    expected[LAUNCHER_TEST] = LAUNCHER_TEST_ENTRY
    require(changed_paths(change, candidate) == product
            and all(candidate.get(path) == entry for path, entry in expected.items()),
            "Candidate differs from reviewed product or launcher test bytes or modes")


def verify_pr(snapshot, *, number, identity, source, merge):
    require(positive_int(number) and positive_int(identity) and snapshot.get("number") == number
            and snapshot.get("id") == identity and snapshot.get("url") == f"{API}/pulls/{number}",
            "Wrong pinned production PR identity")
    require(snapshot.get("state") == "open" and snapshot.get("merged") is False
            and all(key in snapshot and snapshot[key] is None for key in ("closed_at", "merged_at", "merged_by")),
            "Production PR must be open and unmerged")
    for side, branch, sha in (("head", PR_BRANCH, source), ("base", "main", merge)):
        ref = snapshot.get(side, {})
        require(same_repository(ref.get("repo")) and ref.get("ref") == branch and ref.get("sha") == sha,
                f"Production PR has the wrong {side} repository, branch or SHA")
    return snapshot["created_at"]


def one_page(page, field, total):
    rows = page[field]
    require(type(page.get("total_count")) is int and page["total_count"] == total == len(rows),
            f"Incomplete or competing {field} inventory")
    return rows


def matches_workflow_path(actual, expected):
    return actual in (expected, f"{expected}@{CI_REF}")


def verify_run(run, path, source, tree):
    require(positive_int(run.get("id")) and run["id"] not in RETIRED_RUNS
            and run.get("workflow_id") == WORKFLOWS[path] and matches_workflow_path(run.get("path"), path)
            and type(run.get("run_attempt")) is int and run["run_attempt"] == 1
            and run.get("event") == "push" and run.get("head_branch") == CI_BRANCH
            and run.get("head_sha") == source and run.get("head_commit", {}).get("tree_id") == tree
            and all(same_repository(run.get(key)) for key in ("repository", "head_repository"))
            and run.get("status") == "completed" and run.get("conclusion") == "success",
            "Wrong or incomplete PR-first workflow execution")


def verify_jobs(run, page, path, source):
    names = INVENTORY[path]
    jobs = one_page(page, "jobs", len(names))
    require({job["name"] for job in jobs} == names
            and len({job["id"] for job in jobs}) == len(names), "Wrong effective job inventory")
    for job in jobs:
        require(positive_int(job.get("id")) and job.get("run_id") == run["id"]
                and type(job.get("run_attempt")) is int and job["run_attempt"] == 1
                and job.get("head_sha") == source and job.get("head_branch") == CI_BRANCH
                and job.get("status") == "completed" and job.get("conclusion") == "success",
                "Wrong job attempt, source or completion")
        after(run["created_at"], job["completed_at"], "run creation and job completion")
        require(timestamp(job["completed_at"], "job completion") <=
                timestamp(run["updated_at"], "run completion"), "Job outlives selected run")
    return {job["name"]: job for job in jobs}


def verify_artifact(lane, run, job, metadata, archive, log, approved):
    _, _, step, name = ARTIFACTS[lane]
    owner = metadata.get("workflow_run", {})
    digest = sha256(archive).hexdigest()
    pin = ArtifactPin(run["id"], 1, job["id"], metadata["id"], digest)
    require(pin == approved and positive_int(pin.artifact) and metadata.get("name") == name
            and metadata.get("expired") is False and metadata.get("digest") == "sha256:" + digest
            and metadata.get("size_in_bytes") == len(archive) and len(archive) > 0
            and owner.get("id") == run["id"] and owner.get("head_sha") == run["head_sha"]
            and owner.get("head_branch") == CI_BRANCH
            and all(owner.get(key) == REPO_ID for key in ("repository_id", "head_repository_id")),
            f"Swapped, expired or altered {lane} artifact, bytes or owning job")
    verify_upload_log(job, log, step, name, pin, len(archive))
    after(run["created_at"], metadata["created_at"], "run creation and artifact availability")
    after(metadata["created_at"], run["updated_at"], "artifact availability and run completion")
    return pin


def verify_prerequisite(jobs, log, source, tree, pin, focused_run, focused_artifact):
    _, lines = precise_step_output(jobs[PREREQUISITE], PREREQUISITE_STEP, log)
    prefix = "NOVAOS_FOCUSED_PREREQUISITE "
    receipts = [(span, message[len(prefix):]) for _, span, message in lines if message.startswith(prefix)]
    require(len(receipts) == 1, "Expected one logged What’s Up focused prerequisite")
    span, raw = receipts[0]
    wanted = dict(source=source, tree=tree, run=pin.run, attempt=pin.attempt, job=pin.job,
                  artifact=pin.artifact, digest="sha256:" + pin.sha256)
    require(raw == json.dumps(wanted, sort_keys=True, separators=(",", ":"))
            and json.loads(raw, object_pairs_hook=unique_receipt_object) == wanted,
            "Logged prerequisite does not identify the pinned focused archive")
    for predecessor in (focused_run["updated_at"], focused_artifact["created_at"]):
        _, end = timestamp_interval(predecessor, "focused evidence availability")
        require(end <= span[0], "Prerequisite predates focused completion or artifact availability")
    completion, _ = timestamp_interval(
        next(step["completed_at"] for step in jobs[PREREQUISITE]["steps"]
             if step["name"] == PREREQUISITE_STEP), "prerequisite step completion")
    require(span[1] <= completion, "Prerequisite emission overlaps its step completion")
    for upstream, downstream in ((PREREQUISITE, REPRODUCE), (PREREQUISITE, DEBUG),
                                 (REPRODUCE, COMPARE), (COMPARE, FULL)):
        after(jobs[upstream]["completed_at"], jobs[downstream]["started_at"], downstream)


def verify_packet(packet, *, source, tree, merge, pr_number, pr_id, approved, audit_completed):
    """Verify consistency after source verification and before raw runtime/authority checks."""
    initial, live = (packet[key] for key in ("opening_pr", "live_pr"))
    created = verify_pr(initial, number=pr_number, identity=pr_id, source=source, merge=merge)
    require(created == verify_pr(live, number=pr_number, identity=pr_id, source=source, merge=merge)
            and packet["ci_ref"] == {"ref": CI_REF, "sha": source}
            and packet["main_ref"] == {"ref": "refs/heads/main", "sha": merge},
            "Moved PR/refs or changed production PR creation time")
    after(created, packet["opening_observed_at"], "PR creation and observed opening")
    after(packet["opening_observed_at"], packet["captured_at"], "PR opening and final evidence capture")
    runs, jobs = {}, {}
    for path in (FOCUSED_PATH, FULL_PATH):
        lane = packet["workflows"][path]
        require(lane["registration"] == {"id": WORKFLOWS[path], "path": path, "state": "active"},
                "Moved registered workflow identity")
        run, = one_page(lane["runs"], "workflow_runs", 1)
        verify_run(run, path, source, tree)
        require(lane["attempt_one"] == run, "Attempt-one observation differs from run inventory")
        after(packet["opening_observed_at"], run["created_at"], "observed PR opening and CI creation")
        runs[path] = run
        jobs[path] = verify_jobs(run, lane["jobs"], path, source)
    require(len({run["id"] for run in runs.values()}) == len(WORKFLOWS)
            and len({job["id"] for lane in jobs.values() for job in lane.values()}) ==
            sum(map(len, INVENTORY.values())), "Duplicate cross-workflow run or job identity")
    pins = {}
    for label, (path, name, _, artifact) in ARTIFACTS.items():
        lane = packet["workflows"][path]
        rows = one_page(lane["artifacts"], "artifacts", 1 if path == FOCUSED_PATH else 2 + len(SUPPLEMENTAL_FULL_ARTIFACTS))
        expected_names = {artifact} if path == FOCUSED_PATH else SUPPLEMENTAL_FULL_ARTIFACTS | {
            ARTIFACTS[stage][3] for stage in ("full", "debug")
        }
        matched = [item for item in rows if item["name"] == artifact]
        require(len(matched) == 1 and len({item["id"] for item in rows}) == len(rows)
                and {item["name"] for item in rows} == expected_names,
                "Missing, duplicate or competing artifact in complete inventory")
        metadata = matched[0]
        supplied = packet["artifacts"][label]
        require(supplied["metadata"] == metadata, "Pinned artifact metadata is inconsistent")
        pins[label] = verify_artifact(label, runs[path], jobs[path][name], metadata,
                                      supplied["archive"], supplied["upload_log"], approved[label])
    verify_prerequisite(jobs[FULL_PATH], packet["prerequisite_log"], source, tree, pins["focused"],
                        runs[FOCUSED_PATH], packet["artifacts"]["focused"]["metadata"])
    # Reuse the existing terminal-run and post-inventory audit checks.
    class DebugEvidence:
        run = runs[FULL_PATH]
        job = jobs[FULL_PATH][DEBUG]

    ci = {"latest_focused": runs[FOCUSED_PATH], "latest_full": runs[FULL_PATH],
          "run_inventory": {"captured_at": packet["captured_at"]}}
    check_ci_chronology(ci, DebugEvidence, timestamp(created, "production PR"), audit_completed)
    after(packet["captured_at"], audit_completed.isoformat().replace("+00:00", "Z"),
          "CI inventory and later audit")
    return pins
