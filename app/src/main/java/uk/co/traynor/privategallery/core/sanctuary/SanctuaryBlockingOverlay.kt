package uk.co.traynor.privategallery.core.sanctuary

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.graphics.toArgb
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.ui.NovaAppearanceStyle
import uk.co.traynor.privategallery.ui.novaColorScheme
import uk.co.traynor.privategallery.ui.readNovaAppearance
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.display.DisplayManager
import android.view.Display as AndroidDisplay
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale
import kotlin.math.roundToInt
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryHomeTransition.Display

/** A touch-consuming app surface below Android's security and navigation windows. */
internal class SanctuaryBlockingOverlay(
    service: Context,
    session: SanctuarySession,
    approvedAndroidApps: Set<String>,
    onNova: () -> Unit,
    onPhone: () -> Unit,
    onSettings: () -> Unit,
    onApp: (String) -> Unit,
    onNovaApp: (String) -> Unit,
) {
    private val display = service.getSystemService(DisplayManager::class.java)?.getDisplay(AndroidDisplay.DEFAULT_DISPLAY)
        ?: throw IllegalStateException("Default display unavailable")
    private val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    private val context = service.createDisplayContext(display).createWindowContext(type, null)
    private val windows = context.getSystemService(WindowManager::class.java)
        ?: throw IllegalStateException("Window service unavailable")
    private val palette = SanctuaryOverlayColors.read(context)
    private val timer = TextView(context).apply {
        gravity = Gravity.CENTER
        textSize = 32f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(palette.text)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    private val status = TextView(context).apply {
        gravity = Gravity.CENTER
        textSize = 14f
        setTextColor(palette.accent)
    }
    private val ring = CountdownRing(context, palette.track, palette.accent)
    private val surface = buildSurface(service, session, approvedAndroidApps, onNova, onPhone, onSettings, onApp, onNovaApp)

    init {
        windows.addView(surface, WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            setTitle("Nova Sanctuary")
            setFitInsetsTypes(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            setFitInsetsIgnoringVisibility(true)
        })
    }

    fun update(session: SanctuarySession, remaining: Long, display: Display) {
        val seconds = (remaining + 999L) / 1_000L
        val text = String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3_600, seconds / 60 % 60, seconds % 60)
        if (timer.text.toString() != text) timer.text = text
        val message = when (display) {
            Display.REDIRECTING -> "Protection active · Moving to Android Home"
            Display.HELD_ON_HOME -> "Protection active · Android Home is behind Sanctuary"
            Display.DEGRADED -> "Cover only · Android Home could not be confirmed"
            else -> "Covering an app outside your approved list"
        }
        if (status.text.toString() != message) status.text = message
        ring.fraction = (remaining.toDouble() / (session.expiresAt - session.startedAt).coerceAtLeast(1L)).toFloat()
    }

    fun close() {
        try {
            windows.removeViewImmediate(surface)
        } catch (_: IllegalArgumentException) {
            // Android may detach a denied or dismissed overlay before this cleanup runs.
        }
    }

    private fun buildSurface(
        service: Context,
        session: SanctuarySession,
        approvedAndroidApps: Set<String>,
        onNova: () -> Unit,
        onPhone: () -> Unit,
        onSettings: () -> Unit,
        onApp: (String) -> Unit,
        onNovaApp: (String) -> Unit,
    ): ScrollView = ScrollView(context).apply {
        isFillViewport = true
        isClickable = true
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            palette.background,
        )
        val frame = FrameLayout(context)
        val column = object : LinearLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val width = minOf(View.MeasureSpec.getSize(widthMeasureSpec), dp(540))
                super.onMeasure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), heightMeasureSpec)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(36), dp(24), dp(36))
        }
        column.label("NOVA SANCTUARY  /  ${session.mode.label.uppercase(Locale.ROOT)}", 13f, palette.accent, 8)
        column.label("Mindfulness", 32f, palette.text, 16, heading = true)
        column.addView(FrameLayout(context).apply {
            addView(ring, FrameLayout.LayoutParams(dp(154), dp(154), Gravity.CENTER))
            addView(timer, FrameLayout.LayoutParams(dp(154), dp(154), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(160), dp(160)).apply { bottomMargin = dp(14) })
        column.addView(status, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(8) })
        column.label("Pause. Breathe out slowly. Choose where to spend your attention.", 14f, palette.muted, 20)
        column.addAction("Return to NovaOS", prominent = true, onClick = onNova)
        val novaApps = SanctuaryGuardian.overlayNovaApps.filterKeys { session.allowsNovaApp(it) }
        if (novaApps.isNotEmpty()) {
            column.label("Approved NovaOS apps", 16f, palette.text, 8, heading = true, top = 12)
            novaApps.forEach { (route, label) -> column.addAction(label) { onNovaApp(route) } }
        }
        column.label("Approved Android apps", 16f, palette.text, 8, heading = true, top = 12)
        SanctuaryGuardian.installedApps(service)
            .filterKeys { it in approvedAndroidApps }
            .forEach { (pkg, label) ->
                column.addAction(label) { onApp(pkg) }
            }
        column.addAction("Phone and emergency access", onClick = onPhone)
        column.addAction("Android Settings", onClick = onSettings)
        column.label("Android’s system controls and emergency access stay available.", 13f, palette.muted, 0, top = 8)
        frame.addView(column, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL,
        ))
        addView(frame, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun LinearLayout.label(
        value: String,
        size: Float,
        color: Int,
        bottom: Int,
        heading: Boolean = false,
        top: Int = 0,
    ) {
        val text = TextView(context).apply {
            this.text = value
            textSize = size
            gravity = Gravity.CENTER
            if (heading) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setAccessibilityHeading(heading)
            setTextColor(color)
        }
        addView(text, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(top); bottomMargin = dp(bottom) })
    }

    private fun LinearLayout.addAction(title: String, prominent: Boolean = false, onClick: () -> Unit) {
        val button = Button(context).apply {
            text = title
            isAllCaps = false
            textSize = 15f
            minimumHeight = dp(48)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setTextColor(if (prominent) palette.onAccent else palette.text)
            val base = GradientDrawable().apply {
                setColor(if (prominent) palette.accent else palette.action)
                cornerRadius = dp(14).toFloat()
            }
            background = RippleDrawable(ColorStateList.valueOf(palette.ripple), base, null)
            setOnClickListener { onClick() }
        }
        addView(button, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(8) })
    }

    private fun dp(amount: Int): Int = (amount * context.resources.displayMetrics.density).roundToInt()

    private class CountdownRing(context: Context, private val track: Int, private val accent: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = resources.displayMetrics.density * 5
            strokeCap = Paint.Cap.ROUND
        }
        var fraction = 1f
            set(value) {
                field = value.coerceIn(0f, 1f)
                invalidate()
            }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val inset = paint.strokeWidth * 1.5f
            paint.color = track
            canvas.drawOval(inset, inset, width - inset, height - inset, paint)
            paint.color = accent
            canvas.drawArc(inset, inset, width - inset, height - inset, -90f, fraction * 360f, false, paint)
        }
    }

}

private class SanctuaryOverlayColors(
    val background: IntArray,
    val text: Int,
    val muted: Int,
    val accent: Int,
    val onAccent: Int,
    val action: Int,
    val track: Int,
    val ripple: Int,
) {
    companion object {
        fun read(context: Context): SanctuaryOverlayColors {
            val appearance = readNovaAppearance(context)
            if (appearance.style == NovaAppearanceStyle.CLASSIC) {
                return SanctuaryOverlayColors(
                    intArrayOf(Color.rgb(18, 46, 50), Color.rgb(15, 22, 40), Color.rgb(20, 27, 49)),
                    Color.rgb(242, 249, 248), Color.rgb(191, 213, 220), Color.rgb(154, 233, 221),
                    Color.rgb(11, 43, 40), Color.rgb(37, 54, 70), Color.rgb(49, 74, 83),
                    Color.argb(36, 255, 255, 255),
                )
            }
            val dark = when (appearance.mode ?: AppTheme.DARK) {
                AppTheme.DARK -> true
                AppTheme.LIGHT -> false
                AppTheme.SYSTEM -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                    Configuration.UI_MODE_NIGHT_YES
            }
            val scheme = novaColorScheme(appearance.style, dark)
            return SanctuaryOverlayColors(
                intArrayOf(scheme.surfaceContainerHigh.toArgb(), scheme.background.toArgb(),
                    scheme.surfaceContainerLow.toArgb()),
                scheme.onSurface.toArgb(), scheme.onSurfaceVariant.toArgb(), scheme.primary.toArgb(),
                scheme.onPrimary.toArgb(), scheme.surfaceContainerHigh.toArgb(), scheme.outlineVariant.toArgb(),
                scheme.onSurface.copy(alpha = .14f).toArgb(),
            )
        }
    }
}
