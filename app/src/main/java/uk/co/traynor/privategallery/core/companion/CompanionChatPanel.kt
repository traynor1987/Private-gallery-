package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.graphics.Color
import android.text.InputFilter
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import uk.co.traynor.privategallery.home2.openCompanionScheduledReminder
import uk.co.traynor.privategallery.intelligence.ASSISTANT_QUESTION_LIMIT

/** Native input in the actual overlay, rather than a launcher shortcut to another screen. */
internal class CompanionChatPanel(
    private val context: Context,
    private val content: LinearLayout,
    width: Int,
    height: Int,
    private val chat: CompanionChat,
    scope: CoroutineScope,
    private val mayAct: () -> Boolean,
    private val closeAfterTransfer: () -> Unit,
) {
    private val output = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context).apply {
        isFillViewport = true
        addView(output)
    }
    private val input = EditText(context).apply {
        hint = "Ask Nova or paste a message"
        setTextColor(Color.WHITE)
        setHintTextColor(Color.LTGRAY)
        setTextSize(14f)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        filters = arrayOf(InputFilter.LengthFilter(ASSISTANT_QUESTION_LIMIT))
        maxLines = 3
    }
    private val send = Button(context).apply {
        text = "Ask Nova"
        isAllCaps = false
        setOnClickListener {
            if (mayAct() && chat.active()) {
                val text = input.text.toString()
                if (text.isNotBlank()) {
                    input.text.clear()
                    chat.send(text)
                }
            }
        }
    }
    private val job: Job
    init {
        content.addView(scroll, LinearLayout.LayoutParams(width, height))
        content.addView(input, LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT))
        content.addView(send, LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT))
        render(chat.current.value)
        job = scope.launch {
            chat.current.collect { state ->
                if (mayAct()) render(state)
            }
        }
    }
    private fun text(value: String) {
        output.addView(TextView(context).apply {
            text = value
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(8, 6, 8, 6)
            setTextIsSelectable(false)
        })
    }
    private fun button(label: String, act: () -> Unit) {
        output.addView(Button(context).apply {
            text = label
            isAllCaps = false
            setOnClickListener { if (mayAct() && chat.active()) act() }
        })
    }
    private fun render(state: CompanionChat.State) {
        output.removeAllViews()
        text(chat.providerTitle())
        text(state.connectionStatus)
        if (!state.checkingConnection && !state.busy && state.review == null) button("Check connection") { chat.checkConnection() }
        if (state.memorySaving) text("Checking encrypted chat memory…")
        if (state.memoryError) text("Chat memory unavailable. Nothing new was saved.")
        if (state.memoryReady && !state.memorySaving && !state.busy && state.review == null) {
            if (state.memoryId == null) {
                text("Optional: remember future chats on this device, shared with Home Ask Nova. Separate from Primary history. Backup is a separate Primary opt-in.")
                button("Remember future chats") { chat.enableMemory() }
                if (state.memoryError) button("Delete saved launcher chat") { chat.disableMemory() }
            } else {
                text("Remembering up to 32 exchanges on this device.")
                button("Turn off & delete memory") { chat.disableMemory() }
            }
            if (state.exchanges.isNotEmpty()) button("New chat") { chat.newChat() }
        }
        if (state.exchanges.isEmpty()) text("Hi — what can I help with? Type a question, paste a message or ask me to set a reminder.")
        state.exchanges.forEach { exchange ->
            text("You: ${exchange.question}")
            text("Nova: ${exchange.answer}")
        }
        if (state.reminder == null && state.memoryReady && !state.memorySaving && !state.busy && state.review == null)
            button("Create reminder here") { chat.newReminder() }
        state.reminder?.takeIf { !state.memorySaving }?.let { draft ->
            text("Confirm reminder · nothing is saved until you confirm and unlock Primary.")
            fun field(label: String, value: String, limit: Int): EditText = EditText(context).apply {
                hint = label
                setText(value)
                setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
                setSingleLine(true)
                filters = arrayOf(InputFilter.LengthFilter(limit))
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                output.addView(this)
            }
            val title = field("Title", draft.title, 200)
            val date = field("Date (YYYY-MM-DD)", draft.date?.toString().orEmpty(), 10)
            val time = field("Time (HH:MM)", draft.time?.toString().orEmpty(), 5)
            button("Confirm & unlock to save") {
                val exact = CompanionReminderDraft.confirmed(title.text.toString(), date.text.toString(), time.text.toString())
                if (exact == null) text("Choose an unambiguous future date and time.")
                else if (openCompanionScheduledReminder(context, exact) {
                        mayAct() && chat.active() && !chat.current.value.memorySaving && chat.current.value.reminder === draft
                    }) {
                    chat.clearReminder()
                    closeAfterTransfer()
                } else text("Could not open secure confirmation. Nothing was saved.")
            }
            button("Cancel reminder") { chat.clearReminder() }
        }
        state.review?.let { review ->
            text("Send exactly this text to ${review.choice.provider.dataRecipients}? Paid limits apply.\n\n${review.payload}")
            button("Confirm send") { chat.approve(review) }
            button("Cancel send") { chat.cancelReview() }
        }
        if (state.busy) {
            text("Waiting for Nova…")
            button("Cancel request") { chat.cancelRequest() }
        }
        send.isEnabled = state.memoryReady && !state.memorySaving && !state.busy && state.review == null
        input.isEnabled = send.isEnabled
        // The temporary overlay is a special-use FGS, not a microphone FGS.
        // Do not request or use background audio; Home has a foreground on-device button.
        text("On-device voice input is available from Nova Companion on Home. This floating session uses typed input.")
        // Review content remains scrollable in a bounded overlay.
        scroll.post { scroll.smoothScrollTo(0, output.height) }
    }
    fun restore(volatile: List<uk.co.traynor.privategallery.intelligence.IntelligenceExchange>) {
        chat.restoreRemembered(volatile)
    }
    fun retire(): List<uk.co.traynor.privategallery.intelligence.IntelligenceExchange> {
        val current = chat.current.value
        val exchanges = current.takeIf { chat.active() && it.memoryReady && !it.memorySaving && it.memoryId == null }
            ?.exchanges.orEmpty()
        job.cancel(); input.text.clear(); output.removeAllViews(); chat.retire()
        return exchanges
    }
}

