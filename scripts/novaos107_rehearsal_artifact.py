"""Build 107 exact artifact authentication with fractional upload-action boundaries."""
from datetime import datetime
from hashlib import sha256
from io import BytesIO
from pathlib import PurePosixPath
import re
from stat import S_IFMT, S_IFREG
from zipfile import ZipFile

from novaos_build100_admission import REPO_ID
from novaos_build100_evidence import utc_timestamp, upload_success_message
from novaos_build100_intake import require
from novaos_build102_receipts import paged_items

def verify_upload_log(job, log, upload_step, name, pin, size):
    """Bind one named pinned upload action, then its exact three messages.

    GitHub step metadata has second resolution. Adjacent actions may have
    messages in the same second. Delimit by the original runner action group
    and artifact name, while still requiring the selected group's timestamp
    and witnesses inside the authenticated step window.
    """
    steps = [s for s in job["steps"] if s["name"] == upload_step]
    require(len(steps) == 1 and steps[0]["status"] == "completed"
            and steps[0]["conclusion"] == "success", "Missing successful upload step")
    step = steps[0]
    start = utc_timestamp(step["started_at"], "step started_at")
    end = utc_timestamp(step["completed_at"], "step completed_at")
    require(utc_timestamp(job["started_at"], "job started_at") <= start <= end
            <= utc_timestamp(job["completed_at"], "job completed_at"), "Upload window outside job")
    rows = [(datetime.fromisoformat(stamp), message) for stamp,message in re.findall(
        r"(?m)(?:^|\t)(\d{4}-\d\d-\d\dT[\d:.]+Z) ([^\r\n]+)", log)]
    # A runner top-level step begins at a Run group. Do not absorb the
    # prior action's messages at a shared metadata-second boundary.
    boundaries = [i for i,(_,m) in enumerate(rows) if m.startswith("##[group]Run ") or m == "Post job cleanup."]
    matches = []
    for pos,i in enumerate(boundaries):
        if rows[i][1] != "##[group]Run actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02":
            continue
        stop = boundaries[pos+1] if pos+1 < len(boundaries) else len(rows)
        group = rows[i:stop]
        headers = [j for j,(_,m) in enumerate(group) if m == "##[endgroup]"]
        require(bool(headers), "Missing upload action header terminator")
        if [m for _,m in group[:headers[0]] if m.startswith("  name: ")] == ["  name: "+name]:
            matches.append(group)
    require(len(matches) == 1, f"Missing or duplicate named upload action: {name}")
    group = matches[0]
    prefixes = ("SHA256 digest of uploaded artifact zip is ", "Artifact download URL: ",
                f"Artifact {name} has been successfully uploaded!")
    expected = [f"SHA256 digest of uploaded artifact zip is {pin.sha256}",
                upload_success_message(name,pin,size),
                f"Artifact download URL: https://github.com/traynor1987/Private-gallery-/actions/runs/{pin.run}/artifacts/{pin.artifact}"]
    witnesses = [(stamp,m) for stamp,m in group if m.startswith(prefixes)]
    require([m for _,m in witnesses] == expected and all([m for _,m in rows].count(v) == 1 for v in expected)
            and all(start <= stamp.replace(microsecond=0) <= end for stamp,_ in [group[0],*witnesses]),
            f"Missing exact bounded upload witness for {name} artifact {pin.artifact} in job {job['id']}")

def authenticated_archive(api, run, job, pin, name, upload_step, limit, *, exact_catalog=False):
    catalog = paged_items(api, f"actions/runs/{run['id']}/artifacts", "artifacts")
    matching = [row for row in catalog if row["name"] == name]
    require(len(matching) == 1 and (not exact_catalog or len(catalog) == 1), f"Unexpected artifact inventory for {name}")
    meta = matching[0]
    fields = ("id", "name", "expired", "digest", "size_in_bytes", "workflow_run")
    individual = api.get(f"actions/artifacts/{pin.artifact}")
    require(all(meta.get(k) == individual.get(k) for k in fields), f"Artifact record changed: {name}")
    owner = meta["workflow_run"]
    require(meta["id"] == pin.artifact and meta["expired"] is False and meta["digest"] == f"sha256:{pin.sha256}"
            and type(meta["size_in_bytes"]) is int and 0 < meta["size_in_bytes"] <= limit
            and owner.get("id") == run["id"] and owner.get("head_sha") == run["head_sha"]
            and owner.get("head_branch") == run["head_branch"]
            and owner.get("repository_id") == owner.get("head_repository_id") == REPO_ID,
            f"Artifact provenance differs: {name}")
    raw = api.download(f"actions/artifacts/{pin.artifact}/zip", limit=limit)
    require(len(raw) == meta["size_in_bytes"] and sha256(raw).hexdigest() == pin.sha256, f"Artifact bytes differ: {name}")
    log = api.download(f"actions/jobs/{job['id']}/logs", limit=32 << 20).decode("utf-8")
    verify_upload_log(job, log, upload_step, name, pin, len(raw))
    require(api.get(f"actions/runs/{run['id']}") == run and api.get(f"actions/artifacts/{pin.artifact}") == individual,
            f"Actions provenance changed during {name} verification")
    return raw, meta


def artifact(api, run, job, pin, name, upload_step, members, limit, *, exact_catalog=False, extra_members=False, validate_archive=None):
    raw, _ = authenticated_archive(api, run, job, pin, name, upload_step, limit, exact_catalog=exact_catalog)
    with ZipFile(BytesIO(raw)) as archive:
        entries = archive.infolist()
        names = {entry.filename for entry in entries}
        require(len(entries) == len(names) and (members <= names if extra_members else members == names)
                and all(not PurePosixPath(entry.filename).is_absolute() and ".." not in PurePosixPath(entry.filename).parts
                        and "\\" not in entry.filename and S_IFMT(entry.external_attr >> 16) in (0, S_IFREG)
                        and not entry.is_dir() for entry in entries)
                and sum(entry.file_size for entry in entries) <= limit, f"Unexpected contents in {name}")
        data = {member: archive.read(member) for member in members}
    if validate_archive is not None:
        validate_archive(raw)
    return data


