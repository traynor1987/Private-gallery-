package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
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
import uk.co.traynor.privategallery.intelligence.ConversationMemoryCodec

/** Native input in the actual overlay, rather than a launcher shortcut to another screen. */
internal class CompanionChatPanel(
    private val context: Context,
    private val content: LinearLayout,
    private val width: Int,
    height: Int,
    private val chat: CompanionChat,
    scope: CoroutineScope,
    private val mayAct: () -> Boolean,
    private val closeAfterTransfer: () -> Unit,
) {
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    private fun rounded(color: Int, radius: Int = 14) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private var settingsShown = false
    private val statusLine = TextView(context).apply {
        setTextColor(Color.LTGRAY)
        textSize = 12f
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(6), dp(2), dp(2), dp(2))
        setTextIsSelectable(false)
    }
    private val menu = Button(context).apply {
        text = "⋯"
        contentDescription = "Companion options"
        isAllCaps = false
        minWidth = dp(40); minimumWidth = dp(40)
        minHeight = dp(40); minimumHeight = dp(40)
        setPadding(dp(8), 0, dp(8), 0)
        setOnClickListener {
            if (mayAct() && chat.active()) {
                settingsShown = !settingsShown
                render(chat.current.value)
            }
        }
    }
    private val output = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context).apply {
        isFillViewport = true
        addView(output)
    }
    private val input = EditText(context).apply {
        hint = "Ask Nova…"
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
                    settingsShown = false
                    chat.send(text)
                }
            }
        }
    }
    private val job: Job
    init {
        val heading = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(statusLine, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(menu, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val composer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(2))
            addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(send, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        content.addView(heading, LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT))
        content.addView(scroll, LinearLayout.LayoutParams(width, height))
        content.addView(composer, LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT))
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
    private fun bubble(value: String, owner: Boolean) {
        val view = TextView(context).apply {
            text = value
            setTextColor(Color.WHITE)
            textSize = 14f
            maxWidth = (this@CompanionChatPanel.width - dp(28)).coerceAtLeast(dp(80))
            setTextIsSelectable(false)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(if (owner) Color.rgb(21, 75, 83) else Color.rgb(30, 46, 61))
        }
        output.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = if (owner) Gravity.END else Gravity.START
            setMargins(dp(6), dp(3), dp(6), dp(3))
        })
    }
    private fun render(state: CompanionChat.State) {
        output.removeAllViews()
        statusLine.text = "${chat.providerTitle()} · ${state.connectionStatus}"
        menu.contentDescription = if (settingsShown) "Hide Companion options" else "Companion options"
        menu.isEnabled = state.reminder == null && state.review == null && !state.busy && !state.memorySaving
        if (state.memorySaving) text("Checking encrypted chat memory…")
        if (state.memoryError) text("Chat memory unavailable. Nothing new was saved.")
        if (state.exchanges.isEmpty() && state.review == null && !state.busy)
            bubble("Hi — what can I help with?", owner = false)
        state.exchanges.forEach { exchange ->
            bubble(exchange.question, owner = true)
            bubble(exchange.answer, owner = false)
        }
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
        if (settingsShown) {
            // The optional memory/provider controls belong in the menu, never between
            // the owner and a normal chat. The existing consent and authority stay unchanged.
            text(state.connectionStatus)
            if (!state.checkingConnection && !state.busy && state.review == null)
                button("Check connection") { chat.checkConnection() }
            if (state.memoryReady && !state.memorySaving && !state.busy && state.review == null) {
                if (state.memoryId == null) {
                    text("Optional: remember future chats on this device, shared with Home Ask Nova. Separate from Primary history. Backup is a separate Primary opt-in.")
                    button("Remember future chats") { chat.enableMemory() }
                    if (state.memoryError) button("Delete saved launcher chat") { chat.disableMemory() }
                } else {
                    text("Remembering up to ${ConversationMemoryCodec.LIMIT} exchanges on this device. Up to ${ConversationMemoryCodec.CONTEXT_LIMIT} earlier exchanges may be included after exact review.")
                    button("Turn off & delete memory") { chat.disableMemory() }
                }
                if (state.exchanges.isNotEmpty()) button("New chat") { settingsShown = false; chat.newChat() }
                if (state.reminder == null) button("New reminder") { settingsShown = false; chat.newReminder() }
            }
            // The special-use outside overlay is not a microphone FGS. Keep foreground
            // Home voice input available without requesting background audio permissions.
            text("Voice input is available from Nova Companion on Home. This floating chat uses typed input.")
        }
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

