package uk.co.traynor.privategallery.launcher

import android.view.KeyEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.Decision

internal fun bestLauncherSearchMatch(
    matches: List<LauncherApp>,
    decisions: Map<String, Decision>,
): LauncherApp? = matches.firstOrNull { decisions.forLauncherApp(it)?.canLaunch != false }

internal fun Modifier.onLauncherSearchEnter(enabled: Boolean, submit: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (!enabled || (key.keyCode != KeyEvent.KEYCODE_ENTER && key.keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            return@onPreviewKeyEvent false
        }
        if (key.action == KeyEvent.ACTION_UP && !key.isCanceled) submit()
        true
    }
