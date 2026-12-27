package uk.co.traynor.privategallery.core.companion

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
                val send = views.filterIsInstance<Button>().single { it.text.toString() == "Ask Nova" }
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
}
