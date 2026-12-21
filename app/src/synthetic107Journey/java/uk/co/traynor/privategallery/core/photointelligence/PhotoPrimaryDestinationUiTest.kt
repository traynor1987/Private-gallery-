package uk.co.traynor.privategallery.core.photointelligence

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Synthetic review/prompt only. Real encrypted transfer and Android deletion
 * must be executed separately with admitted models and an authenticated fixture. */
class PhotoPrimaryDestinationUiTest {
    @get:Rule val compose=createComposeRule()

    @Test fun ordinaryDeviceReviewRequestsFreshPrimaryAuthenticationOnlyAfterConfirmation(){
        val ordinary=PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"ordinary","revision")
        val sensitive=PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"sensitive","revision")
        val rows=listOf(PhotoReviewPolicy.Match(ordinary,0.2,0.9),PhotoReviewPolicy.Match(sensitive,0.9,0.8))
        val selected=mutableStateOf(setOf(ordinary,sensitive))
        val requests=mutableListOf<Pair<PhotoReviewPolicy.Destination,Set<PhotoReviewPolicy.Item>>>()
        compose.setContent{
            MaterialTheme{
                PhotoIntelligenceReviewDialog(9,true,false,
                    PhotoIntelligenceReviewState(rows,selected.value,2,0,true,true,true,false),
                    onSelection={_,_->error("Unexpected selection")},onProtectedPreview={},onStopScan={},
                    onConfirmMove={dest,items->requests.add(dest to items)},onClose={},
                    initialCategory=PhotoReviewDisplayPolicy.Category.ALL,primaryDestinationAvailable=true)
            }
        }
        compose.onNodeWithText("Review move to Primary Vault").assertIsNotEnabled()
        compose.runOnIdle{selected.value=setOf(ordinary)}
        compose.onNodeWithText("Review move to Primary Vault").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle{assertTrue(requests.isEmpty())}
        compose.onNodeWithText("Confirm selected move").performScrollTo().performClick()
        compose.runOnIdle{assertEquals(listOf(PhotoReviewPolicy.Destination.PRIMARY to setOf(ordinary)),requests)}
    }

    @Test fun pinConfirmationIsExplicitAndInputIsWiped(){
        val show=mutableStateOf(true)
        val inputs=mutableListOf<CharArray>()
        var accepted=0
        compose.setContent{
            MaterialTheme{
                if(show.value)PhotoPrimaryPinDialog(onCancel={show.value=false},onConfirm={input->
                    inputs.add(input)
                    if(input.contentEquals(charArrayOf('2','4','6','8'))){accepted++;show.value=false;true}else false
                })
            }
        }
        compose.onNodeWithText("Authenticate and move").assertIsNotEnabled()
        "1234".forEach{compose.onNodeWithText(it.toString()).performClick()}
        compose.onNodeWithText("Authenticate and move").performClick()
        compose.onNodeWithText("Authentication unavailable. Check your PIN or try again.").assertExists()
        compose.runOnIdle{assertEquals(0,accepted);assertTrue(inputs.single().all{it=='\u0000'})}
        "2468".forEach{compose.onNodeWithText(it.toString()).performClick()}
        compose.onNodeWithText("Authenticate and move").performClick()
        compose.runOnIdle{assertEquals(1,accepted);assertEquals(2,inputs.size);assertTrue(inputs.all{p->p.all{it=='\u0000'}})}
        compose.onNodeWithText("Authorize Primary destination").assertDoesNotExist()
    }
}
