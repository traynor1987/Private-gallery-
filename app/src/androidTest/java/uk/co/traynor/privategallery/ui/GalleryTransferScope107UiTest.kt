package uk.co.traynor.privategallery.ui

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.paging.PagingData
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.GalleryHome
import uk.co.traynor.privategallery.core.gallery.*

/** Synthetic selection and transfer callbacks, never actual device media or deletion. */
class GalleryTransferScope107UiTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    @Test fun destinationSwitchClearsOldSelectionAndDoesNotPresentStaleTransferResult() {
        val uri=Uri.parse("content://synthetic/1")
        val media=DeviceMediaItem(1,uri,DeviceMediaKind.IMAGE,"Synthetic photo","image/jpeg",0,0)
        val pages=flowOf(PagingData.from(listOf(media)))
        var hidden by mutableStateOf(false)
        val completions=mutableListOf<(String)->Unit>()
        val destinations=mutableListOf<Boolean>()
        compose.setContent {PrivateGalleryTheme {
            val target=hidden
            GalleryHome(true,{}, {pages},{emptyList()},{_,done->done(null)},
                {_,_->error("shared verified transfer expected")},{_,_->error("shared verified transfer expected")},{_,_->},
                hiddenDestination=target,onTransfer={uris,move,_,done->
                    assertEquals(listOf(uri),uris);assertFalse(move);destinations+=target;completions+=done
                })
        }}
        compose.waitUntil(5_000){compose.onAllNodesWithContentDescription("Synthetic photo").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Synthetic photo").performTouchInput {longClick()}
        compose.onNodeWithText("Copy to Vault").performClick()
        compose.runOnIdle {hidden=true}
        compose.onNodeWithText("Copy to Hidden").assertDoesNotExist()
        compose.runOnIdle {assertEquals(1,completions.size);completions[0]("Old Nova Space transfer result")}
        compose.onNodeWithText("Old Nova Space transfer result").assertDoesNotExist()
        compose.onNodeWithContentDescription("Synthetic photo").performTouchInput {longClick()}
        compose.onNodeWithText("Copy to Hidden").performClick()
        compose.runOnIdle {assertEquals(listOf(false,true),destinations);completions[1]("Current Hidden transfer result")}
        compose.onNodeWithText("Current Hidden transfer result").assertExists()
    }
}
