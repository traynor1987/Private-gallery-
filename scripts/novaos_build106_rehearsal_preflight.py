"""Credential-free staging preflight; never authorizes signing or owner marker."""
import os
from pathlib import Path
from collect_novaos_whats_up_pr_first import GitHub, ref
from novaos_build100_intake import commit_tree, git, require
from novaos_build104_admission import protected_controls, same_repository
from novaos_build104_receipts import parse
from novaos_build106_rehearsal_evidence import authenticate
from novaos_build106_release_assets import baseline_state, require_unused_tag
from prepare_novaos_build106_rehearsal_fixture import BASELINE, BASELINE_TREE, CANDIDATE, CANDIDATE_TREE, fixture_sources

def main():
    repo = Path.cwd()
    api = GitHub(os.environ["GH_TOKEN"])
    current = "ab807d995da7c103da8888eddfd8be325260b5e5"
    policy_source = "ff999c99697984b8719709bbce88a164c74daaaa"
    policy = parse(git(repo,"show",f"{policy_source}:docs/novaos2/release-controls/build104-active-policy.json"))
    require(git(repo, "show", f"{current}:docs/novaos2/release-controls/build104-active-policy.json") ==
            git(repo, "show", f"{policy_source}:docs/novaos2/release-controls/build104-active-policy.json"),
            "Live policy changed")
    protected_controls(api,policy,current)
    authenticate(api)
    baseline_state(api)
    require_unused_tag(api)
    require(commit_tree(repo, BASELINE) == BASELINE_TREE and commit_tree(repo, CANDIDATE) == CANDIDATE_TREE,
            "Wrong product or baseline")
    pr=api.get("pulls/131")
    require(pr["id"] == 5914413349 and pr["state"] == "open" and pr["merged"] is False and
            all(same_repository(pr[k]["repo"]) for k in ("base","head")) and
            pr["head"]["sha"] == CANDIDATE and pr["head"]["ref"] == "release-candidate/novaos-build106" and
            pr["base"]["sha"] == BASELINE and pr["base"]["ref"] == "main",
            "Product PR moved")
    ref(api,"main",BASELINE)
    ref(api,"release-candidate/novaos-build106",CANDIDATE)
    files=fixture_sources(repo)
    root=Path(os.environ["RUNNER_TEMP"])/"novaos106-fixture-preflight"
    require(root.is_dir() and not root.is_symlink() and git(root,"rev-parse","HEAD").decode().strip()==BASELINE
            and not git(root,"status","--porcelain","--untracked-files=all"),"Expected pristine disposable baseline checkout")
    for path,data in files.items():
        dest=root/path
        dest.parent.mkdir(parents=True,exist_ok=True)
        dest.write_bytes(data)
    print("Security evidence and frozen product authenticated; baseline-only unsigned fixture prepared. No owner authority.")

if __name__ == "__main__":
    main()
