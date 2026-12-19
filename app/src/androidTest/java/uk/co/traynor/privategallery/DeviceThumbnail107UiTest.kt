package uk.co.traynor.privategallery

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.gallery.DeviceMediaItem
import uk.co.traynor.privategallery.core.gallery.DeviceMediaKind

class DeviceThumbnail107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun staleTileCallbackCannotReplaceNewTilePreview() {
        val item = mutableStateOf(syntheticItem(1L))
        val callbacks = mutableMapOf<Long,(ImageBitmap?)->Unit>()
        val bitmap = Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888)
        compose.setContent {
            DeviceMediaTile(item.value,false,
                { media,callback -> callbacks[media.id]=callback },{}, {})
        }
        compose.onNodeWithText("Photo").assertExists()
        compose.runOnIdle { item.value=syntheticItem(2L) }
        compose.onNodeWithText("Photo").assertExists()
        compose.runOnIdle { requireNotNull(callbacks[1L])(bitmap.asImageBitmap()) }
        compose.onNodeWithText("Photo").assertExists()
        compose.runOnIdle { requireNotNull(callbacks[2L])(bitmap.asImageBitmap()) }
        compose.onNodeWithText("Photo").assertDoesNotExist()
        // Do not recycle a bitmap still drawn by the current Compose tile.
    }

    private fun syntheticItem(id:Long)=DeviceMediaItem(id,Uri.parse("content://synthetic.gallery/$id"),
        DeviceMediaKind.IMAGE,"Synthetic $id","image/jpeg",1L,0L,sizeBytes=4L)
}
