package uk.co.traynor.privategallery.home2

import android.content.Context
import android.content.ContextWrapper
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext

/** Isolated synthetic rows; never reads the real Android Calendar provider or grants Android access. */
class NovaCalendarConsent107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class Fixture : AutoCloseable {
        private val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "calendar-consent-${UUID.randomUUID()}")
        private val context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        private val owner = Any()
        private val key = ByteArray(32) { 72 }
        val access = EvidenceAccess.primary(context, owner, { owner }, { true }, { key.copyOf() }, Any())
        val space = SpaceContext(context, access)
        override fun close() { space.close(); access.close(); key.fill(0); root.deleteRecursively() }
    }

    private class Source : NovaCalendarReadSource {
        val granted = AtomicBoolean(true)
        val reads = AtomicInteger()
        override fun androidGranted(space: SpaceContext) = granted.get()
        override fun read(space: SpaceContext, dates: List<LocalDate>, zone: ZoneId, signal: CancellationSignal,
            authorized: () -> Boolean): DeviceCalendarRange {
            check(!signal.isCanceled && authorized())
            reads.incrementAndGet()
            return DeviceCalendarRange(dates.associateWith { DeviceDay(listOf(DeviceOccurrence("Synthetic event", "All day")), false) }, false)
        }
    }

    @Test fun askOnceHourAndDenyAreRealLocalProviderReviewBoundaries() = Fixture().use { f ->
        val source = Source()
        val first = LocalDate.of(2027, 1, 1)
        val current = mutableStateOf(listOf(first, first.plusDays(1)))
        val zone = ZoneId.of("Europe/London")
        compose.setContent { MaterialTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val shown = NovaAndroidCalendarRange(f.space, current.value, zone, source)
                if (shown.report != null) Text("Synthetic calendar result")
            }
        } }
        fun click(label: String) { compose.onNodeWithText(label).performScrollTo().performClick() }
        fun waitText(label: String) {
            compose.waitUntil(5000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        }
        waitText("Show Android Calendar")
        click("Show Android Calendar")
        click("Ask every time")
        waitText("Ask each time selected. No Calendar read is authorized.")
        compose.runOnIdle { assertEquals(0, source.reads.get()) }
        click("Allow once — current dates")
        waitText("Synthetic calendar result")
        compose.runOnIdle { assertEquals(1, source.reads.get()) }
        compose.runOnIdle { current.value = listOf(first.plusDays(2), first.plusDays(3)) }
        waitText("Allow once — current dates")
        compose.onNodeWithText("Synthetic calendar result").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, source.reads.get()) }
        click("Allow for 1 hour")
        waitText("Synthetic calendar result")
        compose.runOnIdle { current.value = listOf(first.plusDays(4), first.plusDays(5)) }
        compose.waitUntil(5000) { source.reads.get() == 3 }
        waitText("Synthetic calendar result")
        compose.runOnIdle { source.granted.set(false) }
        waitText("Allow Android Calendar access")
        compose.onNodeWithText("Synthetic calendar result").assertDoesNotExist()
        compose.runOnIdle { source.granted.set(true) }
        waitText("Always in this Calendar view")
        compose.runOnIdle { assertEquals(3, source.reads.get()) }
        click("Always in this Calendar view")
        waitText("Synthetic calendar result")
        click("Deny and hide Android Calendar")
        waitText("Show Android Calendar")
        compose.onNodeWithText("Synthetic calendar result").assertDoesNotExist()
        compose.runOnIdle { assertEquals(4, source.reads.get()) }
    }
}
