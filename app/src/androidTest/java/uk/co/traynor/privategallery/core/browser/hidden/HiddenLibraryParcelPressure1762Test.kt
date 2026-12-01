package uk.co.traynor.privategallery.core.browser.hidden

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ContextWrapper
import android.graphics.Rect
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Process
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import uk.co.traynor.privategallery.core.vpn.*

/** Maximum production library envelope, plus unchanged child/caller-authenticated Binder path.
 * The owned-VPN case requires the same opt-in CI fixture as HiddenVpnLive1762Test.
 */
class HiddenLibraryParcelPressure1762Test {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation
    private fun url(kind: String, index: Int): String {
        val prefix = "https://library-pressure.example/$kind-$index/"
        // '/' is URI-valid and escaped by Android JSONStringer; this is larger than
        // a maximum-length alphanumeric URL after ordinary JSON serialization.
        return prefix + "/".repeat(2048 - prefix.length)
    }
    private fun unlock(session: HiddenSession, key: Byte) {
        assertTrue(session.complete(session.beginAuthentication(), ByteArray(32) { key }))
    }
    private val metadataTitle = "\"\\".repeat(128) //256 worst-case JSON-escaped printable title units.
    private val metadataTime = System.currentTimeMillis()-1000
    private fun fill(root: File, session: HiddenSession): HiddenBrowserLibrary {
        val library = HiddenBrowserLibrary(root, session, session.authority(), true)
        repeat(50) { library.bookmark(url("bookmark", it),metadataTitle,metadataTime) }
        repeat(100) { library.visit(url("history", it),metadataTitle,metadataTime) }
        assertEquals(50, library.bookmarks().size)
        assertEquals(100, library.history().size)
        assertTrue((library.bookmarks() + library.history()).all { it.length == 2048 })
        return library
    }
    private fun waitFor(message: String, seconds: Int = 30, context: () -> String = { "" }, predicate: () -> Boolean) {
        val deadline = android.os.SystemClock.elapsedRealtime() + seconds * 1000L
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            if (predicate()) return
            Thread.sleep(100)
        }
        assertTrue(message + context(), predicate())
    }
    private fun nodes(root: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo?) {
            if (node == null) return
            result.add(node)
            repeat(node.childCount) { visit(node.getChild(it)) }
        }
        visit(root)
        return result
    }
    private fun labels(nodes: List<AccessibilityNodeInfo>) = nodes.flatMap {
        listOfNotNull(it.text?.toString(), it.contentDescription?.toString())
    }
    private fun activeRoot(): AccessibilityNodeInfo? {
        // Compose can replace a Settings label without replacing its Android window.
        automation.clearCache()
        return automation.rootInActiveWindow
    }
    private fun windowWith(message: String, vararg expected: String): Int {
        var id = -1
        waitFor(message) {
            val root = activeRoot() ?: return@waitFor false
            if (root.packageName != instrumentation.targetContext.packageName) return@waitFor false
            val visible = labels(nodes(root).filter { it.isVisibleToUser })
            if (!expected.all { it in visible }) return@waitFor false
            id = root.windowId
            true
        }
        android.util.Log.i("HiddenLibraryNav", "$message (window $id)")
        return id
    }
    private fun returnedToBrowser(browser: Int, closed: String, entry: String) {
        assertEquals(browser, windowWith("$closed Back restored the browser toolbar", "Nova Home", "Browser settings"))
        val current = labels(nodes(activeRoot()))
        assertFalse("$closed dialog removed", entry in current || "Back to Browser" in current)
        assertFalse("Hidden library unavailable." in current)
    }
    private fun click(label: String, window: Int, icon: Boolean = false) {
        var target: AccessibilityNodeInfo? = null
        waitFor("Visible actionable '$label' in its owning window", context = {
            val root = activeRoot()
            val options = labels(nodes(root)).filter { it == "Desktop layout off" || it == "Desktop layout on" }
            " (expected window $window, active ${root?.windowId}, desktop rows $options)"
        }) {
            val root = activeRoot() ?: return@waitFor false
            if (root.windowId != window) return@waitFor false
            val tree = nodes(root)
            var control = tree.firstOrNull {
                (if (icon) it.contentDescription else it.text)?.toString() == label
            }
            while (control != null && !control.isClickable) control = control.parent
            if (control != null && control.isEnabled && control.isVisibleToUser &&
                !Rect().also(control::getBoundsInScreen).isEmpty) {
                target = control
                return@waitFor true
            }
            // Settings is a vertically scrolling page on a Fold cover. Only scroll its list.
            if (!icon) tree.firstOrNull { it.isScrollable && it.isVisibleToUser }
                ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            false
        }
        assertTrue("One '$label' click was accepted", checkNotNull(target).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        android.util.Log.i("HiddenLibraryNav", "Accepted $label in window $window")
    }
    private fun ciphertext(root: File): Map<String, ByteArray> = root.walkTopDown()
        .filter { it.isFile }.associate { it.relativeTo(root).path to it.readBytes() }
    private fun unchanged(before: Map<String, ByteArray>, root: File) {
        val after = ciphertext(root)
        assertEquals(before.keys, after.keys)
        before.forEach { (path, bytes) -> assertArrayEquals(bytes, after.getValue(path)) }
    }
    @Test fun maximalResponseFitsParcelAndAuthenticationFailuresPreserveCiphertext() {
        val root = File(instrumentation.targetContext.noBackupFilesDir, "library-pressure-${UUID.randomUUID()}")
        val session = HiddenSession(android.os.SystemClock::elapsedRealtime)
        try {
            unlock(session, 31)
            val library = fill(root, session)
            // This is the same production serializer called by the LIBRARY broker reply.
            val response = HiddenVpnBrowserBroker.librarySnapshot(library)
            val parsed = org.json.JSONObject(response)
            assertEquals(50, parsed.getJSONArray("bookmarks").length())
            assertEquals(100, parsed.getJSONArray("history").length())
            for((kind,count) in listOf("bookmark" to 50,"history" to 100)) {
                val titles=parsed.getJSONArray(kind+"Titles");val times=parsed.getJSONArray(kind+"Times")
                assertEquals(count,titles.length());assertEquals(count,times.length())
                repeat(count) {index ->assertEquals(metadataTitle,titles.getString(index));assertEquals(metadataTime,times.getLong(index))}
            }
            assertEquals(url("bookmark", 49), parsed.getJSONArray("bookmarks").getString(0))
            val parcel = Parcel.obtain()
            try {
                parcel.writeNoException()
                parcel.writeString(response)
                assertTrue("Fixture must exercise at least 600 KiB of response pressure", parcel.dataSize() >= 600 * 1024)
                assertTrue("Library reply needs margin below Binder's shared 1 MiB transaction budget", parcel.dataSize() < 900 * 1024)
                parcel.setDataPosition(0)
                parcel.readException()
                assertEquals(response, parcel.readString())
            } finally { parcel.recycle() }
            val before = ciphertext(root)
            session.lock()
            unlock(session, 32)
            val wrongKey = HiddenBrowserLibrary(root, session, session.authority(), true)
            assertTrue(runCatching { wrongKey.bookmarks() }.isFailure)
            assertTrue(runCatching { wrongKey.bookmark("https://library-pressure.example/rejected") }.isFailure)
            unchanged(before, root)
            session.lock()
            unlock(session, 31)
            assertTrue(runCatching { library.bookmark("https://library-pressure.example/stale") }.isFailure)
            unchanged(before, root)
            assertEquals(50, HiddenBrowserLibrary(root, session, session.authority(), true).bookmarks().size)
        } finally { session.lock(); root.deleteRecursively() }
    }
    @Test fun maximalLibraryTraversesActualClaimedChildBinderWithoutTransactionTooLarge() {
        val configPath = InstrumentationRegistry.getArguments().getString("hiddenVpnConfig")
        assumeTrue("Dedicated real VPN fixture is opt-in", configPath != null)
        check(BuildConfig.DEBUG)
        require(configPath == "/data/local/tmp/hidden-vpn1762.conf")
        val context = instrumentation.targetContext
        val info = automation.serviceInfo
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        automation.serviceInfo = info
        fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().toString(Charsets.UTF_8) }
        shell("appops set ${context.packageName} ACTIVATE_VPN allow")
        assertNull(VpnService.prepare(context))
        val profile = (VpnProfileParser.import("Disposable library pressure VPN", shell("cat $configPath")) as VpnProfileImportResult.Accepted).profile
        val engine = WireGuardVpnEngine(OfficialWireGuardBackend(context))
        val session = HiddenSession(android.os.SystemClock::elapsedRealtime)
        val allowed = AtomicBoolean(true)
        val root = File(context.noBackupFilesDir, "library-binder-${UUID.randomUUID()}")
        var broker: HiddenVpnBrowserBroker? = null
        try {
            unlock(session, 33)
            val authority = session.authority()
            fill(root, session)
            val libraryRoot = File(root, "hidden-browser-library-v1")
            val before = ciphertext(libraryRoot)
            engine.connect(profile)
            waitFor("Authenticated owned VPN ready", 90) { engine.ownsTunnel && engine.state == VpnConnectionState.CONNECTED }
            val manager = context.getSystemService(ConnectivityManager::class.java)
            var pinned: Network? = null
            waitFor("Exactly one owned VPN Network") {
                pinned = manager.allNetworks.singleOrNull { network -> manager.getNetworkCapabilities(network)?.let { it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && it.ownerUid == Process.myUid() } == true }
                pinned != null
            }
            val network = checkNotNull(pinned)
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val isolated = object : ContextWrapper(activity) { override fun getNoBackupFilesDir() = root }
                    broker = HiddenVpnBrowserBroker(isolated, session, network,
                        { allowed.get() && engine.ownsTunnel && engine.state == VpnConnectionState.CONNECTED }, {})
                    broker!!.launch()
                }
                // Both actions invoke production LIBRARY from the actually claimed child PID.
                // A TransactionTooLargeException becomes "Hidden library unavailable" in the
                // child and cannot satisfy these saved-entry assertions.
                val browser = windowWith("Claimed Hidden VPN browser toolbar", "Nova Home", "Browser settings")
                fun openSettings(): Int {
                    click("Browser settings", browser, icon = true)
                    val settings = windowWith("Hidden VPN Settings opened", "Browser settings", "Hidden VPN", "Back to Browser")
                    assertNotEquals(browser, settings)
                    return settings
                }
                // The toolbar also has a Bookmarks icon. Only the text action inside Settings counts here.
                click("Bookmarks", openSettings())
                val bookmark = url("bookmark", 49)
                val bookmarks = windowWith("Maximum bookmarks response reaches actual child", "Bookmarks", "Back to Browser", bookmark)
                assertFalse("Hidden library unavailable." in labels(nodes(activeRoot())))
                click("Back to Browser", bookmarks, icon = true)
                returnedToBrowser(browser, "Bookmarks", bookmark)

                click("History", openSettings())
                val visit = url("history", 99)
                val history = windowWith("Maximum history response reaches actual child", "History", "Back to Browser", visit)
                assertFalse("Hidden library unavailable." in labels(nodes(activeRoot())))
                click("Back to Browser", history, icon = true)
                returnedToBrowser(browser, "History", visit)

                val settings = openSettings()
                click("Desktop layout off", settings)
                click("Desktop layout on", settings)
                assertEquals(settings, windowWith("Restored tab desktop setting", "Browser settings", "Desktop layout off"))
                click("Back to Browser", settings, icon = true)
                assertEquals(browser, windowWith("Returned from Settings", "Nova Home", "Browser settings"))
                assertTrue("The original Hidden authority is still current", session.isAuthorityCurrent(authority))
                assertEquals("The child still uses its owned VPN", true to true, broker!!.childSecuritySnapshot())
                waitFor("Authorized child is visible and capture-protected") {
                    broker!!.childPresentationSnapshot().let { it.secure && !it.covered }
                }
                unchanged(before, libraryRoot)
                click("Nova Home", browser, icon = true)
                waitFor("Explicit authorized Home acknowledges supported profile clearing",10) {broker!!.profileClearAcknowledged}
                waitFor("Ordinary Home exits the isolated process",10) {!HiddenVpnBrowserBroker.hasDedicatedProcess(context)}
                waitFor("Ordinary Home removes owned browser roots",15) {
                    !File(context.noBackupFilesDir,"hidden-vpn-webview-v1/${broker!!.token}").exists() &&
                        !File(context.cacheDir,"hidden-vpn-webview-v1/${broker!!.token}").exists()
                }
                assertTrue("Ordinary browser Home must not replace independent Hidden credentials",session.isUnlocked)
                session.lock(); allowed.set(false); broker!!.close()
                waitFor("Claimed child is revoked") { !broker!!.valid() }
            }
        } finally {
            allowed.set(false); broker?.close(); session.lock(); engine.disconnect()
            waitFor("VPN teardown", 15) { !engine.ownsTunnel }
            root.deleteRecursively()
        }
    }
}
