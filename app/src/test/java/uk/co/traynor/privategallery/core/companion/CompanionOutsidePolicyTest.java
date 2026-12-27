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
    @org.junit.Test public void confirmationRequiresExactCurrentScopeAndAllGates(){verifyStartReview();}
    public static void verifyStartReview(){
        var apps=new java.util.HashSet<String>();
        apps.add("com.google.android.youtube");
        var reviewed=CompanionOutsidePolicy.reviewSelection(apps,15);
        check(reviewed!=null);
        apps.add("com.google.android.apps.youtube.music");
        check(reviewed.apps().size()==1);
        var selected=Set.of("com.google.android.youtube");
        var state=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,901000,1000);
        check(CompanionOutsidePolicy.canConfirmStart(state,reviewed,selected,15,true));
        check(!CompanionOutsidePolicy.canConfirmStart(state,reviewed,apps,15,true));
        check(!CompanionOutsidePolicy.canConfirmStart(state,reviewed,selected,30,true));
        check(!CompanionOutsidePolicy.canConfirmStart(state,reviewed,selected,15,false));
        check(!CompanionOutsidePolicy.canConfirmStart(state,null,selected,15,true));
        check(CompanionOutsidePolicy.reviewSelection(Set.of("com.whatsapp"),15)==null);
        check(CompanionOutsidePolicy.reviewSelection(Set.of(),15)==null);
        check(CompanionOutsidePolicy.reviewSelection(selected,61)==null);
        check(CompanionOutsidePolicy.reviewSelection(null,15)==null);
        var malformed=new java.util.HashSet<String>();malformed.add(null);
        check(CompanionOutsidePolicy.reviewSelection(malformed,15)==null);
        for(int missing=0;missing<7;missing++){
            var denied=new CompanionOutsidePolicy.State(missing!=0,missing!=1,missing!=2,missing!=3,
                missing!=4,missing!=5,missing!=6,901000,1000);
            check(!CompanionOutsidePolicy.canConfirmStart(denied,reviewed,selected,15,true));
        }
        check(!CompanionOutsidePolicy.canConfirmStart(new CompanionOutsidePolicy.State(
            true,true,true,true,true,true,true,1000,1000),reviewed,selected,15,true));
        check(!CompanionOutsidePolicy.canConfirmStart(new CompanionOutsidePolicy.State(
            true,true,true,true,true,true,true,901000,1000,true),reviewed,selected,15,true));
    }
    @org.junit.Test public void appContextOnlyForCurrentReviewedForeground(){verifyContext();}
    public static void verifyContext(){
        var selected=Set.of("com.google.android.youtube");
        var active=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,10000,100);
        check("YouTube".equals(CompanionOutsidePolicy.foregroundContextLabel(active,selected,"com.google.android.youtube",50)));
        check(CompanionOutsidePolicy.foregroundContextLabel(active,selected,"com.google.android.apps.youtube.music",50)==null);
        check(CompanionOutsidePolicy.foregroundContextLabel(active,selected,"com.whatsapp",50)==null);
        check(CompanionOutsidePolicy.foregroundContextLabel(active,selected,null,50)==null);
        check(CompanionOutsidePolicy.foregroundContextLabel(active,selected,"com.google.android.youtube",101)==null);
        var late=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,10000,1500);
        check(CompanionOutsidePolicy.foregroundContextLabel(late,selected,"com.google.android.youtube",0)==null);
        var paused=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,10000,100,true);
        check(CompanionOutsidePolicy.foregroundContextLabel(paused,selected,"com.google.android.youtube",50)==null);
        for(int missing=0;missing<7;missing++){
            var denied=new CompanionOutsidePolicy.State(missing!=0,missing!=1,missing!=2,missing!=3,
                missing!=4,missing!=5,missing!=6,10000,100);
            check(CompanionOutsidePolicy.foregroundContextLabel(denied,selected,"com.google.android.youtube",50)==null);
        }
    }
    @org.junit.Test public void expandedCatalogueRequiresExactReviewAndRejectsSensitiveApps(){verifyCatalogue();}
    public static void verifyCatalogue(){
        var supported=CompanionOutsidePolicy.SUPPORTED;
        check(supported.size()==CompanionOutsidePolicy.CATALOGUE.size());
        check(supported.size()>2);
        check(supported.contains("com.spotify.music"));
        check(supported.contains("org.wikipedia"));
        for(var app:CompanionOutsidePolicy.CATALOGUE){
            check(supported.contains(app.packageName()));
            check(app.label().equals(CompanionOutsidePolicy.appLabel(app.packageName())));
            check(!app.label().isBlank() && !app.category().isBlank());
        }
        var session=new CompanionOutsidePolicy.State(true,true,true,true,true,true,true,10000,100);
        var selected=Set.of("com.spotify.music","org.wikipedia");
        var reviewed=CompanionOutsidePolicy.reviewSelection(selected,15);
        check(reviewed!=null);
        check(CompanionOutsidePolicy.canConfirmStart(session,reviewed,selected,15,true));
        check(!CompanionOutsidePolicy.canConfirmStart(session,reviewed,Set.of("com.spotify.music","com.netflix.mediaclient"),15,true));
        check(!CompanionOutsidePolicy.canConfirmStart(session,reviewed,selected,30,true));
        check(CompanionOutsidePolicy.canShow(session,selected,"org.wikipedia"));
        check("Spotify".equals(CompanionOutsidePolicy.foregroundContextLabel(session,selected,"com.spotify.music",50)));
        check("Wikipedia".equals(CompanionOutsidePolicy.foregroundContextLabel(session,selected,"org.wikipedia",50)));
        check(!CompanionOutsidePolicy.canShow(session,selected,"com.netflix.mediaclient"));
        check(CompanionOutsidePolicy.foregroundContextLabel(session,selected,"com.netflix.mediaclient",50)==null);
        for(String denied:new String[]{"com.whatsapp","com.whatsapp.w4b","com.facebook.orca",
            "com.android.chrome","com.sec.android.app.sbrowser","com.android.settings","com.android.systemui",
            "com.google.android.permissioncontroller","com.android.packageinstaller","com.paypal.android.p2pmobile",
            "uk.co.traynor.privategallery","com.spotify.music.fake","Com.Spotify.music","unknown.app",""}){
            check(!CompanionOutsidePolicy.validApps(Set.of(denied)));
            check(CompanionOutsidePolicy.appLabel(denied)==null);
            check(CompanionOutsidePolicy.reviewSelection(Set.of("com.spotify.music",denied),15)==null);
            check(!CompanionOutsidePolicy.canShow(session,selected,denied));
        }
        try {supported.add("unknown.app");throw new AssertionError("Catalogue must be immutable");}
        catch(UnsupportedOperationException expected){}
        try {CompanionOutsidePolicy.CATALOGUE.clear();throw new AssertionError("Catalogue must be immutable");}
        catch(UnsupportedOperationException expected){}
    }
    private static void check(boolean value){if(!value)throw new AssertionError("Outside Companion policy");}
    public static void main(String[] args){verify();verifyPauseAndDuration();verifyCommands();verifyStartReview();verifyContext();verifyCatalogue();System.out.println("Outside Companion policy assertions passed");}
}
