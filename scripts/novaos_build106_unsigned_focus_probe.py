"""One unsigned empty-emulator focus observation; never a migration receipt."""
import json
import os
from pathlib import Path

from novaos_build106_disposable_rehearsal import prepare_original_home_focus
from novaos_build106_offline import guest_report, require, witness
from novaos_build106_rehearsal_runtime import disposable_device, shell

BRANCH = "refs/heads/diagnostic/build106-unsigned-focus-v5"
WORKFLOW = ".github/workflows/novaos-build106-unsigned-focus.yml"


def context():
    expected = {"GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted",
                "GITHUB_REPOSITORY_ID": "1374324372", "GITHUB_REPOSITORY": "traynor1987/Private-gallery-",
                "GITHUB_REF": BRANCH, "GITHUB_EVENT_NAME": "push", "GITHUB_RUN_ATTEMPT": "1",
                "GITHUB_ACTOR_ID": "16270479", "GITHUB_ACTOR": "traynor1987",
                "GITHUB_TRIGGERING_ACTOR": "traynor1987", "GITHUB_JOB": "focus_probe"}
    require(all(os.environ.get(k) == v for k, v in expected.items()), "Unauthorized focus probe")
    require(os.environ.get("GITHUB_SHA") == os.environ.get("GITHUB_WORKFLOW_SHA")
            and os.environ.get("GITHUB_WORKFLOW_REF") == "traynor1987/Private-gallery-/" + WORKFLOW + "@" + BRANCH,
            "Focus probe must use exact pushed source")
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    require(event.get("created") is True and event.get("before") == "0" * 40
            and event.get("after") == os.environ["GITHUB_SHA"]
            and event.get("sender", {}).get("id") == 16270479, "Owner's initial branch creation required")
    require(not Path(".novaos-build106-rehearsal-approval").exists(), "Protected marker forbidden")
    require(not any(name in os.environ for name in
                    ("KEYSTORE_BASE64", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD", "PRODUCTION_UPGRADE"))
            and not any(name.startswith(("ORG_GRADLE_PROJECT_PRIVATE_GALLERY_", "PRIVATE_GALLERY_SIGNING_"))
                        for name in os.environ), "Signing context forbidden")


def run():
    context()
    witness()
    with disposable_device() as home:
        guest_report(shell)
        shell("svc", "power", "stayon", "true")
        print("UNSIGNED_FOCUS: original Home cold boot", flush=True)
        try:
            prepare_original_home_focus(home)
        finally:
            witness()
    witness()
    print("UNSIGNED_FOCUS: PASS; no APK built or installed, no signer, not a migration receipt.", flush=True)


if __name__ == "__main__":
    run()
