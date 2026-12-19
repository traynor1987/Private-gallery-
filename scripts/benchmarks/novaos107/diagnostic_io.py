"""Read-only GitHub artifact and run metadata client; no token forwarding on redirects."""
from hashlib import file_digest
import json
import os
import re
from pathlib import Path
from urllib.parse import urlparse
from urllib.request import Request, build_opener, HTTPRedirectHandler
from urllib.error import HTTPError
from shard_benchmark import require
API="https://api.github.com/repos/traynor1987/Private-gallery-"

class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):return None

def api(path):
    require(path.startswith("/") and not path.startswith("//"),"Invalid API path")
    req=Request(API+path,headers={"Authorization":"Bearer "+os.environ["GH_TOKEN"],"Accept":"application/vnd.github+json","X-GitHub-Api-Version":"2022-11-28"})
    return build_opener(NoRedirect()).open(req,timeout=60)

def get(path):
    with api(path) as response:
        return json.loads(response.read(8*1024*1024))

def binary_response(path):
    try:
        return api(path)
    except HTTPError as err:
        if err.code not in (301,302,303,307,308):raise RuntimeError("GitHub binary HTTP failure") from None
        location=err.headers.get("Location","");u=urlparse(location)
        require(u.scheme=="https" and u.hostname and not u.username and not u.password,
                "Invalid signed redirect")
        # Refuse all subsequent redirects; never forward credentials/signed URLs in errors.
        try:return build_opener(NoRedirect()).open(Request(location),timeout=120)
        except Exception:raise RuntimeError("Signed binary download failed") from None

def job_log(job_id):
    require(type(job_id) is int and job_id>0,"Invalid job id")
    with binary_response(f"/actions/jobs/{job_id}/logs") as response:
        data=response.read(64*1024**2+1)
    require(len(data)<=64*1024**2,"Oversized job log")
    return data.decode()

def download(metadata,dest,limit=512*1024*1024):
    dest=Path(dest)
    require(type(metadata["id"]) is int and metadata["id"]>0 and not metadata["expired"]
            and type(metadata["size_in_bytes"]) is int and 0<metadata["size_in_bytes"]<=limit
            and isinstance(metadata.get("digest"),str) and re.fullmatch(r"sha256:[0-9a-f]{64}",metadata["digest"]),"Invalid artifact metadata")
    response=binary_response(f'/actions/artifacts/{metadata["id"]}/zip')
    try:
        with response, dest.open("xb") as out:
            count=0
            for chunk in iter(lambda:response.read(1024*1024),b""):
                count+=len(chunk);require(count<=metadata["size_in_bytes"],"Artifact exceeds metadata size")
                out.write(chunk)
        require(count==metadata["size_in_bytes"] and "sha256:"+file_digest(dest.open("rb"),"sha256").hexdigest()==metadata["digest"],"Artifact bytes differ")
    except BaseException:
        dest.unlink(missing_ok=True);raise
