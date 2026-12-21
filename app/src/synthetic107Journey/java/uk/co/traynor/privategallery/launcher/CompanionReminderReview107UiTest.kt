package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicy

class CompanionReminderReview107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun withdrawnAccessRetiresInFlightSuggestionEvenAfterAccessReturns() {
        val allowed = mutableStateOf(true)
        val finish = CompletableDeferred<Unit>()
        var reads = 0
        var routeRequests = 0
        compose.setContent {
            CompanionReminderReview(
                canReview = { allowed.value },
                prepare = {
                    reads++
                    withContext(NonCancellable) { finish.await() }
                    CompanionMessageReminderPolicy.suggest(
                        CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false),
                    ) { "Please buy bread." }.orElse(null)
                },
                openApproved = { routeRequests++; true },
            )
        }
        compose.onNodeWithTag("companion-review-reminder").performClick()
        compose.runOnIdle { assertEquals(1, reads); allowed.value = false }
        compose.onNodeWithTag("companion-review-reminder").assertDoesNotExist()
        compose.runOnIdle { allowed.value = true; finish.complete(Unit) }
        compose.onNodeWithTag("companion-review-reminder").assertIsDisplayed()
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, routeRequests) }
        compose.onNodeWithTag("companion-review-reminder").performClick()
        compose.onNodeWithText("buy bread").assertIsDisplayed()
        compose.runOnIdle { assertEquals(2, reads); assertEquals(0, routeRequests) }
    }

    @Test fun ownerMustRequestReviewThenExplicitlyOpenApprovedRoute() {
        val allowed = mutableStateOf(true)
        var reads = 0
        var routeRequests = 0
        compose.setContent {
            CompanionReminderReview(
                canReview = { allowed.value },
                prepare = {
                    reads++
                    CompanionMessageReminderPolicy.suggest(
                        CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false),
                    ) { "Can you collect my parcel tomorrow?" }.orElse(null)
                },
                openApproved = { excerpt ->
                    assertEquals("collect my parcel tomorrow", excerpt)
                    routeRequests++
                    true
                },
            )
        }
        compose.onNodeWithTag("companion-review-reminder").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, reads); assertEquals(0, routeRequests) }
        compose.onNodeWithTag("companion-review-reminder").performClick()
        compose.onNodeWithText("collect my parcel tomorrow").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, reads); assertEquals(0, routeRequests) }
        compose.onNodeWithTag("companion-open-approved-reminder").performClick()
        compose.runOnIdle { assertEquals(1, routeRequests) }
        compose.onNodeWithTag("companion-review-reminder").performClick()
        compose.onNodeWithTag("companion-reminder-excerpt").assertIsDisplayed()
        compose.runOnIdle { allowed.value = false }
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.onNodeWithTag("companion-open-approved-reminder").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, routeRequests) }
    }
}
