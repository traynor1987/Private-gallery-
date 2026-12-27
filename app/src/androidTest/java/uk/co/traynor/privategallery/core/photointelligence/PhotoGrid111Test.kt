package uk.co.traynor.privategallery.core.photointelligence

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoGrid111Test {
    @Test fun boundedThumbnailIsMutableAndPreservesAspectRatio(){
        val original=Bitmap.createBitmap(800,400,Bitmap.Config.ARGB_8888)
        original.eraseColor(Color.BLUE)
        val thumb=reviewThumbnail(original)
        try{
            assertEquals(240,thumb.width);assertEquals(120,thumb.height)
            assertTrue(thumb.isMutable);assertEquals(Color.BLUE,thumb.getPixel(0,0))
            thumb.eraseColor(Color.BLACK)
            assertEquals(Color.BLUE,original.getPixel(0,0))
            assertEquals(Color.BLACK,thumb.getPixel(0,0))
        }finally{thumb.recycle();original.recycle()}
    }
}
