package uk.co.traynor.privategallery.core.companion;
import java.util.Set;
public final class CompanionOutsidePolicyTest {
    @org.junit.Test public void temporaryMediaOnlySessionFailsClosed(){verify();}
    public static void verify(){
        var allowed=Set.of("com.google.android.youtube");
        var ok=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,10000,100);
        check(CompanionOutsidePolicy.canShow(ok,allowed,"com.google.android.youtube"));
        check(!CompanionOutsidePolicy.canShow(ok,allowed,"com.google.android.apps.youtube.music"));
        check(!CompanionOutsidePolicy.canShow(ok,allowed,"com.whatsapp"));
        check(!CompanionOutsidePolicy.canShow(ok,allowed,null));
        check(!CompanionOutsidePolicy.validApps(Set.of("com.whatsapp")));
        check(!CompanionOutsidePolicy.validApps(Set.of()));
        check(CompanionOutsidePolicy.canAct(ok,allowed,"com.google.android.youtube",0));
        check(!CompanionOutsidePolicy.canAct(ok,allowed,"com.google.android.youtube",101));
        var late=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,10000,1500);
        check(!CompanionOutsidePolicy.canAct(late,allowed,"com.google.android.youtube",0));
        for(int missing=0;missing<7;missing++){
            var deny=new CompanionOutsidePolicy.State(missing!=0,missing!=1,missing!=2,missing!=3,missing!=4,missing!=5,missing!=6,10000,100);
            check(!CompanionOutsidePolicy.canRun(deny));
        }
        check(!CompanionOutsidePolicy.canRun(new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,100,100)));
        check(!CompanionOutsidePolicy.canRun(new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,3600101,100)));
    }
    private static void check(boolean value){if(!value)throw new AssertionError("Outside Companion policy");}
    public static void main(String[] args){verify();System.out.println("18 outside Companion assertions passed");}
}
