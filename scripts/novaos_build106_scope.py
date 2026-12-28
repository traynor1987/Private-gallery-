"""Bind the owner-gated certification overlay to the accepted Build 106 product."""

from hashlib import sha256
import json
from pathlib import Path
import xml.etree.ElementTree as ET

from novaos_build100_admission import same_repository
from novaos_build100_evidence import unique_receipt_object
from novaos_build100_intake import git, require
from novaos_release_dispatch import owner
from novaos_security_shards import REPO, baseline

PRODUCT = "88fd2d80ae1ef844f070fd18cf13e729b21e51f2"
PRODUCT_TREE = "d015e32604f3a4ed66fd9fbc7ceeb39b27d31c7e"
SHIPPING = "3efedd66dcf23c4e96c80fab0ae64397b521fa88"
SHIPPING_TREE = "517e07402fbbdd8497bee9f10784453fbef716be"
BRANCH = "review/novaos-build106-final-recovery-security"
REVIEW = Path("docs/novaos2/review")
SCOPE = REVIEW / "build106-protected-scope.json"
INVENTORY = REVIEW / "build106-security-inventory.json"
ANDROID = "{http://schemas.android.com/apk/res/android}"
TEST_ROOT = "app/src/androidTest/java/uk/co/traynor/privategallery"
OVERLAY = {
    "app/src/androidTest/java/uk/co/traynor/privategallery/ui/EvidenceSaf179Test.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/core/browser/hidden/HiddenVpnLive1762Test.kt",
    "scripts/hidden_vpn_fixture1762.py",
    "scripts/tests/test_hidden_vpn_fixture1762.py",
    ".github/workflows/novaos-security-shards.yml",
    "app/src/androidTest/java/uk/co/traynor/privategallery/CalculatorMainSecurity62Test.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/HiddenMainBrowserLifecycle1762Test.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/HiddenSpaceAppsTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/HiddenSpaceDashboardUiTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/IsolatedHomeStorageRule.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/LauncherWorkspace70Test.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/LegacyWorkspaceTestFixture.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/NovaBrowserApps17102Test.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/NovaNavigation17101Test.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/Pre33Recents1751Test.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/core/home2/MindForegroundLifecycleTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/core/home2/WallpaperUiTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/core/messaging/WhatsUpSmsComposerTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/home2/ArcadeUiTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/home2/CalculatorUiTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/home2/SanctuaryUiTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/home2/VisualFoundationTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/intelligence/IntelligenceLauncherUiTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/launcher/NovaLauncher103GridTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/NovaLockScreenStudioUiTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/NovaPrivacyDashboardUiTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/NovaSystemVisualFixtures.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/NovaWaveAIntegrationTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/WaveBNavigationTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/working/WorkingModeUiTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/ui/HiddenHostRoutingTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/ui/HiddenVaultIntegrationTest.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/ui/NovaHomeStatus60Test.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/ui/NovaPrivateAppColdLaunch59Test.kt",
    "app/src/androidTest/java/uk/co/traynor/privategallery/ui/PrivateAppMainActivityAcceptanceTest.kt",
    "docs/novaos2/review/build106-protected-scope.json",
    "docs/novaos2/review/build106-security-inventory.json",
    "scripts/collect_novaos_security_shards.py",
    "scripts/no_secret_scan.sh",
    "scripts/novaos_build106_scope.py",
    "scripts/novaos_security_companions.py",
    "scripts/novaos_security_shard_evidence.py",
    "scripts/novaos_security_shard_runtime.py",
    "scripts/run_novaos_security_shard.sh",
    "scripts/tests/test_novaos_security_shard_wiring.py",
    "scripts/verify_novaos_security_context.sh",
    "tests/home2/verify_space_preferences.py",
}
PRIOR_PLAN = "70f38f1bfb6a0c35b33934e9c6afd0aee02ec716bd6e7b4f2656e38349d4ee8d"
PRIOR_CASES = {
    "android": (1416, "6e54716df48983d5c3c3bde79ca99921486a9423b363b08e7aace7820736bdd2"),
    "jvm": (901, "94bd1fc9391e549b2e205774a9f9ce0b3aa315439c2674ade69da279d9dea5d4"),
}
# These names were already migrated and certified in Build 105.
HISTORICAL_JVM_NAMES = {
    "uk.co.traynor.privategallery.core.guardian.GuardianNoticePolicyTest#whatsUpBrandOnlyOverridesWhatsAppDestinationsAndNeverRelaxesLockScreenPrivacy":
    "uk.co.traynor.privategallery.core.guardian.GuardianNoticePolicyTest#whatsUpBrandSettingDefaultsToGuardianAndPreservesLockScreenPrivacy",
    "uk.co.traynor.privategallery.launcher.LauncherWidgetBounds104Test#fixedAxisKeepsSavedFootprintWithoutStretchingTheProvider":
    "uk.co.traynor.privategallery.launcher.LauncherWidgetBounds104Test#fixedAxisAllowsShrinkingAnOversizedLegacyFootprintWithoutClippingTheProvider",
}


def identity_digest(names):
    return sha256("".join(f"{name}\n" for name in sorted(names)).encode()).hexdigest()


def required_cases(inherited):
    record = json.loads((REPO / INVENTORY).read_bytes(), object_pairs_hook=unique_receipt_object)
    require(record.keys() == {"schema", "prior_run", "prior_plan_sha256", "prior_additions", "required_new"}
            and record["schema"] == 1 and record["prior_run"] == 49445522375
            and record["prior_plan_sha256"] == PRIOR_PLAN, "Invalid Build 106 inventory provenance")
    history = baseline()
    result = {}
    for platform, (count, digest) in PRIOR_CASES.items():
        prior, new = (record[field][platform] for field in ("prior_additions", "required_new"))
        for names in (prior, new):
            require(isinstance(names, list) and names == sorted(set(names)) and names
                    and all(name.count("#") == 1 for name in names), "Invalid ordered case identities")
        previous = set(prior) | set(history[platform])
        require(not set(prior).intersection(history[platform]) and len(previous) == count
                and identity_digest(previous) == digest, f"Changed certified Build 105 {platform} identities")
        names = HISTORICAL_JVM_NAMES if platform == "jvm" else {}
        require({names.get(case, case) for case in inherited[platform]} <= previous,
                f"Missing inherited {platform} regressions")
        require(not set(new).intersection(previous), f"Build 106 {platform} additions duplicate certified cases")
        result[platform] = sorted(set(prior) | set(new))
    return result


def scope_pin(repo, source, tree):
    raw = git(repo, "show", f"HEAD:{SCOPE}")
    require((repo / SCOPE).read_bytes() == raw, "Build 106 scope record differs from its Git blob")
    return {"sha256": sha256(raw).hexdigest(), "source": source, "tree": tree,
            "product_source": PRODUCT, "product_tree": PRODUCT_TREE}


def render_scope(repo):
    require(git(repo, "rev-parse", f"{SHIPPING}^{{tree}}", f"{PRODUCT}^{{tree}}").decode().splitlines()
            == [SHIPPING_TREE, PRODUCT_TREE], "Unexpected Build 105 or accepted Build 106 tree")
    require(git(repo, "merge-base", SHIPPING, PRODUCT).decode().strip() == SHIPPING,
            "Build 106 is not descended from the shipping Build 105 baseline")
    delta = git(repo, "diff", "--raw", "--no-abbrev", "--no-renames", "-z", SHIPPING, PRODUCT)
    return {"schema": 1, "shipping_source": SHIPPING, "shipping_tree": SHIPPING_TREE,
            "product_source": PRODUCT, "product_tree": PRODUCT_TREE,
            "product_delta_sha256": sha256(delta).hexdigest(),
            "product_changed_paths": len(delta.split(b"\0")[:-1]) // 2,
            "required_inventory_sha256": sha256((repo / INVENTORY).read_bytes()).hexdigest()}


def verify_unchanged_boundaries(repo):
    app = "app/src/main"
    package = f"{app}/java/uk/co/traynor/privategallery"
    require(not git(repo, "diff", "--name-only", SHIPPING, PRODUCT, "--",
                    f"{package}/core/browser", f"{package}/core/vpn",
                    "app/libs", "gradle", "gradle.properties", "gradlew", "gradlew.bat",
                    "app/src/debug/AndroidManifest.xml"),
            "Inherited browser, VPN, Gradle dependencies or debug variant declarations changed")
    manifest = f"{app}/AndroidManifest.xml"
    previous = ET.fromstring(git(repo, "show", f"{SHIPPING}:{manifest}"))
    current = ET.parse(repo / manifest).getroot()
    for parent, tag, name in ((current, "uses-permission", "android.permission.SET_WALLPAPER"),
                              (current.find("queries"), "package", "uk.co.traynor.speedbuddy")):
        node, = [child for child in parent.findall(tag) if child.get(ANDROID + "name") == name]
        require(node.attrib == {ANDROID + "name": name} and not len(node),
                f"Unexpected manifest addition: {name}")
        parent.remove(node)
    def structure(node):
        return (node.tag, node.attrib, (node.text or "").strip(), tuple(map(structure, node)))
    require(structure(previous) == structure(current), "Changed inherited main manifest declarations")
    release = ET.parse(repo / "app/src/release/AndroidManifest.xml").getroot().find("application")
    require(all(node.get(ANDROID + "enabled") == "false" for node in release),
            "Release SMS-role components must start disabled")
    for cls, permission in (("NativeSmsDeliveryReceiver", "BROADCAST_SMS"),
                            ("NativeMmsNoticeReceiver", "BROADCAST_WAP_PUSH")):
        receiver, = [node for node in release.findall("receiver")
                     if node.get(ANDROID + "name") == ".core.messaging." + cls]
        require(receiver.get(ANDROID + "permission") == "android.permission." + permission,
                f"Missing signature-protected delivery permission: {cls}")


def verify_scope(repo, source, tree):
    require(git(repo, "rev-parse", "HEAD", "HEAD^{tree}", "HEAD^@").decode().splitlines()
            == [source, tree, PRODUCT], "Build 106 control commit must have exactly the accepted product as its parent")
    changed = set(git(repo, "diff", "--no-renames", "--name-only", "-z", PRODUCT, source)
                  .decode().rstrip("\0").split("\0"))
    require(changed == OVERLAY and not git(repo, "diff", "--name-only", "HEAD", "--")
            and not git(repo, "ls-files", "--others", "--exclude-standard"),
            "Build 106 certification may change only its reviewed controls and test harness")
    record = json.loads((repo / SCOPE).read_bytes(), object_pairs_hook=unique_receipt_object)
    require(record == render_scope(repo), "Build 106 scope record differs from the full accepted product delta")
    verify_unchanged_boundaries(repo)
    return scope_pin(repo, source, tree)


def authenticate_scope(api, repo, run, source, tree, event):
    require(all(owner(identity) for identity in (run.get("actor"), run.get("triggering_actor"), event.get("sender")))
            and same_repository(event.get("repository")) and event.get("ref") == f"refs/heads/{BRANCH}"
            and event.get("after") == source and not event.get("deleted") and not event.get("forced"),
            "Build 106 security requires the authenticated owner push and owner retries")
    for commit, expected_tree in ((source, tree), (PRODUCT, PRODUCT_TREE)):
        observed = api.get(f"git/commits/{commit}")
        require(observed.get("sha") == commit and observed.get("tree", {}).get("sha") == expected_tree,
                "Hosted Build 106 Git identity differs from the reviewed source")
    return verify_scope(repo, source, tree)


if __name__ == "__main__":
    source, tree = git(REPO, "rev-parse", "HEAD", "HEAD^{tree}").decode().splitlines()
    print(json.dumps(verify_scope(REPO, source, tree), sort_keys=True))
