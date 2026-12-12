"""Render or verify the exact Build 102 changes requiring protected-scope review."""

from hashlib import sha256
import json
from pathlib import Path

from novaos_build100_admission import same_repository
from novaos_build100_evidence import unique_receipt_object
from novaos_build100_intake import git, require
from novaos_release_dispatch import owner

BUILD101_SOURCE = "c0c0cabe9f19f43da94cccd93d8e228ac738597e"
CORE = "app/src/main/java/uk/co/traynor/privategallery/core"
MANIFEST = Path("docs/novaos2/review/build102-protected-scope.json")
PROTECTED = (CORE, "app/build.gradle.kts", "app/src/main/AndroidManifest.xml", "build.gradle.kts",
             "settings.gradle.kts", "gradle/libs.versions.toml", "gradle/wrapper")


def changes(repo):
    names = git(repo, "diff", "--no-renames", "--name-only", "-z", BUILD101_SOURCE, "HEAD", "--", *PROTECTED)
    result = {}
    for name in names.decode().split("\0"):
        if not name:
            continue
        entry = git(repo, "ls-tree", "HEAD", "--", name).decode().split()
        path = repo / name
        require(len(entry) >= 4 and entry[0] in ("100644", "100755") and entry[1] == "blob"
                and path.is_file() and not path.is_symlink(), f"Unsupported protected file change: {name}")
        raw = git(repo, "show", f"HEAD:{name}")
        require(path.read_bytes() == raw, f"Protected worktree differs from the candidate: {name}")
        result[name] = sha256(raw).hexdigest()
    return {"schema": 1, "baseline": BUILD101_SOURCE, "files": result}


def scope_record(repo):
    raw = git(repo, "show", f"HEAD:{MANIFEST}")
    require((repo / MANIFEST).read_bytes() == raw and len(raw) <= 32 << 10,
            "Build 102 protected scope differs from the committed record")
    record = json.loads(raw, object_pairs_hook=unique_receipt_object)
    require(isinstance(record, dict) and record.keys() == {"schema", "baseline", "files"}
            and type(record["schema"]) is int and record["schema"] == 1
            and record["baseline"] == BUILD101_SOURCE and isinstance(record["files"], dict),
            "Invalid Build 102 protected scope ledger")
    return record, sha256(raw).hexdigest()


def verified_scope(repo):
    record, _ = scope_record(repo)
    require(not git(repo, "diff", "--name-only", "HEAD", "--", *PROTECTED), "Dirty Build 102 protected worktree")
    require(record == changes(repo),
            "Reviewed scope does not cover the exact Build 102 protected changes")
    return record


def authenticate_scope(api, repo, security_run, source, tree, event):
    require(owner(security_run.get("actor")) and owner(security_run.get("triggering_actor"))
            and owner(event.get("sender")) and same_repository(event.get("repository"))
            and event.get("ref") == "refs/heads/review/novaos-build102-security" and event.get("after") == source,
            "Build 102 security requires the authenticated owner push and owner retries")
    candidate = api.get(f"git/commits/{source}")
    require(candidate.get("sha") == source and candidate.get("tree", {}).get("sha") == tree,
            "Hosted Build 102 source tree differs from the exact checkout")
    _, digest = scope_record(repo)
    return {"sha256": digest, "source": source, "tree": tree}


if __name__ == "__main__":
    print(json.dumps(changes(Path.cwd()), indent=2, sort_keys=True))
