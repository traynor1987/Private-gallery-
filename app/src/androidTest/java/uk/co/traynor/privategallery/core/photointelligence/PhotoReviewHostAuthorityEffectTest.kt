package uk.co.traynor.privategallery.core.photointelligence

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals

class PhotoReviewHostAuthorityEffectTest {
    @get:Rule val compose=createComposeRule()

    @Test fun externalAuthorityRetiresHostWithoutRecomposition(){
        val authority=AtomicBoolean(true)
        val retired=AtomicInteger()
        compose.setContent{
            PhotoReviewHostAuthorityEffect(Unit,authority::get,{retired.incrementAndGet()})
            Text("Synthetic review")
        }
        compose.waitForIdle()
        assertEquals(0,retired.get())
        // Deliberately no mutable Compose state or lifecycle event.
        authority.set(false)
        compose.waitUntil(5_000){retired.get()==1}
        authority.set(true)
        compose.waitForIdle()
        authority.set(false)
        compose.waitForIdle()
        assertEquals(1,retired.get())
    }
}
