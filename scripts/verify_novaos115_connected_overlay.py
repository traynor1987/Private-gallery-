"""Exact owner-push wrapper overlay; not product/release admission.
The unchanged base product guard runs separately in the pinned detached base.
"""
import hashlib
import os
from pathlib import Path
import re
import stat
import subprocess

BASE = "3bc41567a5a423b991b379d33c0462984fc8cec9"
DRAFT = "9690f81f93dc9023cbbc485dfc962530b536cbe5"
PREVIOUS = "b20b9ba2c85a1a65d629812a93694d9ac2ab8841"
EARLIER = "1175f5e4444ed75cc21a3a102678ba0f55c682f4"
OLDER = "4a359d152c1c42a431655effec2c7d79302e3f65"
NAMESPACE = "scripts/novaos115_connected_namespace.sh"
WORKFLOW = ".github/workflows/novaos115-connected-companion-positive.yml"
SELF = "scripts/verify_novaos115_connected_overlay.py"
PINNED = {'app/build.gradle.kts': 'f5e312c507e26cf82713388837a07e750bd9acbaeb06976b69ad3b6af5016f8b', 'app/src/companionPositiveAndroidTest/java/uk/co/traynor/privategallery/core/companion/CompanionCapturedConnectedPositive115AndroidTest.kt': 'c2ad325555dbfddfc11d0b6c705e37010cf272e7b5d32d3e8e5b40db58bf7ac2', 'docs/novaos115/controller-connected-sms-fixture.md': 'd01bbf546cfe39bea1cfe4b852a212584884a0a4eae10c42c6241fb81bfee5e6', 'scripts/novaos115_connected_deny_egress.sh': '56c6e42b30086ce12b2b075bdd4c3db8eb386c67e5ac4f643d96828dc0b66d38', 'scripts/novaos115_connected_namespace.sh': 'e986fd36bc96960775412283749ba2cee7cf5e6451eb449be53d79a350b0e274', 'tools/fixtures/companion-positive-sms/AndroidManifest.xml': '078b1694090207d04efe80716feba3f23bc8fe4666e4c36f27a3a53c2be1706d', 'tools/fixtures/companion-positive-sms/src/uk/co/traynor/nova/fixture/sms/FixturePostReceiver.java': 'd7bf337733e26416c441af3d1e5144e70a664d7cef4f6fc2346c0a15bf357d88', 'tools/fixtures/companion-positive-sms/src/uk/co/traynor/nova/fixture/sms/FixtureRoleComponents.java': 'bc835eca4e74c469cc8e4005137eefa47b96bef8ee85b909ee101f7f9c49c1dd'}

def git(*args):
    return subprocess.check_output(["git",*args])

def require(ok, message):
    if not ok:
        raise SystemExit(message)

def paths_between(a,b):
    raw=git("diff","--name-only","--no-renames","-z",a,b)
    return {x.decode() for x in raw.split(b"\0") if x}

def main():
    root=Path(__file__).resolve().parents[1]
    os.chdir(root)
    require(os.environ.get("GITHUB_ACTIONS")=="true" and os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted", "Only dedicated hosted run")
    require(os.environ.get("GITHUB_REF")=="refs/heads/review/novaos115-connected-fixture-draft-v1", "Wrong branch")
    head=git("rev-parse","HEAD").decode().strip()
    require(re.fullmatch("[a-f0-9]{40}",head) and head==os.environ.get("GITHUB_SHA")==os.environ.get("EXACT_SOURCE"), "Wrong exact source")
    require(git("rev-list","--parents","-n","1",head).decode().strip().split()==[head,PREVIOUS], "Candidate must be exact single child of reviewed failed-run commit")
    require(git("rev-list","--parents","-n","1",PREVIOUS).decode().strip().split()==[PREVIOUS,EARLIER], "Wrong reviewed failed-run parent")
    require(git("rev-list","--parents","-n","1",EARLIER).decode().strip().split()==[EARLIER,OLDER], "Wrong helper recovery chain")
    require(git("rev-list","--parents","-n","1",OLDER).decode().strip().split()==[OLDER,DRAFT], "Wrong original recovery chain")
    require(paths_between(PREVIOUS,head)=={WORKFLOW,SELF,NAMESPACE}, "Recovery may only revise namespace startup, workflow and exact overlay verifier")
    require(git("rev-list","--parents","-n","1",DRAFT).decode().strip().split()==[DRAFT,BASE], "Wrong draft product base")
    require(not git("status","--porcelain","--untracked-files=all"), "Tracked/untracked worktree drift")
    expected=set(PINNED)|{WORKFLOW,SELF}
    require(paths_between(BASE,head)==expected,"Unexpected overlay inventory")
    require(paths_between(BASE,DRAFT)==set(PINNED)-{"scripts/novaos115_connected_namespace.sh"},"Unexpected seven-path draft inventory")
    for path in expected:
        p=root/path
        require(p.is_file() and stat.S_ISREG(p.lstat().st_mode),"Nonregular overlay path "+path)
        require(p.read_bytes()==git("show",head+":"+path),"Working bytes differ for "+path)
        if path in PINNED:
            require(hashlib.sha256(p.read_bytes()).hexdigest()==PINNED[path],"Wrong reviewed SHA256 "+path)
        require(git("ls-tree",head,"--",path).decode().split()[0]=="100644","Wrong file mode "+path)
    print("Exact original seven-path fixture overlay and three workflow/support paths admitted for isolated diagnostics only; recovery limited to namespace startup, workflow and verifier")

if __name__=="__main__":
    main()
