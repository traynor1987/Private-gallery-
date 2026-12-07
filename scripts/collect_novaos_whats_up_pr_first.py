"""Read-only GitHub collection for the unsigned What’s Up PR-first lane."""
from datetime import datetime, timezone
from hashlib import sha256
import json
import os
from pathlib import Path
import re
import sys
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

from novaos_build100_admission import API, same_repository
from novaos_build100_evidence import positive_int, unique_receipt_object
from novaos_build100_intake import is_sha, require
from novaos_build100_whats_up_pr_first import (
    CI_BRANCH, CI_REF, FOCUSED_PATH, INVENTORY, PR_BRANCH, PREREQUISITE, RETIRED_RUNS, WORKFLOWS, after,
    matches_workflow_path, one_page, verify_pr, verify_source,
)

# Exact v5 controls-only delta against PR #101. Product and test bytes remain in the candidate overlay.
CONTROL_PATHS = {
    ".github/scripts/prepare_api37_emulator_image.sh",
    ".github/scripts/prepare_build100_compose_seed.py",
    ".github/scripts/retry_gradle_plugin_resolution.sh",
    ".github/workflows/novaos99-reproduce.yml",
    ".github/workflows/novaos100-whats-up-focused.yml",
    ".github/workflows/novaos100-whats-up-full.yml",
    "docs/novaos2/BUILD100_WHATS_UP_PR_FIRST_DRAFT.md",
    "scripts/ci_onion_probe.py",
    "scripts/cleanup_hidden_vpn_fixture1762.sh",
    "scripts/collect_novaos_whats_up_pr_first.py",
    "scripts/novaos_build100_whats_up_pr_first.py",
    "scripts/run_hidden_space_routes.sh",
    "scripts/setup_hidden_vpn_fixture1762.sh",
    "scripts/tests/test_novaos_build100_whats_up_ci.py",
    "scripts/tests/test_novaos_build100_whats_up_pr_first.py",
    "scripts/tests/test_novaos_build100_whats_up_pr_first_wiring.py",
    "scripts/verify_novaos_fixture_context.sh",
    "scripts/verify_novaos_whats_up_context.sh",
}
OPENING_FIELDS = {"number", "id", "source", "tree", "main", "created_at", "observed_at"}


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def canonical(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":"))


class GitHub:
    def __init__(self, token):
        require(bool(token), "Missing read-only GitHub authentication")
        self.token = token
        self.transport = build_opener(NoRedirect())

    def request(self, url, limit, *, api=True):
        request = Request(url, method="GET")
        if api:
            request.add_header("Authorization", "Bearer " + self.token)
            request.add_header("Accept", "application/vnd.github+json")
        with self.transport.open(request, timeout=45) as response:
            require(response.status == 200, "Expected successful exact GitHub GET")
            payload = response.read(limit + 1)
            require(len(payload) <= limit, "GitHub response exceeded the evidence byte limit")
            return payload

    def get(self, endpoint, **query):
        url = API + ("/" + endpoint if endpoint else "")
        if query:
            url += "?" + urlencode(query)
        return json.loads(self.request(url, 4 << 20), object_pairs_hook=unique_receipt_object)

    def download(self, endpoint, *, limit):
        try:
            return self.request(API + "/" + endpoint, limit)
        except HTTPError as error:
            location = error.headers.get("Location")
            if error.code != 302 or not location:
                raise ValueError("GitHub did not provide an evidence download") from None
        target = urlsplit(location)
        require(target.scheme == "https" and target.hostname and target.username is None
                and target.password is None and target.port in (None, 443)
                and target.hostname.endswith((".blob.core.windows.net", ".actions.githubusercontent.com")),
                "Unexpected signed evidence download destination")
        try:
            return self.request(location, limit, api=False)
        except HTTPError:
            raise ValueError("The bounded GitHub evidence download failed") from None


def ref(api, branch, sha):
    entry = api.get("git/ref/heads/" + branch)
    require(entry.get("ref") == "refs/heads/" + branch
            and entry.get("url") == f"{API}/git/refs/heads/{branch}"
            and entry.get("object") == {"type": "commit", "sha": sha, "url": f"{API}/git/commits/{sha}"},
            f"Live ref moved or differs: {branch}")


def opening_snapshot(api, *, number, identity, source, tree, main, clock):
    require(positive_int(number) and positive_int(identity)
            and all(is_sha(pin) for pin in (source, tree, main)), "Missing exact production PR or source pins")
    require(same_repository(api.get("")), "Repository ID and full name differ")
    observed = api.get(f"pulls/{number}")
    created = verify_pr(observed, number=number, identity=identity, source=source, merge=main)
    ref(api, PR_BRANCH, source)
    ref(api, "main", main)
    candidate = api.get(f"git/commits/{source}")
    require(candidate.get("sha") == source and candidate.get("tree", {}).get("sha") == tree
            and [parent.get("sha") for parent in candidate.get("parents", [])] == [main],
            "Live candidate tree or sole controls parent differs")
    observed_at = clock()
    after(created, observed_at, "PR creation and authenticated observation")
    return dict(number=number, id=identity, source=source, tree=tree, main=main,
                created_at=created, observed_at=observed_at)


def opened_record(raw, digest):
    value = json.loads(raw, object_pairs_hook=unique_receipt_object)
    require(isinstance(value, dict) and set(value) == OPENING_FIELDS and raw == canonical(value)
            and sha256(raw.encode()).hexdigest() == digest, "Missing or altered independently pinned PR opening")
    return value


def verify_run_identity(run, *, workflow, source, tree):
    require(positive_int(run.get("id")) and run["id"] not in RETIRED_RUNS and run.get("run_attempt") == 1
            and type(run["run_attempt"]) is int and run.get("workflow_id") == WORKFLOWS[workflow]
            and matches_workflow_path(run.get("path"), workflow) and run.get("event") == "push"
            and run.get("head_branch") == CI_BRANCH and run.get("head_sha") == source
            and run.get("head_commit", {}).get("tree_id") == tree
            and all(same_repository(run.get(key)) for key in ("repository", "head_repository")),
            "GitHub run differs from the exact first-attempt workflow, ref or source")


def verify_open_run(api, *, opened, source, tree, main, workflow, run_id, clock):
    live = opening_snapshot(api, number=opened["number"], identity=opened["id"],
                            source=source, tree=tree, main=main, clock=clock)
    require({key: value for key, value in opened.items() if key != "observed_at"} ==
            {key: value for key, value in live.items() if key != "observed_at"},
            "The live production PR differs from the independently pinned opening")
    after(opened["created_at"], opened["observed_at"], "PR creation and pinned opening")
    ref(api, CI_BRANCH, source)
    expected_id = WORKFLOWS[workflow]
    registered = api.get(f"actions/workflows/{expected_id}")
    require(registered.get("id") == expected_id and registered.get("path") == workflow
            and registered.get("state") == "active", "GitHub workflow registration differs")
    run = api.get(f"actions/runs/{run_id}")
    require(positive_int(run_id) and run.get("id") == run_id, "Missing exact current run ID")
    verify_run_identity(run, workflow=workflow, source=source, tree=tree)
    after(opened["observed_at"], run["created_at"], "pinned PR opening and run creation")
    after(run["created_at"], live["observed_at"], "run creation and live PR recheck")
    job_name = "verify" if workflow == FOCUSED_PATH else PREREQUISITE
    jobs = api.get(f"actions/runs/{run_id}/attempts/1/jobs", per_page=100)
    rows = one_page(jobs, "jobs", len(jobs["jobs"]))
    names = [row["name"] for row in rows]
    require(len(set(names)) == len(names) and set(names) <= INVENTORY[workflow]
            and len({row["id"] for row in rows}) == len(rows) and job_name in names
            and all(positive_int(row.get("id")) and row.get("run_id") == run_id
                    and type(row.get("run_attempt")) is int and row["run_attempt"] == 1
                    and row.get("head_sha") == source and row.get("head_branch") == CI_BRANCH for row in rows),
            "Wrong job inventory for the authenticated PR-first workflow preflight")
    job = next(row for row in rows if row["name"] == job_name)
    require(job.get("name") == job_name and positive_int(job.get("id"))
            and job.get("run_id") == run_id and type(job.get("run_attempt")) is int
            and job["run_attempt"] == 1 and job.get("head_sha") == source
            and job.get("head_branch") == CI_BRANCH and job.get("status") == "in_progress",
            "Wrong job for the authenticated PR-first workflow preflight")
    return dict(run=run_id, job=job["id"])



def clock():
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def main():
    mode, *args = sys.argv[1:]
    if mode == "source":
        control, main_sha, control_tree, source, tree = args
        verify_source(Path("."), controls=control, merge=main_sha, controls_tree=control_tree,
                      controls_paths=CONTROL_PATHS, source=source, tree=tree)
        return
    require(mode in ("capture-opening", "preflight"), "Unknown PR-first collection mode")
    api = GitHub(os.environ.get("GH_TOKEN", ""))
    if mode == "capture-opening":
        number, identity, source, tree, main_sha = args
        value = opening_snapshot(api, number=int(number), identity=int(identity),
                                 source=source, tree=tree, main=main_sha, clock=clock)
        raw = canonical(value)
        print(raw)
        print(sha256(raw.encode()).hexdigest())
        return
    workflow, main_sha, source, tree = args
    require(os.environ.get("GITHUB_REF") == CI_REF
            and re.fullmatch(r"[1-9][0-9]*", os.environ.get("GITHUB_RUN_ID", "")),
            "The PR-first collector must run in the dedicated CI context")
    opened = opened_record(os.environ.get("NOVAOS_WHATS_UP_OPENING", ""),
                           os.environ.get("NOVAOS_WHATS_UP_OPENING_SHA256", ""))
    current = verify_open_run(api, opened=opened, source=source, tree=tree, main=main_sha,
                          workflow=workflow, run_id=int(os.environ["GITHUB_RUN_ID"]), clock=clock)
    print("NOVAOS_PR_FIRST_OPENING " + canonical(dict(opened, **current, workflow=workflow)))


if __name__ == "__main__":
    main()
