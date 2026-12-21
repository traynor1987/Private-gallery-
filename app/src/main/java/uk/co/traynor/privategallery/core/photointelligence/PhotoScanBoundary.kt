package uk.co.traynor.privategallery.core.photointelligence

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** Cooperative boundaries between photos only; never interrupt native inference
 * mid-call. Paused work retains only its foreground session for a bounded time.
 * No query, media or model calls while waiting. */
internal class PhotoScanBoundary(context:Context,private val gate:PhotoReviewLifecyclePolicy){
    private val power=context.applicationContext.getSystemService(PowerManager::class.java)
    private val limits=PhotoScanLimits()
    fun safeThermal():Boolean=runCatching {
        val status=checkNotNull(power).currentThermalStatus
        status in PowerManager.THERMAL_STATUS_NONE until PowerManager.THERMAL_STATUS_SEVERE
    }.getOrDefault(false)
    suspend fun await(onPaused:(Boolean)->Unit):PhotoScanLimits.Stop{
        var shown=false
        while(true){
            currentCoroutineContext().ensureActive()
            check(gate.active()){"Photo review ended"}
            val paused=gate.pauseRequested()
            val stop=limits.boundary(gate.stopRequested(),safeThermal(),paused,SystemClock.elapsedRealtime())
            if(stop!=PhotoScanLimits.Stop.NONE)return stop
            if(!paused){
                if(shown)onPaused(false)
                return PhotoScanLimits.Stop.NONE
            }
            if(!shown){shown=true;onPaused(true)}
            delay(100L)
        }
    }
    fun beginAttempt()=limits.beginAttempt()
}
