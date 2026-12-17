package uk.co.traynor.privategallery.core.backup

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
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
        val packageName = if (BuildConfig.NOVAOS_TEST_EDITION) {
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
                } finally {
                    destinationKey.fill(0)
                }
            }
        } finally {
            resolver.delete(document, null, null)
            sourceRoot.deleteRecursively()
        }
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
