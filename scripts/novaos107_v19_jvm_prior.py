"""Authenticated V19 focused development JVM receipt, narrowly reusable at exact V20.

This is evidence for 13 unchanged JVM identities only; no V20 compile claim,
full JVM inventory, Android, domain acceptance or certification.
"""
from hashlib import sha256
import io
import json
import re
from zipfile import ZipFile

SOURCE="4dcf91b9a5e08fdc5f1ff21759a5b6e193ab6dfc"
TREE="fb5ec529be44b504d72b1f4c180fbf5bc70f0a17"
SUCCESSOR="aa51b3ae8709ebbb1d8a100d296e1c18a390d39a"
SUCCESSOR_TREE="9ef0e27af040aaec84fa1bfaa14caed56abd32de"
WRAPPER="1df4a9bbbb906efef15fbf5efb80c54c1a2b0348"
WRAPPER_TREE="edeb253bb14e6179cda2df0839c63db1e0fb2f7f"
RUN=50868559234
WORKFLOW=461770588
JOB=157009073182
ARTIFACT=17467104352
SIZE=4278
DIGEST="bf7062208ddb7882d04410e7276e6db070dbcee88f6dfd7b13d049932f0ba622"
BRANCH="diagnostic/novaos107-v19-integrated-closure-compile-once"
WORKFLOW_PATH=".github/workflows/novaos107-foundations-compile.yml"
HELPER=".github/scripts/novaos107_foundations_compile.sh"
INVENTORY=".github/scripts/novaos107_foundations_compile_inventory.json"
NAME="novaos107-v19-integrated-closure-focused-attempt-1"
JOB_NAME="Model-free Wave E feature journey compilation"
UPLOAD="Retain only text metadata"
BLOBS={HELPER:"a7235c732c5ed8178d90a4885b3be464e3500706",
       WORKFLOW_PATH:"838a3dff5c54de1d2434389affcfa7c241319eeb",
       INVENTORY:"fd28ee4f0cde3d7ddea0a70051407611be5137f1"}
WRAPPER_DIGESTS={HELPER:"f9185922d58037c1a015fe5d0f1f8318b556e50eb81d60ed3dee4c1ed9852f52",
                 WORKFLOW_PATH:"5fb0271ea391849be9888da650f480ed2b571ed22aa11e5a97730022da7f4778",
                 INVENTORY:"9e0cc229d5c3985f9ab9e86b2ebbc2cf6906f9b83f533cea57d9274f95a598c8"}
SUCCESSOR_DELTA={
 "app/src/androidTest/java/uk/co/traynor/privategallery/core/home2/NovaNotesPresentation107Test.kt":"80e518e49f5b4140c466c5113642580ebff7dbb3",
 "app/src/main/java/uk/co/traynor/privategallery/home2/NovaNoteLocalSummaryRequest.kt":"6971c2febabc62f41112f7fbe932d88e6ccf8f7b",
 "app/src/main/java/uk/co/traynor/privategallery/home2/NovaNotesDraft.kt":"ef5a9c2924daa71b45d3f6ba0e0362d10e88d466"}
STEPS={"Admit exact new source and wrapper paths",
       "Synthetic host regressions, approved pins and separate refusal fixtures",
       "Prepare V22-pinned compiler toolchain",
       "Compile ordinary debug and Android instrumentation sources (no APK assembly)",
       "Exact 13 memory/Tasks/Notes JVM identities; prior runs retained",UPLOAD}
CASES=(
    "uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#crashWindowsQuarantineInsteadOfRevivingAnOlderApproval",
    "uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#currentIndependentMarkerRetiresReplayedAndMissingAppFilesAcrossFreshObjects",
    "uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#exactRouteBindingSurvivesReopenAcknowledgementAndRevocation",
    "uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#explicitPendingRetryReceiptAndTerminalMetadataSurviveReopen",
    "uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#legacyUnboundOutboxCannotAcquireNewRouteIdentity",
    "uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#boundsPreserveUnicodeAndRejectOversizedBodies",
    "uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#excerptsAreVerbatimAndNoMoreThanThree",
    "uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#whitespaceAndEmptyNoteDoNotCreateContent",
    "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#alwaysGrantRequiresFreshExplicitChoiceAndRevocationWitness",
    "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#hourGrantExactScopeClockExpiryAndReplayFailClosed",
    "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#missingCorruptAndInterruptedStatesNeverReset",
    "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#oneExactDispatchExpiresRevokesAndCannotSurviveRestart",
    "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#onlyRestrictiveEnrollmentThenExactExplicitAskAndRevoke",
)
HOST={
 "camera-host.txt":b"10 camera revocation cleanup checks passed\n",
 "index-host.txt":b"PASS 36 encrypted index foundation assertions\n",
 "index-consent-host.txt":b"PhotoIndexConsentChecks: 37 assertions passed\n",
 "catalogue-host.txt":b"PhotoIndexStoreTest: 69 assertions passed\n",
 "review-permission-host.txt":b"PhotoReviewPermissionScopeChecks: 28 assertions passed\n",
 "review-lifecycle-host.txt":b"36 assertions passed\n",
 "no-secret-scan.txt":b"PASS: no tracked secret material detected\n",
 "android-compile.txt":b"Debug and Android instrumentation source compilation passed; Android tests NOT executed.\n",
 "model-admission-host.txt":b"Pending admission fixture rejected\nTampered exact model identity fixture rejected\nMissing required redistribution notice fixture rejected\nUnapproved redistribution notice digest fixture rejected\nApproved canonical pins verified; no model asset or runtime bytes staged\n",
}
MEMBERS=set(HOST)|{"provenance.txt","android17-sdk.json","model-package-fixtures.txt",
    "missing-runtime-refusal.txt","cloud-memory-host.txt","jvm-inventory.txt"}

def need(ok,msg):
    if not ok: raise ValueError(msg)

def sha(raw): return sha256(raw).hexdigest()

def unique(pairs):
    out={}
    for k,v in pairs:
        need(k not in out,"Duplicate JSON field")
        out[k]=v
    return out

def parse_content(payload):
    need(type(payload) is bytes and 0<len(payload)<=100_000,"Artifact size bound")
    with ZipFile(io.BytesIO(payload)) as z:
        rows=z.infolist()
        need(len(rows)==len(MEMBERS) and {r.filename for r in rows}==MEMBERS and
             all(r.filename==r.orig_filename and not r.is_dir() and
                 ((r.external_attr>>16)&0o170000) in (0,0o100000) and
                 0<r.file_size<=100_000 for r in rows) and
             sum(r.file_size for r in rows)<=1_000_000,"Unexpected compiler artifact contents")
        m={r.filename:z.read(r) for r in rows}
    prefix=(f"run={RUN}\nattempt=1\nwrapper={WRAPPER}\nsource={SOURCE}\nsource_tree={TREE}\n"
       "scope=V19 FOCUSED MEMORY/TASKS/NOTES DEVELOPMENT COMPILE AND HOST ONLY; V14/V15/V16/V18 PASSING RECEIPTS RETAINED; V19 FOCUSED JVM 13\n")
    need(m["provenance.txt"]==(prefix+"".join(WRAPPER_DIGESTS[p]+"  "+p+"\n" for p in (HELPER,WORKFLOW_PATH,INVENTORY))).encode(),
         "Wrong exact provenance")
    need(len(set(CASES))==13 and m["jvm-inventory.txt"]==("\n".join(CASES)+"\n").encode(),
         "Wrong/missing/duplicate focused JVM cases")
    need(all(m[k]==v for k,v in HOST.items()),"Wrong host or compile evidence")
    sdk=json.loads(m["android17-sdk.json"],object_pairs_hook=unique)
    need(sdk.get("api_level")==37 and sdk.get("platform")=="android-37.1" and sdk.get("preview") is False,"Wrong SDK")
    for member,count in (("model-package-fixtures.txt",12),("cloud-memory-host.txt",63)):
        need(re.search(rb"^Ran "+str(count).encode()+rb" tests? in [0-9.]+s$",m[member],re.M) and
             m[member].endswith(b"\nOK\n"),"Failed or incomplete host fixtures")
    need(m["missing-runtime-refusal.txt"].endswith(b"ValueError: Runtime AAR digest differs from approved diagnostic\n"),
         "Missing model runtime refusal")
    return {"scope":"V19_FOCUSED_JVM_PRIOR_EVIDENCE_ONLY","source":SOURCE,"tree":TREE,
            "reuse_product_source":SUCCESSOR,"reuse_product_tree":SUCCESSOR_TREE,
            "jvm_inventory_sha256":sha(m["jvm-inventory.txt"]),"focused_jvm_cases":13,
            "full_security_prerequisite_satisfied":False,"v20_compiled":False}

def verify_content(payload):
    need(type(payload) is bytes and len(payload)==SIZE and sha(payload)==DIGEST,"Wrong exact V19 artifact bytes")
    return parse_content(payload)

def validate_comparison(api,base,head,wanted,status):
    delta=api.get(f"compare/{base}...{head}")
    files=delta.get("files")
    need(delta.get("status")=="ahead" and delta.get("ahead_by")==1 and delta.get("behind_by")==0 and
         delta.get("total_commits")==1 and type(files) is list and len(files)==len(wanted) and
         all(r.get("status")==status and not r.get("previous_filename") for r in files) and
         {r.get("filename"):r.get("sha") for r in files}==wanted,"Wrong exact Git delta")

def validate_git(api,scope):
    need((scope.get("product_source"),scope.get("product_tree"))==(SUCCESSOR,SUCCESSOR_TREE),"Not exact V20 scope")
    source=api.get(f"git/commits/{SOURCE}")
    successor=api.get(f"git/commits/{SUCCESSOR}")
    wrapper=api.get(f"git/commits/{WRAPPER}")
    need(source.get("sha")==SOURCE and source.get("tree",{}).get("sha")==TREE and
         successor.get("sha")==SUCCESSOR and successor.get("tree",{}).get("sha")==SUCCESSOR_TREE and
         [p.get("sha") for p in successor.get("parents",[])]==[SOURCE] and
         wrapper.get("sha")==WRAPPER and wrapper.get("tree",{}).get("sha")==WRAPPER_TREE and
         [p.get("sha") for p in wrapper.get("parents",[])]==[SOURCE],"Wrong exact Git source, parent or tree")
    validate_comparison(api,SOURCE,SUCCESSOR,SUCCESSOR_DELTA,"modified")
    validate_comparison(api,SOURCE,WRAPPER,BLOBS,"added")

def authenticate(api,collector,owner,scope):
    validate_git(api,scope)
    run=collector.owner_run(api,RUN,WRAPPER,WRAPPER_TREE,BRANCH,WORKFLOW_PATH,completed=True)
    need(run["workflow_id"]==WORKFLOW and run["run_attempt"]==1 and
         all(owner(run.get(k)) for k in ("actor","triggering_actor")),"Wrong compiler owner/original attempt")
    job=collector.successful(collector.jobs(api,run,1)["jobs"],JOB_NAME,STEPS)
    artifact=collector.artifact_for(collector.pages(api,f"actions/runs/{RUN}/artifacts","artifacts"),NAME)
    need(job["id"]==JOB and artifact["id"]==ARTIFACT and artifact["size_in_bytes"]==SIZE and
         artifact["digest"]=="sha256:"+DIGEST,"Wrong compiler job/artifact")
    payload,_=collector.authenticate_artifact(api,run,job,artifact,NAME,UPLOAD)
    result=verify_content(payload)
    need(api.get(f"actions/runs/{RUN}")==run,"Compiler run changed")
    return {**result,"run_id":RUN,"job_id":JOB,"artifact_id":ARTIFACT,"artifact_sha256":DIGEST}
