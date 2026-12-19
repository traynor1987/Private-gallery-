package uk.co.traynor.privategallery.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import java.util.UUID
import uk.co.traynor.privategallery.core.security.RecoverySetupInput

internal class RecoverySetupClipboard(private val clipboard: ClipboardManager) {
    private val handler = Handler(Looper.getMainLooper())
    private var token: String? = null
    private var expired = false
    private val expiry = Runnable { clear() }

    fun copy(key: String) {
        val next = UUID.randomUUID().toString()
        val clip = ClipData.newPlainText("NovaOS recovery key", key).apply {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                putString(TOKEN, next)
            }
        }
        clipboard.setPrimaryClip(clip)
        handler.removeCallbacks(expiry)
        token = next
        expired = false
        handler.postDelayed(expiry, 60_000L)
    }

    fun paste(): String? {
        val clip = clipboard.primaryClip ?: return null
        val text = clip.getItemAt(0).text ?: return null
        val key = text.takeIf { it.length <= RecoverySetupInput.MAX_LENGTH }
            ?.let { RecoverySetupInput.parse(it.toString()) }
        if (clip.description.extras?.getString(TOKEN) == token) clear()
        return key
    }

    fun retryClear() {
        if (expired) clear()
    }

    fun clear() {
        val owned = token ?: return
        handler.removeCallbacks(expiry)
        expired = true
        // Android can deny clipboard access after focus is lost. Retry on return,
        // and never clear someone else's newer clipboard item.
        try {
            val description = clipboard.primaryClipDescription ?: return
            if (description.extras?.getString(TOKEN) == owned) clipboard.clearPrimaryClip()
            token = null
        } catch (_: SecurityException) {
            // Android also applies its system clipboard lifetime independently.
        }
    }

    private companion object {
        const val TOKEN = "uk.co.traynor.privategallery.recovery_clip_token"
    }
}
