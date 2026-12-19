package uk.co.traynor.privategallery.ui

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.paging.PagingData
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.GalleryHome
import uk.co.traynor.privategallery.core.gallery.*

class GalleryPermissionRevision107UiTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun unchangedBrowseBooleanWithNewPermissionRevisionRetiresOldRowsAndTransferPresentation() {
        val revision=mutableIntStateOf(0)
        val oldUri=Uri.parse("content://synthetic/images/1")
        val newUri=Uri.parse("content://synthetic/images/2")
        val old=DeviceMediaItem(1,oldUri,DeviceMediaKind.IMAGE,"Previously selected synthetic","image/jpeg",0,0)
        val fresh=DeviceMediaItem(2,newUri,DeviceMediaKind.IMAGE,"Currently selected synthetic","image/jpeg",0,0)
        val requests=mutableListOf<List<Uri>>()
        val completions=mutableListOf<(String)->Unit>()
        compose.setContent { PrivateGalleryTheme {
            val current=revision.intValue
            GalleryHome(true,{}, {flowOf(PagingData.from(listOf(if(current==0)old else fresh)))},
                {emptyList()},{_,done->done(null)},{_,_->error("verified transfer required")},
                {_,_->error("verified transfer required")},{_,_->},
                permissionRevision=current,
                onTransfer={uris,move,_,done->assertFalse(move);requests+=uris;completions+=done})
        } }
        compose.waitUntil(5_000) {compose.onAllNodesWithContentDescription("Previously selected synthetic").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Previously selected synthetic").performTouchInput {longClick()}
        compose.onNodeWithText("Copy to Vault").performClick()
        compose.runOnIdle { assertEquals(listOf(oldUri),requests.single());revision.intValue++ }
        compose.waitUntil(5_000) {compose.onAllNodesWithContentDescription("Currently selected synthetic").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Previously selected synthetic").assertDoesNotExist()
        compose.onNodeWithText("Copy to Vault").assertDoesNotExist()
        compose.runOnIdle { completions.single()("Old permission result") }
        compose.onNodeWithText("Old permission result").assertDoesNotExist()
        compose.onNodeWithContentDescription("Currently selected synthetic").performTouchInput {longClick()}
        compose.onNodeWithText("Copy to Vault").performClick()
        compose.runOnIdle {assertEquals(listOf(listOf(oldUri),listOf(newUri)),requests);completions[1]("Current permission result")}
        compose.onNodeWithText("Current permission result").assertExists()
    }
}
