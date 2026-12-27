package uk.co.traynor.privategallery.core.companion

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import uk.co.traynor.privategallery.intelligence.ASSISTANT_QUESTION_LIMIT

/** Home-only, explicit, one-shot on-device recognition. Never uses the network
 * recognizer or sends a transcript to Nova; the owner edits and sends separately.
 * All entry points and callbacks are on the UI thread. */
internal class CompanionVoiceInput(
    private val context: Context,
    private val scope: CoroutineScope,
    private val allowed: () -> Boolean,
    private val onText: (String) -> Unit,
) {
    data class State(val listening: Boolean = false, val label: String? = null)
    private val state = MutableStateFlow(State())
    val current = state.asStateFlow()
    private var recognizer: SpeechRecognizer? = null
    private var timeout: Job? = null
    private var attached = true

    fun hasPermission() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    fun permissionResult(granted: Boolean) {
        if (attached && allowed()) state.value = State(label = if (granted)
            "Microphone allowed. Tap Voice input to start." else "Microphone permission denied. Typing is available.")
    }

    fun start() {
        if (!attached || !allowed() || recognizer != null) return
        if (!hasPermission()) {
            state.value = State(label = "Microphone permission is required. Typing is available.")
            return
        }
        if (!runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)) {
            state.value = State(label = "On-device speech recognition is unavailable. No online recognizer was started.")
            return
        }
        val request = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrElse {
            state.value = State(label = "On-device speech recognition could not start.")
            return
        }
        recognizer = request
        fun current() = attached && recognizer === request && allowed() && hasPermission()
        fun fail(label: String) {
            if (recognizer === request) finish(if (current()) label else null)
        }
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (current()) state.value = State(true, "Listening on device…")
                else fail("Voice input stopped.")
            }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                if (current()) state.value = State(true, "Preparing transcript…")
                else fail("Voice input stopped.")
            }
            override fun onError(error: Int) = fail("No on-device transcript. Try again or type your question.")
            override fun onResults(results: Bundle?) {
                if (!current()) { fail("Voice input stopped."); return }
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim()?.take(ASSISTANT_QUESTION_LIMIT).orEmpty()
                finish(if (text.isBlank()) "No on-device transcript." else "Transcript ready. Review it before sending.")
                if (text.isNotBlank() && attached && allowed() && hasPermission()) onText(text)
            }
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }
        state.value = State(true, "Starting on-device voice input…")
        try {
            request.setRecognitionListener(listener)
            request.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1))
            timeout = scope.launch {
                repeat(80) {
                    delay(250)
                    if (!current()) { fail("Voice input stopped."); return@launch }
                }
                fail("Voice input timed out. Try again or type.")
            }
        } catch (_: Exception) {
            fail("On-device speech recognition could not start.")
        }
    }

    fun cancel() = finish("Voice input cancelled.")
    fun retire() { attached = false; finish(null) }
    private fun finish(label: String?) {
        timeout?.cancel(); timeout = null
        val old = recognizer
        recognizer = null
        if (old != null) {
            runCatching { old.cancel() }
            runCatching { old.destroy() }
        }
        state.value = State(label = label)
    }
}
