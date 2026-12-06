"""Bind supplied independent audit records offline without authenticating a reviewer."""

from datetime import datetime
from hashlib import sha256
import json
import os
from pathlib import Path
import re
import stat

from novaos_build100_intake import LANES, commit_tree, git, is_sha, require


REPOSITORY_ID = 1374324372
VERSION_CODE = 100
OWNER_ID = "github:16270479"
RECORD = {"schema", "kind", "facts", "reviewer_id", "report_sha256", "verdict"}
PIN = {"source", "tree", "run", "attempt", "job", "artifact", "sha256"}
TASK = {"schema", "kind", "task_url", "reviewer_id", "implementation_author_ids", "receipt_sha256", "verdict", "completed_at"}
TASK_URL = re.compile(r"https://chatgpt\.com/c/(?!00000000-0000-0000-0000-000000000000$)"
                      r"[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")
FIXTURE_NAMESPACE = re.compile(r"^(?:fixture|synthetic|test):")
UTC_TIMESTAMP = re.compile(r"[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\.[0-9]{1,6})?Z")


def canonical_json(value):
    value = json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=True, allow_nan=False)
    return (value + "\n").encode("ascii")


def fields(value, expected, label):
    require(isinstance(value, dict) and value.keys() == expected, f"Unexpected {label} fields")


def unique_object(pairs):
    value = dict(pairs)
    require(len(value) == len(pairs), "Duplicate JSON key in audit record")
    return value


def canonical_record(raw, label):
    record = json.loads(raw, object_pairs_hook=unique_object)
    require(raw == canonical_json(record), f"{label} is not canonical")
    return record


def timestamp(value, label):
    require(isinstance(value, str) and UTC_TIMESTAMP.fullmatch(value), f"Expected exact UTC timestamp for {label}")
    try:
        return datetime.fromisoformat(value)
    except ValueError as error:
        raise ValueError(f"Invalid UTC timestamp for {label}") from error


def is_subject(value):
    return isinstance(value, str) and re.fullmatch(r"[a-z0-9][a-z0-9_.:-]{0,127}", value) is not None


def read_regular_file(folder, name):
    def open_regular(path, flags):
        return os.open(path, flags | os.O_NOFOLLOW | os.O_NONBLOCK)

    try:
        with open(folder / name, "rb", opener=open_regular) as file:
            require(stat.S_ISREG(os.fstat(file.fileno()).st_mode), f"Non-regular audit file: {name}")
            return file.read()
    except OSError as error:
        raise ValueError(f"Missing or non-regular audit file: {name}") from error


def diff_sha256(repo, base, head):
    """Hash the complete Git patch between two exact commit objects."""
    commit_tree(repo, base)
    commit_tree(repo, head)
    patch = git(repo, "-c", "core.quotePath=true", "diff", "--binary", "--full-index", "--no-ext-diff",
                "--no-textconv", "--no-renames", "--no-color", "--no-relative", "--src-prefix=a/", "--dst-prefix=b/",
                "--diff-algorithm=myers", "--no-indent-heuristic", "--unified=3", "--inter-hunk-context=0",
                "--ignore-submodules=none", "--submodule=short", base, head, "--")
    return sha256(patch).hexdigest()


def check_ci_pins(facts):
    ci = facts["ci"]
    fields(ci, set(LANES), "candidate CI")
    require(is_sha(facts["ci_bundle_sha256"], 64), "Missing evidence bundle digest")
    for lane in LANES:
        pin = ci[lane]
        fields(pin, PIN, f"{lane} CI")
        require(pin["source"] == facts["head"] and pin["tree"] == facts["tree"]
                and is_sha(pin["sha256"], 64)
                and all(type(pin[key]) is int and pin[key] > 0 for key in ("run", "attempt", "job", "artifact")),
                f"Wrong {lane} candidate or CI receipt identity")
    require(ci["focused"]["run"] != ci["full"]["run"] == ci["debug"]["run"]
            and ci["debug"]["attempt"] <= ci["full"]["attempt"]
            and all(len({ci[lane][key] for lane in LANES}) == len(LANES)
                    for key in ("job", "artifact", "sha256")),
            "CI evidence identities must name distinct executions of the related lanes")


def check_task(raw, kind):
    task = canonical_record(raw, f"{kind} task")
    fields(task, TASK, f"{kind} task")
    require(type(task["schema"]) is int and task["schema"] == 2
            and task["kind"] == "separate_read_only_review" and task["verdict"] == "findings_resolved",
            f"Wrong {kind} task schema, purpose or verdict")
    url = task["task_url"]
    require(isinstance(url, str) and TASK_URL.fullmatch(url), f"Invalid {kind} independent review task URL")
    reviewer = task["reviewer_id"]
    require(is_subject(reviewer) and not FIXTURE_NAMESPACE.match(reviewer),
            f"Invalid or synthetic {kind} review task identity")
    authors = task["implementation_author_ids"]
    require(isinstance(authors, list) and authors and all(is_subject(author) for author in authors)
            and len(set(authors)) == len(authors), f"Invalid {kind} implementation author identities")
    require(is_sha(task["receipt_sha256"], 64), f"Missing {kind} task audit receipt digest")
    return task, timestamp(task["completed_at"], f"{kind} audit task completion")


def check_record(raw, kind, facts, task, excluded, report, controls_sha=None):
    require(sha256(raw).hexdigest() == task["receipt_sha256"], f"{kind} task pins a different audit receipt")
    record = canonical_record(raw, f"{kind} audit record")
    fields(record, RECORD | ({"controls_receipt_sha256"} if controls_sha is not None else set()), f"{kind} audit")
    require(type(record["schema"]) is int and record["schema"] == 1 and record["kind"] == kind
            and record["verdict"] == "findings_resolved", f"Wrong {kind} audit schema, purpose or verdict")
    require(canonical_json(record["facts"]) == canonical_json(facts), f"{kind} audit facts differ from exact source facts")
    require(record["reviewer_id"] == task["reviewer_id"], f"{kind} audit reviewer differs from its task")
    require(record["reviewer_id"] not in excluded, "Claimed reviewer matches an owner or author")
    require(report and record["report_sha256"] == sha256(report).hexdigest(), f"{kind} audit report digest differs")
    if controls_sha is not None:
        require(record["controls_receipt_sha256"] == controls_sha, "Candidate audit does not link the exact controls receipt")


def source_facts(repo, base, head, tree, authors, controls_sha256, pull_request):
    require(commit_tree(repo, head) == tree, "Audit tree differs from the exact source commit")
    return {"repository_id": REPOSITORY_ID, "version_code": VERSION_CODE, "owner_id": OWNER_ID,
            "author_ids": sorted(authors), "base": base, "head": head, "tree": tree, "pull_request": pull_request,
            "diff_sha256": diff_sha256(repo, base, head), "controls_sha256": controls_sha256}


def check_manual_audits(repo, folder: Path, plan: dict, pr_author_ids: dict[str, str],
                        pr_identities: dict, ci_sha256: str, controls_sha256: str):
    """Check fixed local audit files and return their pins and completion times.

    PR identities and author IDs are keyed by control and production. Only
    authors known at controls review appear in its receipt. Both reviews
    exclude every author.
    Task observations, identities and record bytes all remain unverified input.
    Matching bindings alone do not authenticate reviewer origin or owner consent.
    """
    require(folder.is_dir() and not folder.is_symlink(), "Expected a regular local audit directory")
    fields(pr_author_ids, {"control", "production"}, "PR author identity")
    require(all(is_subject(author) for author in pr_author_ids.values()), "Invalid PR author identities")
    fields(pr_identities, {"control", "production"}, "Reviewed PR identity")
    for identity in pr_identities.values():
        fields(identity, {"id", "number", "head_ref"}, "Reviewed PR identity")
        require(all(type(identity[key]) is int and identity[key] > 0 for key in ("id", "number"))
                and isinstance(identity["head_ref"], str) and identity["head_ref"], "Invalid reviewed PR identity")
    require(is_sha(controls_sha256, 64), "Missing reviewed controls digest")
    kinds = ("controls", "candidate")
    task_raw = {kind: read_regular_file(folder, f"{kind}-task.json") for kind in kinds}
    parsed = {kind: check_task(task_raw[kind], kind) for kind in kinds}
    tasks = {kind: parsed[kind][0] for kind in kinds}
    completed = {kind: parsed[kind][1] for kind in kinds}
    control_authors = {pr_author_ids["control"], *tasks["controls"]["implementation_author_ids"]}
    candidate_authors = control_authors | {pr_author_ids["production"], *tasks["candidate"]["implementation_author_ids"]}
    excluded = candidate_authors | {OWNER_ID}
    control_facts = source_facts(repo, plan["stable_main"], plan["control_head"], plan["control_tree"],
                                 control_authors, controls_sha256, pr_identities["control"])
    candidate_facts = source_facts(repo, plan["control_parent"], plan["candidate"], plan["candidate_tree"],
                                   candidate_authors, controls_sha256, pr_identities["production"])
    candidate_facts.update(ci=plan["evidence_identities"], ci_bundle_sha256=ci_sha256)
    check_ci_pins(candidate_facts)

    controls_sha = tasks["controls"]["receipt_sha256"]
    for kind, facts, control_pin in (("controls", control_facts, None), ("candidate", candidate_facts, controls_sha)):
        receipt = read_regular_file(folder, f"{kind}.json")
        report = read_regular_file(folder, f"{kind}-report.md")
        check_record(receipt, kind, facts, tasks[kind], excluded, report, control_pin)

    pins = {"controls_receipt_sha256": controls_sha, "controls_task_sha256": sha256(task_raw["controls"]).hexdigest(),
            "candidate_receipt_sha256": tasks["candidate"]["receipt_sha256"],
            "candidate_task_sha256": sha256(task_raw["candidate"]).hexdigest()}
    return pins, completed
