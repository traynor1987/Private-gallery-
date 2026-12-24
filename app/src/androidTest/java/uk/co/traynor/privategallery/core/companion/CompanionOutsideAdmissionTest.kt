package uk.co.traynor.privategallery.core.companion

import android.content.ComponentName
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompanionOutsideAdmissionTest {
    @Test fun incomingSignalPreferenceIsSeparateAndDefaultsOff() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val name="signal-opt-in-fixture-${java.util.UUID.randomUUID()}"
        val context=object:android.content.ContextWrapper(base){
            override fun getSharedPreferences(key:String,mode:Int)=base.getSharedPreferences(name,mode)
        }
        try{
            assertFalse(CompanionIncomingSignal.optedIn(context))
            context.getSharedPreferences(name,0).edit().putBoolean("enabled",true).commit()
            assertFalse(CompanionIncomingSignal.optedIn(context))
            context.getSharedPreferences(name,0).edit().putBoolean(CompanionIncomingSignal.PREF,true).commit()
            assertTrue(CompanionIncomingSignal.optedIn(context))
            context.getSharedPreferences(name,0).edit().remove(CompanionIncomingSignal.PREF).commit()
            assertFalse(CompanionIncomingSignal.optedIn(context))
        }finally{base.deleteSharedPreferences(name)}
    }
    @Test fun outsideCompanionRequiresNormalHomeEnvironment() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val environment=uk.co.traynor.privategallery.novaos2.LauncherEnvironment.current(context)
        try {
            for(mode in uk.co.traynor.privategallery.novaos2.LauncherEnvironment.entries){
                mode.activate(context)
                val normal=mode==uk.co.traynor.privategallery.novaos2.LauncherEnvironment.NORMAL
                assertEquals(normal,CompanionOutsideService.normalLauncherMode(context))
                if(!normal){
                    assertFalse(CompanionOutsideService.available(context))
                    assertFalse(CompanionOutsideService.start(context,setOf("com.google.android.apps.youtube.music")))
                    val selected=setOf("com.google.android.apps.youtube.music")
                    val reviewed=checkNotNull(CompanionOutsidePolicy.reviewSelection(selected,15))
                    assertFalse(CompanionOutsideService.startReviewed(context,reviewed,selected,15))
                    assertFalse(CompanionOutsideService.active.value)
                }
            }
        }finally { environment.activate(context) }
    }
    @Test fun invalidDurationAndAbsentSessionCannotStartOrResume() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        assertFalse(CompanionOutsideService.active.value)
        assertNull(CompanionOutsideService.session.value)
        for(minutes in listOf(0,1,61,Int.MAX_VALUE)){
            assertFalse(CompanionOutsideService.start(context,setOf("com.google.android.youtube"),minutes))
        }
        val stale=CompanionOutsideService.SessionStatus("synthetic-stale",android.os.SystemClock.elapsedRealtime()+60_000L,0L,true)
        assertFalse(CompanionOutsideService.requestPause(context,stale,false))
        assertNull(CompanionOutsideService.session.value)
        assertFalse(CompanionOutsideService.active.value)
    }
    @Test fun notificationControlsHaveExactSessionIntentIdentity() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val base=CompanionOutsideService.SessionStatus("synthetic-one",10_000L,0L,false)
        val old=CompanionOutsideService.pauseActionIntent(context,base,true)
        assertEquals(ComponentName(context,CompanionOutsideService::class.java),old.component)
        assertTrue(old.filterEquals(CompanionOutsideService.pauseActionIntent(context,base,true)))
        assertFalse(old.filterEquals(CompanionOutsideService.pauseActionIntent(context,base.copy(token="synthetic-two"),true)))
        assertFalse(old.filterEquals(CompanionOutsideService.pauseActionIntent(context,base.copy(expires=11_000L),true)))
        assertFalse(old.filterEquals(CompanionOutsideService.pauseActionIntent(context,base.copy(revision=2L),true)))
        assertFalse(old.filterEquals(CompanionOutsideService.pauseActionIntent(context,base,false)))
        assertNull(CompanionOutsideService.session.value)
        assertFalse(CompanionOutsideService.active.value)
    }
    @Test fun serviceIsPrivateAndCannotStartWithOwnerOptOut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getServiceInfo(ComponentName(context, CompanionOutsideService::class.java), 0)
        assertFalse(info.exported)
        val prefs = context.getSharedPreferences("nova-companion", 0)
        val previous = prefs.all["enabled"]
        check(previous == null || previous is Boolean)
        try {
            assertTrue(prefs.edit().putBoolean("enabled", false).commit())
            assertFalse(CompanionOutsideService.available(context))
            assertFalse(CompanionOutsideService.start(context, setOf("com.google.android.youtube")))
            val selected=setOf("com.google.android.youtube")
            val reviewed=checkNotNull(CompanionOutsidePolicy.reviewSelection(selected,15))
            assertFalse(CompanionOutsideService.startReviewed(context,reviewed,selected,15))
            assertFalse(CompanionOutsideService.active.value)
        } finally {
            val editor = prefs.edit()
            if (previous == null) editor.remove("enabled") else editor.putBoolean("enabled", previous as Boolean)
            assertTrue(editor.commit())
        }
    }
}
