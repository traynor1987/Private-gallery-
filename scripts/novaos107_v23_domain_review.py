"""Exact source continuity for independent V23 domain review (not full certification)."""
from novaos107_standard_receipt import require
from novaos107_v23_focused_receipt import PIN

RECOVERY={
    "app/src/main/java/uk/co/traynor/privategallery/core/crypto": "42374b8efa28544f4d57cb8cb25435e3d7ec8e5c",
    "app/src/main/java/uk/co/traynor/privategallery/core/security": "91ab565adb961a343fc5199bf278073dcbe4fe5e",
    "app/src/test/java/uk/co/traynor/privategallery/core/crypto": "0ba229283761d23d0db03a300f01f52033e74dcc",
    "app/src/test/java/uk/co/traynor/privategallery/core/security": "5591261ddd118837e8f29adb1ff2402bca895e2a",
    "app/src/androidTest/java/uk/co/traynor/privategallery/core/security": "0fe656baa6806e0eebebe58d6ab2665926bffbcf"
}
AI={
    "app/src/main/java/uk/co/traynor/privategallery/core/brain/PrimaryMemorySyncJourney.kt": "2dcf2a9ba042761546ecbd5d9072cf097c7a0f29",
    "app/src/main/java/uk/co/traynor/privategallery/core/brain/PrimaryMemorySyncTransport.kt": "95d39e61faefea6dffe265aa3928dfbfe0d65c93",
    "app/src/main/java/uk/co/traynor/privategallery/core/guardian/GuardianCloudJob.kt": "1505b515b8f69296caa3e3dbb2228b164a7dee70",
    "app/src/main/java/uk/co/traynor/privategallery/core/brain/AssistantProvider.kt": "3515770fc15fef4c5a7d5d1792a13af0dcb20934",
    "app/src/main/java/uk/co/traynor/privategallery/intelligence/IntelligenceRequest.kt": "7ad6cee9d31365431ffafd38264f2cb67b7096e8",
    "app/src/main/java/uk/co/traynor/privategallery/home2/NovaNoteLocalSummaryRequest.kt": "6971c2febabc62f41112f7fbe932d88e6ccf8f7b",
    "app/src/main/java/uk/co/traynor/privategallery/home2/NovaNoteLocalExtract.java": "ffa9fae1d9700bf1e2f90d1b9691775db32ac73d",
    "app/src/main/java/uk/co/traynor/privategallery/home2/TaskAssistantLocalReview.kt": "dd8720395e50e2b3ace9647a3865eb9680fa5b41"
}
RELEASE={
    ".github/workflows/release.yml": "672026668c6be0dcd3c2b9b6326312eebfb254b8",
    ".github/workflows/novaos-publish-verified.yml": "c76dcb50fcc6c7c3d7bcfb28f2ccd3fe28cece84",
    ".github/workflows/novaos-build100-protected.yml": "eb1ec4fffd80bce3112480fdd1a3fb04886cf867",
    ".github/workflows/novaos-build100-publication.yml": "65033afddfd2cc73af4c736d5ad384aca1fcf867",
    "scripts/verify_permanent_signer.sh": "1e19598afd1902abca7ec315e8f1993450a079ab"
}

def verify(repo,scope,git):
    product=scope["product_source"]
    baseline=scope["baseline_source"]
    require(product==PIN["source"] and scope["product_tree"]==PIN["tree"],"Wrong V23 domain review scope")
    def pin(source,path,sha):
        require(git(repo,"rev-parse",f"{source}:{path}").decode().strip()==sha,
                "Reviewed domain Git source differs: "+path)
    for path,sha in {**RECOVERY,**RELEASE}.items():
        pin(baseline,path,sha)
        pin(product,path,sha)
        pin("HEAD",path,sha)
    for path,sha in AI.items():
        pin(product,path,sha)
        pin("HEAD",path,sha)
    require(not git(repo,"diff","--name-only",baseline,product,"--",".github/workflows"),
            "Inherited release workflow boundary changed in V23")
    return {"scope":"INDEPENDENTLY_REVIEWED_EXACT_SOURCE_BOUNDARIES_ONLY",
            "recovery":RECOVERY,"ai_local_authority":AI,"signing_publication":RELEASE,
            "focused_artifact_sha256":PIN["artifact_digest"],
            "full_security_prerequisite_satisfied":False}
