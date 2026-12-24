package uk.co.traynor.privategallery.ui

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.paging.PagingData
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.GalleryHome
import uk.co.traynor.privategallery.core.gallery.*

class GalleryTransferLease107UiTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun sameNumericIdDifferentUrisBothTransferAndBusyControlsDisable() {
        val image=Uri.parse("content://synthetic/images/1")
        val video=Uri.parse("content://synthetic/videos/1")
        val media=listOf(
            DeviceMediaItem(1,image,DeviceMediaKind.IMAGE,"Synthetic image","image/jpeg",0,0),
            DeviceMediaItem(1,video,DeviceMediaKind.VIDEO,"Synthetic video","video/mp4",0,1000))
        val pages=flowOf(PagingData.from(media))
        val requests=mutableListOf<List<Uri>>()
        val completions=mutableListOf<(String)->Unit>()
        compose.setContent { PrivateGalleryTheme {
            GalleryHome(true,{}, {pages},{emptyList()},{_,done->done(null)},
                {_,_->error("verified transfer required")},{_,_->error("verified transfer required")},{_,_->},
                onTransfer={uris,move,_,done->assertFalse(move);requests+=uris;completions+=done})
        } }
        compose.waitUntil(5_000){compose.onAllNodesWithContentDescription("Synthetic image").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Synthetic image").performTouchInput {longClick()}
        compose.onNodeWithContentDescription("Synthetic video").performClick()
        compose.onNodeWithText("Copy to Vault").performClick().assertIsNotEnabled()
        compose.onNodeWithText("Deselect all").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(setOf(image,video),requests.single().toSet());assertEquals(2,requests.single().size) }
        compose.runOnIdle { completions.single()("First current result") }
        compose.onNodeWithText("First current result").assertExists()
        compose.onNodeWithContentDescription("Synthetic image").performTouchInput {longClick()}
        compose.onNodeWithText("Copy to Vault").performClick()
        compose.runOnIdle {
            assertEquals(2,completions.size)
            completions[0]("Stale duplicate result")
        }
        compose.onNodeWithText("Stale duplicate result").assertDoesNotExist()
        compose.onNodeWithText("Copy to Vault").assertIsNotEnabled()
        compose.runOnIdle { completions[1]("Second current result") }
        compose.onNodeWithText("Second current result").assertExists()
    }
}
