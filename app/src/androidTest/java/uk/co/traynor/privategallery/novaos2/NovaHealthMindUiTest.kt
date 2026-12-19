package uk.co.traynor.privategallery.novaos2

import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import uk.co.traynor.privategallery.core.backup.BackupFixture62
import org.json.JSONObject
import uk.co.traynor.privategallery.core.backup.PortableArchive
import uk.co.traynor.privategallery.core.backup.BackupFile62
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.ReleaseScreenshots62
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.home2.MindData
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class NovaHealthMindUiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rule = RuleChain.outerRule(BrowserViewportRule(fontScale = 1.15f) {
        if (it.startsWith("inner")) 820 to 920 else 375 to 850
    }).around(compose)

    @Test fun coverLogsManualMeasurementWithValidationAndNoAutomaticRead() = withSpace { space, _, _ ->
        var premium by mutableStateOf(true)
        compose.setContent { Build106ReviewTheme(premium, dark = true) { HealthMindScreen(space, {}) } }
        val log = compose.onNodeWithTag("health-log-measurement")
        compose.waitUntil(8_000) { log.isDisplayed() }
        log.performClick()
        val save = compose.onNodeWithTag("health-save-measurement")
        save.assertIsNotEnabled()
        compose.onNodeWithTag("health-value").performTextInput("450")
        save.performClick()
        compose.waitUntil(8_000) { compose.onNodeWithText("450 mL").isDisplayed() }
        captureNovaSystem("health-premium-cover")
        compose.runOnIdle { premium = false }
        captureNovaSystem("health-classic-cover")
        ReleaseScreenshots62.capture(compose.onRoot(), "health-manual-cover")
        compose.onNodeWithText("Data & sources").performClick()
        compose.onNodeWithText("Health Connect").assertIsDisplayed()
        compose.onNodeWithTag("health-steps-status").assertDoesNotExist()
        captureNovaSystem("health-sources-classic-cover")
        compose.runOnIdle { premium = true }
        captureNovaSystem("health-sources-premium-cover")
    }

    @Test fun healthConnectEntryOpensDataSourcesDirectly() = withSpace { space, _, _ ->
        compose.setContent { MaterialTheme(colorScheme = darkColorScheme()) { HealthMindScreen(space, {}, openSources = true) } }
        compose.onNodeWithText("Health Connect").assertIsDisplayed()
    }

    @Test fun innerWeeklyReviewAndFoldingKeepTheMeasuredValues() = withSpace { space, _, _ ->
        HealthRecordStore(space).update {
            it.withMeasurement(LocalDate.now(), HealthMetric.SLEEP, HealthMetric.SLEEP.parse("410"))
                .withMeasurement(LocalDate.now(), HealthMetric.WEIGHT, HealthMetric.WEIGHT.parse("72.25"))
        }
        var width by mutableStateOf(820.dp)
        var premium by mutableStateOf(true)
        compose.setContent {
            Build106ReviewTheme(premium) {
                Box(Modifier.width(width)) { HealthMindScreen(space, {}) }
            }
        }
        compose.onNodeWithText("Weekly review").performClick()
        compose.waitUntil(8_000) { compose.onNodeWithText("72.25 kg").isDisplayed() }
        compose.onNodeWithText("410 min · 1 entry").assertIsDisplayed()
        captureNovaSystem("health-weekly-premium-inner")
        compose.runOnIdle { premium = false }
        captureNovaSystem("health-weekly-classic-inner")
        ReleaseScreenshots62.capture(compose.onRoot(), "health-weekly-inner")
        compose.runOnIdle { width = 375.dp }
        compose.onNodeWithText("72.25 kg").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { width = 820.dp }
        compose.onNodeWithText("72.25 kg").assertIsDisplayed()
    }

    @Test fun encryptedLogReopensAndHealthDeletionLeavesJournalIntact() = withSpace { space, root, reopen ->
        val marker = "Synthetic Health and Mind storage marker"
        val day = LocalDate.now()
        HealthRecordStore(space).update { it.copy(goal = marker) }
        assertTrue(MindData(space).put("primary", "Only journal", journal = true))
        assertTrue(root.walkTopDown().any { it.isFile && it.extension == "enc" })
        assertFalse(root.walkTopDown().filter(File::isFile).any { it.readBytes().decodeToString().contains(marker) })
        space.close()
        reopen().use { fresh ->
            val restarted = HealthRecordStore(fresh)
            assertEquals(marker, restarted.read().goal)
            restarted.delete()
            assertEquals(HealthRecords(), restarted.read())
            assertEquals("Only journal", MindData(fresh).entries("primary").single().text)
            assertTrue(restarted.read().days[day] == null)
        }
    }

    @Test fun legacyPortableArchivePreservesDestinationLocalHealth() {
        val root = BackupFixture62.temporary("health-archive")
        val passphrase = "synthetic health archive".toCharArray()
        try {
            val file = BackupFile62(File(root, "archive"))
            BackupFixture62(File(root, "source"), key = ByteArray(32) { 11 }).use { source ->
                val emptyHealthValues = source.coordinator.space.backupValues(includeHealth = true)
                try {
                    assertFalse("preferences:${HealthRecordStore.NAMESPACE}" in emptyHealthValues)
                } finally {
                    emptyHealthValues.values.forEach { it.fill(0) }
                }
                HealthRecordStore(source.coordinator.space).update { HealthRecords(goal = "Do not add this to an automatic backup") }
                val values = source.coordinator.space.backupValues()
                try {
                    assertFalse("preferences:${HealthRecordStore.NAMESPACE}" in values)
                } finally {
                    values.values.forEach { it.fill(0) }
                }
                source.coordinator.export(file, passphrase.copyOf())
            }
            assertTrue(archiveMinimumReader(file, passphrase) in 1..2)
            val destinationHealth = HealthRecords(goal = "Synthetic destination goal")
            BackupFixture62(File(root, "destination"), key = ByteArray(32) { 33 }).use { destination ->
                HealthRecordStore(destination.coordinator.space).update { destinationHealth }
                destination.coordinator.preview(file, passphrase.copyOf()).use { plan ->
                    destination.coordinator.restoreSettings(plan)
                }
                assertEquals(destinationHealth, HealthRecordStore(destination.coordinator.space).read())
            }
            BackupFixture62(File(root, "hidden"), hidden = true).use { hidden ->
                org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                    HealthRecordStore(hidden.coordinator.space).read()
                }
            }
        } finally {
            passphrase.fill('\u0000')
            root.deleteRecursively()
        }
    }

    @Test fun readerThreeHealthArchiveReencryptsForPrimaryAndRejectsHiddenPreview() {
        val root = BackupFixture62.temporary("health-reader-three")
        val passphrase = "synthetic health archive".toCharArray()
        try {
            val file = BackupFile62(File(root, "archive"))
            val expected = HealthRecords(goal = "Synthetic recovery goal")
                .withMeasurement(LocalDate.of(2026, 1, 12), HealthMetric.SLEEP, checkNotNull(HealthMetric.SLEEP.parse("400")))
            BackupFixture62(File(root, "source"), key = ByteArray(32) { 11 }).use { source ->
                HealthRecordStore(source.coordinator.space).update { expected }
                source.coordinator.export(file, passphrase.copyOf(), includeHealth = true)
            }
            assertEquals(3, archiveMinimumReader(file, passphrase))
            assertFalse(file.file.readBytes().decodeToString().contains(expected.goal))
            BackupFixture62(File(root, "destination"), key = ByteArray(32) { 33 }).use { destination ->
                destination.coordinator.preview(file, passphrase.copyOf()).use { plan ->
                    assertTrue(plan.includesHealth)
                    destination.coordinator.restoreSettings(plan)
                }
                assertEquals(expected, HealthRecordStore(destination.coordinator.space).read())
            }
            BackupFixture62(File(root, "hidden"), hidden = true).use { hidden ->
                org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                    hidden.coordinator.preview(file, passphrase.copyOf()).close()
                }
            }
        } finally {
            passphrase.fill('\u0000')
            root.deleteRecursively()
        }
    }

    @Test fun deniedHealthPermissionStopsBeforeProviderQuery() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        for (metric in ConnectedMetric.entries) {
        val denied = object : ContextWrapper(app) {
            override fun checkSelfPermission(permission: String): Int {
                assertEquals(metric.permission, permission)
                return PackageManager.PERMISSION_DENIED
            }
            override fun getSystemService(name: String): Any? = error("Health Connect was queried without consent")
        }
        assertEquals(HealthReadResult.PermissionDenied, readHealthMetric(denied, metric))
        }
    }

    private fun archiveMinimumReader(file: BackupFile62, passphrase: CharArray): Int {
        var minimum: Int? = null
        file.read().use { input ->
            PortableArchive.read(input, passphrase.copyOf()) { metadata, payload ->
                if (JSONObject(metadata.decodeToString()).getString("category") == "manifest") {
                    check(minimum == null)
                    minimum = JSONObject(payload.readBytes().decodeToString()).getInt("minReader")
                }
            }
        }
        return checkNotNull(minimum)
    }

    private fun withSpace(run: (SpaceContext, File, () -> SpaceContext) -> Unit) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(app.cacheDir, "health-fixture-${UUID.randomUUID()}")
        val isolated = object : ContextWrapper(app) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
        }
        val identity = Any()
        val gate = Any()
        try {
            EvidenceAccess.primary(isolated, identity, { identity }, { true }, { ByteArray(32) { 46 } }, gate).use { access ->
                val reopen = { SpaceContext(isolated, access) }
                reopen().use { space -> run(space, root, reopen) }
            }
        } finally { root.deleteRecursively() }
    }
}
