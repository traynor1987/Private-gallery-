package uk.co.traynor.privategallery.core.companion

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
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
            val panel = CompanionChatPanel(context, content, 360, 200, chat, scope,
                mayAct = { false }, closeAfterTransfer = {})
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
            } finally {
                panel.retire()
                scope.cancel()
            }
        }
    }
}
