"""One-to-one independently reviewed Build109 coverage migrations; retain all Build108 cases."""
from hashlib import sha256
import argparse, json, subprocess
from pathlib import Path
from verify_novaos107_retained_inventory import RECORD as RETAINED107, required_current_inventory, unique_pairs
from verify_novaos107_security_continuity import continuous, inventory, require, HEX40

REPO=Path(__file__).resolve().parents[1]
RECORD=REPO/"docs/novaos109/certification-staging/build108-required-coverage.json"
PIN="6eb127b56986e760320dbba64469db5dca7fdea15748022a207a542efe6f2ce8"
SOURCE="e2033c381704b33d1c08d35113c12cc265153087"
BASE="aed34ee7e3f69e29cf5372e7761b76591979e696"
TREE="b92c9226be118fd1a5c0f87f43b4820934f7d712"
BASE_TREE="96ca2e0f25061e0c64db6eb1883190ae0e6073be"
MIGRATIONS={
 "uk.co.traynor.privategallery.core.companion.CompanionOverlayPositionTest#snapsInsideSafeBoundsAndRestoresAcrossResizing":
 ("uk.co.traynor.privategallery.core.companion.CompanionOverlayPositionTest#restoresInteriorPositionAcrossResizing",
 "app/src/test/java/uk/co/traynor/privategallery/core/companion/CompanionOverlayPositionTest.java",
 "11af2882d87caaaa9c1f8b89a0a9d8cc48d4309c","cce338c83ae87a3b3c4b82f9a84023de9da13cfc"),
 "uk.co.traynor.privategallery.intelligence.IntelligenceCommandsTest#greetingWorkClockAndDailyAgendaStayOffline":
 ("uk.co.traynor.privategallery.intelligence.IntelligenceCommandsTest#greetingIsDistinctFromHelpAndLocalCommands",
 "app/src/test/java/uk/co/traynor/privategallery/intelligence/IntelligenceCommandsTest.kt",
 "5510d018e0fabd892a8a58e484f0f4edef2f66bf","89c1b5f33ee0df4d2bdaaff5feecbd41ae67fd3a"),
 "uk.co.traynor.privategallery.launcher.ScopedMessageAdvisoryUiTest#lowerConcernRequiresLowUncertaintyAndNoPatternCues":
 ("uk.co.traynor.privategallery.launcher.ScopedMessageAdvisoryUiTest#uncertaintyAloneIsNotAConcernCue",
 "app/src/test/java/uk/co/traynor/privategallery/launcher/ScopedMessageAdvisoryUiTest.kt",
 "33b9d5e215f500081caf56effa76700a01c64946","e23c3cc0f033c17b8984a7790b09a7bf8cb3bada")
}
def git_identity(ref):
    return subprocess.check_output(["git","-C",str(REPO),"rev-parse",ref],text=True).strip()

def verify_mapping():
    require(git_identity(SOURCE+"^{tree}")==TREE and git_identity(BASE+"^{tree}")==BASE_TREE,"Wrong exact Build109 coverage source")
    for old,(new,path,before,after) in MIGRATIONS.items():
        require(old!=new and git_identity(BASE+":"+path)==before and git_identity(SOURCE+":"+path)==after,
                "Unreviewed JVM identity migration")
    require(len({v[0] for v in MIGRATIONS.values()})==len(MIGRATIONS),"Duplicate migration target")

def migrate_jvm(cases):
    current=set(cases)
    for old,(new,*_) in MIGRATIONS.items():
        if old in current:
            require(new not in current,"Old and replacement both claimed in historic inventory")
            current.remove(old)
            current.add(new)
    require(len(current)==len(set(cases)),"JVM migration changed coverage cardinality")
    return current

def prior_inventory(raw):
    require(sha256(raw).hexdigest()==PIN,"Untrusted full Build108 coverage record")
    p=json.loads(raw,object_pairs_hook=unique_pairs)
    require(p["schema"]==1 and p["scope"]=="historical-build108-preparation-inventory-only-not-certification"
        and p["run"]==51653582784 and p["artifact"]==17795369032
        and p["artifact_sha256"]=="af0bc6dea701c7fa41569a37e09c87da47c0ff2c4e7d1417c50526b43bc24e72"
        and p["plan_sha256"]=="5c8e73c56e2eb1d181b10e214d813798de70f0eca5f1c5201ceb2baf233308da"
        and p["wrapper"]=="d8dc519e467a43ed9414178083d3068b31c14dd2"
        and p["wrapper_tree"]=="590fc35b0f7078eb76c6612d5f567850b3106080"
        and p["product"]==BASE and p["product_tree"]==BASE_TREE,"Wrong Build108 original plan identity")
    android={}
    jvm=set()
    for cls,rows in p["android_by_class"].items():
        for method,fixture in rows:
            case=cls+"#"+method
            require(case not in android,"Duplicate historical Android identity")
            android[case]=fixture
    for cls,rows in p["jvm_by_class"].items():
        for method in rows:
            case=cls+"#"+method
            require(case not in jvm,"Duplicate historical JVM identity")
            jvm.add(case)
    require(len(android)==1661 and len(jvm)==1229 and set(MIGRATIONS)<=jvm,"Historical case inventory changed")
    require(not {v[0] for v in MIGRATIONS.values()}&jvm,"New identities already in historical inventory")
    return android,migrate_jvm(jvm),None

def required_inventory():
    verify_mapping()
    a,j,c=required_current_inventory(RETAINED107.read_bytes())
    j=migrate_jvm(j)
    pa,pj,_=prior_inventory(RECORD.read_bytes())
    for k,v in a.items(): require(k in pa and pa[k]==v,"Historical fixture changed")
    require(j<=pj,"Historical JVM coverage changed")
    return pa,pj,c

def verify_candidate(plan_raw,source,tree,run):
    require(HEX40.fullmatch(source) and HEX40.fullmatch(tree) and type(run) is int and run>0,"Wrong candidate identity")
    p=json.loads(plan_raw,object_pairs_hook=unique_pairs)
    require((p.get("source"),p.get("tree"),p.get("run_id"))==(source,tree,run),"Wrong actual candidate plan")
    required=required_inventory()
    current=inventory(p)
    require(not set(MIGRATIONS)&current[1],"Old JVM identity unexpectedly present alongside intended replacement")
    continuous(required,current)
    return {"scope":"coverage-continuity-only-not-certification","source":source,"tree":tree,"run":run,
            "plan_sha256":sha256(plan_raw).hexdigest(),"build108_inventory_sha256":PIN,
            "required_android":len(required[0]),"required_jvm":len(required[1]),
            "candidate_android":len(current[0]),"candidate_jvm":len(current[1]),"shard_counts":current[2],
            "reviewed_identity_migrations":{k:v[0] for k,v in MIGRATIONS.items()}}

def main():
    p=argparse.ArgumentParser()
    p.add_argument("plan",type=Path)
    p.add_argument("--source",required=True)
    p.add_argument("--tree",required=True)
    p.add_argument("--run",required=True,type=int)
    args=p.parse_args()
    print(json.dumps(verify_candidate(args.plan.read_bytes(),args.source,args.tree,args.run),sort_keys=True,indent=2))
if __name__=="__main__": main()
