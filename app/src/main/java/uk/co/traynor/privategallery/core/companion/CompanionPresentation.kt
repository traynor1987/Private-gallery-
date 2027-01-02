package uk.co.traynor.privategallery.core.companion

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable

/** Companion's own navy/blue visual reference, taken from Nova Home's dark
 * palette. No inherited activity theme or wallpaper changes on the native host. */
internal object CompanionPresentation {
    val panel = 0xFF101B2A.toInt()
    val ink = 0xFFE4E6EA.toInt()
    val muted = 0xFFBAC0C9.toInt()
    val primary = 0xFF8EBFFF.toInt()
    val onPrimary = 0xFF092D53.toInt()
    val ownerBubble = 0xFF173B64.toInt()
    val novaBubble = 0xFF25364C.toInt()
    val card = 0xFF17273B.toInt()
    val border = 0xFF89919C.toInt()
    const val panelRadius = 24
    const val panelPadding = 12
    const val headerOrb = 40
    const val bubbleOrb = 28
    const val bubbleRadius = 16
    const val bubblePadding = 12
    const val inputRadius = 24
    const val maxPanelWidth = 620

    fun panelBackground(density: Float) = GradientDrawable().apply {
        setColor(panel)
        cornerRadius = panelRadius * density
        setStroke(density.toInt().coerceAtLeast(1), border)
    }

    /** Matching compact icon geometry for the native host. Accessible labels
     * remain on the actual buttons; no text or action lives in the drawable. */
    enum class Glyph { MENU, MINIMIZE, MIC, SEND }
    fun icon(glyph: Glyph, tint: Int): Drawable = object : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = tint
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 2f
        }
        override fun draw(canvas: Canvas) {
            val save = canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
            paint.style = Paint.Style.FILL
            when (glyph) {
                Glyph.MENU -> for (cy in listOf(5f, 12f, 19f)) canvas.drawCircle(12f, cy, 1.75f, paint)
                Glyph.MINIMIZE -> {
                    paint.style = Paint.Style.STROKE
                    canvas.drawPath(Path().apply { moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f) }, paint)
                }
                Glyph.MIC -> {
                    canvas.drawRoundRect(9f, 3f, 15f, 14f, 3f, 3f, paint)
                    paint.style = Paint.Style.STROKE
                    canvas.drawPath(Path().apply {
                        moveTo(5f, 11f); cubicTo(5f, 20f, 19f, 20f, 19f, 11f)
                        moveTo(12f, 18f); lineTo(12f, 22f)
                    }, paint)
                }
                Glyph.SEND -> canvas.drawPath(Path().apply {
                    moveTo(3f, 3f); lineTo(22f, 12f); lineTo(3f, 21f)
                    lineTo(3f, 14f); lineTo(16f, 12f); lineTo(3f, 10f); close()
                }, paint)
            }
            canvas.restoreToCount(save)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
        @Suppress("DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
