package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CompanionUnifiedOverlay111Test {
    @Test fun canonicalPlacementSurvivesReloadAndMigration() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val prefix="companion-placement-fixture-${UUID.randomUUID()}-"
        val touched=mutableSetOf<String>()
        fun fixture()=object:ContextWrapper(base) {
            override fun getSharedPreferences(name:String,mode:Int):android.content.SharedPreferences {
                touched+=prefix+name
                return base.getSharedPreferences(prefix+name,mode)
            }
        }
        val first=fixture()
        val placement=CompanionPlacementPreferences()
        try {
            first.getSharedPreferences("nova-companion-home-placement",Context.MODE_PRIVATE)
                .edit().putFloat("x",.2f).putFloat("y",.72f).commit()
            first.getSharedPreferences("nova-companion-placement",Context.MODE_PRIVATE)
                .edit().putFloat("horizontal",.9f).putFloat("vertical",.3f).commit()
            val migrated=placement.load(first)
            assertEquals(CompanionPlacementStore.Position(0f,.72f),migrated)
            val moved=placement.save(first,.7f,.33f)
            assertEquals(CompanionPlacementStore.Position(1f,.33f),moved)
            assertEquals(moved,placement.changes.value)
            assertEquals(moved,CompanionPlacementPreferences().load(fixture()))
            // Older placement keys cannot override a later shared drag.
            assertEquals(.2f,first.getSharedPreferences("nova-companion-home-placement",0).getFloat("x",0f),0f)
            assertEquals(.9f,first.getSharedPreferences("nova-companion-placement",0).getFloat("horizontal",0f),0f)
            assertEquals(CompanionPlacementStore.Position(1f,.85f),
                placement.save(first,Float.NaN,Float.NaN))
            assertEquals(setOf("x","y"),first.getSharedPreferences("nova-companion-position-v2",0).all.keys)
        }finally{touched.forEach{base.deleteSharedPreferences(it)}}
    }

    @Test fun homeClaimSynchronouslyRetiresOutsideAndStaleReleaseCannotDuplicate() {
        val arbiter=CompanionSurfaceArbiter()
        val outside=Any();val firstHome=Any();val newHome=Any()
        var retired=0
        arbiter.bindOutside(outside){retired++;arbiter.outsideWindow(outside,false)}
        assertTrue(arbiter.canShowOutside())
        arbiter.outsideWindow(outside,true)
        assertTrue(arbiter.outsideVisible.value)
        arbiter.setHomeResumed(firstHome,true)
        assertEquals(1,retired)
        assertFalse(arbiter.outsideVisible.value)
        assertFalse(arbiter.canShowOutside())
        arbiter.outsideWindow(outside,true)
        assertFalse(arbiter.outsideVisible.value)
        arbiter.setHomeResumed(newHome,true)
        arbiter.setHomeResumed(firstHome,false)
        assertFalse(arbiter.canShowOutside())
        arbiter.setHomeResumed(newHome,false)
        assertTrue(arbiter.canShowOutside())
        arbiter.outsideWindow(outside,true)
        assertTrue(arbiter.outsideVisible.value)
        arbiter.unbindOutside(outside)
        assertFalse(arbiter.outsideVisible.value)
        arbiter.outsideWindow(outside,true)
        assertFalse(arbiter.outsideVisible.value)
    }
}
