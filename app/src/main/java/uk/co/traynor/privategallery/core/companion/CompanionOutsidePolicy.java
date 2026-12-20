package uk.co.traynor.privategallery.core.companion;

import java.util.Set;

/** Ephemeral generic shortcut overlay; no message access or automatic action. */
public final class CompanionOutsidePolicy {
    private CompanionOutsidePolicy() {}
    public static final Set<String> SUPPORTED=Set.of("com.google.android.youtube","com.google.android.apps.youtube.music");
    public static final long SESSION_MILLIS=60*60_000L;
    public record State(boolean optedIn,boolean permission,boolean notifications,boolean unlocked,
            boolean screenOn,boolean normalMode,boolean defaultHome,long expires,long now) {}
    public static boolean validApps(Set<String> apps){return apps!=null&&!apps.isEmpty()&&SUPPORTED.containsAll(apps);}
    public static boolean canRun(State s){return s!=null&&s.optedIn&&s.permission&&s.notifications&&s.unlocked&&
            s.screenOn&&s.normalMode&&s.defaultHome&&s.now>=0&&s.expires>s.now&&s.expires-s.now<=SESSION_MILLIS;}
    public static boolean canShow(State s,Set<String> apps,String foreground){
        return canRun(s)&&validApps(apps)&&foreground!=null&&apps.contains(foreground);
    }
    public static boolean canAct(State s,Set<String> apps,String foreground,long observedAt){
        return canShow(s,apps,foreground)&&observedAt>=0&&s.now>=observedAt&&s.now-observedAt<=1_000L;
    }
}
