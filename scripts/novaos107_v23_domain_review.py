"""Exact source continuity for independent corrected Build107 domain review (not full certification)."""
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
    "app/src/main/java/uk/co/traynor/privategallery/home2/TaskAssistantLocalReview.kt": "dd8720395e50e2b3ace9647a3865eb9680fa5b41",
    "app/src/main/java/uk/co/traynor/privategallery/ui/PhotoEditor.kt": "5893ffc8383c1d3282a6ea0521d990357b7a3faa"
}
RELEASE={
    ".github/workflows/release.yml": "672026668c6be0dcd3c2b9b6326312eebfb254b8",
    ".github/workflows/novaos-publish-verified.yml": "c76dcb50fcc6c7c3d7bcfb28f2ccd3fe28cece84",
    ".github/workflows/novaos-build100-protected.yml": "eb1ec4fffd80bce3112480fdd1a3fb04886cf867",
    ".github/workflows/novaos-build100-publication.yml": "65033afddfd2cc73af4c736d5ad384aca1fcf867",
    "scripts/verify_permanent_signer.sh": "1e19598afd1902abca7ec315e8f1993450a079ab"
}

# Exactly the reviewed V14 correction applied once to frozen V23. No path removal,
# policy expansion, build-control, or product feature churn is admitted.
FROZEN_V23 = "45bfd6d3bd332e8a409dfa043df01da1d93296b7"
FROZEN_V23_TREE = "26d23deb7f6bae282ef942ae458c528e7f7ebfdd"
CORRECTED_PRODUCT = "d1833589e5601be50ca503d6ca79424d26bfd96c"
CORRECTED_TREE = "79eff505cc205ab8d2f2ea688327dd6e2a60c364"
CORRECTIVE_PATHS = {
    "app/src/androidTest/java/uk/co/traynor/privategallery/core/backup/BackupUi62Test.kt": ("M", "022d2c40ae4537ccdc5d584d77a6771191a7b6e2"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/core/browser/hidden/HiddenPrivateAppsLive178Test.kt": ("M", "7e4cc18b480a6b0a68e3bd6a7151659fd70f8329"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/home2/CompanionReminder107UiTest.kt": ("M", "96a29e2b73fa48e7b43b01a86be5d65b3a2d799c"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/home2/NovaTaskReminderRestart107Test.kt": ("M", "06ff2b8ccc3a2928e39306189291f28f868c3234"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/home2/ReminderCertificationFixture.kt": ("A", "b2554091c1a8b760ecf9aa31484f7952817209d3"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/launcher/GuardianAdaptiveActionUiTest.kt": ("M", "443dac087d46da4a2a8d784097ffe29b0cdf2868"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/launcher/LauncherThemesStudioUiTest.kt": ("M", "a22cf93dccff9e8c7ae713e2b64d3f85bd67dadc"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/launcher/LauncherWidgetFixture70.java": ("M", "68c31565655cd5d28f0b85367587d7a5d17b932b"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/launcher/NovaLauncherPlatform70Test.kt": ("M", "ababc8fda40462d9cafa0b4c1169b5acdfeffc8c"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/launcher/WhatsUpLauncherTest.kt": ("M", "a25c94955ce56449948c6affe9a10eaab6cb4418"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/NotificationCentreAndroid17Test.kt": ("M", "9a4c778f085bcb75f5a1c6719b414d362f36fc76"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/NovaUtilitiesApi37Test.kt": ("M", "aa34e082aa9d3d620c417cde3c489bcf4f05713f"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/ui/AiEditorProfessionalTest.kt": ("M", "166e954cb980b54a21aa28fb39f4e41b492a179d"),
    "app/src/androidTest/java/uk/co/traynor/privategallery/ui/PhoneDeletionResultTest.kt": ("M", "1f7f532ec69adcdb3a89a418f0fa5d6372ab341a"),
    "app/src/main/java/uk/co/traynor/privategallery/core/camera/VaultCameraController.kt": ("M", "051a35d06572f442e47d07f6b00498dd2f47840c"),
    "app/src/main/java/uk/co/traynor/privategallery/home2/BackupUi.kt": ("M", "91762b69b813d9519e8a922b5a3f62a9fdcf8936"),
    "app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherSetup.kt": ("M", "cf547b5332848acb974fcd7dc1b6503183f79d82"),
    "app/src/main/java/uk/co/traynor/privategallery/ui/PhotoEditor.kt": ("M", "5893ffc8383c1d3282a6ea0521d990357b7a3faa"),
    "app/src/main/res/raw/discover_roadmap.json": ("M", "8fc666d321cbfeed994362d653d80e0674809418"),
}
RETAINED = {
    "docs/novaos2/BUILD107_REQUIREMENT_LEDGER.md": "e16871566d2ea513be854ed01cee71d61b43395b",
    "docs/novaos2/BUILD107_WAVE_E_MASTER.md": "515e1c9b32ad93135a974c7fb7fd027418b5b40f",
    "docs/novaos107/build107-required-coverage-inventory.json": "76bafdd2736a6c0754c7fad188ef97d7a5053b87",
    "docs/novaos107/WAVE_E_CONTINUATION_CHECKPOINT.md": "79cda84c09c89e15492cc53f21dbc07df7332789",
    "app/src/main/java/uk/co/traynor/privategallery/novaos2/OwnerAcceptance.kt": "659697d54037c315b47c6f481d68ef2767057c90",
    "app/src/test/java/uk/co/traynor/privategallery/novaos2/OwnerAcceptanceTest.kt": "b21cf9b68dcbae6f5656b4e7fd85b6a811771b42",
}

def verify(repo,scope,git):
    product=scope["product_source"]
    baseline=scope["baseline_source"]
    require(product==PIN["source"]==CORRECTED_PRODUCT and scope["product_tree"]==PIN["tree"]==CORRECTED_TREE,
            "Wrong corrected Build107 domain review scope")
    require(git(repo,"rev-parse",f"{FROZEN_V23}^{{tree}}").decode().strip()==FROZEN_V23_TREE
            and git(repo,"rev-parse",f"{product}^").decode().strip()==FROZEN_V23,
            "Corrected product does not have exact frozen V23 parent")
    expected = b"".join(status.encode()+b"\0"+path.encode()+b"\0"
                        for path,(status,_) in sorted(CORRECTIVE_PATHS.items()))
    require(git(repo,"diff","--name-status","--no-renames","-z",FROZEN_V23,product)==expected,
            "Corrected scope contains a missing, extra, renamed or unreviewed path")
    def pin(source,path,sha):
        require(git(repo,"rev-parse",f"{source}:{path}").decode().strip()==sha,
                "Reviewed domain Git source differs: "+path)
    for path,(_,sha) in CORRECTIVE_PATHS.items():
        pin(product,path,sha)
        pin("HEAD",path,sha)
    for path,sha in RETAINED.items():
        pin(FROZEN_V23,path,sha)
        pin(product,path,sha)
        pin("HEAD",path,sha)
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
