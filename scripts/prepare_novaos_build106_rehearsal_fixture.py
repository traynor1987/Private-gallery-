"""Build 105 ABI fixture for the protected 105 -> 106 rehearsal; no signing."""
from hashlib import sha256
from novaos_build100_intake import commit_tree, git, require
from prepare_novaos_build105_rehearsal_fixture import (
    fixture_replacements, historical_adaptations, adapted, VERSION_ADAPTATIONS as PRIOR_ADAPTATIONS,
    FIXTURE, FIXTURE_DIGEST, BUILD_PATH, FIXTURE_PATH, CERTIFICATE, transform,
)

CANDIDATE = "88fd2d80ae1ef844f070fd18cf13e729b21e51f2"
CANDIDATE_TREE = "d015e32604f3a4ed66fd9fbc7ceeb39b27d31c7e"
BASELINE = "3efedd66dcf23c4e96c80fab0ae64397b521fa88"
BASELINE_TREE = "517e07402fbbdd8497bee9f10784453fbef716be"
BASELINE_APK_SHA256 = "97f46c21217482f60f5d8a3be3d310d5250429e6fa3e599a8a5733a633b3faea"
PRIOR_CONTROLS = "3eeb93becb5c2c84c2653263b7480a799b2cf05a"

VERSION_ADAPTATIONS = (
    (b"Build 104 to versionCode 105", b"Build 105 to versionCode 106", 1),
    (b"baselineCode == 104 && candidateCode == 105", b"baselineCode == 105 && candidateCode == 106", 1),
    (b"Build104", b"Build105", 3),
    (b"v2.4.0/", b"v2.5.0/", 1),
    (b"assertEquals(105L,available", b"assertEquals(106L,available", 1),
    (b'assertEquals("2.4.0",available', b'assertEquals("2.5.0",available', 1),
    (b"original=104 candidate=105", b"original=105 candidate=106", 1),
)
ABI_ADAPTATIONS = (
    (b'''        val memory = uk.co.traynor.privategallery.intelligence.IntelligenceMemory(
            true, listOf(uk.co.traynor.privategallery.intelligence.IntelligenceExchange(
                "Synthetic Build 97 question", "Preserve this encrypted answer", false)))
''', b"", 1),
    (b"            workspace.saveMemory(memory)\n", b'''            val memory = uk.co.traynor.privategallery.intelligence.IntelligenceMemory(
                true, listOf(uk.co.traynor.privategallery.intelligence.IntelligenceExchange(
                    "Synthetic Build 97 question", "Preserve this encrypted answer", false)))
            workspace.saveMemory(memory)
''', 1),
    (b"        assertEquals(memory, workspace.memory())\n", b'''        val restored = workspace.memory()
        assertTrue(restored.enabled)
        val exchange = restored.exchanges.single()
        assertEquals("Synthetic Build 97 question", exchange.question)
        assertEquals("Preserve this encrypted answer", exchange.answer)
        assertFalse(exchange.cloud)
        if (!seed) assertNull(exchange.javaClass.getMethod("getProviderChoice").invoke(exchange))
''', 1),
)

def replace_once(data, old, new):
    require(data.count(old) == 1, "Diagnostic fixture insertion point differs")
    return data.replace(old, new)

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


def fixture_sources(repo):
    for source, tree in ((CANDIDATE, CANDIDATE_TREE), (BASELINE, BASELINE_TREE)):
        require(commit_tree(repo, source) == tree, "Exact Build 106 fixture Git source differs")
    git(repo, "merge-base", "--is-ancestor", BASELINE, CANDIDATE)
    for filename in ("novaos_build97_gate.py", "novaos_build99_rehearsal.py", "verify_compiled_upgrade1711.py",
                     "prepare_novaos_build105_rehearsal_fixture.py"):
        require((repo / "scripts" / filename).read_bytes() == git(repo, "show", f"{PRIOR_CONTROLS}:scripts/{filename}"),
                f"Historical protected fixture helper differs: {filename}")
    original = git(repo, "show", f"{BASELINE}:{FIXTURE}")
    require(sha256(original).hexdigest() == FIXTURE_DIGEST, "Archived original-key fixture differs")
    build = git(repo, "show", f"{BASELINE}:{BUILD_PATH}")
    prior = adapted(original, (*fixture_replacements(), *historical_adaptations(repo), *PRIOR_ADAPTATIONS))
    revised = adapted(prior, (*VERSION_ADAPTATIONS, *ABI_ADAPTATIONS))
    fixture, build_config = transform(revised, build)
    return {FIXTURE_PATH: instrument(fixture), BUILD_PATH: build_config}
