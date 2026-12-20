package uk.co.traynor.privategallery.core.backup

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Color
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import uk.co.traynor.privategallery.core.hidden.HiddenCredentialStore
import uk.co.traynor.privategallery.core.hidden.HiddenRepository
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import java.io.ByteArrayOutputStream
import android.os.SystemClock
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import uk.co.traynor.privategallery.MainActivity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.security.PinVaultKeyStore
import uk.co.traynor.privategallery.core.security.RecoveryVaultKeyStore
import uk.co.traynor.privategallery.core.security.RecoverySetupInput
import uk.co.traynor.privategallery.core.vault.AndroidVaultRepository
import uk.co.traynor.privategallery.core.vault.ImportResult
import uk.co.traynor.privategallery.core.vault.VaultImportSource
import java.io.File

class TestEditionFirstLaunchTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun freshLauncherCreatesPinOpensWorkspaceAndImportsPortableArchive() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val packageName = if (BuildConfig.NOVAOS_RESTORE_ONLY) {
            "uk.co.traynor.privategallery.restoreedition"
        } else if (BuildConfig.NOVAOS_TEST_EDITION) {
            "uk.co.traynor.privategallery.testedition"
        } else {
            "uk.co.traynor.privategallery"
        }
        assertEquals(packageName, context.packageName)
        val pinStore = PinVaultKeyStore(context)
        assertFalse("Test Edition must be freshly installed", pinStore.isConfigured)
        val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        val sourceRoot = File(context.cacheDir, "test-edition-source").apply { check(mkdir()) }
        val fixtureName = "NovaOS106-synthetic-restore.novabak"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fixtureName)
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val document = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        try {
            ActivityScenario.launch<Activity>(launch).use {
                if (BuildConfig.NOVAOS_TEST_EDITION) {
                    compose.onNodeWithText("Open Test Workspace").assertIsDisplayed().performClick()
                } else {
                    compose.waitUntil(20_000) {
                        hasTextNow("Set up NovaOS") || hasTextNow("Not Now")
                    }
                    if (hasTextNow("Not Now")) compose.onNodeWithText("Not Now").performClick()
                }
                compose.waitUntil(20_000) { hasTextNow("Set up NovaOS") }
                compose.onNodeWithText("Set up NovaOS").assertIsDisplayed()
                val pin = "613842"
                val fields = compose.onAllNodes(hasSetTextAction())
                fields.assertCountEquals(2)
                fields[0].performTextInput(pin)
                fields[1].performTextInput(pin)
                compose.onNodeWithText("Create PIN").performScrollTo().performClick()

                compose.waitUntil(20_000) { compose.onAllNodesWithText("Recovery key").fetchSemanticsNodes().isNotEmpty() }
                val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
                compose.onNodeWithText("Copy Recovery Key").performScrollTo().performClick()
                val recoveryKey = compose.runOnIdle {
                    val copied = checkNotNull(clipboard.primaryClip)
                    assertTrue(copied.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true)
                    checkNotNull(copied.getItemAt(0).text).toString()
                }
                compose.onNodeWithText("Hide Recovery Key").performScrollTo().performClick()
                compose.onNodeWithText(recoveryKey).assertDoesNotExist()
                compose.onNodeWithText("Reveal Recovery Key").performScrollTo().performClick()
                compose.onNodeWithText(recoveryKey).performScrollTo().assertIsDisplayed()
                compose.onNodeWithText("Paste Recovery Key").performScrollTo().performClick()
                compose.onNodeWithText("Recovery key pasted.").assertExists()
                compose.runOnIdle {
                    assertNull(clipboard.primaryClip)
                    val formatted = "\uFEFF  " + recoveryKey.chunked(5).joinToString("\r\n") + "=\n"
                    clipboard.setPrimaryClip(ClipData.newPlainText("Synthetic formatting fixture", formatted))
                }
                compose.onNodeWithText("Paste Recovery Key").performScrollTo().performClick()
                compose.onNodeWithText("Recovery key pasted.").assertExists()
                compose.runOnIdle {
                    assertEquals("Synthetic formatting fixture", clipboard.primaryClipDescription?.label?.toString())
                    clipboard.clearPrimaryClip()
                }
                compose.onNode(isToggleable() and isOff()).performScrollTo().performClick()
                val different = (if (recoveryKey.first() == 'A') "B" else "A") + recoveryKey.drop(1)
                compose.onNode(hasSetTextAction()).performScrollTo().performTextReplacement(different)
                compose.onNodeWithText("Continue").performScrollTo().performClick()
                compose.onNodeWithText("Recovery key could not be confirmed. Check the saved key and try again.").assertExists()
                assertFalse(RecoveryVaultKeyStore(context).isConfigured)

                compose.onNodeWithText("Save Recovery Key File").performScrollTo().performClick()
                selectDocument()
                resumeRecoveryAfterPicker(pin)
                compose.waitUntil(20_000) { hasTextNow("Recovery key file saved.") }
                compose.onNodeWithText("Import Recovery Key File").performScrollTo().performClick()
                selectDocument(RecoverySetupInput.FILE_NAME)
                resumeRecoveryAfterPicker(pin)
                compose.waitUntil(20_000) { hasTextNow("Recovery key loaded into the confirmation field.") }
                if (compose.onAllNodes(isToggleable() and isOff()).fetchSemanticsNodes().isNotEmpty()) {
                    compose.onNode(isToggleable() and isOff()).performScrollTo().performClick()
                }
                compose.onNodeWithText("Continue").performScrollTo().performClick()
                compose.waitUntil(20_000) {
                    compose.onAllNodesWithTag("preview-home").fetchSemanticsNodes().isNotEmpty() ||
                        compose.onAllNodesWithText("Finish").fetchSemanticsNodes().isNotEmpty()
                }
                if (compose.onAllNodesWithText("Finish").fetchSemanticsNodes().isNotEmpty()) {
                    compose.onNodeWithText("Finish").performClick()
                }
                compose.onNodeWithTag("private-modern-workspace").assertIsDisplayed()
                assertTrue(pinStore.isConfigured)
                assertTrue(RecoveryVaultKeyStore(context).isConfigured)
                val destinationKey = pinStore.unlock(pin.toCharArray())
                try {
                    val recovered = RecoveryVaultKeyStore(context).unlock(recoveryKey.toCharArray())
                    try { assertTrue(recovered.contentEquals(destinationKey)) } finally { recovered.fill(0) }
                    val destination = AndroidVaultRepository(context, destinationKey)
                    assertTrue(destination.items().isEmpty())
                    val recovery = "synthetic Test Edition archive recovery"
                    val payload = "Fictional cross-install backup payload"
                    val sourceId = writeFixture(context, sourceRoot, document, destinationKey, recovery, payload)
                    assertEquals(1, resolver.update(document, ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }, null, null))

                    // Android DocumentsUI backgrounds the vault. Select the existing bounded
                    // auto-lock option through Settings before opening the real picker.
                    compose.onNodeWithText("Space settings").performScrollTo().performClick()
                    compose.onNodeWithText("Privacy & Security").performScrollTo().performClick()
                    compose.onNodeWithText("After 5 minutes").performScrollTo().performClick()
                    compose.onNodeWithTag("workspace-tab-home").performClick()
                    verifyModernWorkspace()
                    openWorkspaceSettings()
                    compose.onNodeWithText("Privacy & Security").performScrollTo().performClick()
                    compose.onNodeWithText("Nova Backup · portable backup and restore").performScrollTo().performClick()
                    compose.onNodeWithText("Restore").performScrollTo().performClick()
                    selectDocument(fixtureName)
                    compose.waitUntil(20_000) {
                        runCatching { compose.onAllNodesWithText("Unlock archive").fetchSemanticsNodes().isNotEmpty() }
                            .getOrElse { if (it is IllegalStateException && it.message?.contains("No compose hierarchies") == true) false else throw it }
                    }
                    compose.onNode(hasSetTextAction()).performScrollTo().performTextInput(recovery)
                    compose.onNodeWithText("Validate and preview").performScrollTo().performClick()
                    compose.waitUntil(30_000) { compose.onAllNodesWithText("Restore preview").fetchSemanticsNodes().isNotEmpty() }
                    compose.onNodeWithText("Add media and collections").performScrollTo().performClick()
                    compose.waitUntil(30_000) {
                        compose.onAllNodesWithText("Restored 1 media copies", substring = true).fetchSemanticsNodes().isNotEmpty()
                    }

                    val restored = destination.items().single()
                    assertNotEquals(sourceId, restored.id)
                    assertEquals("original.txt", restored.displayName)
                    destination.withBackupSource(restored.id, { false }) { _, input ->
                        assertArrayEquals(payload.encodeToByteArray(), input.readBytes())
                    }
                    compose.onNodeWithText("Close").performClick()
                    verifyGalleryTransfer(context, destination, pin)
                } finally {
                    destinationKey.fill(0)
                }
            }
        } finally {
            resolver.delete(document, null, null)
            sourceRoot.deleteRecursively()
        }
    }

    private fun verifyModernWorkspace() {
        // Compose caches node IDs on a queried collection. Each destination owns a new bar.
        fun tabs() = compose.onAllNodesWithTag("workspace-navigation")
        tabs().assertCountEquals(1)
        compose.onNodeWithText("Primary Gallery").assertDoesNotExist()
        compose.onNodeWithText("Hidden Gallery").assertDoesNotExist()
        compose.onNodeWithTag("workspace-tab-workspace-apps").performClick()
        val search = compose.onNodeWithTag("workspace-app-search")
        search.performTextInput("calcu")
        search.performImeAction()
        compose.onNodeWithTag("workspace-app-nova-calculator").performClick()
        compose.onNodeWithTag("calculator").assertIsDisplayed()
        tabs().assertCountEquals(1)
        compose.onAllNodesWithTag("nova-navigation").assertCountEquals(0)
        compose.onNodeWithTag("workspace-tab-home").performClick()

        openWorkspaceSettings()
        try {
            compose.waitUntil(20_000) { tabs().fetchSemanticsNodes().size == 1 }
        } catch (failure: ComposeTimeoutException) {
            val layout = compose.runOnIdle {
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().singleOrNull()?.modernWorkspaceChrome()?.layout
            }
            val legacyBars = compose.onAllNodesWithTag("nova-navigation").fetchSemanticsNodes().size
            throw AssertionError("Settings opened with ${tabs().fetchSemanticsNodes().size} workspace bars, " +
                "$legacyBars legacy bars and layout $layout.", failure)
        }
        compose.onNodeWithText("Appearance").performScrollTo().performClick()
        fun selectAndAwait(tag: String) {
            compose.onNodeWithTag(tag).performScrollTo().performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config[SemanticsProperties.Selected] }
            }
        }
        selectAndAwait("workspace-layout-LEGACY")
        selectAndAwait("workspace-layout-MODERN")
        selectAndAwait("workspace-tone-DARK")
        back()
        compose.onNodeWithText("Privacy & Security").assertExists()
        back()
        compose.onNodeWithText("Space settings").performScrollTo().performClick()
        awaitWorkspaceSettings()
        compose.onNodeWithText("Appearance").performScrollTo().performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("workspace-tone-DARK").fetchSemanticsNodes()
                .any { it.config[SemanticsProperties.Selected] }
        }
        compose.onNodeWithTag("workspace-tone-DARK").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("workspace-tab-home").performClick()

        // Exercise the same authenticated layout in a wider Android viewport.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        fun resize(value: String) {
            ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("wm size $value"))
                .use { it.readBytes() }
        }
        try {
            resize("1800x1920")
            compose.waitUntil(20_000) { instrumentation.targetContext.resources.configuration.screenWidthDp >= 640 }
            compose.onNodeWithTag("workspace-tab-workspace-apps").performClick()
            compose.onNodeWithTag("workspace-app-library").assertIsDisplayed()
            tabs().assertCountEquals(1)
            compose.onNodeWithTag("workspace-tab-home").performClick()
        } finally {
            resize("reset")
        }
        compose.waitUntil(20_000) { hasTextNow("Primary Space") }
    }

    private fun verifyGalleryTransfer(context: Context, primary: AndroidVaultRepository, primaryPin: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        listOf(android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO).forEach {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it)
            assertEquals(android.content.pm.PackageManager.PERMISSION_GRANTED, context.checkSelfPermission(it))
        }
        val image = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.CYAN)
        val photo = try {
            ByteArrayOutputStream().use { output ->
                check(image.compress(Bitmap.CompressFormat.PNG, 100, output))
                output.toByteArray()
            }
        } finally { image.recycle() }
        val movie = instrumentation.context.assets.open("valid.mp4").use { it.readBytes() }
        val files = listOf(
            MediaFixture("Workspace-photo.png", "image/png", MediaStore.Images.Media.EXTERNAL_CONTENT_URI, photo),
            MediaFixture("Workspace-video.mp4", "video/mp4", MediaStore.Video.Media.EXTERNAL_CONTENT_URI, movie),
        )
        val resolver = context.contentResolver
        val media = mutableListOf<Uri>()
        try {
            files.forEach { fixture ->
                val item = checkNotNull(resolver.insert(fixture.collection, ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fixture.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, fixture.mime)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }))
                media += item
                checkNotNull(resolver.openOutputStream(item)).use { it.write(fixture.bytes) }
                assertEquals(1, resolver.update(item, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null))
            }
            compose.onNodeWithTag("workspace-tab-home").performClick()
            compose.onNodeWithText("Device Gallery").performScrollTo().performClick()
            selectMedia(files)
            compose.onNodeWithText("Allow Gallery access").assertDoesNotExist()
            compose.onNodeWithText("Copy to Vault").performClick()
            compose.waitUntil(30_000) { primary.items().count { item -> files.any { it.name == item.displayName } } == 2 }
            files.zip(media).forEach { (fixture, uri) ->
                assertArrayEquals(fixture.bytes, checkNotNull(resolver.openInputStream(uri)).use { it.readBytes() })
            }
            compose.onNodeWithTag("workspace-tab-home").performClick()

            openWorkspaceSettings()
            compose.onNodeWithText("Updates & About").performScrollTo().performClick()
            val installed = compose.onNodeWithTag("settings-installed-version")
            repeat(5) { installed.performScrollTo().performClick() }
            compose.onNodeWithTag("settings-about-version").performScrollTo().performClick()
            repeat(4) { installed.performScrollTo().performClick() }
            val hiddenPin = "769315"
            val hiddenFields = compose.onAllNodes(hasSetTextAction())
            hiddenFields.assertCountEquals(2)
            hiddenFields[0].performTextInput(hiddenPin)
            hiddenFields[1].performTextInput(hiddenPin)
            compose.onNodeWithText("Create Hidden").performScrollTo().performClick()
            compose.waitUntil(20_000) { hasTextNow("Hidden Gallery") }
            openWorkspaceSettings()
            compose.onNodeWithText("Appearance").performScrollTo().performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithTag("workspace-tone-SYSTEM").fetchSemanticsNodes()
                    .any { it.config[SemanticsProperties.Selected] }
            }
            compose.onNodeWithTag("workspace-tone-LIGHT").performScrollTo().performClick()
            compose.waitUntil(15_000) {
                compose.onNodeWithTag("workspace-tone-LIGHT").fetchSemanticsNode().config[SemanticsProperties.Selected]
            }
            back()
            compose.onNodeWithText("Privacy & Security").performScrollTo().performClick()
            compose.onNodeWithText("Hidden auto-lock").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Change PIN").assertDoesNotExist()
            compose.onNodeWithTag("workspace-tab-home").performClick()

            compose.onNodeWithTag("workspace-tab-workspace-apps").performClick()
            val search = compose.onNodeWithTag("workspace-app-search")
            search.performTextInput("NovaOS Labs")
            compose.onNodeWithText("No apps match your search.").assertIsDisplayed()
            search.performTextReplacement("Primary Gallery")
            compose.onNodeWithTag("workspace-app-workspace-primary-gallery").performClick()
            compose.waitUntil(20_000) { hasTextNow("Enter NovaOS") || hasTextNow("Enter passcode") }
            if (hasTextNow("Enter NovaOS")) compose.onNodeWithTag("enter-novaos").performClick()
            primaryPin.forEach { compose.onNodeWithText(it.toString()).performClick() }
            compose.onNodeWithText("Unlock").performScrollTo().performClick()
            compose.waitUntil(20_000) { hasTextNow("Primary Gallery") }
            selectMedia(files)
            compose.onNodeWithText("Move to Hidden").performClick()
            compose.onNodeWithText("Move 2 selected items?").assertIsDisplayed()
            compose.onAllNodesWithText("Move to Hidden").onLast().performClick()
            compose.waitUntil(30_000) {
                primary.recentlyDeleted().count { item -> files.any { it.name == item.displayName } } == 2
            }
            val independent = HiddenSession(SystemClock::elapsedRealtime)
            try {
                assertTrue(independent.complete(independent.beginAuthentication(),
                    HiddenCredentialStore(context).unlock(hiddenPin.toCharArray())))
                val destination = HiddenRepository(context, independent)
                files.forEach { fixture ->
                    val item = destination.items().single { it.displayName == fixture.name }
                    destination.verify(item.id)
                    val decoded = destination.read(item.id)
                    try { assertArrayEquals(fixture.bytes, decoded) } finally { decoded.fill(0) }
                }
            } finally { independent.lock() }
            compose.onNodeWithTag("workspace-tab-home").performClick()
            compose.onNodeWithText("Panic Exit").performScrollTo().performClick()
            compose.waitUntil(20_000) { hasTextNow("Enter NovaOS") }
            compose.onNodeWithTag("workspace-navigation").assertDoesNotExist()
        } finally {
            media.forEach { resolver.delete(it, null, null) }
        }
    }

    private data class MediaFixture(val name: String, val mime: String, val collection: Uri, val bytes: ByteArray)

    private fun selectMedia(files: List<MediaFixture>) {
        files.forEach { media ->
            compose.waitUntil(25_000) {
                try {
                    compose.onAllNodesWithContentDescription(media.name).fetchSemanticsNodes().isNotEmpty()
                } catch (transition: IllegalStateException) {
                    if (transition.message?.contains("No compose hierarchies") != true) throw transition
                    false
                }
            }
        }
        compose.onNodeWithContentDescription(files.first().name).performSemanticsAction(SemanticsActions.OnLongClick) { it() }
        compose.onNodeWithContentDescription(files.last().name).performClick()
    }

    private fun openWorkspaceSettings() {
        compose.waitUntil(15_000) { hasTextNow("Primary Space") || hasTextNow("Hidden Space") }
        compose.onNodeWithContentDescription("Open Settings").performClick()
        awaitWorkspaceSettings()
    }

    private fun awaitWorkspaceSettings() {
        try {
            compose.waitUntil(20_000) { hasTextNow("Appearance") && hasTextNow("Privacy & Security") }
        } catch (failure: ComposeTimeoutException) {
            val visible = listOf("Enter NovaOS", "Set up NovaOS", "Primary Space", "Hidden Space",
                "Settings", "Appearance", "Privacy & Security").filter(::hasTextNow)
            throw AssertionError("The unified Settings menu did not open. Known labels: $visible", failure)
        }
    }

    private fun back() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
    }

    private fun writeFixture(
        context: Context,
        root: File,
        document: Uri,
        destinationKey: ByteArray,
        recovery: String,
        payload: String,
    ): String {
        val source = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir(): File = File(root, "private").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
        }
        val sourceKey = ByteArray(32).also(java.security.SecureRandom()::nextBytes)
        try {
            assertFalse(sourceKey.contentEquals(destinationKey))
            val vault = AndroidVaultRepository(source, sourceKey)
            val imported = vault.importVerified(VaultImportSource(
                "original.txt", "text/plain", { payload.byteInputStream() }, createDistinctCopy = true,
            )) as ImportResult.Imported
            val access = EvidenceAccess.primary(source, sourceKey, { sourceKey }, { true }, { sourceKey.copyOf() }, Any())
            val archive = File(root, "source.novabak")
            val provider = object : BackupProvider {
                override val label = "Synthetic source archive"
                override fun read() = archive.inputStream()
                override fun write() = archive.outputStream()
            }
            BackupCoordinator(source, access).use { backup ->
                assertEquals(1, backup.export(provider, recovery.toCharArray()).items)
            }
            checkNotNull(context.contentResolver.openOutputStream(document)).use { output ->
                archive.inputStream().use { it.copyTo(output) }
            }
            return imported.item.id
        } finally {
            sourceKey.fill(0)
        }
    }

    private fun hasTextNow(text: String): Boolean = try {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    } catch (transition: IllegalStateException) {
        if (transition.message?.contains("No compose hierarchies") != true) throw transition
        false
    }

    private fun resumeRecoveryAfterPicker(pin: String) {
        compose.waitUntil(20_000) {
            hasTextNow("Recovery key") || hasTextNow("Enter NovaOS") || hasTextNow("Enter passcode")
        }
        if (hasTextNow("Recovery key")) return
        if (hasTextNow("Enter NovaOS")) compose.onNodeWithTag("enter-novaos").performClick()
        pin.forEach { compose.onNodeWithText(it.toString()).performClick() }
        compose.onNodeWithText("Unlock").performScrollTo().performClick()
        compose.waitUntil(20_000) { hasTextNow("Recovery key") }
    }

    private fun selectDocument(fileName: String? = null) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun find(node: AccessibilityNodeInfo?, matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.isVisibleToUser && matches(node)) return node
            for (index in 0 until node.childCount) {
                find(node.getChild(index), matches)?.let { return it }
            }
            return null
        }
        fun click(node: AccessibilityNodeInfo): Boolean {
            var current: AccessibilityNodeInfo? = node
            while (current != null) {
                if (current.isClickable) return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                current = current.parent
            }
            return false
        }
        fun awaitReturn() {
            val target = InstrumentationRegistry.getInstrumentation().targetContext.packageName
            val deadline = SystemClock.uptimeMillis() + 20_000
            while (SystemClock.uptimeMillis() < deadline) {
                if (automation.rootInActiveWindow?.packageName?.toString() == target) return
                Thread.sleep(100)
            }
            error("Android DocumentsUI did not return to NovaOS")
        }
        val deadline = SystemClock.uptimeMillis() + 20_000
        var openedDrawer = false
        var selectedDownloads = false
        while (SystemClock.uptimeMillis() < deadline) {
            val root = automation.rootInActiveWindow
            if (root?.packageName?.contains("documentsui") == true) {
                if (fileName == null) {
                    find(root) { it.text?.toString()?.equals("Save", ignoreCase = true) == true && it.isEnabled }?.let {
                        if (click(it)) {
                            awaitReturn()
                            return
                        }
                    }
                } else {
                    find(root) { it.text?.toString() == fileName }?.let {
                        if (click(it)) {
                            awaitReturn()
                            return
                        }
                    }
                }
                if (!selectedDownloads) {
                    find(root) { it.text?.toString() == "Downloads" }?.let { selectedDownloads = click(it) }
                }
                if (!openedDrawer && !selectedDownloads) {
                    find(root) { it.contentDescription?.toString() in setOf(
                        "Show roots", "Show navigation menu", "Open navigation drawer"
                    ) }?.let { openedDrawer = click(it) }
                }
            }
            Thread.sleep(100)
        }
        error("Android DocumentsUI did not finish selecting the test document")
    }
}
