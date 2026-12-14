"""Render or verify the exact Wave B changes requiring protected-scope review."""

from hashlib import sha256
import json
from pathlib import Path

from novaos_build100_admission import same_repository
from novaos_build100_evidence import unique_receipt_object
from novaos_build100_intake import git, require
from novaos_release_dispatch import owner

BUILD101_SOURCE = "c0c0cabe9f19f43da94cccd93d8e228ac738597e"
BUILD102_SOURCE = "2a1fc6bffb86ab89005394c9ab0db31e51b1e931"
BUILD103_SOURCE = "1aff12f455dd05a3a678491ac2ead9ec12f04141"
BASELINES = {102: BUILD101_SOURCE, 103: BUILD102_SOURCE, 104: BUILD103_SOURCE}
CORE = "app/src/main/java/uk/co/traynor/privategallery/core"
MANIFEST = Path("docs/novaos2/review/build102-protected-scope.json")
PROTECTED = (CORE, "app/build.gradle.kts", "app/src/main/AndroidManifest.xml", "build.gradle.kts",
             "settings.gradle.kts", "gradle/libs.versions.toml", "gradle/wrapper")


def changes(repo, *, build=102):
    names = git(repo, "diff", "--no-renames", "--name-only", "-z", BASELINES[build], "HEAD", "--", *PROTECTED)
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
    return {"schema": 1, "baseline": BASELINES[build], "files": result}


def scope_record(repo, *, build=102):
    manifest = MANIFEST.with_name(f"build{build}-protected-scope.json")
    raw = git(repo, "show", f"HEAD:{manifest}")
    require((repo / manifest).read_bytes() == raw and len(raw) <= 32 << 10,
            "Wave B protected scope differs from the committed record")
    record = json.loads(raw, object_pairs_hook=unique_receipt_object)
    require(isinstance(record, dict) and record.keys() == {"schema", "baseline", "files"}
            and type(record["schema"]) is int and record["schema"] == 1
            and record["baseline"] == BASELINES[build] and isinstance(record["files"], dict),
            "Invalid Wave B protected scope ledger")
    return record, sha256(raw).hexdigest()


def verified_scope(repo, *, build=102):
    record, _ = scope_record(repo, build=build)
    require(not git(repo, "diff", "--name-only", "HEAD", "--", *PROTECTED), "Dirty Wave B protected worktree")
    require(record == changes(repo, build=build),
            "Reviewed scope does not cover the exact Wave B protected changes")
    return record


def authenticate_scope(api, repo, security_run, source, tree, event, *, build=102):
    require(owner(security_run.get("actor")) and owner(security_run.get("triggering_actor"))
            and owner(event.get("sender")) and same_repository(event.get("repository"))
            and event.get("ref") == f"refs/heads/review/novaos-build{build}-security" and event.get("after") == source,
            "Wave B security requires the authenticated owner push and owner retries")
    candidate = api.get(f"git/commits/{source}")
    require(candidate.get("sha") == source and candidate.get("tree", {}).get("sha") == tree,
            "Hosted Wave B source tree differs from the exact checkout")
    _, digest = scope_record(repo, build=build)
    return {"sha256": digest, "source": source, "tree": tree}


if __name__ == "__main__":
    print(json.dumps(changes(Path.cwd()), indent=2, sort_keys=True))
