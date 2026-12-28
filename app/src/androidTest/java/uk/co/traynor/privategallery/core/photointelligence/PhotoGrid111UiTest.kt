package uk.co.traynor.privategallery.core.photointelligence

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoGrid111UiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun opensFromGridSwipesAndSelectsExactPhoto(){
        val first=PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"a","rev-a")
        val second=PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"b","rev-b")
        val selected=mutableStateOf(setOf<PhotoReviewPolicy.Item>())
        val closed=mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                if(!closed.value)PhotoIntelligenceReviewDialog(1,true,true,
                    PhotoIntelligenceReviewState(listOf(PhotoReviewPolicy.Match(first,.8,.9),PhotoReviewPolicy.Match(second,.7,.8)),selected.value,2,0,true,true,true,false),
                    onSelection={items,value->selected.value=if(value)selected.value+items else selected.value-items.toSet()},
                    onProtectedPreview={error("Grid preview must use authenticated image loader")},onStopScan={},onConfirmMove={_,_->error("No transfer authorised")},onClose={closed.value=true},
                    loadPhoto={Bitmap.createBitmap(320,240,Bitmap.Config.ARGB_8888).apply{eraseColor(if(it==first)Color.BLUE else Color.RED)}})
            }
        }
        compose.onNodeWithTag("photo-review-open-a").performScrollTo().performClick()
        compose.onNodeWithText("1 of 2").assertIsDisplayed()
        compose.onNodeWithTag("photo-review-swipe-preview").performTouchInput{swipeLeft()}
        compose.onNodeWithText("2 of 2").assertIsDisplayed()
        compose.onNodeWithTag("photo-review-preview-select").performClick()
        compose.runOnIdle{check(selected.value==setOf(second))}
        compose.onNodeWithText("Close preview").performClick()
        compose.onNodeWithTag("photo-review-select-b").performScrollTo().assertExists()
    }
}
