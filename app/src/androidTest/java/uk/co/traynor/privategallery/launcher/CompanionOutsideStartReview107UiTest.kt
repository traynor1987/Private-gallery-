package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.companion.CompanionOutsidePolicy

/** Synthetic confirmation only: no usage/overlay grant or live service start. */
class CompanionOutsideStartReview107UiTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun exactScopeRequiresExplicitConfirmationAndRetiresStaleAction(){
        val selected=setOf("com.google.android.youtube","com.google.android.apps.youtube.music")
        val first=checkNotNull(CompanionOutsidePolicy.reviewSelection(selected,30))
        val current=mutableStateOf<CompanionOutsidePolicy.StartSelection?>(first)
        val allowed=mutableStateOf(true)
        var starts=0
        compose.setContent{
            current.value?.let{reviewed->
                CompanionOutsideStartReview(reviewed,
                    allowed={allowed.value&&current.value===reviewed},
                    onDismiss={current.value=null},
                    onConfirm={starts++;current.value=null})
            }
        }
        compose.onNodeWithTag("companion-start-reviewed-apps").assertTextEquals("Apps: YouTube, YouTube Music")
        compose.onNodeWithTag("companion-start-reviewed-duration").assertTextEquals("Duration: 30 minutes")
        compose.runOnIdle{assertEquals(0,starts)}
        val button=compose.onNodeWithTag("companion-outside-confirm-start")
        val stale=button.fetchSemanticsNode().config[SemanticsActions.OnClick].action
        compose.runOnIdle{allowed.value=false}
        button.assertIsNotEnabled()
        compose.runOnIdle{stale?.invoke();assertEquals(0,starts)}
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("companion-outside-confirm-start").assertDoesNotExist()
        compose.runOnIdle{
            allowed.value=true
            current.value=checkNotNull(CompanionOutsidePolicy.reviewSelection(setOf("com.google.android.youtube"),15))
        }
        compose.onNodeWithTag("companion-start-reviewed-apps").assertTextEquals("Apps: YouTube")
        compose.onNodeWithTag("companion-start-reviewed-duration").assertTextEquals("Duration: 15 minutes")
        compose.runOnIdle{stale?.invoke();assertEquals(0,starts)}
        compose.onNodeWithTag("companion-outside-confirm-start").assertIsEnabled().performClick()
        compose.runOnIdle{assertEquals(1,starts)}
        compose.onNodeWithTag("companion-outside-confirm-start").assertDoesNotExist()
    }
}
