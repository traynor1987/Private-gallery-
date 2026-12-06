"""Check the local Git and evidence identities for a proposed Build 100 intake."""

import argparse
import json
import os
from pathlib import Path
import re
import subprocess


STABLE_MAIN = "bfca220de7e8cf1a17d0eec8bd8e8c54d630f925"
STABLE_TREE = "20060b4306cf7715706ae50b2a0cb427f5104b03"
ENGINEERING_HEAD = "07f04450cc50ae07a25a301b8f43f20020d3965e"
ENGINEERING_TREE = "3520c6f0b61aaa1033b6b6151954a05c3659b25c"
ENGINEERING_FORK = "d71feefd11e0d0472bb852b8b1541700c67df03c"

CI_SCOPE_PATH = "scripts/verify_novaos99_full_context.sh"
CONTROL_ADDITIONS = frozenset({
    ".github/workflows/novaos-build100-protected.yml",
    ".github/workflows/novaos-build100-publication.yml",
    "docs/novaos2/BUILD100_INTAKE.md",
    "scripts/novaos_build100_admission.py",
    "scripts/novaos_build100_baseline.py",
    "scripts/novaos_build100_chain.py",
    "scripts/novaos_build100_evidence.py",
    "scripts/novaos_build100_intake.py",
    "scripts/novaos_build100_manual_audit.py",
    "scripts/novaos_build100_runtime.py",
    "scripts/novaos_build100_upgrade_receipts.py",
    "scripts/tests/test_novaos_build100_admission.py",
    "scripts/tests/test_novaos_build100_baseline.py",
    "scripts/tests/test_novaos_build100_chain.py",
    "scripts/tests/test_novaos_build100_evidence.py",
    "scripts/tests/test_novaos_build100_intake.py",
    "scripts/tests/test_novaos_build100_runtime.py",
    "scripts/tests/test_novaos_build100_upgrade_receipts.py",
    "scripts/tests/test_novaos_build100_workflows.py",
})
CONTROL_PATHS = CONTROL_ADDITIONS | {CI_SCOPE_PATH}
HISTORICAL_RELEASE_RECORDS = frozenset({
    ".novaos-build99-production-authorization",
    ".novaos-publish-authorization",
    ".novaos-stable-candidate.json",
})
ENGINEERING_EVIDENCE_IDS = {
    "run": {47558628140, 47558628288, 47577725475},
    "job": {145794517861, 145798883620, 145858484821, 145858485706, 145854808050, 145854808113},
    "artifact": {15948903116, 15950003362, 15962970839, 15957810391, 15957656096},
    "sha256": {
        "7fbe5a56bfb0a509a6f78f7fa20c2584d057c229845946f2dce54aec89740581",
        "3934d09a1e521afb401b21198d253899d53c02a1626a3fb5ac83ddf08c80507c",
        "8a37bcd6f44722b77fa080254547233e76b5fa742cb707817c21568eb31d9a78",
        "08d0f4d7879f590291eeb3e0ec89775a6a0f34e56afe52750e0e32fbf10ec26f",
        "776f73f7354688938f58f405a72dee58ddc97c47b746c0408de44c18d7c5c63e",
    },
}
LANES = ("focused", "full", "debug")
SOURCE_FIELDS = frozenset({"control_head", "control_tree", "control_parent", "candidate", "candidate_tree"})


def require(condition, message):
    if not condition:
        raise ValueError(message)


def is_sha(value, length=40):
    return isinstance(value, str) and re.fullmatch(f"[0-9a-f]{{{length}}}", value) is not None


def git(repo, *args):
    env = os.environ.copy()
    for name in ("GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE", "GIT_COMMON_DIR"):
        env.pop(name, None)
    env["GIT_GRAFT_FILE"] = os.devnull
    env["GIT_SHALLOW_FILE"] = os.devnull
    env["GIT_NO_LAZY_FETCH"] = "1"
    env["GIT_ALLOW_PROTOCOL"] = ""
    env["GIT_TERMINAL_PROMPT"] = "0"
    result = subprocess.run(
        ["git", "--no-replace-objects", "-c", "core.commitGraph=false", "-C", str(repo), *args],
        capture_output=True, check=False, env=env,
    )
    require(result.returncode == 0, f"Local Git {args[0]} failed: {result.stderr.decode(errors='replace').strip()}")
    return result.stdout


def commit_tree(repo, commit):
    require(is_sha(commit), "Expected a full Git commit SHA")
    resolved = git(repo, "rev-parse", "--verify", f"{commit}^{{commit}}").decode().strip()
    require(resolved == commit, f"Expected a commit object at {commit}")
    return git(repo, "rev-parse", "--verify", f"{commit}^{{tree}}").decode().strip()


def merge_base(repo, left, right):
    bases = git(repo, "merge-base", "--all", left, right).decode().splitlines()
    require(len(bases) == 1, "Build 100 intake requires a unique common Git ancestor")
    return bases[0]


def tree_entries(repo, tree):
    entries = {}
    for entry in git(repo, "ls-tree", "-r", "-z", tree).split(b"\0"):
        if entry:
            identity, path = entry.split(b"\t", 1)
            entries[path.decode()] = identity.decode()
    return entries


def changed_paths(left, right):
    return {path for path in left.keys() | right.keys() if left.get(path) != right.get(path)}


def verify_evidence_identities(evidence, candidate, candidate_tree):
    require(isinstance(evidence, dict) and set(evidence) == set(LANES),
            "Intake requires fresh focused, full security and populated debug upgrade identities")
    for lane in LANES:
        receipt = evidence[lane]
        require(isinstance(receipt, dict)
                and set(receipt) == {"source", "tree", "run", "attempt", "job", "artifact", "sha256"},
                f"{lane} evidence must identify an exact run, attempt, job and archive")
        require(receipt["source"] == candidate and receipt["tree"] == candidate_tree,
                f"{lane} evidence must bind the exact intake source and tree")
        require(all(type(receipt[key]) is int and receipt[key] > 0 for key in ("run", "attempt", "job", "artifact"))
                and is_sha(receipt["sha256"], 64), f"Invalid {lane} evidence identity")
        require(all(receipt[key] not in known for key, known in ENGINEERING_EVIDENCE_IDS.items()),
                f"{lane} evidence reuses an engineering-only run, job, archive or archive digest")
    require(evidence["focused"]["run"] not in {evidence["full"]["run"], evidence["debug"]["run"]}
            and all(len({evidence[lane][key] for lane in LANES}) == len(LANES)
                    for key in ("job", "artifact", "sha256")),
            "Intake requires distinct focused and full workflow runs and distinct lane jobs and archives")
    require(evidence["debug"]["run"] == evidence["full"]["run"]
            and evidence["debug"]["attempt"] <= evidence["full"]["attempt"],
            "Debug upgrade must belong to the full workflow at or before its successful attempt")


def plan_intake_source(repo, manifest):
    """Check pinned Git history and exact trees for a pre-CI source freeze."""
    require(isinstance(manifest, dict) and set(manifest) == SOURCE_FIELDS,
            "Unexpected source-only intake manifest fields")
    control_head = manifest["control_head"]
    control_tree = manifest["control_tree"]
    control_parent = manifest["control_parent"]
    candidate = manifest["candidate"]
    candidate_tree = manifest["candidate_tree"]

    require(commit_tree(repo, STABLE_MAIN) == STABLE_TREE, "Published Build 99 main anchor tree differs")
    require(commit_tree(repo, ENGINEERING_HEAD) == ENGINEERING_TREE, "Tested Wave B engineering tree differs")
    require(merge_base(repo, STABLE_MAIN, ENGINEERING_HEAD) == ENGINEERING_FORK,
            "Published main and Wave B engineering history diverge from the pinned fork")
    require(commit_tree(repo, control_head) == control_tree, "Reviewed control head has a different tree")
    require(commit_tree(repo, control_parent) == control_tree, "Control-only main parent has a different tree")
    parents = git(repo, "rev-list", "--parents", "-n", "1", control_parent).decode().split()
    require(parents == [control_parent, STABLE_MAIN, control_head],
            "Control-only main parent must be a normal merge of the reviewed head onto published Build 99 main")
    require(merge_base(repo, STABLE_MAIN, control_head) == STABLE_MAIN,
            "The reviewed control head must descend from published Build 99 main")

    stable_entries = tree_entries(repo, STABLE_TREE)
    control_entries = tree_entries(repo, control_tree)
    require(changed_paths(stable_entries, control_entries) == CONTROL_PATHS
            and all(path not in stable_entries and control_entries.get(path, "").startswith("100644 blob ")
                    for path in CONTROL_ADDITIONS)
            and stable_entries.get(CI_SCOPE_PATH, "").startswith("100644 blob ")
            and control_entries.get(CI_SCOPE_PATH, "").startswith("100644 blob "),
            "The reviewed control head must add the designated regular control files and modify only the exact CI scope guard")

    require(commit_tree(repo, candidate) == candidate_tree, "Proposed intake candidate has a different tree")
    require(candidate != ENGINEERING_HEAD and merge_base(repo, ENGINEERING_HEAD, candidate) == ENGINEERING_HEAD,
            "Intake candidate must descend from the exact tested Wave B engineering head")
    common = merge_base(repo, control_parent, candidate)
    require(commit_tree(repo, common) == control_tree and merge_base(repo, control_head, common) == control_head,
            "Intake candidate must share the exact reviewed controls and tree with the control-only main parent")

    fork_entries = tree_entries(repo, commit_tree(repo, ENGINEERING_FORK))
    engineering_entries = tree_entries(repo, ENGINEERING_TREE)
    require(changed_paths(fork_entries, stable_entries) == HISTORICAL_RELEASE_RECORDS
            and all(engineering_entries.get(path) == fork_entries.get(path) for path in HISTORICAL_RELEASE_RECORDS),
            "Historical stable release records differ from the pinned Build 99 history")
    candidate_entries = tree_entries(repo, candidate_tree)
    carried_paths = CONTROL_PATHS | HISTORICAL_RELEASE_RECORDS
    require(changed_paths(engineering_entries, candidate_entries) == carried_paths
            and all(candidate_entries.get(path) == control_entries.get(path) for path in carried_paths),
            "Intake candidate must preserve the full engineering tree and the exact reviewed and historical files")

    return {
        "decision": "local_intake_source_plan_only",
        "stable_main": STABLE_MAIN,
        "engineering_head": ENGINEERING_HEAD,
        "engineering_tree": ENGINEERING_TREE,
        "control_head": control_head,
        "control_tree": control_tree,
        "control_parent": control_parent,
        "common_control_base": common,
        "candidate": candidate,
        "candidate_tree": candidate_tree,
        "control_paths": sorted(CONTROL_PATHS),
        "historical_release_records": sorted(HISTORICAL_RELEASE_RECORDS),
    }


def plan_ci_source(repo, candidate):
    """Check the exact CI checkout against the trusted Actions checkout's main ref."""
    control_parent = git(repo, "rev-parse", "--verify", "refs/remotes/origin/main^{commit}").decode().strip()
    control_head = git(repo, "rev-parse", "--verify", f"{control_parent}^2").decode().strip()
    return plan_intake_source(repo, {
        "control_head": control_head,
        "control_tree": commit_tree(repo, control_head),
        "control_parent": control_parent,
        "candidate": candidate,
        "candidate_tree": commit_tree(repo, candidate),
    })


def plan_intake(repo, manifest):
    """Validate pinned history and evidence identifiers without granting release authority."""
    require(isinstance(manifest, dict) and set(manifest) == SOURCE_FIELDS | {"evidence"},
            "Unexpected intake manifest fields")
    plan = plan_intake_source(repo, {name: manifest[name] for name in SOURCE_FIELDS})
    evidence = manifest["evidence"]
    verify_evidence_identities(evidence, plan["candidate"], plan["candidate_tree"])
    return {**plan, "decision": "local_intake_plan_only", "evidence_identities": evidence}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("manifest", type=Path, nargs="?")
    source.add_argument("--ci-source", metavar="GITHUB_SHA", help="Check a frozen Actions checkout against origin/main")
    parser.add_argument("--repository", type=Path, default=Path.cwd())
    parser.add_argument("--source-only", action="store_true", help="Check the Git source freeze before CI")
    args = parser.parse_args()
    try:
        if args.ci_source is not None:
            require(not args.source_only, "--source-only requires a manifest")
            plan = plan_ci_source(args.repository, args.ci_source)
        else:
            manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
            planner = plan_intake_source if args.source_only else plan_intake
            plan = planner(args.repository, manifest)
    except (ValueError, OSError) as error:
        parser.error(str(error))
    print(json.dumps(plan, indent=2))


if __name__ == "__main__":
    main()
