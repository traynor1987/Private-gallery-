"""Read-only admission of the exact Build 107 certification into release preparation.

No merge, signing, publishing, credential access, or release authorization.
"""
from hashlib import sha256
from io import BytesIO
import json
import os
from pathlib import Path
from zipfile import ZipFile

import collect_novaos_security_shards as collector
from collect_novaos_whats_up_pr_first import GitHub
from novaos_build100_admission import same_repository
from novaos_build100_evidence import unique_receipt_object
from novaos_release_dispatch import owner
from verify_novaos99_full_evidence import require

PRODUCT = "d1833589e5601be50ca503d6ca79424d26bfd96c"
TREE = "79eff505cc205ab8d2f2ea688327dd6e2a60c364"
BASELINE = "c043f704f42d86ba4993eef914b2c333ad1533ac"
BRANCH = "release-candidate/novaos-build107"
PR = 134
RUN = 51425159941
JOB = 158921377336
ARTIFACT = 17702573678
ARCHIVE_SHA = "6b2dfc4f06449882392aac0d9284f4b5945353a97f5e50c56ded85cf5e9c120b"
RECEIPT_SHA = "b8d75792adcfe0c4982aaca7578d5af527aa06c07b53f32fce9b124107334728"
RECOVERY = "bdba2c30e2d234a349bc82301305f3962281764d"
RECOVERY_TREE = "46bff356a013ec324916b83044a91f62781ddcf6"
RECOVERY_BRANCH = "diagnostic/novaos107-shard8-recovery-v2"
WORKFLOW = ".github/workflows/novaos107-shard8-recovery.yml"
NAME = "novaos107-recovery-aggregate-attempt-1"
UPLOAD = "Retain exact recovery aggregate evidence"


def verify_archive(raw):
    require(sha256(raw).hexdigest() == ARCHIVE_SHA, "Wrong exact security aggregate ZIP")
    with ZipFile(BytesIO(raw)) as archive:
        require(archive.namelist() == ["receipt.json"] and archive.getinfo("receipt.json").file_size <= 32768,
                "Unexpected aggregate archive members")
        data = archive.read("receipt.json")
    require(sha256(data).hexdigest() == RECEIPT_SHA, "Wrong aggregate receipt")
    result = json.loads(data, object_pairs_hook=unique_receipt_object)
    require(result["decision"] == "PASS" and result["schema"] == 1
            and result["scope"] == "EXACT_BUILD107_CROSS_RUN_SECURITY_RECOVERY_NOT_RELEASE_AUTHORITY"
            and (result["product_source"], result["product_tree"]) == (PRODUCT, TREE)
            and (result["android_cases"], result["jvm_cases"]) == (1650,1191)
            and [row["shard"] for row in result["shards"]] == list(range(1,9))
            and sum(row["android_cases"] for row in result["shards"]) == 1650
            and all(row["run_id"] == 51356482444 for row in result["shards"][:7])
            and result["shards"][7]["run_id"] == RUN, "Incomplete certified candidate")
    return result


def verify_pr(api):
    pr = api.get(f"pulls/{PR}")
    require(pr["number"] == PR and pr["state"] == "open" and pr["merged"] is False
            and all(same_repository(pr[key]["repo"]) for key in ("head","base"))
            and pr["head"]["ref"] == BRANCH and pr["head"]["sha"] == PRODUCT
            and pr["base"]["ref"] == "main" and pr["base"]["sha"] == BASELINE,
            "Candidate or Build 106 base changed")
    for branch, expected in ((BRANCH, PRODUCT), ("main", BASELINE)):
        require(api.get(f"git/ref/heads/{branch}")["object"]["sha"] == expected,
                "Live product or base ref changed")
    commit = api.get(f"git/commits/{PRODUCT}")
    require(commit["sha"] == PRODUCT and commit["tree"]["sha"] == TREE, "Candidate tree differs")
    return pr


def verify(api):
    verify_pr(api)
    run = collector.owner_run(api,RUN,RECOVERY,RECOVERY_TREE,RECOVERY_BRANCH,WORKFLOW,completed=True)
    require(run["workflow_id"] == 465868276 and run["run_attempt"] == 1 and all(owner(run.get(k)) for k in ("actor","triggering_actor")),
            "Untrusted recovery execution")
    rows = collector.jobs(api,run,1)["jobs"]
    require(len(rows) == 2,"Unexpected recovery jobs")
    collector.successful(rows,"Recover exact Android 17 security shard 8",
                         {"Authenticate original prepared inputs","Run Android security shard",
                          "Verify recovered shard results","Retain recovered shard 8 evidence"})
    job = collector.successful(rows,"Authenticate original seven and recovered eighth shard",
                               {"Authenticate and aggregate exact cross-run security evidence",UPLOAD})
    require(job["id"] == JOB,"Wrong aggregation job")
    catalog = collector.pages(api,f"actions/runs/{RUN}/artifacts","artifacts")
    artifact = collector.artifact_for(catalog,NAME)
    require(artifact["id"] == ARTIFACT and artifact["digest"] == "sha256:"+ARCHIVE_SHA,
            "Wrong pinned aggregate artifact")
    raw, pin = collector.authenticate_artifact(api,run,job,artifact,NAME,UPLOAD)
    receipt = verify_archive(raw)
    require(api.get(f"actions/runs/{RUN}") == run,"Run changed during admission")
    verify_pr(api)
    return {"decision":"PASS","scope":"READ_ONLY_CERTIFICATION_INTAKE_NOT_SIGNING_AUTHORITY",
            "product":PRODUCT,"tree":TREE,"pr":PR,"archive_sha256":ARCHIVE_SHA,
            "receipt_sha256":RECEIPT_SHA,"android_cases":receipt["android_cases"],
            "jvm_cases":receipt["jvm_cases"]}


if __name__ == "__main__":
    print(json.dumps(verify(GitHub(os.environ["GH_TOKEN"])),sort_keys=True))
