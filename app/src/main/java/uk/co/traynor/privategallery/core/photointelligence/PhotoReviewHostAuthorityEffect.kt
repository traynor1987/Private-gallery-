package uk.co.traynor.privategallery.core.photointelligence

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay

/**
 * A consent/query or failure dialog can outlive a change to an external session
 * epoch that does not invalidate Compose state. Retire the current host on
 * revocation without reopening data, running inference or changing permission.
 */
@Composable internal fun PhotoReviewHostAuthorityEffect(
    authorityKey:Any,
    current:()->Boolean,
    onRevoked:()->Unit,
){
    val live by rememberUpdatedState(current)
    val retire by rememberUpdatedState(onRevoked)
    LaunchedEffect(authorityKey){
        while(live())delay(100L)
        retire()
    }
}
