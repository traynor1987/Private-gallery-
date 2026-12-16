package uk.co.traynor.privategallery.core.backup

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import uk.co.traynor.privategallery.core.vault.AndroidVaultRepository
import uk.co.traynor.privategallery.core.vault.ImportResult
import uk.co.traynor.privategallery.core.vault.VaultImportSource
import java.io.File

class TestEditionFirstLaunchTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun freshLauncherCreatesPinOpensWorkspaceAndImportsPortableArchive() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertEquals("uk.co.traynor.privategallery.testedition", context.packageName)
        assertTrue(BuildConfig.NOVAOS_TEST_EDITION)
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
                compose.onNodeWithText("Open Test Workspace").assertIsDisplayed().performClick()
                compose.waitUntil(20_000) {
                    compose.onAllNodesWithText("Set up NovaOS").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("Set up NovaOS").assertIsDisplayed()
                val pin = "613842"
                val fields = compose.onAllNodes(hasSetTextAction())
                fields.assertCountEquals(2)
                fields[0].performTextInput(pin)
                fields[1].performTextInput(pin)
                compose.onNodeWithText("Create PIN").performScrollTo().performClick()

                compose.waitUntil(20_000) { compose.onAllNodesWithText("Recovery key").fetchSemanticsNodes().isNotEmpty() }
                val recoveryKey = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
                    useUnmergedTree = true).fetchSemanticsNodes()
                    .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                    .map { it.text }
                    .single { it.replace(" ", "").matches(Regex("[A-Za-z0-9_-]{43}")) }
                compose.onNode(isToggleable()).performScrollTo().performClick()
                compose.onNode(hasSetTextAction()).performScrollTo().performTextInput(recoveryKey)
                compose.onNodeWithText("Continue").performScrollTo().performClick()
                compose.waitUntil(20_000) {
                    compose.onAllNodesWithTag("preview-home").fetchSemanticsNodes().isNotEmpty() ||
                        compose.onAllNodesWithText("Finish").fetchSemanticsNodes().isNotEmpty()
                }
                if (compose.onAllNodesWithText("Finish").fetchSemanticsNodes().isNotEmpty()) {
                    compose.onNodeWithText("Finish").performClick()
                }
                compose.onNodeWithTag("preview-home").assertIsDisplayed()
                assertTrue(pinStore.isConfigured)
                assertTrue(RecoveryVaultKeyStore(context).isConfigured)
                val destinationKey = pinStore.unlock(pin.toCharArray())
                try {
                    val destination = AndroidVaultRepository(context, destinationKey)
                    assertTrue(destination.items().isEmpty())
                    val recovery = "synthetic Test Edition archive recovery"
                    val payload = "Fictional cross-install backup payload"
                    val sourceId = writeFixture(context, sourceRoot, document, destinationKey, recovery, payload)
                    assertEquals(1, resolver.update(document, ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }, null, null))

                    compose.onNodeWithTag("open-apps").performClick()
                    // Android DocumentsUI backgrounds the vault. Select the existing bounded
                    // auto-lock option through Settings before opening the real picker.
                    compose.onNodeWithTag("app-native-settings").performScrollTo().performClick()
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

    private fun selectDocument(fileName: String) {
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
        val deadline = SystemClock.uptimeMillis() + 20_000
        var openedDrawer = false
        var selectedDownloads = false
        while (SystemClock.uptimeMillis() < deadline) {
            val root = automation.rootInActiveWindow
            if (root?.packageName?.contains("documentsui") == true) {
                find(root) { it.text?.toString() == fileName }?.let {
                    if (click(it)) return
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
        error("Android DocumentsUI did not open the synthetic archive")
    }
}
