package uk.co.traynor.privategallery.novaos2

import android.content.ClipData
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageInfo
import android.net.Uri
import android.database.MatrixCursor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso.closeSoftKeyboard
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.home2.NovaNotesLibrary
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.home2.IntegratedHome
import uk.co.traynor.privategallery.home2.NovaCalendarScreen
import uk.co.traynor.privategallery.home2.NovaTasksScreen
import uk.co.traynor.privategallery.home2.NovaClipboardLibrary
import uk.co.traynor.privategallery.home2.NovaTaskLibrary
import uk.co.traynor.privategallery.home2.NovaFile
import uk.co.traynor.privategallery.home2.androidCalendarRows
import uk.co.traynor.privategallery.home2.calendarDayWindow
import uk.co.traynor.privategallery.home2.novaFileShareIntent
import uk.co.traynor.privategallery.launcher.LauncherUiActions
import uk.co.traynor.privategallery.launcher.LauncherBuiltIn
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.Decision
import uk.co.traynor.privategallery.launcher.NovaLauncherState
import uk.co.traynor.privategallery.core.guardian.GuardianAlertLockScreen
import uk.co.traynor.privategallery.launcher.allowsGuardianAlertBody
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class NovaUtilitiesApi37Test {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val rule = RuleChain.outerRule(BrowserViewportRule { method ->
        if (method.startsWith("inner")) 820 to 920 else 375 to 850
    }).around(compose)

    @Test fun privateIntelligenceEntryCarriesOnlyTheSelectedTab() {
        val context = compose.activity
        val conversation = uk.co.traynor.privategallery.intelligence.IntelligenceConversation()
        for (tab in uk.co.traynor.privategallery.intelligence.IntelligenceTab.entries) {
            val request = uk.co.traynor.privategallery.privateIntelligenceEntryIntent(context, tab)
            assertNull(request.extras)
            assertNull(request.data)
            assertEquals(tab, uk.co.traynor.privategallery.intelligenceTabForLauncherAction(request.action))
            val reopened = uk.co.traynor.privategallery.intelligence.IntelligenceConversation(tab)
            assertEquals(tab, reopened.selectedTab)
            assertTrue(reopened.history.value.isEmpty())
        }
        assertNull(uk.co.traynor.privategallery.intelligenceTabForLauncherAction("uk.co.traynor.privategallery.action.OPEN_INTELLIGENCE.UNKNOWN"))
        assertEquals(uk.co.traynor.privategallery.intelligence.IntelligenceTab.BRIEFING, conversation.selectedTab)
    }

    @Test fun updateWelcomeRequiresTheExactInstalledTarget() {
        val policy = uk.co.traynor.privategallery.core.update.UpdateInstallPolicy
        assertFalse(policy.confirmedWelcome(0, 106))
        assertFalse(policy.confirmedWelcome(106, 105))
        assertFalse(policy.confirmedWelcome(106, 107))
        assertTrue(policy.confirmedWelcome(106, 106))
    }

    @Test fun senderOnlyGuardianAlertsCannotCarryMessageBodies() {
        assertFalse(GuardianAlertLockScreen.SENDER.allowsGuardianAlertBody())
        assertTrue(GuardianAlertLockScreen.HIDDEN.allowsGuardianAlertBody())
        assertTrue(GuardianAlertLockScreen.FOLLOW.allowsGuardianAlertBody())
    }

    @Test fun coverModernWorkspaceUsesItsChosenToneForInheritedTextAndIcons() {
        val workspace = uk.co.traynor.privategallery.home2.PrivateWorkspaceAppearance(
            tone = uk.co.traynor.privategallery.home2.PrivateWorkspaceTone.LIGHT,
        )
        var correctContrast = false
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides androidx.compose.ui.graphics.Color.White,
            ) {
                uk.co.traynor.privategallery.home2.PrivateWorkspaceTheme(workspace) {
                    val foreground = androidx.compose.material3.LocalContentColor.current
                    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
                    androidx.compose.runtime.SideEffect {
                        correctContrast = foreground == scheme.onSurface &&
                            (scheme.surface.luminance() + 0.05) / (foreground.luminance() + 0.05) >= 4.5
                    }
                }
            }
        }
        compose.runOnIdle { assertTrue("Light workspace must replace inherited white text and icons", correctContrast) }
    }

    @Test fun coverUtilityCardsDispatchExistingEntry() {
        val opened = mutableListOf<String>()
        var premium by mutableStateOf(true)
        showUtilities(false, opened, premium = { premium })
        captureNovaSystem("utilities-premium-cover")
        compose.onNodeWithText("Nova Notes").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("Nova Notes"), opened) }
        compose.runOnIdle { premium = false }
        captureNovaSystem("utilities-classic-cover")
    }

    @Test fun coverStorageQuestionsUseLocalEvidenceBeforeAnyCloudReview() =
        verifyStorageWorkspace(AppTheme.DARK, "cover")

    @Test fun innerStorageAndAppUsageUseReadableLightPremiumChrome() =
        verifyStorageWorkspace(AppTheme.LIGHT, "inner")

    private fun verifyStorageWorkspace(theme: AppTheme, pane: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "storage-intelligence-${UUID.randomUUID()}")
        val isolated = object : ContextWrapper(context) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
        }
        val owner = Any()
        val gate = Any()
        try {
            EvidenceAccess.primary(isolated, owner, { owner }, { true }, { ByteArray(32) { 27 } }, gate).use { lease ->
                SpaceContext(isolated, lease).use { space ->
                    var premium by mutableStateOf(true)
                    compose.setContent { Build106ReviewTheme(premium, dark = theme == AppTheme.DARK) {
                        NovaStorageWorkspace(space, emptyMap(), false, {}, space::current)
                    } }
                    compose.onNodeWithTag("nova-utility-title-area").assertIsDisplayed()
                    assertUtilityTitleContrast()
                    captureNovaSystem("storage-premium-$pane")
                    compose.runOnIdle { premium = false }
                    captureNovaSystem("storage-classic-$pane")
                    compose.runOnIdle { premium = true }
                    compose.onNodeWithTag("storage-question").performScrollTo().performTextInput("Which duplicate files were found?")
                    closeSoftKeyboard()
                    compose.onNodeWithText("Ask locally").performClick()
                    compose.onNodeWithText("Review your Nova Files folder first.", substring = true).assertIsDisplayed()
                    assertUtilityTitleContrast()
                    captureNovaSystem("storage-local-advice-$pane")
                    compose.onNodeWithTag("storage-review-apps").performScrollTo().performClick()
                    compose.onNodeWithTag("nova-app-usage").assertIsDisplayed()
                    compose.onNodeWithText("Last 7 days").assertIsSelected()
                    compose.onNodeWithText("Read activity for this period").assertIsDisplayed()
                    assertUtilityTitleContrast()
                    captureNovaSystem("app-usage-premium-$pane")
                    compose.runOnIdle { premium = false }
                    captureNovaSystem("app-usage-classic-$pane")
                    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
                    compose.onNodeWithTag("storage-review-apps").performScrollTo().assertIsDisplayed()
                }
            }
        } finally { root.deleteRecursively() }
    }

    private fun assertUtilityTitleContrast() {
        val pixels = compose.onNodeWithTag("nova-utility-title-area").captureToImage().toPixelMap()
        var readablePixels = 0
        for (y in 0 until pixels.height) {
            val background = pixels[pixels.width - 2, y].luminance().toDouble()
            // Skip the back icon so it cannot mask an unreadable headline.
            for (x in pixels.width / 5 until pixels.width - 2) {
                val foreground = pixels[x, y].luminance().toDouble()
                val contrast = (maxOf(foreground, background) + 0.05) / (minOf(foreground, background) + 0.05)
                if (contrast >= 4.5) readablePixels++
            }
        }
        assertTrue("Headline needs at least 4.5:1 contrast against the actual surface", readablePixels >= 24)
    }

    @Test fun innerUtilityCardsKeepBothColumnsAccessible() {
        val opened = mutableListOf<String>()
        var premium by mutableStateOf(true)
        showUtilities(true, opened, premium = { premium })
        captureNovaSystem("utilities-premium-inner")
        compose.onNodeWithText("Nova Tasks").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Nova Update Centre").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf("Nova Tasks"), opened) }
        compose.runOnIdle { premium = false }
        captureNovaSystem("utilities-classic-inner")
        compose.onNodeWithText("Nova Update Centre").performClick()
        compose.onNodeWithText("Installed NovaOS").assertIsDisplayed()
        compose.onNodeWithText("Open Updates & About").performClick()
        compose.runOnIdle { assertEquals(listOf("Nova Tasks", "Updates & About"), opened) }
    }

    @Test fun shareTargetRejectsStreamsBeforeIssuingAnyHandoff() {
        val text = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Fixture")
        assertEquals("Fixture", acceptedNovaShare(text))
        val stream = Uri.parse("content://fixture/private")
        assertNull(acceptedNovaShare(Intent(text).putExtra(Intent.EXTRA_STREAM, stream)))
        assertNull(acceptedNovaShare(Intent(text).also { it.clipData = ClipData.newRawUri("fixture", stream) }))
        assertNull(acceptedNovaShare(Intent(text).setType("text/html")))
        assertNull(acceptedNovaShare(Intent(text).setAction(Intent.ACTION_SEND_MULTIPLE)))
    }

    @Test fun reviewedShareWritesExistingEncryptedNotesAndTasksOnlyWhileAuthorized() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "nova-utilities-${UUID.randomUUID()}")
        val isolated = object : ContextWrapper(context) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
        }
        val owner = Any()
        val gate = Any()
        fun access() = EvidenceAccess.primary(isolated, owner, { owner }, { true }, { ByteArray(32) { 27 } }, gate)
        val privateText = "Synthetic reviewed share with private content"
        try {
            access().use { lease -> SpaceContext(isolated, lease).use { space ->
                assertFalse(saveNovaSharedRecord(space, "Fixture", privateText, true) { false })
                assertFalse(saveNovaSharedSnippet(space, "Fixture", privateText) { false })
                assertTrue(NovaNotesLibrary(space).read().notes.isEmpty())
                assertTrue(saveNovaSharedRecord(space, "Fixture note", privateText, true) { true })
                assertTrue(saveNovaSharedRecord(space, "Fixture task", privateText, false) { true })
                assertTrue(saveNovaSharedSnippet(space, "Fixture snippet", privateText) { true })
            } }
            assertTrue(root.walkTopDown().any { it.isFile && it.extension == "enc" })
            assertFalse(root.walkTopDown().filter(File::isFile).any { it.readBytes().decodeToString().contains(privateText) })
            access().use { lease -> SpaceContext(isolated, lease).use { space ->
                assertEquals(privateText, NovaNotesLibrary(space).read().notes.single().body)
                assertEquals(privateText, NovaTaskLibrary(space).read().tasks.single().description)
                val snippet = NovaClipboardLibrary(space).read(java.time.Instant.now()).snippets.single()
                assertTrue(snippet.sensitive)
                assertEquals(privateText, snippet.text)
            } }
        } finally { root.deleteRecursively() }
    }

    @Test fun calendarLimitsTransientDeviceEventsAndUsesUtcForAllDay() {
        val day = LocalDate.of(2026, 3, 29)
        val zone = ZoneId.of("Europe/London")
        val local = calendarDayWindow(day, zone)
        val utc = calendarDayWindow(day, ZoneOffset.UTC)
        assertEquals(23L * 3_600_000, local.end - local.begin)
        MatrixCursor(arrayOf("begin", "end", "allDay", "title")).use { rows ->
            rows.addRow(arrayOf<Any>(local.begin - 1L, local.begin, 0, "Yesterday"))
            rows.addRow(arrayOf<Any>(utc.begin, utc.end, 1, "All day event"))
            rows.addRow(arrayOf<Any>(local.end, local.end + 1L, 0, "Tomorrow"))
            rows.addRow(arrayOf<Any>(local.end, utc.end, 1, "UTC-only overlap"))
            repeat(40) { rows.addRow(arrayOf<Any>(local.begin, local.begin + 1L, 0, "Timed event")) }
            val result = androidCalendarRows(rows, local, utc, zone) { true }
            assertTrue(result.truncated)
            assertEquals(32, result.events.size)
            assertEquals(listOf("All day event", "UTC-only overlap"), result.events.take(2).map { it.title })
            assertTrue(result.events.drop(2).all { it.title == "Timed event" })
            rows.moveToPosition(-1)
            assertTrue(runCatching { androidCalendarRows(rows, local, utc, zone) { false } }.isFailure)
        }
    }

    @Test fun reminderOnlyEditsAskBeforeCalendarOrTasksCanClose() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "nova-utility-draft-${UUID.randomUUID()}")
        val isolated = object : ContextWrapper(context) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
        }
        val owner = Any()
        var calendar by mutableStateOf(true)
        var openedParent = 0
        try {
            EvidenceAccess.primary(isolated, owner, { owner }, { true }, { ByteArray(32) { 35 } }, Any()).use { lease ->
                SpaceContext(isolated, lease).use { space ->
                    compose.setContent {
                        Build106ReviewTheme(true) {
                            if (calendar) NovaCalendarScreen(space, onBack = { openedParent++ })
                            else NovaTasksScreen(space, onBack = { openedParent++ })
                        }
                    }
                    fun verifyReminder(newRecord: String, label: String, time: String) {
                        compose.waitUntil(10_000) {
                            compose.onAllNodes(hasText(newRecord)).fetchSemanticsNodes()
                                .any { !it.config.contains(SemanticsProperties.Disabled) }
                        }
                        compose.onNodeWithText(newRecord).assertIsDisplayed().performClick()
                        compose.onNodeWithText(label).performScrollTo().performTextInput(time)
                        closeSoftKeyboard()
                        compose.onNodeWithContentDescription("Back").performClick()
                        compose.onNodeWithText("Discard unsaved changes?").assertIsDisplayed()
                        compose.runOnIdle { assertEquals(0, openedParent) }
                        compose.onNodeWithText("Discard").performClick()
                        compose.onNodeWithText(newRecord).assertIsDisplayed()
                    }
                    verifyReminder("New event", "Remind minutes before (optional)", "15")
                    compose.runOnIdle { calendar = false }
                    verifyReminder("New task", "Reminder time (HH:MM, optional)", "10:00")
                }
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun foregroundReturnKeepsCalendarViewOnlyWhileWorkspaceAuthorityIsLive() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "nova-utility-resume-${UUID.randomUUID()}")
        val isolated = object : ContextWrapper(context) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
        }
        val owner = Any()
        var visible by mutableStateOf(true)
        var request by mutableStateOf<NovaCoreApp?>(NovaCoreApp.CALENDAR)
        try {
            EvidenceAccess.primary(isolated, owner, { owner }, { true }, { ByteArray(32) { 37 } }, Any()).use { lease ->
                compose.setContent {
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalContext provides isolated,
                        androidx.activity.compose.LocalActivityResultRegistryOwner provides compose.activity,
                    ) {
                        Build106ReviewTheme(true) {
                            IntegratedHome(lease, visible, {}, {}, {}, null, null,
                                coreAppRequest = request, onCoreAppRequestConsumed = { request = null })
                        }
                    }
                }
                compose.onNodeWithTag("nova-calendar").assertIsDisplayed()
                compose.onNodeWithText("Day").performClick().assertIsSelected()
                compose.runOnIdle { visible = false }
                compose.onNodeWithTag("nova-calendar").assertDoesNotExist()
                compose.runOnIdle { visible = true }
                compose.onNodeWithTag("nova-calendar").assertIsDisplayed()
                compose.onNodeWithText("Day").assertIsSelected()
                compose.runOnIdle { lease.close() }
                // Authority retirement posts the surface teardown from the evidence cleanup executor.
                compose.waitUntil(timeoutMillis = 5_000) {
                    compose.onAllNodesWithTag("nova-calendar").fetchSemanticsNodes().isEmpty()
                }
                compose.onNodeWithTag("nova-calendar").assertDoesNotExist()
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun selectedDocumentSharesOnlyItsReadGrant() {
        val root = DocumentsContract.buildTreeDocumentUri("example.documents", "root")
        val selected = DocumentsContract.buildDocumentUriUsingTree(root, "report")
        val file = NovaFile("report", "Report", "text/plain", 30L, null, 0)
        val share = novaFileShareIntent(selected, file)
        assertEquals(Intent.ACTION_SEND, share.action)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, share.flags)
        assertEquals("text/plain", share.type)
        assertEquals(selected, share.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals(1, share.clipData!!.itemCount)
        assertEquals(selected, share.clipData!!.getItemAt(0).uri)
        for (wrong in listOf(file.copy(id = "sibling"),
            file.copy(mimeType = Document.MIME_TYPE_DIR),
            file.copy(flags = Document.FLAG_VIRTUAL_DOCUMENT))) {
            assertTrue(runCatching { novaFileShareIntent(selected, wrong) }.isFailure)
        }
        assertTrue(runCatching { novaFileShareIntent(root, file) }.isFailure)
    }

    @Test fun savedUsageTotalsRequireConsentReplaceDatesAndCanBeErased() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "nova-usage-${UUID.randomUUID()}")
        val isolated = object : ContextWrapper(context) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
        }
        val owner = Any()
        val gate = Any()
        fun access() = EvidenceAccess.primary(isolated, owner, { owner }, { true }, { ByteArray(32) { 27 } }, gate)
        val start = LocalDate.of(2026, 1, 1)
        try {
            access().use { lease -> SpaceContext(isolated, lease).use { space ->
                assertTrue(runCatching { NovaUsageHistory.save(space, mapOf(start to 100L)) { false } }.isFailure)
                assertTrue(NovaUsageHistory.read(space).isEmpty())
                for (batch in 0..4) {
                    val days = (0..6).associate { start.plusDays((batch * 7 + it).toLong()) to 100L }
                    NovaUsageHistory.save(space, days) { true }
                }
                val last = start.plusDays(34)
                val saved = NovaUsageHistory.save(space, mapOf(last to 350L)) { true }
                assertEquals(31, saved.size)
                assertFalse(start in saved)
                assertEquals(350L, saved.getValue(last))
            } }
            assertTrue(root.walkTopDown().any { it.isFile && it.extension == "enc" })
            assertFalse(root.walkTopDown().filter(File::isFile).any { it.readBytes().decodeToString().contains("2026-01-") })
            access().use { lease -> SpaceContext(isolated, lease).use { space ->
                assertEquals(31, NovaUsageHistory.read(space).size)
                assertTrue(runCatching { NovaUsageHistory.clear(space) { false } }.isFailure)
                NovaUsageHistory.clear(space) { true }
                assertTrue(NovaUsageHistory.read(space).isEmpty())
            } }
        } finally { root.deleteRecursively() }
    }

    @Test fun installedVersionHistoryRecordsOnlyObservedVersionsAndDeduplicates() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val history = NovaSystemConfig(app, "test-updates-${UUID.randomUUID().toString().take(24)}")
        try {
            val installed = PackageInfo().apply {
                versionName = "fixture"
                setLongVersionCode(99L)
                lastUpdateTime = 100_000L
            }
            assertTrue(NovaUpdateHistory.read(history).isEmpty())
            repeat(2) { NovaUpdateHistory.recordObserved(history, installed) }
            assertEquals(listOf(NovaObservedVersion("fixture", 99L, 100_000L)), NovaUpdateHistory.read(history))
            installed.setLongVersionCode(100L)
            installed.lastUpdateTime = 200_000L
            NovaUpdateHistory.recordObserved(history, installed)
            assertEquals(listOf(100L, 99L), NovaUpdateHistory.read(history).map { it.build })
        } finally { history.clear() }
    }

    @Test fun coverSystemsSearchOpensAllowedUtilitiesAndExcludesBlockedOnes() {
        val calendar = LauncherBuiltIn.CALENDAR.app(compose.activity.packageName)
        val notes = LauncherBuiltIn.NOTES.app(compose.activity.packageName)
        val opened = mutableListOf<String>()
        showUtilities(false, opened, null, listOf(calendar, notes),
            mapOf(calendar.component to Decision.APPROVED, notes.component to Decision.UNAPPROVED))
        val search = compose.onNodeWithText("Search NovaOS features")
        search.performTextInput("notes")
        compose.onNodeWithText(notes.label).assertDoesNotExist()
        search.performTextClearance()
        search.performTextInput("calendar")
        compose.onNodeWithText(calendar.label).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(calendar.label), opened) }
    }

    @Test fun coverDiscoverOpensTheOwnerChecklist() {
        showUtilities(false, mutableListOf(), NovaSystemId.DISCOVER)
        compose.onNodeWithText("What’s New").assertIsDisplayed()
        captureNovaSystem("discover-whats-new-cover")
        compose.onNodeWithText("Test Centre").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Main WhatsApp capture"))
        compose.onNodeWithText("Main WhatsApp capture").performScrollTo().assertIsDisplayed()
        captureNovaSystem("discover-test-centre-cover")
    }

    @Test fun innerDiscoverShowsTheProvisionalWaveERoadmap() {
        showUtilities(true, mutableListOf(), NovaSystemId.DISCOVER)
        compose.onNodeWithText("Upcoming").performClick()
        // Preserve the roadmap's actual UI coverage under the historical test identity.
        // The APK's source build (including historical debug upgrade fixtures) determines
        // the next provisional build. Do not derive the expectation from the roadmap JSON.
        val sourceBuild = BuildConfig.NOVAOS_SOURCE_BUILD
        compose.onNodeWithText("Planned for Build ${sourceBuild + 1}").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Bug fixes").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Design refinements").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Improve existing features based on owner acceptance").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Planned for Build 107").assertDoesNotExist()
        compose.onNodeWithText("Planned for Build 108").assertDoesNotExist()
        compose.onNodeWithText("Planned for Build $sourceBuild").assertDoesNotExist()
        compose.onNodeWithText("Plans can change before release.").performScrollTo().assertIsDisplayed()
        captureNovaSystem("discover-upcoming-inner")
    }

    private fun showUtilities(
        wide: Boolean,
        opened: MutableList<String>,
        feature: NovaSystemId? = NovaSystemId.UTILITIES,
        apps: List<uk.co.traynor.privategallery.launcher.LauncherApp> = emptyList(),
        decisions: Map<String, Decision> = emptyMap(),
        premium: () -> Boolean = { false },
    ) {
        val actions = LauncherUiActions(save = { true }, launchApp = {}, launchShortcut = {}, openWorkspace = {},
            selectHome = {}, continueWithCurrentHome = {}, emergencyPhone = {}, reviewSanctuary = {},
            setOutsideProtection = {}, chooseWallpaper = {}, addWidget = {}, removeWidget = {},
            exportLayout = {}, importLayout = {}, renderWidget = { _, _ -> })
        val host = NovaSystemHost(
            NovaLauncherState(), apps, decisions, actions, wide, setOfNotNull(feature),
            onBack = {}, open = { false },
            platform = LauncherNovaSystemsActions({ true }, { opened.add(it.label) }, { opened.add(it.label) },
                { false }, { opened.add("Updates & About") }),
        )
        compose.setContent {
            Build106ReviewTheme(premium(), dark = !wide) {
                NovaSystemsPanel(novaSystemFeatures, feature, host)
            }
        }
        compose.onNodeWithText(novaSystemFeatures.firstOrNull { it.id == feature }?.title ?: "NovaOS systems").assertIsDisplayed()
    }
}
