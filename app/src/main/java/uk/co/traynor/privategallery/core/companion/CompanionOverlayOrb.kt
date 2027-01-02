package uk.co.traynor.privategallery.core.companion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/** Original Nova artwork: a verified advisory severity ring and a separate practical marker. */
internal class CompanionOverlayOrb(private val animate: Boolean = true) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var opacity = 255
    private var attention = CompanionIncomingAnalysis.NONE
    private var practicalReady = false
    private var hasCard = false
    private var unreadAlerts = 0
    private var pulse = false
    private var pulseSteps = 0
    private val pulseTick = object : Runnable {
        override fun run() {
            if (!hasCard || pulseSteps <= 0) { pulse = false; invalidateSelf(); return }
            pulse = !pulse
            pulseSteps--
            invalidateSelf()
            scheduleSelf(this, android.os.SystemClock.uptimeMillis() + 260L)
        }
    }

    // Compose owns its own animation frame state; the View drawable schedules
    // only a finite attention pulse. Both surfaces draw exactly the same artwork.
    fun composePulse(active: Boolean) {
        if (!animate) pulse = active
    }
    fun stopPulse() {
        unscheduleSelf(pulseTick)
        pulseSteps = 0
        pulse = false
    }

    fun attention(status: CompanionIncomingAnalysis, exactPractical: Boolean = false, card: Boolean = false, alertCount: Int = if (card) 1 else 0) {
        val practical = status.practicalReady(exactPractical)
        val count = if (card) alertCount.coerceIn(1, CompanionIncomingSignalPolicy.MAX_CANDIDATES) else 0
        if (attention == status && practicalReady == practical && hasCard == card && unreadAlerts == count) return
        val changedCard = hasCard != card || attention != status || unreadAlerts != count
        unreadAlerts = count
        attention = status
        practicalReady = practical
        hasCard = card
        if (animate && changedCard) {
            stopPulse()
            if (card && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                pulseSteps = 5
                pulse = true
                scheduleSelf(pulseTick, android.os.SystemClock.uptimeMillis() + 260L)
            }
        }
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        val r = minOf(bounds.width(), bounds.height()) * .5f
        if (r <= 0f) return
        paint.strokeCap = Paint.Cap.BUTT
        val dark = Color.rgb(16, 38, 66)
        val light = Color.rgb(212, 247, 255)
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(x, y, r, Color.rgb(75, 170, 213), dark, Shader.TileMode.CLAMP)
        paint.alpha = opacity
        canvas.drawCircle(x, y, .91f * r, paint)
        paint.shader = null
        paint.color = when (attention) {
            CompanionIncomingAnalysis.HARMFUL -> Color.rgb(255,104,104)
            CompanionIncomingAnalysis.CAUTION -> Color.rgb(255,200,92)
            else -> Color.rgb(144,217,238)
        }
        paint.alpha = opacity
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * if (attention.warning) .085f else .045f
        canvas.drawCircle(x, y, r * .84f, paint)
        if (pulse) {
            paint.strokeWidth = r * .045f
            paint.strokeCap = Paint.Cap.ROUND
            val arc = RectF(x-r*.96f,y-r*.96f,x+r*.96f,y+r*.96f)
            canvas.drawArc(arc,145f,70f,false,paint)
            canvas.drawArc(arc,-35f,70f,false,paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = dark
        paint.alpha = opacity
        canvas.drawRoundRect(x-r*.61f, y-r*.36f, x+r*.61f, y+r*.41f, r*.30f, r*.30f, paint)
        paint.color = light
        paint.alpha = opacity
        canvas.drawCircle(x-r*.25f,y-r*.06f,r*.13f,paint)
        canvas.drawCircle(x+r*.25f,y-r*.06f,r*.13f,paint)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = r * .045f
        canvas.drawArc(RectF(x-r*.25f,y+r*.02f,x+r*.25f,y+r*.28f),if (attention.warning) 198f else 18f,144f,false,paint)
        paint.style = Paint.Style.FILL
        paint.alpha = (opacity * .75f).toInt()
        canvas.drawCircle(x-r*.48f,y-r*.57f,r*.065f,paint)
        paint.alpha = opacity
        if (practicalReady && !hasCard) {
            val bx = x + r * .69f
            val by = y - r * .69f
            paint.color = dark
            paint.alpha = opacity
            canvas.drawCircle(bx, by, r * .23f, paint)
            paint.color = Color.rgb(114,224,204)
            paint.alpha = opacity
            canvas.drawCircle(bx, by, r * .16f, paint)
        }
        if (hasCard) {
            val bx = x + r * .67f
            val by = y - r * .67f
            paint.color = Color.WHITE
            paint.alpha = opacity
            canvas.drawCircle(bx,by,r*.30f,paint)
            paint.color = Color.rgb(231,71,84)
            canvas.drawCircle(bx,by,r*.26f,paint)
            paint.color = Color.WHITE
            paint.alpha = opacity
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = r*.34f
            canvas.drawText(unreadAlerts.toString(),bx,by-(paint.ascent()+paint.descent())*.5f,paint)
        }
    }

    override fun setAlpha(alpha: Int) { opacity = alpha.coerceIn(0,255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Drawable opacity is no longer used by Android compositing")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
