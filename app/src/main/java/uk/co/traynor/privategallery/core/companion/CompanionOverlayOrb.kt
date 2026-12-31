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
internal class CompanionOverlayOrb : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var opacity = 255
    private var attention = CompanionIncomingAnalysis.NONE
    private var practicalReady = false
    private var hasCard = false

    fun attention(status: CompanionIncomingAnalysis, exactPractical: Boolean = false, card: Boolean = false) {
        val practical = status.practicalReady(exactPractical)
        if (attention == status && practicalReady == practical && hasCard == card) return
        attention = status
        practicalReady = practical
        hasCard = card
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        val r = minOf(bounds.width(), bounds.height()) * .5f
        if (r <= 0f) return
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
        if (practicalReady) {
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
            paint.color = Color.rgb(231,71,84)
            paint.alpha = opacity
            canvas.drawCircle(bx,by,r*.27f,paint)
            paint.color = Color.WHITE
            paint.alpha = opacity
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = r*.34f
            canvas.drawText("1",bx,by-(paint.ascent()+paint.descent())*.5f,paint)
        }
    }

    override fun setAlpha(alpha: Int) { opacity = alpha.coerceIn(0,255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Drawable opacity is no longer used by Android compositing")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
