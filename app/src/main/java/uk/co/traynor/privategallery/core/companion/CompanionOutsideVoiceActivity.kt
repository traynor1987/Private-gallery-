package uk.co.traynor.privategallery.core.companion

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Explicit foreground microphone UI. No private data is read here; only the
 * owner's one-shot, on-device transcript is offered for review. The original
 * Companion session must remain live. This Activity never sends a question.
 */
class CompanionOutsideVoiceActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticket: CompanionVoiceHandoff.Ticket? = null
    private var voice: CompanionVoiceInput? = null
    private var resumed = false
    private var finishingHandoff = false
    private var editor: EditText? = null
    private var message: TextView? = null
    private var listen: Button? = null
    private var cancelListening: Button? = null
    private var returnDraft: Button? = null
    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (stillAdmitted()) voice?.permissionResult(granted)
        // A permission grant does not record: the owner taps Listen again.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // No overlay may cover this explicit recording/permission UI.
        if (!runCatching { window.setHideOverlayWindows(true) }.isSuccess || savedInstanceState != null) {
            finishAndRemoveTask()
            return
        }
        val token = intent.getStringExtra(TOKEN)
        intent.removeExtra(TOKEN)
        val attached = token?.let { companionOutsideVoiceHandoff.attach(it, this) }
        if (attached == null) {
            finishAndRemoveTask()
            return
        }
        ticket = attached
        val front = CompanionVoiceInput(this, scope, ::canRecord) { text ->
            if (canRecord()) {
                editor?.setText(text.take(attached.voiceLimit))
                editor?.setSelection(editor?.text?.length ?: 0)
                updateControls()
            }
        }
        voice = front
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.rgb(12, 28, 41))
            isSaveFromParentEnabled = false
            filterTouchesWhenObscured = true
        }
        fun text(value: String, size: Float = 16f, muted: Boolean = false) =
            TextView(this).apply {
                this.text = value
                textSize = size
                setTextColor(if (muted) Color.rgb(180, 205, 217) else Color.rgb(240, 249, 253))
                setPadding(0, dp(8), 0, dp(10))
                isSaveEnabled = false
            }
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value
            isAllCaps = false
            minimumHeight = dp(48)
            setTextColor(Color.rgb(8, 37, 44))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.rgb(115, 227, 206))
            }
            isSaveEnabled = false
            filterTouchesWhenObscured = true
            setOnClickListener { action() }
        }
        fun add(view: android.view.View) {
            page.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        }
        add(text("Nova voice input", 24f))
        add(text("On-device speech recognition. Nothing is sent to your AI provider.", muted = true))
        message = text("Tap Listen to start. Review or edit your transcript before returning.")
        add(requireNotNull(message))
        listen = button("Listen on device") {
            if (canRecord()) {
                if (!front.hasPermission()) microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                else front.start()
            }
        }
        add(requireNotNull(listen))
        cancelListening = button("Stop listening") { front.cancel(); updateControls() }
        add(requireNotNull(cancelListening))
        editor = EditText(this).apply {
            hint = "Review or edit your transcript"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(170, 194, 207))
            textSize = 17f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = arrayOf(InputFilter.LengthFilter(attached.voiceLimit))
            minimumHeight = dp(120)
            isSaveEnabled = false
            isSaveFromParentEnabled = false
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            filterTouchesWhenObscured = true
        }
        add(requireNotNull(editor))
        add(text("Return adds this text to your existing Nova draft within its character limit. You must still review and send it yourself.", muted = true))
        returnDraft = button("Return to Nova draft") {
            if (canRecord() && !front.current.value.listening) returnToOrigin(editor?.text?.toString().orEmpty())
        }
        add(requireNotNull(returnDraft))
        add(button("Cancel voice input") { cancelAndReturn() })
        setContentView(ScrollView(this).apply {
            addView(page)
            isSaveEnabled = false
            isSaveFromParentEnabled = false
            filterTouchesWhenObscured = true
        })
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { cancelAndReturn() }
        })
        scope.launch {
            front.current.collect { state ->
                state.label?.let { message?.text = it }
                updateControls()
            }
        }
        scope.launch {
            while (!finishingHandoff && stillAdmitted()) delay(200)
            if (!finishingHandoff) finishWithoutReturn()
        }
    }

    private fun stillAdmitted() = ticket?.let { companionOutsideVoiceHandoff.activityAllowed(it, this) } == true
    private fun canRecord() = resumed && hasWindowFocus() && !finishingHandoff && stillAdmitted()
    private fun updateControls() {
        val listening = voice?.current?.value?.listening == true
        val allowed = canRecord()
        listen?.isEnabled = allowed && !listening
        cancelListening?.isEnabled = allowed && listening
        returnDraft?.isEnabled = allowed && !listening
        editor?.isEnabled = allowed && !listening
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (ticket != null && !stillAdmitted()) finishWithoutReturn() else updateControls()
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && voice?.current?.value?.listening == true) voice?.cancel()
        updateControls()
    }
    override fun onPause() {
        resumed = false
        voice?.cancel()
        if (!finishingHandoff) editor?.text?.clear()
        updateControls()
        super.onPause()
    }
    override fun onStop() {
        voice?.retire()
        editor?.text?.clear()
        ticket?.let { companionOutsideVoiceHandoff.activityStopped(it, this) }
        ticket = null
        if (!finishingHandoff) finishAndRemoveTask()
        super.onStop()
    }
    override fun onDestroy() {
        voice?.retire()
        editor?.text?.clear()
        ticket?.let { companionOutsideVoiceHandoff.activityStopped(it, this) }
        ticket = null
        scope.cancel()
        super.onDestroy()
    }

    private fun returnToOrigin(transcript: String?) {
        val expected = ticket ?: return finishWithoutReturn()
        if (!canRecord() || !companionOutsideVoiceHandoff.finishRequested(expected, this, transcript)) {
            finishWithoutReturn()
            return
        }
        finishingHandoff = true
        voice?.retire()
        editor?.text?.clear()
        finishAndRemoveTask()
    }
    private fun cancelAndReturn() {
        voice?.cancel()
        returnToOrigin(null)
    }
    private fun finishWithoutReturn() {
        ticket?.let { companionOutsideVoiceHandoff.invalidate(it) }
        ticket = null
        finishingHandoff = true
        voice?.retire()
        editor?.text?.clear()
        finishAndRemoveTask()
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    internal companion object {
        private const val TOKEN = "nova-voice-one-shot"
        internal fun intent(context: Context, ticket: CompanionVoiceHandoff.Ticket) =
            Intent(context, CompanionOutsideVoiceActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(TOKEN, ticket.token)
    }
}
