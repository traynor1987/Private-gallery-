package uk.co.traynor.privategallery

import android.net.VpnService
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import uk.co.traynor.privategallery.core.browser.hidden.*
import uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut
import uk.co.traynor.privategallery.core.security.AutoLockTimeout
import uk.co.traynor.privategallery.core.vpn.*
import uk.co.traynor.privategallery.ui.HiddenPreferences

/** Real Main lifecycle and unmodified production activation gate. Synthetic in-memory auth only.
 * Select this suite after isolated native transport verification permits activation. */
class HiddenMainBrowserLifecycle1762Test {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private var observedMain:MainActivity?=null
    private var observedState:ProtectedSessionState?=null
    private fun shell(command:String):String=ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use{it.readBytes().toString(Charsets.UTF_8)}
    private fun waitFor(message:String,seconds:Int=30,predicate:()->Boolean) {
        val deadline=android.os.SystemClock.elapsedRealtime()+seconds*1000L
        while(android.os.SystemClock.elapsedRealtime()<deadline){if(runCatching(predicate).getOrDefault(false))return;Thread.sleep(100)}
        val satisfied=runCatching(predicate).getOrDefault(false)
        if(!satisfied) {
            val activity=observedMain;val state=observedState;val owner=activity?.hiddenBrowserOwner
            android.util.Log.e("MainNative1762","wait=$message selected=${state?.hidden?.selected} visible=${state?.hidden?.visible} authenticated=${state?.hidden?.authenticated} hiddenUnlocked=${state?.hidden?.session?.isUnlocked} primaryUnlocked=${state?.session?.isUnlocked} lifecycle=${activity?.lifecycle?.currentState} owner=${owner!=null} status=${owner?.status?.take(80)} detail=${owner?.detail?.take(300)}")
        }
        assertTrue(message,satisfied)
    }
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    private val compose = androidx.compose.ui.test.junit4.createEmptyComposeRule()
    private val notice = uk.co.traynor.privategallery.ui.BrowserNoticeFixture(hidden = true)
    @get:org.junit.Rule
    val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(notice).around(compose)

    private fun launchHiddenBrowser(
        scenario: ActivityScenario<MainActivity>,
        state: ProtectedSessionState,
        shortcut: Shortcut = Shortcut.BROWSER
    ) {
        scenario.onActivity { activity ->
            assertTrue(state.hidden.selected && state.hidden.session.isUnlocked)
            MainActivity::class.java.getDeclaredMethod("launchHomeShortcut", shortcut.javaClass)
                .apply { isAccessible = true }.invoke(activity, shortcut)
            assertFalse(state.hidden.visible)
            val expectedMode = when (shortcut) {
                Shortcut.BROWSER -> HiddenConnectionPolicy.Mode.VPN_ONLY
                Shortcut.TOR_BROWSER -> HiddenConnectionPolicy.Mode.TOR_ONLY
                else -> error("Expected a Hidden browser shortcut")
            }
            assertEquals(expectedMode, activity.novaHiddenBrowserMode)
        }
        // The beta notice is a scrollable Compose surface hosted by this ActivityScenario.
        notice.enter(compose)
    }
    @Test fun realMainToNativeChildThenHomeAppliesIndependentLockPolicies() {
        val config=InstrumentationRegistry.getArguments().getString("hiddenVpnConfig")
        assumeTrue("Owned VPN fixture required",config!=null)
        require(config=="/data/local/tmp/hidden-vpn1762.conf")
        assertTrue("Production interactive activation must have passed prior security gates",HiddenVpnActivationGate.INTERACTIVE_VERIFIED)
        val context=instrumentation.targetContext
        shell("appops set ${context.packageName} ACTIVATE_VPN allow")
        assertNull(VpnService.prepare(context))
        val imported=VpnProfileParser.import("Disposable Main lifecycle VPN",shell("cat $config")) as VpnProfileImportResult.Accepted
        val mode=context.getSharedPreferences("hidden-browser-v16",0)
        val oldMode=mode.getString("mode",null)
        val policy=HiddenPreferences(context);val oldTimeout=policy.timeout
        policy.timeout=AutoLockTimeout.SECONDS_30
        mode.edit().putString("mode",HiddenConnectionPolicy.Mode.VPN_ONLY.name).commit()
        var engine:WireGuardVpnEngine?=null
        try {
            ActivityScenario.launch(MainActivity::class.java).use{scenario ->
                lateinit var state:ProtectedSessionState
                lateinit var activity:MainActivity
                scenario.onActivity{main ->
                    activity=main;state=ViewModelProvider(main)[ProtectedSessionState::class.java];observedMain=main;observedState=state
                    state.session.setTimeout(AutoLockTimeout.IMMEDIATELY);state.session.unlock()
                    assertTrue(state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){63}))
                    state.hidden.select(Route.BROWSER);state.hidden.authenticated=true
                    engine=MainActivity::class.java.getDeclaredMethod("getWireGuardEngine").apply{isAccessible=true}.invoke(main) as WireGuardVpnEngine
                    engine!!.connect(imported.profile)
                }
                waitFor("Main-owned WireGuard peer handshake",90){engine!!.ownsTunnel && engine!!.state==VpnConnectionState.CONNECTED}
                scenario.onActivity { it.returnPrivateHome() }
                launchHiddenBrowser(scenario, state)
                waitFor("Production Runtime launches the real native browser",120){activity.hiddenBrowserOwner?.interactiveActivityActive==true}
                waitFor("Main has actually stopped for its authenticated child") {activity.lifecycle.currentState==androidx.lifecycle.Lifecycle.State.CREATED}
                assertTrue("Child handoff must retain independent Hidden auth",state.hidden.session.isUnlocked)
                assertTrue("Handoff must not count as Primary background",state.session.isUnlocked)
                instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
                waitFor("Child Home applies immediate Primary lock",10){!state.session.isUnlocked}
                assertTrue("Hidden keeps its separate 30-second grace",state.hidden.session.isUnlocked)
                try {state.hidden.session.beginOperation().close();fail("Background Hidden operation admitted")}catch(expected:IllegalStateException){}
                waitFor("Revoked native child exits",15){!HiddenVpnBrowserBroker.hasDedicatedProcess(context)}
                // Real foreground restart must retain or expire the original deadline, never renew it.
                context.startActivity(android.content.Intent(context,MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                waitFor("Main returns through real onStart") {activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)}
                assertFalse("Primary immediate lock survives restart",state.session.isUnlocked)
                state.hidden.session.lock()
            }
        }finally{
            engine?.disconnect();policy.timeout=oldTimeout
            mode.edit().apply{if(oldMode==null)remove("mode")else putString("mode",oldMode)}.commit()
        }
    }
    // A disposable filesystem socket demonstrates the control connector's timing
    // boundary. Only the separate live cases can attest Tor admission and onion traffic.
    @Test fun readableSocketRefusesUntilTheSameEndpointListens() {
        val directory = java.nio.file.Files.createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "tc")
        val endpoint = directory.resolve("c").toFile()
        val address = android.net.LocalSocketAddress(endpoint.path, android.net.LocalSocketAddress.Namespace.FILESYSTEM)
        try {
            android.net.LocalSocket().use { listener ->
                listener.bind(address)
                val before = android.system.Os.lstat(endpoint.path)
                assertTrue(android.system.OsConstants.S_ISSOCK(before.st_mode))
                assertEquals(android.os.Process.myUid(), before.st_uid)
                assertTrue(endpoint.canRead())
                android.net.LocalSocket().use { client ->
                    val failure = assertThrows(java.io.IOException::class.java) { client.connect(address) }
                    val refused = generateSequence<Throwable>(failure) { it.cause }.any {
                        (it is android.system.ErrnoException && it.errno == android.system.OsConstants.ECONNREFUSED) ||
                            it.message.orEmpty().contains(android.system.Os.strerror(android.system.OsConstants.ECONNREFUSED))
                    }
                    assertTrue("Expected a real refusal on the readable, bound socket: " + failure, refused)
                }
                android.system.Os.listen(listener.fileDescriptor, 1)
                assertEquals(before.st_ino, android.system.Os.lstat(endpoint.path).st_ino)
                android.net.LocalSocket().use { client ->
                    client.connect(address)
                    assertEquals(android.os.Process.myPid(), client.peerCredentials.pid)
                    assertEquals(android.os.Process.myUid(), client.peerCredentials.uid)
                }
            }
        } finally {
            java.nio.file.Files.deleteIfExists(endpoint.toPath())
            java.nio.file.Files.delete(directory)
        }
    }

    @Test fun realMainVpnTorVpnSwitchRetiresOldProcessAndDoesNotRestoreCookies() {
        val config=InstrumentationRegistry.getArguments().getString("hiddenVpnConfig")
        val onion=InstrumentationRegistry.getArguments().getString("hiddenOnionProbeUrl")
        assumeTrue("Both controlled transports required",config!=null && onion!=null)
        require(config=="/data/local/tmp/hidden-vpn1762.conf")
        assertTrue(HiddenVpnActivationGate.INTERACTIVE_VERIFIED && HiddenVpnActivationGate.TOR_NATIVE_VERIFIED)
        val context=instrumentation.targetContext
        val automation=instrumentation.uiAutomation
        val info=automation.serviceInfo;info.flags=info.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;automation.serviceInfo=info
        fun nodes():List<android.view.accessibility.AccessibilityNodeInfo> {
            val all=mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
            fun visit(node:android.view.accessibility.AccessibilityNodeInfo?){if(node==null)return;all+=node;repeat(node.childCount){visit(node.getChild(it))}}
            visit(automation.rootInActiveWindow);return all
        }
        fun click(text:String,completed:(()->Boolean)?=null) {
            var target:android.view.accessibility.AccessibilityNodeInfo?=null
            waitFor("Mode control '$text'") {
                target=nodes().firstOrNull {it.isEnabled && (it.text?.toString()==text || it.contentDescription?.toString()==text)}
                target?.performAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
                target!=null
            }
            val window=checkNotNull(target).windowId
            // Leaving the native child kills its own accessibility Binder. A false/dead
            // ACTION_CLICK reply can therefore accompany a successful switch. Dispatch it
            // once, then require observed capability revocation and actual process death.
            var dispatched=false
            waitFor("Fresh native mode control '$text'") {
                if(dispatched && completed!=null)return@waitFor completed()
                val root=automation.rootInActiveWindow ?: return@waitFor false
                if(root.windowId!=window)return@waitFor false
                var fresh=nodes().firstOrNull {it.windowId==window && it.isVisibleToUser && it.isEnabled && (it.text?.toString()==text || it.contentDescription?.toString()==text)} ?: return@waitFor false
                while(!fresh.isClickable)fresh=fresh.parent ?: return@waitFor false
                if(fresh.windowId!=window || !fresh.isEnabled || !fresh.isVisibleToUser)return@waitFor false
                if(completed!=null) {
                    dispatched=true
                    runCatching {fresh.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)}
                    completed()
                } else fresh.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            }
        }
        fun scrollToSetting(label: String) {
            waitFor("Visible browser setting '$label'") {
                val window = nodes()
                if (window.none { it.contentDescription?.toString() == "Back to Browser" }) return@waitFor false
                if (window.any { it.isVisibleToUser && it.text?.toString() == label }) return@waitFor true
                window.firstOrNull { it.isScrollable && it.isVisibleToUser }
                    ?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                false
            }
        }
        fun navigate(url:String) {
            val field = TorCandidateAddressField(automation, context)
            waitFor("Native address field contains the complete controlled URL") { field.enter(url) }
            click("Go")
        }
        fun broker(activity:MainActivity):HiddenVpnBrowserBroker? = activity.hiddenBrowserOwner?.let {owner ->
            HiddenBrowserRuntime::class.java.getDeclaredField("interactiveBroker").apply{isAccessible=true}.get(owner) as? HiddenVpnBrowserBroker
        }
        fun evidence(network:android.net.Network):org.json.JSONArray {
            val connection=network.openConnection(java.net.URL("http://fixture.invalid/evidence")) as java.net.HttpURLConnection
            connection.connectTimeout=3000;connection.readTimeout=3000
            return try{connection.inputStream.use{org.json.JSONObject(it.readBytes().toString(Charsets.UTF_8)).getJSONArray("events")}}finally{connection.disconnect()}
        }
        shell("appops set ${context.packageName} ACTIVATE_VPN allow");assertNull(VpnService.prepare(context))
        val imported=VpnProfileParser.import("Disposable mode switch VPN",shell("cat $config")) as VpnProfileImportResult.Accepted
        val mode=context.getSharedPreferences("hidden-browser-v16",0);val oldMode=mode.getString("mode",null)
        val policy=HiddenPreferences(context);val oldTimeout=policy.timeout
        mode.edit().putString("mode",HiddenConnectionPolicy.Mode.VPN_ONLY.name).commit();policy.timeout=AutoLockTimeout.MINUTES_5
        var engine:WireGuardVpnEngine?=null
        try {ActivityScenario.launch(MainActivity::class.java).use{scenario ->
            lateinit var activity:MainActivity
            lateinit var state:ProtectedSessionState
            scenario.onActivity{main ->
                activity=main;state=ViewModelProvider(main)[ProtectedSessionState::class.java];observedMain=main;observedState=state
                state.session.setTimeout(AutoLockTimeout.MINUTES_5);state.session.unlock()
                // This scenario opens the same persisted Hidden Home as HiddenHomeNavigation67Test.
                val hiddenHomeKey = ByteArray(32) { HIDDEN_HOME_TEST_KEY_BYTE }
                assertTrue(state.hidden.session.complete(state.hidden.session.beginAuthentication(), hiddenHomeKey))
                state.hidden.select(Route.BROWSER);state.hidden.authenticated=true
                engine=MainActivity::class.java.getDeclaredMethod("getWireGuardEngine").apply{isAccessible=true}.invoke(main) as WireGuardVpnEngine
                val controller=MainActivity::class.java.getDeclaredMethod("getBrowserVpnController").apply{isAccessible=true}.invoke(main) as BrowserVpnController
                controller.select(imported.profile);engine!!.connect(imported.profile)
            }
            waitFor("Initial Main-owned VPN handshake",90){engine!!.ownsTunnel && engine!!.state==VpnConnectionState.CONNECTED}
            scenario.onActivity { it.returnPrivateHome() }
            launchHiddenBrowser(scenario, state)
            // Admission can be active before the child claims its Binder and finishes setup.
            waitFor("Production VPN child",120){broker(activity)?.let {it.active && it.childIsAlive() && it.childSecuritySnapshot()==(true to true)}==true}
            val first=checkNotNull(broker(activity));val firstToken=first.token
            assertEquals(true to true,first.childSecuritySnapshot())
            navigate("http://fixture.invalid/cookie");waitFor("VPN cookie response"){nodes().any{it.text?.toString()=="cookie set"}}
            fun openFromReturnedHome(label: String, appId: String, expected: HiddenConnectionPolicy.Mode) {
                // A resumed Activity and a cleared feature root precede Home's first frame.
                // Exercise the rendered, authenticated launcher before observing the native child.
                compose.waitUntil(15_000) {
                    compose.onAllNodesWithTag("workspace-tab-workspace-apps").fetchSemanticsNodes().any()
                }
                compose.onNodeWithTag("workspace-tab-workspace-apps").assertIsDisplayed().performClick()
                compose.onNode(hasTestTag("workspace-app-search") and hasAnyAncestor(hasTestTag("workspace-app-library")) and hasSetTextAction()).assertIsDisplayed().performTextReplacement(label)
                androidx.test.espresso.Espresso.closeSoftKeyboard()
                compose.onNodeWithTag("workspace-app-$appId").assertIsDisplayed().performClick()
                compose.waitForIdle()
                instrumentation.runOnMainSync {
                    assertTrue(state.hidden.selected && state.hidden.session.isUnlocked)
                    assertFalse(state.hidden.visible)
                    assertEquals(expected, activity.novaHiddenBrowserMode)
                }
            }
            fun returnToHiddenHome(child: HiddenVpnBrowserBroker) {
                click("Nova Home") { !child.valid() && !child.childIsAlive() }
                waitFor("Authenticated Hidden Home resumes before selecting another browser") {
                    activity.lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED &&
                        state.homeFeatureRoot == null && state.hidden.selected && state.hidden.authenticated &&
                        state.hidden.session.isUnlocked && !HiddenVpnBrowserBroker.hasDedicatedProcess(context)
                }
            }
            click("Browser settings")
            scrollToSetting("Clear browsing data and close")
            click("Clear browsing data and close")
            click("Cancel")
            click("Back to Browser")
            assertTrue("Cancelling session closure retains the original VPN capability and child",
                broker(activity) === first && first.valid() && first.childIsAlive())
            // Leave without clearing cookies. Hidden Home selects each transport independently.
            returnToHiddenHome(first)
            openFromReturnedHome("Tor Browser", "hidden-tor", HiddenConnectionPolicy.Mode.TOR_ONLY)
            // The owner can retire before the timeout. Preserve the sequence of admission
            // states without logging URLs, capability tokens, cookies or fixture data.
            var previousAdmission = ""
            waitFor("Production Tor-only child after WireGuard release", 120) {
                var owner: HiddenBrowserRuntime? = null
                var admission = ""
                instrumentation.runOnMainSync {
                    owner = activity.hiddenBrowserOwner
                    admission = "root=${state.homeFeatureRoot} home=${state.homeVisible} " +
                        "destination=${state.hidden.destination} lifecycle=${activity.lifecycle.currentState} " +
                        "owner=${owner?.mode} stage=${owner?.status} detail=${owner?.detail?.take(160)} " +
                        "wireGuard=${engine?.state} sinkReleased=${HiddenTorIsolationService.released()}"
                }
                if (admission != previousAdmission) {
                    android.util.Log.i("MainNative1762", "Tor admission $admission")
                    previousAdmission = admission
                }
                owner?.mode == HiddenConnectionPolicy.Mode.TOR_ONLY && broker(activity)?.let {
                    it.active && it.childIsAlive() && it.childSecuritySnapshot() == (false to true)
                } == true
            }
            assertFalse("Tor switch releases the previous WireGuard transport",engine!!.ownsTunnel)
            val tor=checkNotNull(broker(activity));assertNotEquals(firstToken,tor.token)
            assertFalse("Old VPN authority cannot survive new mode admission",first.valid())
            assertFalse("Old VPN child is dead before Tor admission",first.childIsAlive())
            assertEquals(false to true,tor.childSecuritySnapshot())
            val fixture = java.net.URI(checkNotNull(onion))
            TorControlDiagnostics(context, checkNotNull(fixture.host)).use { events ->
                events.mark("mode_switch_navigation")
                navigate(fixture.toString().trimEnd('/')+"/script-probe")
                waitFor("Native Tor page survives production mode switch",60){nodes().any{it.text?.toString()=="Tor script probe"}}
            }
            returnToHiddenHome(tor)
            openFromReturnedHome("Browser V1", "browser-v1", HiddenConnectionPolicy.Mode.VPN_ONLY)
            waitFor("Fresh production VPN child",120){activity.hiddenBrowserOwner?.mode==HiddenConnectionPolicy.Mode.VPN_ONLY && broker(activity)?.let {it.active && it.childIsAlive() && it.childSecuritySnapshot()==(true to true)}==true}
            val lastBroker=checkNotNull(broker(activity));assertNotEquals(firstToken,lastBroker.token);assertNotEquals(tor.token,lastBroker.token)
            assertEquals(true to true,lastBroker.childSecuritySnapshot())
            assertFalse("Old Tor authority cannot survive new mode admission",tor.valid())
            assertFalse("Old Tor child is dead before VPN admission",tor.childIsAlive())
            assertTrue("Tor sink is retired before the fresh VPN child",HiddenTorIsolationService.released())
            val network=checkNotNull(activity.hiddenOwnedVpnNetwork())
            val before=evidence(network).length()
            navigate("http://fixture.invalid/cookie-echo")
            waitFor("New VPN profile does not restore previous mode-session cookies") {
                val events=evidence(network)
                (before until events.length()).any{events.getJSONObject(it).let{event ->event.optString("path")=="/cookie-echo" && !event.optBoolean("cookie_present")}}
            }
            assertTrue(state.session.isUnlocked);assertTrue(state.hidden.session.isUnlocked)
            val returningAuthority=state.hidden.session.authority()
            click("Browser settings");click("Downloads");click("Manage in Hidden Space")
            waitFor("Downloads returns through actual Main foreground into authenticated Hidden Space",15) {
                activity.lifecycle.currentState==androidx.lifecycle.Lifecycle.State.RESUMED &&
                    state.hidden.selected && state.hidden.destination==Route.VAULT &&
                    state.hidden.session.isAuthorityCurrent(returningAuthority)
            }
            waitFor("Downloads return retires its actual native child",15) {
                !lastBroker.valid() && !lastBroker.childIsAlive() && !HiddenVpnBrowserBroker.hasDedicatedProcess(context)
            }
            instrumentation.runOnMainSync{state.hidden.session.lock();state.session.lock()}
        }}finally{
            engine?.disconnect();policy.timeout=oldTimeout
            mode.edit().apply{if(oldMode==null)remove("mode")else putString("mode",oldMode)}.commit()
        }
    }

}
