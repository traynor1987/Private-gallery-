"""One isolated Build 105 -> 106 migration with a disposable signer; never a release receipt."""
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import time
from novaos_build106_offline import guest_report, witness

from novaos_build100_baseline import APK, digest_file
from novaos_build100_intake import require, git
from novaos_build106_rehearsal_inputs import (
    COMPOSE_INIT_SHA256, compile_unsigned_release, trusted_worktree, unsigned_apk,
)
from novaos_build106_rehearsal_runtime import (
    PACKAGE, TEST, RUNNER, HOME, adb, shell, phase, disposable_device, home_activity,
    installed_identity, check_fixture_manifest, check_original_signature,
    passing_transcript, report_phase_failure, CERTIFICATE,
)
from novaos_build106_release_assets import BASELINE_SHA256, verify_assets
from prepare_novaos_build106_rehearsal_fixture import (
    BASELINE, BASELINE_TREE, CANDIDATE, CANDIDATE_TREE, fixture_sources, FIXTURE_PATH,
)
from novaos_security_shard_runtime import verify_compose_seed
from verify_signed_upgrade1711 import verify as verify_payload

BRANCH = "refs/heads/diagnostic/build106-disposable-focus-v6"
WORKFLOW = ".github/workflows/novaos-build106-disposable-upgrade.yml"

def context():
    required = {"GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted",
                "GITHUB_REPOSITORY_ID": "1374324372", "GITHUB_REPOSITORY": "traynor1987/Private-gallery-",
                "GITHUB_REF": BRANCH, "GITHUB_EVENT_NAME": "push", "GITHUB_RUN_ATTEMPT": "1",
                "GITHUB_ACTOR_ID": "16270479", "GITHUB_ACTOR": "traynor1987",
                "GITHUB_TRIGGERING_ACTOR": "traynor1987", "GITHUB_JOB": "diagnose"}
    require(all(os.environ.get(k) == v for k, v in required.items()), "Not the single authorized diagnostic lane")
    require(os.environ.get("GITHUB_SHA") == os.environ.get("GITHUB_WORKFLOW_SHA")
            and os.environ.get("GITHUB_WORKFLOW_REF") == "traynor1987/Private-gallery-/" + WORKFLOW + "@" + BRANCH,
            "Diagnostic workflow must use its exact pushed source")
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    require(event.get("created") is True and event.get("before") == "0" * 40
            and event.get("after") == os.environ["GITHUB_SHA"]
            and event.get("sender", {}).get("id") == 16270479, "Only the owner’s initial branch creation is admitted")
    require(not Path(".novaos-build106-rehearsal-approval").exists(), "Protected marker forbidden")
    require(not any(name in os.environ for name in
                    ("KEYSTORE_BASE64", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD", "PRODUCTION_UPGRADE"))
            and not any(name.startswith(("ORG_GRADLE_PROJECT_PRIVATE_GALLERY_", "PRIVATE_GALLERY_SIGNING_"))
                        for name in os.environ), "Production signing context forbidden")

def execute(*args, **kw):
    return subprocess.run(args, check=True, timeout=kw.pop("timeout", 3600), **kw)

def replace_once(data, old, new):
    require(data.count(old) == 1, "Diagnostic fixture insertion point differs")
    return data.replace(old, new)

# The diagnostic-only marker simulates the preceding updater's persisted handoff.
# Never used by, or added to, either production application or the protected fixture.
PRIME = b'''    @Test fun diagnosticPrimeWelcome() {
        guard()
        assertEquals(baselineCode, context.packageManager.getPackageInfo(context.packageName, 0).versionCode)
        val prefs = context.getSharedPreferences("private-gallery-settings", 0)
        assertFalse(prefs.contains("update-install-target"))
        check(prefs.edit().putLong("update-install-target", candidateCode.toLong()).commit())
    }

'''
PROBE = b'''    /** Diagnostic only: observe the exact focused post-update dialog, including virtual Compose nodes. */
    private fun diagnosticAcknowledgeWelcome(): Boolean {
        val tag = "Nova106Diag"
        val prefs = context.getSharedPreferences("private-gallery-settings", 0)
        val target = prefs.getLong("update-install-target", 0)
        val pending = prefs.getLong("update-welcome-pending", 0)
        val seen = prefs.getLong("update-welcome-seen", 0)
        android.util.Log.i(tag, when {
            target != 0L && target != candidateCode.toLong() -> "WELCOME_HANDOFF_TARGET_OTHER"
            target == 0L && pending == candidateCode.toLong() && seen < candidateCode.toLong() -> "WELCOME_HANDOFF_TARGET_CONSUMED_PENDING_EXACT"
            seen >= candidateCode.toLong() -> "WELCOME_HANDOFF_ALREADY_SEEN"
            pending == candidateCode.toLong() -> "WELCOME_HANDOFF_PENDING_EXACT"
            else -> "WELCOME_HANDOFF_NOT_PENDING"
        })
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val info = automation.serviceInfo
        val oldFlags = info.flags
        val windowFlag = android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        try {
            if ((oldFlags and windowFlag) == 0) {
                info.flags = oldFlags or windowFlag
                automation.serviceInfo = info
            }
            val focused = automation.windows.filter { it.isFocused }
            if (focused.size != 1) {
                android.util.Log.i(tag, if (focused.isEmpty()) "WELCOME_WINDOW_FOCUS_ZERO" else "WELCOME_WINDOW_FOCUS_MULTIPLE")
                return false
            }
            val window = focused.single()
            if (window.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) {
                android.util.Log.i(tag, "WELCOME_WINDOW_OTHER_TYPE")
                return false
            }
            val root = window.root
            if (root == null) {
                android.util.Log.i(tag, "WELCOME_ROOT_ABSENT")
                return false
            }
            if (root.packageName?.toString() != context.packageName || root.windowId != window.id) {
                android.util.Log.i(tag, "WELCOME_ROOT_OTHER_PACKAGE_OR_WINDOW")
                return false
            }
            android.util.Log.i(tag, "WELCOME_ROOT_TARGET_PACKAGE")
            // Compose exposes virtual descendants; the framework text-query API need not enumerate them.
            val nodes = mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
            val queue = java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>()
            val visited = mutableSetOf<android.view.accessibility.AccessibilityNodeInfo>()
            val parents = mutableMapOf<android.view.accessibility.AccessibilityNodeInfo, android.view.accessibility.AccessibilityNodeInfo>()
            queue.add(root)
            val deadline = SystemClock.uptimeMillis() + 1_000L
            while (queue.isNotEmpty()) {
                if (nodes.size >= 256 || SystemClock.uptimeMillis() >= deadline) {
                    android.util.Log.i(tag, "WELCOME_TREE_INCOMPLETE")
                    return false
                }
                val node = queue.removeFirst()
                if (!visited.add(node) || node.windowId != window.id || node.packageName?.toString() != context.packageName) {
                    android.util.Log.i(tag, "WELCOME_TREE_SCOPE_CHANGED")
                    return false
                }
                nodes.add(node)
                val childCount = node.childCount
                if (childCount > 256 - nodes.size - queue.size) {
                    android.util.Log.i(tag, "WELCOME_TREE_INCOMPLETE")
                    return false
                }
                for (index in 0 until childCount) {
                    val child = node.getChild(index)
                    if (child == null) {
                        android.util.Log.i(tag, "WELCOME_TREE_INCOMPLETE")
                        return false
                    }
                    parents[child] = node
                    queue.add(child)
                }
            }
            fun exact(label: String) = nodes.filter { it.text?.toString() == label && it.isVisibleToUser }
            fun count(label: String, size: Int) {
                val suffix = if (size == 0) "ZERO" else if (size == 1) "ONE" else "MULTIPLE"
                android.util.Log.i(tag, label + "_" + suffix)
            }
            val title = exact("Welcome to NovaOS")
            val body = exact("2.5.0 \xc2\xb7 Build 106 is installed.")
            val home = exact("Home")
            val news = exact("What\xe2\x80\x99s New")
            count("WELCOME_TREE_TITLE", title.size)
            count("WELCOME_TREE_BODY", body.size)
            count("WELCOME_TREE_HOME", home.size)
            count("WELCOME_TREE_NEWS", news.size)
            // Compare the old search, without relying on it or logging arbitrary UI text.
            val legacyTitle = runCatching {
                root.findAccessibilityNodeInfosByText("Welcome to NovaOS").orEmpty().count {
                    it.windowId == window.id && it.packageName?.toString() == context.packageName &&
                        it.text?.toString() == "Welcome to NovaOS" && it.isVisibleToUser
                }
            }.getOrNull()
            if (legacyTitle == null) android.util.Log.i(tag, "WELCOME_LEGACY_TITLE_UNAVAILABLE")
            else count("WELCOME_LEGACY_TITLE", legacyTitle)
            if (title.size != 1 || body.size != 1 || home.size != 1 || news.size != 1) return false
            if ((target != 0L && target != candidateCode.toLong()) || pending != candidateCode.toLong() || seen >= candidateCode.toLong()) return false
            android.util.Log.i(tag, "WELCOME_EXACT_LABELS_OBSERVED")
            val label = home.single()
            fun actionable(node: android.view.accessibility.AccessibilityNodeInfo) =
                node.isVisibleToUser && node.isEnabled && node.isClickable &&
                    node.actionList.any { it.id == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK }
            // Compose may expose the text and clickable semantics on separate virtual nodes.
            fun contained(node: android.view.accessibility.AccessibilityNodeInfo,
                          ancestor: android.view.accessibility.AccessibilityNodeInfo): Boolean {
                var next: android.view.accessibility.AccessibilityNodeInfo? = node
                repeat(256) {
                    if (next == ancestor) return true
                    next = parents[next ?: return false] ?: return false
                }
                return false
            }
            val chain = mutableListOf(label)
            repeat(3) { parents[chain.last()]?.let { chain.add(it) } }
            val eligible = chain.filter { candidate ->
                actionable(candidate) && nodes.filter { contained(it, candidate) }.all { child ->
                    (!child.isVisibleToUser ||
                        (child.text.isNullOrBlank() || child.text.toString() == "Home") &&
                        (child.contentDescription.isNullOrBlank() || child.contentDescription.toString() == "Home")) &&
                        (child == candidate || !actionable(child))
                }
            }
            if (eligible.size != 1) {
                android.util.Log.i(tag, "WELCOME_BUTTON_UNAVAILABLE")
                return false
            }
            val button = eligible.single()
            val current = automation.windows.filter { it.isFocused }.singleOrNull()
            val currentTarget = prefs.getLong("update-install-target", 0)
            val currentPending = prefs.getLong("update-welcome-pending", 0)
            val currentSeen = prefs.getLong("update-welcome-seen", 0)
            if (current == null || current.id != window.id || current.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION ||
                (currentTarget != 0L && currentTarget != candidateCode.toLong()) ||
                currentPending != candidateCode.toLong() || currentSeen >= candidateCode.toLong() ||
                !label.refresh() || label.windowId != window.id || label.packageName?.toString() != context.packageName ||
                label.text?.toString() != "Home" || !label.isVisibleToUser) {
                android.util.Log.i(tag, "WELCOME_BUTTON_SCOPE_CHANGED")
                return false
            }
            var cursor = label
            repeat(chain.indexOf(button)) {
                val parent = cursor.parent
                if (parent == null || parent != parents[cursor] || parent.windowId != window.id ||
                    parent.packageName?.toString() != context.packageName) return false
                cursor = parent
            }
            if (cursor != button || !button.refresh() || button.windowId != window.id ||
                button.packageName?.toString() != context.packageName || !actionable(button)) {
                android.util.Log.i(tag, "WELCOME_BUTTON_SCOPE_CHANGED")
                return false
            }
            android.util.Log.i(tag, "WELCOME_OBSERVED_WHILE_ACTIVITY_UNFOCUSED")
            val clicked = button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            android.util.Log.i(tag, if (clicked) "WELCOME_HOME_CLICKED" else "WELCOME_CLICK_REJECTED")
            return clicked
        } finally {
            if (info.flags != oldFlags) {
                info.flags = oldFlags
                automation.serviceInfo = info
            }
        }
    }

'''
# Python bytes only; escaped UTF-8 separator above belongs to the generated Kotlin source.
def instrument(base):
    base = replace_once(base, b"    @Test fun verify() {", PRIME + b"    @Test fun verify() {")
    base = replace_once(base, b"    private fun verifyProductionLauncher(previousHome: String) {",
                        PROBE + b"    private fun verifyProductionLauncher(previousHome: String) {")
    base = replace_once(base, b"            var verified = false\n", b"            var verified = false\n            var welcomeClicked = false\n")
    base = replace_once(base, b"                if (!verified) SystemClock.sleep(50)\n",
                        b'''                if (!verified && started != null && !welcomeClicked) {
                    welcomeClicked = diagnosticAcknowledgeWelcome()
                }
                if (!verified) SystemClock.sleep(50)
''')
    base = replace_once(base, b'            assertTrue("Production HOME activity resumed with window focus',
                        b'''            android.util.Log.i("Nova106Diag", if (started != null) "HOME_RESUMED_OBSERVED" else "HOME_RESUMED_NOT_OBSERVED")
            if (verified && welcomeClicked) android.util.Log.i("Nova106Diag", "ACTIVITY_FOCUS_VERIFIED_AFTER_WELCOME")
            assertTrue("Production HOME activity resumed with window focus''')
    return base

def sign(tools, root, original, output, password, env):
    execute(tools / "zipalign", "-f", "-P", "16", "4", original, root / "aligned.apk", timeout=120)
    execute(tools / "apksigner", "sign", "--ks", root / "disposable.p12", "--ks-key-alias", "diagnostic",
            "--ks-pass", "env:NOVA_DIAG_KEY_PASSWORD", "--key-pass", "env:NOVA_DIAG_KEY_PASSWORD",
            "--min-sdk-version", "24", "--v1-signing-enabled", "false", "--v2-signing-enabled", "true", "--v3-signing-enabled", "true",
            "--v4-signing-enabled", "false", "--out", output, root / "aligned.apk",
            env={**env, "NOVA_DIAG_KEY_PASSWORD": password}, timeout=180)
    verify_payload(original, output)
    execute(tools / "zipalign", "-c", "-P", "16", "4", output, timeout=90)
    report = subprocess.check_output([tools / "apksigner", "verify", "--min-sdk-version", "24",
                                      "--verbose", "--print-certs", output], text=True, timeout=120)
    certs = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$", report, re.M)
    require(len(certs) == 1 and certs[0] != CERTIFICATE
            and "Number of signers: 1" in report
            and "Verified using v2 scheme (APK Signature Scheme v2): true" in report
            and "Verified using v3 scheme (APK Signature Scheme v3): true" in report,
            "Expected one disposable nonproduction v2/v3 signer")
    return certs[0]

def build(root, tools):
    repo = Path.cwd()
    source, baseline = root / "source", root / "baseline-source"
    trusted_worktree(source, CANDIDATE, CANDIDATE_TREE)
    trusted_worktree(baseline, BASELINE, BASELINE_TREE)
    verify_assets(root / "baseline", tools, BASELINE_SHA256, baseline=True)
    init = root.parent / "novaos100-compose-seed.gradle"
    require(init.is_file() and not init.is_symlink() and digest_file(init) == COMPOSE_INIT_SHA256,
            "Unexpected Compose init script")
    verify_compose_seed(root.parent / "novaos100-compose-seed")
    for path in ("gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties"):
        require((source / path).read_bytes() == (baseline / path).read_bytes(), "Unexpected Gradle wrapper")
    env = {k: v for k, v in os.environ.items()
           if k not in {"GH_TOKEN", "GITHUB_TOKEN", "KEYSTORE_BASE64", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD"}
           and not k.startswith(("ORG_GRADLE_PROJECT_PRIVATE_GALLERY_", "PRIVATE_GALLERY_SIGNING_"))}
    for path, data in fixture_sources(repo).items():
        target = baseline / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(instrument(data) if path == FIXTURE_PATH else data)
    execute("bash", ".github/scripts/retry_gradle_plugin_resolution.sh", "--init-script", init,
            cwd=baseline, env=env, timeout=1200)
    execute("./gradlew", "--init-script", init, "assembleDebugAndroidTest", "--no-daemon",
            "-Pkotlin.incremental=false", "--console=plain", cwd=baseline, env=env)
    original = compile_unsigned_release(source, init, env)
    require((source / "app/build.gradle.kts").read_bytes() == original
            and not git(source, "diff", "--name-only"), "Certified source altered")
    unsigned = source / "app/build/outputs/apk/release/app-release-unsigned.apk"
    unsigned_apk(unsigned, tools)
    compiled = baseline / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    check_fixture_manifest(tools, compiled)
    password = secrets.token_hex(24)
    execute("keytool", "-genkeypair", "-keystore", root / "disposable.p12", "-storetype", "PKCS12",
            "-storepass:env", "NOVA_DIAG_KEY_PASSWORD", "-keypass:env", "NOVA_DIAG_KEY_PASSWORD",
            "-alias", "diagnostic", "-dname", "CN=Disposable Build 106 diagnostic only",
            "-keyalg", "RSA", "-keysize", "3072", "-validity", "2",
            env={**env, "NOVA_DIAG_KEY_PASSWORD": password}, timeout=120,
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        certs = {sign(tools, root, a, root / b, password, env) for a, b in
                 ((root / "baseline" / APK, "baseline.apk"), (unsigned, "candidate.apk"),
                  (compiled, "instrumentation.apk"))}
        require(len(certs) == 1, "Disposable signer mismatch")
        print("DIAGNOSTIC: all three verified APK payloads use the same nonproduction certificate.", flush=True)
    finally:
        (root / "disposable.p12").unlink(missing_ok=True)
        (root / "aligned.apk").unlink(missing_ok=True)

def original_home_focus_evidence(home, windows, power):
    """Classify a bounded snapshot without printing raw window titles or dumps."""
    component_pattern = r"[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+"
    def normalize(component):
        package, activity = component.split("/", 1)
        return package + "/" + (package + activity if activity.startswith(".") else activity)

    # PowerManagerService prints the global wakefulness in the top-level state
    # section; later notifier/group telemetry is not the authoritative field.
    lines = power.splitlines()
    starts = [i for i, line in enumerate(lines) if line == "Power Manager State:"]
    ends = [i for i, line in enumerate(lines) if line == "Settings and Configuration:"]
    scoped = len(starts) == len(ends) == 1 and starts[0] < ends[0]
    def fields(values):
        return [line.strip().removeprefix("mWakefulness=") for line in values
                if line.strip().startswith("mWakefulness=")]
    awake = fields(lines[starts[0] + 1:ends[0]]) if scoped else []
    evidence = {"power": awake[0] if len(awake) == 1 and awake[0] in
                ("Awake", "Asleep", "Dreaming", "Dozing") else "UNKNOWN_OR_AMBIGUOUS",
                "power_state_section": "UNIQUE" if scoped else "MISSING_OR_AMBIGUOUS",
                "wakefulness_field_count": len(fields(lines)),
                "global_wakefulness_field_count": len(awake)}
    def result(reason):
        return {"reason": reason, **evidence}

    if not re.fullmatch(component_pattern, home):
        return result("HOME_COMPONENT_INVALID")
    evidence["expected_home"] = home
    if "Application Not Responding" in windows:
        return result("ANR_MARKER")
    # DisplayContent.dump emits one mCurrentFocus per display, not per device.
    displays = {}
    current = None
    for raw in windows.splitlines():
        line = raw.strip()
        if line.startswith("Display: mDisplayId="):
            match = re.fullmatch(r"Display: mDisplayId=([0-9]+)(?: \(organized\))?", line)
            if not match or int(match[1]) in displays:
                return result("DISPLAY_HEADER_INVALID_OR_DUPLICATE")
            current = int(match[1])
            displays[current] = []
        elif line.startswith("mCurrentFocus="):
            if current is None:
                return result("UNSCOPED_FOCUS")
            displays[current].append(line.removeprefix("mCurrentFocus="))
    evidence["display_count"] = len(displays)
    evidence["focus_field_counts"] = [len(displays[key]) for key in sorted(displays)]
    if 0 not in displays:
        return result("DEFAULT_DISPLAY_MISSING")
    if any(len(values) != 1 for values in displays.values()):
        return result("FOCUS_FIELD_MISSING_OR_DUPLICATE")
    if any(values != ["null"] for key, values in displays.items() if key != 0):
        return result("SECONDARY_DISPLAY_FOCUSED")
    focus = displays[0][0]
    if focus == "null":
        return result("DEFAULT_FOCUS_NULL")
    match = re.fullmatch(r"Window\{[a-fA-F0-9]+ u([0-9]+) (.+)\}", focus)
    if not match:
        return result("FOCUS_WINDOW_FORMAT_UNKNOWN")
    if match[1] != "0":
        return result("FOCUS_WRONG_USER")
    if not re.fullmatch(component_pattern, match[2]):
        return result("FOCUS_TITLE_NOT_COMPONENT")
    evidence["focused_component"] = match[2]
    if normalize(match[2]) != normalize(home):
        return result("FOCUS_OTHER_COMPONENT")
    if awake != ["Awake"]:
        return result("POWER_NOT_UNIQUELY_AWAKE")
    return result("CONFIRMED")


def focused_original_home(home, windows, power):
    """Require exact user-0 Home on display 0, no other focus, and awake power."""
    return original_home_focus_evidence(home, windows, power)["reason"] == "CONFIRMED"


def prepare_original_home_focus(home):
    """Only the disposable diagnostic: start the exact fixture from a settled original Home."""
    require(home_activity() == home, "Original Home role differs before focus preflight")
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    shell("input", "keyevent", "KEYCODE_HOME")
    consecutive = 0
    for observation in range(30):
        require(home_activity() == home, "Original Home role changed during focus preflight")
        windows = shell("dumpsys", "window", "displays")
        power = shell("dumpsys", "power")
        evidence = original_home_focus_evidence(home, windows, power)
        print("DIAGNOSTIC: ORIGINAL_HOME_FOCUS_OBSERVATION " +
              json.dumps({"poll": observation + 1, **evidence}, sort_keys=True), flush=True)
        consecutive = consecutive + 1 if evidence["reason"] == "CONFIRMED" else 0
        if consecutive == 2:
            require(home_activity() == home, "Original Home role changed at focus admission")
            print("DIAGNOSTIC: ORIGINAL_HOME_FOCUS_CONFIRMED", flush=True)
            return
        if observation != 29:
            time.sleep(1)
    raise ValueError("Original Home never acquired stable window focus")


def exercise(root, tools):
    baseline, candidate, fixture = (digest_file(root / name) for name in
                                    ("baseline.apk", "candidate.apk", "instrumentation.apk"))
    # No external access; only synthetic local fixture contents.
    witness()
    with disposable_device() as home:
        guest_report(shell)
        adb("logcat", "-c")
        try:
            adb("install", root / "baseline.apk")
            adb("install", root / "instrumentation.apk")
            shell("svc", "power", "stayon", "true")
            phase("seed", baseline, fixture)
            print("DIAGNOSTIC: seed PASS", flush=True)
            shell("cmd", "package", "set-home-activity", "--user", "0", HOME)
            phase("default_before", baseline, fixture)
            name = PACKAGE + ".upgrade.UpgradeFixtureTest#diagnosticPrimeWelcome"
            log = shell("am", "instrument", "-w", "-r", "-e", "baselineCode", "105",
                        "-e", "candidateCode", "106", "-e", "class", name, RUNNER)
            try:
                passing_transcript(log, {name})
            except ValueError:
                report_phase_failure("diagnostic_prime", name, log)
                raise
            installed_identity(baseline, fixture, 105)
            adb("install", "-r", root / "candidate.apk")
            phase("default_upgrade", candidate, fixture)
            shell("am", "force-stop", PACKAGE)
            phase("default_restart", candidate, fixture)
            shell("cmd", "package", "set-home-activity", "--user", "0", home)
            require(home_activity() == home, "Original Home was not restored")
            prepare_original_home_focus(home)
            print("DIAGNOSTIC: entering exact verify phase", flush=True)
            phase("verify", candidate, fixture)
            print("DIAGNOSTIC: populated verify PASS", flush=True)
            shell("am", "force-stop", PACKAGE)
            prepare_original_home_focus(home)
            phase("after_restart", candidate, fixture)
            require(home_activity() == home, "Home not restored after restart")
            attempt = subprocess.run(["adb", "install", "--no-streaming", "-r", root / "baseline.apk"],
                                     capture_output=True, text=True, timeout=240)
            require(attempt.returncode != 0 and "INSTALL_FAILED_VERSION_DOWNGRADE" in attempt.stdout + attempt.stderr,
                    "Disposable Android downgrade was not rejected")
            installed_identity(candidate, fixture, 106)
            witness()
            print("DIAGNOSTIC: restart and downgrade rejection PASS; not a protected release receipt.", flush=True)
        finally:
            marker_names = {"WELCOME_OBSERVED_WHILE_ACTIVITY_UNFOCUSED", "WELCOME_HOME_CLICKED",
                            "ACTIVITY_FOCUS_VERIFIED_AFTER_WELCOME", "HOME_RESUMED_OBSERVED",
                            "HOME_RESUMED_NOT_OBSERVED", "WELCOME_ROOT_ABSENT",
                            "WELCOME_ROOT_OTHER_PACKAGE_OR_WINDOW", "WELCOME_ROOT_TARGET_PACKAGE",
                            "WELCOME_WINDOW_FOCUS_ZERO", "WELCOME_WINDOW_FOCUS_MULTIPLE",
                            "WELCOME_WINDOW_OTHER_TYPE", "WELCOME_TREE_INCOMPLETE",
                            "WELCOME_TREE_SCOPE_CHANGED", "WELCOME_EXACT_LABELS_OBSERVED",
                            "WELCOME_BUTTON_UNAVAILABLE", "WELCOME_BUTTON_SCOPE_CHANGED", "WELCOME_CLICK_REJECTED",
                            "WELCOME_HANDOFF_TARGET_OTHER", "WELCOME_HANDOFF_ALREADY_SEEN",
                            "WELCOME_HANDOFF_PENDING_EXACT", "WELCOME_HANDOFF_NOT_PENDING",
                            "WELCOME_HANDOFF_TARGET_CONSUMED_PENDING_EXACT",
                            "WELCOME_LEGACY_TITLE_UNAVAILABLE"}
            marker_names.update(prefix + "_" + suffix
                                for prefix in ("WELCOME_TREE_TITLE", "WELCOME_TREE_BODY", "WELCOME_TREE_HOME",
                                               "WELCOME_TREE_NEWS", "WELCOME_LEGACY_TITLE")
                                for suffix in ("ZERO", "ONE", "MULTIPLE"))
            lines = adb("logcat", "-d", "-s", "-v", "raw", "Nova106Diag:I", "*:S").splitlines()
            for marker in sorted({line.strip() for line in lines} & marker_names):
                print("DIAGNOSTIC: " + marker, flush=True)

if __name__ == "__main__":
    context()
    root = Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos106-disposable"
    require(root.is_dir() and not root.is_symlink(), "Unexpected diagnostic root")
    tools = Path(os.environ["ANDROID_HOME"]).resolve() / "build-tools" / "36.0.0"
    require(sys.argv[1:] in (["build"], ["exercise"]), "Expected diagnostic build or exercise")
    (build if sys.argv[1] == "build" else exercise)(root, tools)
