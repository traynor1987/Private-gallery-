package uk.co.traynor.privategallery.core.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompanionOverlayOrb113Test {
    @Test fun sharedArtworkKeepsTransparentEdgesAndMatchingAttentionStates() {
        fun pixels(orb: CompanionOverlayOrb): IntArray {
            val bitmap = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
            try {
                orb.setBounds(0,0,120,120)
                orb.draw(Canvas(bitmap))
                return IntArray(120*120).also { bitmap.getPixels(it,0,120,0,0,120,120) }
            } finally { bitmap.recycle() }
        }
        val compose = CompanionOverlayOrb(animate = false)
        val floating = CompanionOverlayOrb()
        for (state in listOf(CompanionIncomingAnalysis.NONE, CompanionIncomingAnalysis.LOWER,
            CompanionIncomingAnalysis.CAUTION, CompanionIncomingAnalysis.HARMFUL)) {
            for (card in listOf(false,true)) {
                compose.attention(state, false, card)
                floating.attention(state, false, card)
                floating.stopPulse()
                val home = pixels(compose)
                val outside = pixels(floating)
                assertArrayEquals(home, outside)
                assertEquals(0, Color.alpha(outside.first()))
                if (card) assertTrue(outside.any { it == Color.rgb(231,71,84) })
                if (state == CompanionIncomingAnalysis.HARMFUL)
                    assertTrue(outside.any { it == Color.rgb(255,104,104) })
            }
        }
    }
}
