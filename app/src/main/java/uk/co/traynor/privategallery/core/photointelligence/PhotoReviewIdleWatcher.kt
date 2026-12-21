package uk.co.traynor.privategallery.core.photointelligence

import kotlinx.coroutines.delay

/** Foreground review only. Checks the existing controller authority, never
 * retrieves media, and returns after irreversible retirement. */
internal suspend fun awaitPhotoReviewRetirement(
    lifecycle:PhotoReviewLifecyclePolicy,
    clearPresentation:()->Unit,
) {
    while(!lifecycle.retireIfRevoked {clearPresentation()})delay(100L)
}
