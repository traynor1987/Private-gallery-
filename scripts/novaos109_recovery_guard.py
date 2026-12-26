"""One-time owner recovery controller: separate execution identity, frozen product/test checkout."""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

REPO = "traynor1987/Private-gallery-"
REPO_ID = 1374324372
OWNER = 16270479
BRANCH = "refs/heads/review/novaos109-shard2-recovery-v3"
WORKFLOW = ".github/workflows/novaos109-shard2-recovery.yml"
SOURCE = "f1f04ebbefd8f55f188da3b78431fcec9de6f2ce"
TREE = "d2ff9f65f8f7582ffcb923a69b3e3b9a9fa2c834"
ORIGIN = 51952860302
PLAN = "34dbd577ec01d3889893484cf8bcea84fb534d06ae58c5a876386b43369f9936"
APK = "cfdfd79b6407818da1991a9796812f78ea6b9f4b72be795b62a8a35d6049decb"
TEST = "2e4b208d2c37b3896ff9dfa1702356efec25dcd964dfff4173aba123abcfc80e"
TOOLCHAIN = "0c0daee69bcd3444f235c7e1fb564e9b8acdfe591112c7c74bc85c4404beef69"
OCR_MODEL = "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2"
OCR_BYTES = 4113088
FILES = {
    "scripts/ci_emulator_storage.py", "scripts/ci_onion_probe.py",
    "scripts/novaos_security_shard_evidence.py", "scripts/novaos_security_shard_runtime.py",
    "scripts/run_hidden_space_routes.sh", "scripts/run_novaos_security_connected.sh",
    "scripts/verify_novaos_fixture_context.sh", "scripts/verify_novaos_security_context.sh",
    "scripts/setup_hidden_vpn_fixture1762.sh", "scripts/cleanup_hidden_vpn_fixture1762.sh",
}
OVERLAYS = Path("scripts/novaos109_recovery_overlays")
STAGE = Path("app/build/security-inputs")
MODEL_CACHE = STAGE / "app/build/generated/evidence179Assets/tessdata/eng.traineddata"
ADMISSION = Path("app/build/novaos109-recovery-admission.json")


def require(ok, msg):
    if not ok:
        raise ValueError(msg)


def git(path, *args):
    return subprocess.check_output(["git", "-C", str(path), *args])


def digest(path):
    require(path.is_file() and not path.is_symlink(), f"Not a regular input: {path}")
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def identity(env, event):
    sha = env.get("GITHUB_SHA", "")
    require(re.fullmatch(r"[a-f0-9]{40}", sha) is not None
            and sha == env.get("GITHUB_WORKFLOW_SHA"), "Controller workflow/source mismatch")
    expected = {"GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted",
                "GITHUB_REPOSITORY": REPO, "GITHUB_REPOSITORY_ID": str(REPO_ID),
                "GITHUB_ACTOR_ID": str(OWNER), "GITHUB_EVENT_NAME": "push",
                "GITHUB_REF": BRANCH, "GITHUB_WORKFLOW_REF": f"{REPO}/{WORKFLOW}@{BRANCH}",
                "GITHUB_JOB": "shard", "GITHUB_RUN_ATTEMPT": "1", "NOVAOS_SECURITY_SHARD": "2",
                "NOVAOS99_ORIGIN_RECEIPTS": "true"}
    require(all(env.get(k) == v for k, v in expected.items()), "Wrong recovery execution identity")
    require(re.fullmatch(r"[1-9][0-9]*", env.get("GITHUB_RUN_ID", "")) is not None
            and int(env["GITHUB_RUN_ID"]) != ORIGIN, "Wrong recovery run")
    require(event.get("created") is True and event.get("deleted") is False
            and event.get("forced") is False and event.get("before") == "0"*40
            and event.get("after") == sha and event.get("ref") == BRANCH
            and event.get("sender", {}).get("id") == OWNER
            and event.get("repository", {}).get("id") == REPO_ID
            and event.get("repository", {}).get("full_name") == REPO, "Not a new authenticated owner recovery branch")
    return {"controller_sha": sha, "run_id": int(env["GITHUB_RUN_ID"]), "attempt": 1,
            "origin_run_id": ORIGIN, "decision": "SHARD_ONLY_NOT_CERTIFICATION"}


def manifest(controller):
    path = controller / OVERLAYS / "overlay-manifest.json"
    records = json.loads(path.read_text())
    require(set(records) == FILES, "Unexpected approved overlay inventory")
    for name, pins in records.items():
        require(set(pins) == {"original_sha256", "overlay_sha256"}
                and all(re.fullmatch(r"[a-f0-9]{64}", x) for x in pins.values()), "Invalid overlay pin")
        require(digest(controller / OVERLAYS / Path(name).name) == pins["overlay_sha256"],
                "Changed reviewed control overlay")
    return records


def paths(raw):
    return set(raw.decode().split("\0")[:-1]) if raw else set()


def validate_checkout(controller, frozen, env, event, *, applied):
    execution = identity(env, event)
    require(frozen == controller / "frozen" and not frozen.is_symlink(), "Wrong frozen checkout location")
    require(git(controller, "rev-parse", "HEAD").decode().strip() == execution["controller_sha"]
            and not git(controller, "diff", "HEAD", "--", "scripts", ".github", "docs")
            and not git(controller, "ls-files", "--others", "--exclude-standard", "-z", "--",
                        "scripts", ".github", "docs"),
            "Changed controller checkout")
    require(git(frozen, "rev-parse", "HEAD", "HEAD^{tree}").decode().splitlines() == [SOURCE, TREE],
            "Changed frozen source or tree")
    require(env.get("EVIDENCE179_MODEL_CACHE") == str(frozen / MODEL_CACHE),
            "Recovery OCR cache must point to the authenticated original model")
    records = manifest(controller)
    require(paths(git(frozen, "diff", "--name-only", "-z", "HEAD", "--")) == (FILES if applied else set())
            and not git(frozen, "ls-files", "--others", "--exclude-standard", "-z"),
            "Unexpected frozen checkout modification")
    for name, pins in records.items():
        require(digest(frozen / name) == pins["overlay_sha256" if applied else "original_sha256"],
                "Unexpected frozen control script bytes")
    return execution, records


def admit_inputs(frozen, execution):
    receipt = json.loads((frozen / ADMISSION).read_text())
    require(receipt["recovery"] == execution and receipt["origin_plan_sha256"] == PLAN
            and receipt["validated_original_shards"] == [1,3,4,5,6,7,8],
            "Recovery input admission identity mismatch")
    require((frozen / MODEL_CACHE).stat().st_size == OCR_BYTES
            and digest(frozen / MODEL_CACHE) == OCR_MODEL, "Changed authenticated OCR model")
    for path, expected in ((STAGE / "plan.json", PLAN),
                           (Path("app/build/outputs/apk/debug/app-debug.apk"), APK),
                           (Path("app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"), TEST),
                           (Path("app/build/full99/toolchain.json"), TOOLCHAIN)):
        require(digest(frozen / path) == expected, f"Changed recovered input: {path}")


def fixture_evidence_path(frozen):
    target = frozen / "app/build/hidden-vpn1762"
    require(target.resolve() == target, "Fixture evidence path is a symlink")
    return target


def main():
    require(len(sys.argv) == 2 and sys.argv[1] in {"apply", "pre-input", "check", "fixture-evidence"}, "Invalid recovery guard operation")
    controller = Path(os.environ["GITHUB_WORKSPACE"]).resolve()
    frozen = Path.cwd().resolve()
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    mode = sys.argv[1]
    execution, records = validate_checkout(controller, frozen, os.environ, event, applied=mode != "apply")
    if mode == "apply":
        for name in records:
            target = frozen / name
            require(target.resolve() == target, "Overlay target symlink")
            shutil.copyfile(controller / OVERLAYS / Path(name).name, target)
        validate_checkout(controller, frozen, os.environ, event, applied=True)
    elif mode in {"check", "fixture-evidence"}:
        admit_inputs(frozen, execution)
        if mode == "fixture-evidence":
            print(fixture_evidence_path(frozen))


if __name__ == "__main__":
    main()
