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
    @org.junit.Test public void durationAndPauseNeverExpandAuthority(){verifyPauseAndDuration();}
    public static void verifyPauseAndDuration(){
        var allowed=Set.of("com.google.android.youtube");
        long now=100L;
        for(int minutes:new int[]{15,30,60}){
            long expires=CompanionOutsidePolicy.expiryFor(now,minutes);
            check(expires==now+minutes*60_000L);
            check(CompanionOutsidePolicy.remainingMinutes(expires,now)==minutes);
            check(CompanionOutsidePolicy.remainingMinutes(expires,expires-1L)==1);
            check(CompanionOutsidePolicy.remainingMinutes(expires,expires)==0);
        }
        for(int minutes:new int[]{Integer.MIN_VALUE,0,1,14,16,59,61,Integer.MAX_VALUE})
            check(CompanionOutsidePolicy.expiryFor(now,minutes)==-1L);
        check(CompanionOutsidePolicy.expiryFor(-1L,15)==-1L);
        check(CompanionOutsidePolicy.expiryFor(Long.MAX_VALUE,60)==-1L);
        check(CompanionOutsidePolicy.remainingMinutes(Long.MAX_VALUE,now)==0);
        check(CompanionOutsidePolicy.remainingMinutes(10,-1L)==0);
        var active=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,10000,now,false);
        var paused=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,10000,now,true);
        check(CompanionOutsidePolicy.canChangePause(active,true));
        check(!CompanionOutsidePolicy.canChangePause(active,false));
        check(CompanionOutsidePolicy.canRun(paused));
        check(!CompanionOutsidePolicy.canShow(paused,allowed,"com.google.android.youtube"));
        check(!CompanionOutsidePolicy.canAct(paused,allowed,"com.google.android.youtube",now));
        check(!CompanionOutsidePolicy.canChangePause(paused,true));
        check(CompanionOutsidePolicy.canChangePause(paused,false));
        for(int missing=0;missing<7;missing++){
            var revoked=new CompanionOutsidePolicy.State(missing!=0,missing!=1,missing!=2,missing!=3,
                missing!=4,missing!=5,missing!=6,10000,now,true);
            check(!CompanionOutsidePolicy.canRun(revoked));
            check(!CompanionOutsidePolicy.canChangePause(revoked,false));
        }
        var expired=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,now,now,true);
        check(!CompanionOutsidePolicy.canRun(expired));
        check(!CompanionOutsidePolicy.canChangePause(expired,false));
    }
    @org.junit.Test public void staleNotificationCommandsNeverMatchCurrentSession(){verifyCommands();}
    public static void verifyCommands(){
        check(CompanionOutsidePolicy.matchesPauseCommand("one",10000,0,"one",10000,0));
        check(!CompanionOutsidePolicy.matchesPauseCommand("two",10000,0,"one",10000,0));
        check(!CompanionOutsidePolicy.matchesPauseCommand("one",10001,0,"one",10000,0));
        check(!CompanionOutsidePolicy.matchesPauseCommand("one",10000,2,"one",10000,0));
        check(!CompanionOutsidePolicy.matchesPauseCommand("one",10000,0,null,10000,0));
        check(!CompanionOutsidePolicy.matchesPauseCommand(null,10000,0,null,10000,0));
        check(!CompanionOutsidePolicy.matchesPauseCommand("",10000,0,"",10000,0));
        check(!CompanionOutsidePolicy.matchesPauseCommand("one",0,0,"one",0,0));
        check(!CompanionOutsidePolicy.matchesPauseCommand("one",10000,-1,"one",10000,-1));
    }
    private static void check(boolean value){if(!value)throw new AssertionError("Outside Companion policy");}
    public static void main(String[] args){verify();verifyPauseAndDuration();verifyCommands();System.out.println("74 outside Companion assertions passed");}
}
