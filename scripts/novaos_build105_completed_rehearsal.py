"""Read the exact completed receipt-only rehearsal without granting production authority."""

import argparse
import os
from pathlib import Path

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import is_sha, require
from novaos_build105_rehearsal_admission import marker, rehearsal_authority
from novaos_build105_rehearsal_inputs import BUILD, BUILD_JOB, UPLOAD
from novaos_build105_rehearsal_receipt import verify_rehearsal_receipt
from novaos_build105_rehearsal_runtime import BRANCH, WORKFLOW

REHEARSAL_JOB = "Build 105 receipt-only populated rehearsal"
REHEARSAL_ARTIFACT = "novaos-build105-rehearsal-receipt"
REHEARSAL_UPLOAD = "Retain only the populated rehearsal receipt"
CLEANUP_JOB = "Remove disposable unsigned signing inputs"
CLEANUP_STEP = "Delete and verify removal of the temporary unsigned transfer"
REHEARSAL_STEPS = {
    "Authenticate the protected job and owner approval commit",
    "Authenticate and verify the exact unsigned preparation artifact",
    "Recheck the owner approval and exact unsigned inputs",
    "Sign with the original production certificate",
    "Verify both signed payloads match the prepared bytes and original certificate",
    "Exercise populated Build 104 to 105 update",
    REHEARSAL_UPLOAD,
    "Remove disposable key, APK and device files",
}


def verify_completed(api, repo, token, *, head, run_id, artifact_id, digest):
    from novaos_build104_receipts import artifact, latest_job, parse, verified_run

    require(is_sha(head) and positive_int(run_id) and positive_int(artifact_id) and is_sha(digest, 64),
            "Expected the reviewed owner commit, rehearsal run and exact archive identity")
    approval = marker(repo, head)
    run = verified_run(api, run_id, None, WORKFLOW, head, approval["owner_tree"], BRANCH, "push")
    authority = rehearsal_authority(api, repo, run, approval, token)
    build = latest_job(api, run, BUILD_JOB, {BUILD, UPLOAD, "Remove local unsigned signing inputs"})
    rehearsal = latest_job(api, run, REHEARSAL_JOB, REHEARSAL_STEPS)
    cleanup = latest_job(api, run, CLEANUP_JOB, {CLEANUP_STEP})
    require(all(job["run_attempt"] == 1 for job in (build, rehearsal, cleanup))
            and len({job["id"] for job in (build, rehearsal, cleanup)}) == 3,
            "Prepared inputs, protected rehearsal and transfer cleanup must all pass on the first attempt")
    pin = ArtifactPin(run_id, 1, rehearsal["id"], artifact_id, digest)
    evidence = artifact(api, run, rehearsal, pin, REHEARSAL_ARTIFACT, REHEARSAL_UPLOAD, {"receipt.json"},
                        256 << 10, exact_catalog=True)
    measured = verify_rehearsal_receipt(parse(evidence["receipt.json"]), authority)
    require(api.get(f"actions/runs/{run_id}") == run, "Rehearsal run changed during receipt verification")
    return {"run": run_id, "job": rehearsal["id"], "artifact": artifact_id, "archive_sha256": digest,
            "source": authority["source"], "tree": authority["tree"], "candidate_sha256": measured}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("repository", type=Path)
    parser.add_argument("--head", required=True)
    parser.add_argument("--run", type=int, required=True)
    parser.add_argument("--artifact", type=int, required=True)
    parser.add_argument("--sha256", required=True)
    args = parser.parse_args()
    token = os.environ["GH_TOKEN"]
    result = verify_completed(GitHub(token), args.repository.resolve(), token, head=args.head, run_id=args.run,
                              artifact_id=args.artifact, digest=args.sha256)
    print(canonical(result))


if __name__ == "__main__":
    main()
