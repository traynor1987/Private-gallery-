"""Read-only staging verification. No approvals, signer or publication permissions."""
from hashlib import sha256
import os
from pathlib import Path

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_intake import git, require
from novaos_build104_admission import (
    BASELINE_SOURCE, BRANCH, MARKERS, POLICY_PATH, TEMPLATE_PATH, WORKFLOW, baseline_state, bindings,
    protected_controls, read_policy, require_unused_tag, verify_product,
)
from novaos_build104_recover_publication import RECOVERY_MARKER, RECOVERY_WORKFLOW
from novaos_build104_signing_inputs import unsigned_build_file
from novaos_build104_upgrade import fixture_sources

PREVIOUS = "70d1bff67d1d42d0e2f6f9b25d9676b2b90a2c25"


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
