package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.companion.CompanionOutsidePolicy

/** No overlay service, real foreground observations, private data or network requests. */
class CompanionOutsideCatalogue111UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun approvedReadingAndAudioLabelsReviewExactlyAndStaleConfirmationIsDisabled() {
        val selection=checkNotNull(CompanionOutsidePolicy.reviewSelection(
            setOf("com.spotify.music","org.wikipedia"),30))
        val permitted=mutableStateOf(true)
        var confirmed=0
        compose.setContent {
            MaterialTheme {
                CompanionOutsideStartReview(selection,allowed={permitted.value},
                    onDismiss={},onConfirm={confirmed++})
            }
        }
        compose.onNodeWithTag("companion-start-reviewed-apps")
            .assertTextEquals("Apps: Spotify, Wikipedia")
        compose.onNodeWithTag("companion-start-reviewed-duration").assertTextEquals("Duration: 30 minutes")
        val button=compose.onNodeWithTag("companion-outside-confirm-start").assertIsEnabled()
        val stale=button.fetchSemanticsNode().config[SemanticsActions.OnClick].action
        // Revocation invalidates a displayed review without running any real session.
        compose.runOnIdle{permitted.value=false}
        compose.onNodeWithTag("companion-outside-confirm-start").assertIsNotEnabled()
        compose.runOnIdle { stale?.invoke(); assertEquals(0,confirmed) }
        // A synthetic accepted review invokes only its test callback, not the service.
        compose.runOnIdle{permitted.value=true}
        button.assertIsEnabled().performClick()
        compose.runOnIdle{assertEquals(1,confirmed)}
    }

    @Test fun sensitiveAndUnknownPackageIdsAreNotOfferedEvenIfInstalled() {
        for(pkg in setOf(compose.activity.packageName,"com.whatsapp","com.android.settings","unknown.app")) {
            assertEquals("Not supported for floating sessions",companionOutsideAppUnavailableReason(compose.activity,pkg))
            assertNull(CompanionOutsidePolicy.reviewSelection(setOf(pkg),15))
        }
    }
}
