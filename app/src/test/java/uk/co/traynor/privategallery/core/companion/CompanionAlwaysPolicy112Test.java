package uk.co.traynor.privategallery.core.companion;

import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CompanionAlwaysPolicy112Test {
    private static final Set<String> APPS=Set.of("com.google.android.youtube");
    private static final long FOREVER=CompanionOutsidePolicy.ALWAYS_EXPIRY;
    private static final int ALWAYS=CompanionOutsidePolicy.ALWAYS;

    @Test public void oldTimedApiCannotMintPermanentAuthority(){
        assertEquals(-1L,CompanionOutsidePolicy.expiryFor(100,ALWAYS));
        assertFalse(CompanionOutsidePolicy.canRun(new CompanionOutsidePolicy.State(
            true,true,true,true,true,true,true,FOREVER,100)));
        assertNull(CompanionOutsidePolicy.reviewSelection(Set.of("com.whatsapp"),ALWAYS));
        var reviewed=CompanionOutsidePolicy.reviewSelection(APPS,ALWAYS);
        assertNotNull(reviewed);
        var state=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,FOREVER,100,false,true);
        assertTrue(CompanionOutsidePolicy.canConfirmStart(state,reviewed,APPS,ALWAYS,true));
        assertFalse(CompanionOutsidePolicy.canConfirmStart(state,reviewed,APPS,ALWAYS,false));
        assertFalse(CompanionOutsidePolicy.canConfirmStart(state,reviewed,Set.of("org.wikipedia"),ALWAYS,true));
        assertFalse(CompanionOutsidePolicy.canConfirmStart(state,reviewed,APPS,60,true));
    }

    @Test public void automaticSuspensionRetiresEveryObservationAndAction(){
        for(int missing=0;missing<7;missing++){
            var denied=new CompanionOutsidePolicy.State(missing!=0,missing!=1,missing!=2,
                missing!=3,missing!=4,missing!=5,missing!=6,FOREVER,100,false,true);
            assertFalse(CompanionOutsidePolicy.canRun(denied));
            assertFalse(CompanionOutsidePolicy.canShow(denied,APPS,"com.google.android.youtube"));
            assertFalse(CompanionOutsidePolicy.canAct(denied,APPS,"com.google.android.youtube",99));
            assertEquals(missing>=3&&missing<=5,CompanionOutsidePolicy.canMaintainAlways(denied));
        }
    }

    @Test public void onlyCurrentOwnerApprovedPackageCanShowAfterRestoration(){
        var live=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,FOREVER,5000,false,true);
        assertTrue(CompanionOutsidePolicy.canShow(live,APPS,"com.google.android.youtube"));
        assertFalse(CompanionOutsidePolicy.canShow(live,APPS,"com.android.settings"));
        assertFalse(CompanionOutsidePolicy.canShow(live,APPS,"com.google.android.apps.youtube.music"));
        assertFalse(CompanionOutsidePolicy.canAct(live,APPS,"com.google.android.youtube",3999));
        assertTrue(CompanionOutsidePolicy.canAct(live,APPS,"com.google.android.youtube",4000));
        var paused=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,FOREVER,5000,true,true);
        assertTrue(CompanionOutsidePolicy.canMaintainAlways(paused));
        assertFalse(CompanionOutsidePolicy.canShow(paused,APPS,"com.google.android.youtube"));
    }
}
