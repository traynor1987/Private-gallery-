package uk.co.traynor.privategallery.core.photointelligence

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoReviewIdleWatcherTest {
    @Test fun idleRetirementWakesAnOtherwiseWaitingCommandConsumer() {
        runBlocking {
            val live=AtomicBoolean(true)
            val visible=AtomicBoolean(true)
            val gate=PhotoReviewLifecyclePolicy(live::get)
            gate.scanEnded()
            val commands=Channel<Unit>(1)
            val watcher=launch {
                awaitPhotoReviewRetirement(gate){visible.set(false)}
                commands.close()
            }
            try {
                yield()
                assertTrue(watcher.isActive)
                assertTrue(gate.canSelect())
                assertTrue(visible.get())
                live.set(false)
                val result=withTimeout(3_000){commands.receiveCatching()}
                assertTrue(result.isClosed)
                assertFalse(visible.get())
                live.set(true)
                assertFalse(gate.canSelect())
            } finally {watcher.cancel();commands.close()}
        }
    }
}
