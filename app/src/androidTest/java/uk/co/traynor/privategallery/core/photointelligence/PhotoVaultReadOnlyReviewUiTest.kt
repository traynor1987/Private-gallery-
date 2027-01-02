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
    @Test fun quickSearchPresetAndSemanticInitialView(){
        val draft=mutableStateOf("")
        val first=PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.HIDDEN,"low-sensitive","revision")
        val review=PhotoIntelligenceReviewState(listOf(PhotoReviewPolicy.Match(first,0.2,0.8)),emptySet(),1,0,true,true,true,false)
        compose.setContent{
            MaterialTheme{
                if(draft.value.isBlank()) PhotoSearchPresets(onQuery={draft.value=it})
                else PhotoIntelligenceReviewDialog(5,true,false,review,
                    onSelection={_,_->error("Read-only selection")},onProtectedPreview={},onStopScan={},
                    onConfirmMove={_,_->error("Read-only transfer")},onClose={},readOnly=true,
                    initialCategory=PhotoReviewDisplayPolicy.initialCategory(draft.value))
            }
        }
        compose.onNodeWithText("Women’s portraits").performClick()
        compose.runOnIdle{org.junit.Assert.assertEquals(PhotoReviewDisplayPolicy.PORTRAIT_QUERY,draft.value)}
        compose.onNodeWithText("Ranked by search similarity, not identity or certainty.").assertExists()
        compose.onNodeWithText("Hidden · read-only").assertExists()
        compose.onNodeWithTag("photo-review-open-low-sensitive").assertExists()
        compose.onNodeWithTag("photo-review-select-low-sensitive").assertDoesNotExist()
        compose.onNodeWithText("Review move to Hidden Vault").assertDoesNotExist()
    }
    @Test fun semanticBulkSelectionOnlyIncludesDisplayedRankedRows(){
        val rows=(0..30).map{index->
            PhotoReviewPolicy.Match(PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"rank-$index","revision"),0.2,1.0-index*0.01)
        }
        val requests=mutableListOf<List<PhotoReviewPolicy.Item>>()
        val review=PhotoIntelligenceReviewState(rows,emptySet(),rows.size,0,true,true,true,false)
        compose.setContent{
            MaterialTheme{
                PhotoIntelligenceReviewDialog(6,true,false,review,onSelection={items,selected->if(selected)requests.add(items)},
                    onProtectedPreview={},onStopScan={},onConfirmMove={_,_->error("No transfer expected")},onClose={},
                    initialCategory=PhotoReviewDisplayPolicy.Category.SEMANTIC)
            }
        }
        compose.onNodeWithText("25 shown").assertExists()
        compose.onNodeWithText("Select shown").performScrollTo().performClick()
        compose.runOnIdle{org.junit.Assert.assertEquals(rows.take(25).map{it.item()},requests.single())}
        compose.onNodeWithText("Top 100").performScrollTo().performClick()
        compose.onNodeWithText("31 shown").assertExists()
    }
    @Test fun fullEncryptedCacheReportsSessionOnlyWithoutBlockingReview(){
        val review=state(PhotoReviewPolicy.Source.HIDDEN).copy(
            indexProgress=PhotoVaultReviewSession.IndexProgress(256,0,1))
        compose.setContent{
            MaterialTheme{
                PhotoIntelligenceReviewDialog(7,true,false,review,
                    onSelection={_,_->error("Read-only selection")},onProtectedPreview={},onStopScan={},
                    onConfirmMove={_,_->error("Read-only transfer")},onClose={},readOnly=true)
            }
        }
        compose.onNodeWithText("Encrypted cache · reused 256 · newly cached 0").assertExists()
        compose.onNodeWithText("1 more reviewed for this session only",substring=true).assertExists()
        compose.onNodeWithTag("photo-review-open-synthetic-id").assertExists()
        compose.onNodeWithTag("photo-review-select-synthetic-id").assertDoesNotExist()
    }
    @Test fun hiddenVaultReviewHasNoSelectionOrTransferActions(){
        val previews=mutableListOf<PhotoReviewPolicy.Item>()
        compose.setContent{
            MaterialTheme{
                PhotoIntelligenceReviewDialog(1,true,false,state(PhotoReviewPolicy.Source.HIDDEN),
                    onSelection={_,_->error("Read-only selection")},onProtectedPreview={previews.add(it)},onStopScan={},
                    onConfirmMove={_,_->error("Read-only transfer")},onClose={},readOnly=true)
            }
        }
        compose.onNodeWithText("Hidden · read-only").assertExists()
        compose.onNodeWithText("Open photo").assertExists()
        compose.onNodeWithTag("photo-review-select-synthetic-id").assertDoesNotExist()
        compose.onNodeWithTag("photo-review-open-synthetic-id").performClick()
        compose.runOnIdle { org.junit.Assert.assertEquals(
            listOf(PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.HIDDEN,"synthetic-id","revision")),previews) }
        compose.onNodeWithText("Select shown").assertDoesNotExist()
        compose.onNodeWithText("Review move to Hidden Vault").assertDoesNotExist()
        compose.onNodeWithText("Review move to Nova Vault").assertDoesNotExist()
    }
    @Test fun higherScoreFilterKeepsHiddenSelectionsOutOfTransfer(){
        val first=PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"one","revision")
        val second=PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"two","revision")
        val review=PhotoIntelligenceReviewState(listOf(PhotoReviewPolicy.Match(first,0.9,0.4),
            PhotoReviewPolicy.Match(second,0.7,0.3)),setOf(first,second),2,0,true,true,true,false)
        compose.setContent{
            MaterialTheme{
                PhotoIntelligenceReviewDialog(3,true,false,review,
                    onSelection={_,_->error("Filtering must not change selection")},onProtectedPreview={},onStopScan={},
                    onConfirmMove={_,_->error("No transfer expected")},onClose={})
            }
        }
        compose.onNodeWithText("0.80+").performScrollTo().performClick()
        compose.onNodeWithText("1 selected outside this view. Choose All photos or clear selection before moving.").assertExists()
        compose.onNodeWithText("Review move to Hidden Vault").assertIsNotEnabled()
        compose.onNodeWithText("All photos").performScrollTo().performClick()
        compose.onNodeWithText("Review move to Hidden Vault").assertIsEnabled()
    }
    @Test fun primaryMoveRequiresExplicitConfirmationAndExactSelection(){
        val item=PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.PRIMARY,"primary-synthetic","revision")
        val review=PhotoIntelligenceReviewState(listOf(PhotoReviewPolicy.Match(item,0.9,0.4)),setOf(item),1,0,true,true,true,false)
        val requests=mutableListOf<Pair<PhotoReviewPolicy.Destination,Set<PhotoReviewPolicy.Item>>>()
        compose.setContent{
            MaterialTheme{
                PhotoIntelligenceReviewDialog(4,true,true,review,onSelection={_,_->error("Unexpected selection")},
                    onProtectedPreview={},onStopScan={},onConfirmMove={destination,items->requests.add(destination to items)},onClose={})
            }
        }
        compose.onNodeWithText("Review move to Nova Vault").assertIsNotEnabled()
        compose.onNodeWithText("Review move to Hidden Vault").performScrollTo().performClick()
        compose.runOnIdle{org.junit.Assert.assertTrue(requests.isEmpty())}
        compose.onNodeWithText("After encrypted copies are verified, Nova Space originals move to Recently Deleted. Failed or interrupted originals stay in Nova Space.").assertExists()
        compose.onNodeWithText("Confirm selected move").performScrollTo().performClick()
        compose.runOnIdle{org.junit.Assert.assertEquals(listOf(PhotoReviewPolicy.Destination.HIDDEN to setOf(item)),requests)}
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
        compose.onNodeWithText("Nova Space").assertExists()
        compose.onNodeWithTag("photo-review-open-synthetic-id").assertExists()
        compose.onNodeWithTag("photo-review-select-synthetic-id").assertDoesNotExist()
        compose.onNodeWithText("Review move to Hidden Vault").assertDoesNotExist()
        compose.runOnIdle{primary.value=false}
        compose.waitUntil(5000){closed.get()}
        compose.onNodeWithTag("photo-review-open-synthetic-id").assertDoesNotExist()
        compose.onNodeWithText("Nova Space").assertDoesNotExist()
    }
}
