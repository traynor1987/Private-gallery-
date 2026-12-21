"""Exact focused Gradle JVM metadata; not full certification test inventory."""
from hashlib import sha256
import json
from xml.etree import ElementTree as ET

CASES=tuple([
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
  "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#onlyRestrictiveEnrollmentThenExactExplicitAskAndRevoke"
])
CLASSES=tuple(sorted({c.split("#")[0] for c in CASES}))
REPORTS=tuple("jvm-TEST-"+c+".xml" for c in CLASSES)
MEMBERS=frozenset((*REPORTS,"jvm-inventory.json"))

def require(ok,message):
    if not ok:
        raise ValueError(message)

def unique(rows):
    out={}
    for k,v in rows:
        require(k not in out,"Duplicate focused JVM inventory key")
        out[k]=v
    return out

def verify(members):
    require(all(n in members for n in MEMBERS),"Missing focused JVM metadata")
    found=[]; hashes={}
    for name,cls in zip(REPORTS,CLASSES):
        b=members[name]
        require(type(b) is bytes and 0<len(b)<=500000 and b"<!DOCTYPE" not in b.upper() and b"<!ENTITY" not in b.upper(),
                "Unsafe focused JVM report")
        suite=ET.fromstring(b)
        rows=suite.findall("testcase")
        require(suite.tag=="testsuite" and suite.get("name")==cls and suite.get("tests")==str(len(rows))
                and all(suite.get(k)=="0" for k in ("failures","errors","skipped")),
                "Nonpassing focused JVM suite")
        require(not any(x.tag in ("failure","error","skipped") for x in suite.iter()),"Nonpassing focused JVM case")
        require(not any((x.text or "").strip() for tag in ("system-out","system-err") for x in suite.iter(tag)),
                "Unexpected JVM report output")
        for row in rows:
            require(row.get("classname")==cls and bool(row.get("name")),"Invalid JVM case identity")
            found.append(cls+"#"+row.get("name"))
        hashes[name]=sha256(b).hexdigest()
    require(len(CASES)==13 and len(set(found))==13 and sorted(found)==sorted(CASES),"Wrong exact focused JVM cases")
    expected={"count":13,"cases":sorted(found),"failures":0,"errors":0,"skipped":0,"report_sha256":hashes}
    raw=members["jvm-inventory.json"]
    require(type(raw) is bytes and 0<len(raw)<=100000,"Invalid focused JVM inventory")
    observed=json.loads(raw,object_pairs_hook=unique)
    require(json.dumps(observed,sort_keys=True,allow_nan=False)==json.dumps(expected,sort_keys=True,allow_nan=False),
            "Focused JVM inventory differs from authenticated reports")
    return {"scope":"EXACT_FOCUSED_JVM_ONLY","focused_jvm_cases":sorted(found),
            "jvm_inventory_sha256":sha256(raw).hexdigest(),"full_jvm_claim":False}
