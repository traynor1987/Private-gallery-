package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Native outside Companion layout smoke test; no session authority, provider calls or microphone. */
@RunWith(AndroidJUnit4::class)
class CompanionChatPanel111Test {
    @Test fun initialPanelShowsConversationAndCompactComposerNotPermanentSettingsAndReminderButtons() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            val chat = CompanionChat(context, scope) { false }
            val metadataOnly = TextView(context).apply { text = "Synthetic authorised signal" }
            var minimised = false
            val panel = CompanionChatPanel(context, content, 360, 200, chat, scope,
                mayAct = { false }, closeAfterTransfer = {}, onMinimize = { minimised = true },
                leadingContent = metadataOnly)
            fun children(view: View): List<View> = listOf(view) +
                if (view is ViewGroup) (0 until view.childCount).flatMap { children(view.getChildAt(it)) } else emptyList()
            try {
                val views = children(content)
                assertTrue(views.filterIsInstance<TextView>().any { it.text.toString() == "Hi — what can I help with?" })
                val editor = views.filterIsInstance<EditText>().single()
                val send = views.filterIsInstance<Button>().single { it.contentDescription == "Send to Nova" }
                val menu = views.filterIsInstance<Button>().single { it.contentDescription == "Companion options" }
                val composer = editor.parent as LinearLayout
                assertSame(composer, send.parent)
                assertEquals(LinearLayout.HORIZONTAL, composer.orientation)
                assertNotSame(composer, menu.parent)
                assertTrue(views.filterIsInstance<Button>().none {
                    it.text.toString() in setOf("Create reminder here", "New reminder", "Remember future chats", "Check connection")
                })
                assertFalse(send.isEnabled)
                assertFalse(editor.isEnabled)
                val scroller = views.filterIsInstance<ScrollView>().single()
                assertSame(content, scroller.parent)
                assertSame(content, composer.parent)
                assertSame(content, (menu.parent as View).parent)
                val scrollParams = scroller.layoutParams as LinearLayout.LayoutParams
                assertEquals(0, scrollParams.height)
                assertEquals(1f, scrollParams.weight, 0f)
                assertFalse(menu.isEnabled)
                assertFalse(views.filterIsInstance<Button>().single {
                    it.contentDescription == "Voice available on Nova Home, not in this app"
                }.isEnabled)
                assertNull(metadataOnly.parent)
                val minimise = views.filterIsInstance<Button>().single { it.contentDescription == "Minimise Nova" }
                minimise.performClick()
                assertTrue(minimised)
                // Bounded overlay with no outer scroll: shrinking its measured height
                // reduces the transcript viewport, but the composer remains visible.
                val density = context.resources.displayMetrics.density
                val width = (360 * density).toInt()
                fun measure(heightDp: Int) {
                    val height = (heightDp * density).toInt()
                    content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                    content.layout(0, 0, width, height)
                }
                measure(460)
                val fullTranscriptHeight = scroller.height
                measure(260)
                assertTrue(scroller.height < fullTranscriptHeight)
                assertTrue(composer.height > 0)
                assertTrue(composer.bottom <= content.height)
                assertEquals(scroller.bottom, composer.top)
            } finally {
                panel.retire()
                scope.cancel()
            }
        }
    }
    @Test fun practicalReminderMarkerIsVisibleWithoutChangingWarningSeverity() {
        val orb = CompanionOverlayOrb().apply { setBounds(0, 0, 100, 100) }
        fun markerPixel(status: CompanionIncomingAnalysis, exactPractical: Boolean): Int {
            orb.attention(status, exactPractical)
            val bitmap = android.graphics.Bitmap.createBitmap(100, 100, android.graphics.Bitmap.Config.ARGB_8888)
            return try {
                orb.draw(android.graphics.Canvas(bitmap))
                bitmap.getPixel(84, 16) // Center of the generic practical marker.
            } finally { bitmap.recycle() }
        }
        val helpful = android.graphics.Color.rgb(114, 224, 204)
        val lower = markerPixel(CompanionIncomingAnalysis.LOWER, false)
        assertNotEquals(helpful, lower)
        assertEquals(helpful, markerPixel(CompanionIncomingAnalysis.LOWER, true))
        assertEquals(lower, markerPixel(CompanionIncomingAnalysis.LOWER, false))
        assertEquals(markerPixel(CompanionIncomingAnalysis.CAUTION, false),
            markerPixel(CompanionIncomingAnalysis.CAUTION, true))
        assertEquals(markerPixel(CompanionIncomingAnalysis.HARMFUL, false),
            markerPixel(CompanionIncomingAnalysis.HARMFUL, true))
        assertNotEquals(helpful, markerPixel(CompanionIncomingAnalysis.NONE, false))
    }

    @Test fun compactMenuKeepsDedicatedSectionsAndPinnedComposer() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val base = instrumentation.targetContext
        val root = File(base.cacheDir, "synthetic-companion-menu-" + UUID.randomUUID())
        check(root.mkdir())
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        lateinit var content: LinearLayout
        lateinit var chat: CompanionChat
        var panel: CompanionChatPanel? = null
        var pauseCalls = 0
        try {
            withContext(Dispatchers.Main.immediate) {
                content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                chat = CompanionChat(context, scope) { true }
                panel = CompanionChatPanel(context, content, 360, 200, chat, scope,
                    mayAct = { true }, closeAfterTransfer = {}, menuActions = listOf("Pause floating" to { pauseCalls++; Unit }))
                checkNotNull(panel).restore(emptyList())
            }
            // Memory restore and the local-only startup connection read finish independently.
            // Wait for both before asserting the manual connection action is available.
            withTimeout(10_000L) {
                chat.current.first { it.memoryReady && !it.memorySaving && !it.checkingConnection }
            }
            withContext(Dispatchers.Main.immediate) {
                fun children(view: View): List<View> = listOf(view) +
                    if (view is ViewGroup) (0 until view.childCount).flatMap { children(view.getChildAt(it)) } else emptyList()
                fun nodes() = children(content)
                fun textExists(value: String) = nodes().filterIsInstance<TextView>().any { it.text.toString() == value }
                fun clickText(value: String) = nodes().filterIsInstance<Button>().single { it.text.toString() == value }.performClick()
                fun clickDescription(value: String) = nodes().filterIsInstance<Button>().single { it.contentDescription == value }.performClick()
                val editor = nodes().filterIsInstance<EditText>().single()
                editor.setText("Unsent synthetic draft")
                clickDescription("Companion options")
                assertFalse(textExists("Check connection"))
                assertFalse(textExists("Pause floating"))
                assertFalse(textExists("Hi — what can I help with?"))
                clickDescription("Permissions")
                assertTrue(textExists("Local data access · independent of message AI sharing consent"))
                assertFalse(textExists("Check connection"))
                clickText("‹  Companion options")
                clickDescription("AI & memory")
                assertTrue(textExists("Check connection"))
                assertTrue(nodes().filterIsInstance<Button>().single {
                    it.text.toString() == "Check connection"
                }.isEnabled)
                // Startup only reads configuration, so do not fire an authenticated network check.
                assertTrue(textExists(chat.current.value.connectionStatus))
                assertFalse(chat.current.value.checkingConnection)
                assertTrue(textExists("Revoke cloud consent"))
                assertTrue(textExists("Message AI · captured context sharing"))
                assertTrue(textExists("Incoming message AI readiness"))
                assertTrue(textExists("Check message AI readiness"))
                assertTrue(textExists("Message AI readiness not checked"))
                assertTrue(textExists("Revoke message AI permission"))
                assertFalse(textExists("Pause floating"))
                clickText("‹  Companion options")
                clickDescription("Floating assistant settings")
                assertTrue(textExists("Pause floating"))
                assertEquals(0, pauseCalls)
                clickText("‹  Companion options")
                clickDescription("More tools")
                assertTrue(textExists("Create reminder here"))
                clickDescription("Hide Companion options")
                assertSame(editor, nodes().filterIsInstance<EditText>().single())
                assertEquals("Unsent synthetic draft", editor.text.toString())
                assertTrue(textExists("Hi — what can I help with?"))
                assertTrue(chat.current.value.exchanges.isEmpty())
                assertNull(chat.current.value.review)
                assertNull(chat.current.value.reminder)
                assertEquals(0, pauseCalls)
            }
        } finally {
            withContext(Dispatchers.Main.immediate) {
                panel?.retire()
                scope.cancel()
            }
            check(root.deleteRecursively())
        }
    }

}
