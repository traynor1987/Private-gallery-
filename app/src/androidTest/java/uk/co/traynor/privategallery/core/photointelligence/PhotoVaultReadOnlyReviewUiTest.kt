package uk.co.traynor.privategallery.core.photointelligence

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.*
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Rule
import org.junit.Test

class PhotoVaultReadOnlyReviewUiTest {
    @get:Rule val compose=createComposeRule()
    private fun state(source:PhotoReviewPolicy.Source):PhotoIntelligenceReviewState{
        val item=PhotoReviewPolicy.Item(source,"synthetic-id","revision")
        return PhotoIntelligenceReviewState(listOf(PhotoReviewPolicy.Match(item,0.9,0.4)),emptySet(),1,0,true,true,true,false)
    }
    @Test fun hiddenVaultReviewHasNoSelectionOrTransferActions(){
        compose.setContent{
            MaterialTheme{
                PhotoIntelligenceReviewDialog(1,true,false,state(PhotoReviewPolicy.Source.HIDDEN),
                    onSelection={_,_->error("Read-only selection")},onProtectedPreview={},onStopScan={},
                    onConfirmMove={_,_->error("Read-only transfer")},onClose={},readOnly=true)
            }
        }
        compose.onNodeWithText("Hidden Vault photo (read-only)").assertExists()
        compose.onNodeWithText("Preview").assertExists()
        compose.onNodeWithText("Select shown").assertDoesNotExist()
        compose.onNodeWithText("Review move to Hidden Vault").assertDoesNotExist()
        compose.onNodeWithText("Review move to Primary Vault").assertDoesNotExist()
    }
    @Test fun primaryVaultReviewClosesWhenSeparateAuthorityRevoked(){
        val primary=mutableStateOf(true)
        val closed=AtomicBoolean(false)
        compose.setContent{
            MaterialTheme{
                PhotoIntelligenceReviewDialog(2,true,primary.value,state(PhotoReviewPolicy.Source.PRIMARY),
                    onSelection={_,_->error("Read-only selection")},onProtectedPreview={},onStopScan={},
                    onConfirmMove={_,_->error("Read-only transfer")},onClose={closed.set(true)},readOnly=true)
            }
        }
        compose.onNodeWithText("Primary Vault photo").assertExists()
        compose.onNodeWithText("Review move to Hidden Vault").assertDoesNotExist()
        compose.runOnIdle{primary.value=false}
        compose.waitUntil(5000){closed.get()}
        compose.onNodeWithText("Primary Vault photo").assertDoesNotExist()
    }
}
