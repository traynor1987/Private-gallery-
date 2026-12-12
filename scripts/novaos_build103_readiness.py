"""Read-only staging verification. No approvals, signer or publication permissions."""
from hashlib import sha256
import os
from pathlib import Path

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_intake import git, require
from novaos_build103_admission import (
    BASELINE_SOURCE, BRANCH, MARKERS, POLICY_PATH, TEMPLATE_PATH, WORKFLOW, baseline_state, bindings,
    protected_controls, read_policy, require_unused_tag, verify_product,
)
from novaos_build103_recover_publication import RECOVERY_MARKER, RECOVERY_WORKFLOW
from novaos_build103_signing_inputs import unsigned_build_file
from novaos_build103_upgrade import fixture_sources

PREVIOUS = "3db325f4b71187fa3e3e7bebc3d8ad72365c4440"


def review(api, repo, head):
    require(git(repo, "rev-list", "--parents", "-n", "1", head).decode().split() == [head, PREVIOUS],
            "Review target must be the direct successor of the original controls")
    for path in [*MARKERS.values(), RECOVERY_MARKER]:
        require(not git(repo, "ls-tree", head, "--", path), "Review must not contain approval")
    policy, digest = read_policy(repo, head)
    protected_controls(api, policy, PREVIOUS)
    intent = bindings(api, repo, head)
    verify_product(api, repo, intent, BASELINE_SOURCE)
    baseline_state(api)
    require_unused_tag(api)
    fixture_sources(repo)
    unsigned_build_file(git(repo, "show", f"{intent['source']}:app/build.gradle.kts"))
    protected_controls(api, policy, PREVIOUS)
    return {**intent, "activation_policy_sha256": digest, "main_base": BASELINE_SOURCE,
            "verified_live_controls": PREVIOUS, "decision": "STAGING_CHECKS_PASSED"}


if __name__ == "__main__":
    print(canonical(review(GitHub(os.environ["GH_TOKEN"]), Path.cwd(), os.environ["GITHUB_SHA"])))
