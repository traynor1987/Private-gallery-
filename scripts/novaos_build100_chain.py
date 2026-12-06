"""Validate the local Git structure of a proposed Build 100 release chain.

Call plan_chain with the independently reviewed inputs to plan_intake and an
initial segment of commit/tree pins in stage order: rehearsal, merge, signing,
manifest, publication. The JSON records below use a structural draft schema.
Runtime receipts, owner authorization, signer access, and remote PR/ref
identity must be verified independently by any future hosted wiring.
"""

import json

from novaos_build100_intake import changed_paths, commit_tree, git, is_sha, plan_intake, require, tree_entries


REHEARSAL_MARKER = ".novaos-build100-rehearsal-authorization"
SIGNING_MARKER = ".novaos-build100-production-authorization"
MANIFEST = ".novaos-build100-stable-candidate.json"
PUBLICATION_MARKER = ".novaos-build100-publish-authorization"
STAGES = ("rehearsal", "merge", "signing", "manifest", "publication")


def verify_commit(repo, stage, pin, parents):
    require(isinstance(pin, dict) and set(pin) == {"commit", "tree"}
            and all(is_sha(value) for value in pin.values()), f"Invalid {stage} commit/tree pin")
    commit = pin["commit"]
    require(commit_tree(repo, commit) == pin["tree"], f"{stage} tree differs from its pin")
    lineage = git(repo, "rev-list", "--parents", "-n", "1", commit).decode().split()
    require(lineage == [commit, *parents], f"{stage} has the wrong ordered parents")
    return {**pin, "parents": list(parents)}


def added_blob(repo, prior_tree, stage_tree, path, stage):
    prior = tree_entries(repo, prior_tree)
    current = tree_entries(repo, stage_tree)
    require(changed_paths(prior, current) == {path} and path not in prior and path in current,
            f"{stage} must add only {path}")
    mode, kind, blob = current[path].split()
    require((mode, kind) == ("100644", "blob") and is_sha(blob),
            f"{stage} requires a regular 100644 record at {path}")
    return blob


def unique_object(pairs):
    values = dict(pairs)
    require(len(values) == len(pairs), "Duplicate field in stage record")
    return values


def verify_json_record(repo, blob, expected, stage):
    raw = git(repo, "cat-file", "blob", blob)
    try:
        record = json.loads(raw.decode("utf-8"), object_pairs_hook=unique_object)
    except (UnicodeError, ValueError) as error:
        raise ValueError(f"{stage} has an invalid JSON record: {error}") from error
    require(json.dumps(record, sort_keys=True) == json.dumps(expected, sort_keys=True),
            f"{stage} record does not bind its exact mode and prior source/tree")


def expected_record(mode, prior, intake, **anchors):
    return {
        "schema": 1,
        "mode": mode,
        "version": "2.1.0",
        "version_code": 100,
        "main_parent": prior["commit"],
        "main_parent_tree": prior["tree"],
        "candidate": intake["candidate"],
        "candidate_tree": intake["candidate_tree"],
        **anchors,
    }


def plan_chain(repo, intake_manifest, stage_pins):
    """Return structural review evidence for a complete or partial future chain.

    Each supplied stage pin is a dict with exactly "commit" and "tree", both
    full Git SHAs. A prefix must start at rehearsal and cannot skip stages.

    Rehearsal, signing and manifest records bind schema 1, version "2.1.0",
    version_code 100, the candidate and candidate_tree, and the immediately
    preceding main_parent and main_parent_tree. Their modes are "rehearsal",
    "production" and "stable-candidate". Signing also binds the rehearsal
    commit/tree. The manifest also binds the signed source commit/tree. The
    publish record is exactly the manifest commit in ASCII followed by LF.
    These draft record schemas carry no production approval or runtime proof.
    """
    require(isinstance(stage_pins, dict) and 0 < len(stage_pins) <= len(STAGES)
            and set(stage_pins) == set(STAGES[:len(stage_pins)]),
            "Stage pins must be a contiguous prefix beginning with rehearsal")
    intake = plan_intake(repo, intake_manifest)
    verified = {}
    prior = {"commit": intake["control_parent"], "tree": intake["control_tree"]}

    for stage in STAGES[:len(stage_pins)]:
        parents = [prior["commit"], intake["candidate"]] if stage == "merge" else [prior["commit"]]
        result = verify_commit(repo, stage, stage_pins[stage], parents)
        if stage == "rehearsal":
            path = REHEARSAL_MARKER
            blob = added_blob(repo, prior["tree"], result["tree"], path, stage)
            verify_json_record(repo, blob, expected_record("rehearsal", prior, intake), stage)
        elif stage == "merge":
            path = REHEARSAL_MARKER
            blob = added_blob(repo, intake["candidate_tree"], result["tree"], path, stage)
            require(blob == verified["rehearsal"]["record_blob"], "Merge replaced the exact rehearsal record")
        elif stage == "signing":
            path = SIGNING_MARKER
            blob = added_blob(repo, prior["tree"], result["tree"], path, stage)
            rehearsal = verified["rehearsal"]
            record = expected_record("production", prior, intake, rehearsal=rehearsal["commit"],
                                     rehearsal_tree=rehearsal["tree"])
            verify_json_record(repo, blob, record, stage)
        elif stage == "manifest":
            path = MANIFEST
            blob = added_blob(repo, prior["tree"], result["tree"], path, stage)
            merge = verified["merge"]
            record = expected_record("stable-candidate", prior, intake, source=merge["commit"],
                                     source_tree=merge["tree"])
            verify_json_record(repo, blob, record, stage)
        else:
            path = PUBLICATION_MARKER
            blob = added_blob(repo, prior["tree"], result["tree"], path, stage)
            require(git(repo, "cat-file", "blob", blob) == (prior["commit"] + "\n").encode("ascii"),
                    "Publication record does not point exactly to its manifest parent")
        verified[stage] = {**result, "record_path": path, "record_blob": blob}
        prior = result

    return {
        "decision": "local_build100_chain_plan_only",
        "control_parent": intake["control_parent"],
        "control_tree": intake["control_tree"],
        "candidate": intake["candidate"],
        "candidate_tree": intake["candidate_tree"],
        "stages": verified,
    }
