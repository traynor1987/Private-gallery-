package uk.co.traynor.privategallery.core.companion;

import java.util.Set;
import java.util.List;
import java.util.stream.Collectors;

/** Private assistant overlay, restricted to explicitly reviewed, supported
 * app package IDs. Never treats a user-entered or unknown package as approved. */
public final class CompanionOutsidePolicy {
    private CompanionOutsidePolicy() {}
    /** One exact, immutable catalogue for admission, settings, review and foreground labels.
     * Exclude messaging, web browsers, financial, system and other unknown/sensitive
     * apps. Package admission is not permission to read screen content. */
    public record SupportedApp(String packageName, String label, String category) {}
    public static final List<SupportedApp> CATALOGUE=List.of(
        new SupportedApp("com.google.android.youtube","YouTube","Video"),
        new SupportedApp("com.google.android.apps.youtube.music","YouTube Music","Audio"),
        new SupportedApp("com.spotify.music","Spotify","Audio"),
        new SupportedApp("com.netflix.mediaclient","Netflix","Video"),
        new SupportedApp("org.videolan.vlc","VLC","Video"),
        new SupportedApp("com.apple.android.music","Apple Music","Audio"),
        new SupportedApp("com.bbc.sounds","BBC Sounds","Audio"),
        new SupportedApp("tv.twitch.android.app","Twitch","Video"),
        new SupportedApp("au.com.shiftyjelly.pocketcasts","Pocket Casts","Audio"),
        new SupportedApp("com.audible.application","Audible","Audio"),
        new SupportedApp("com.amazon.kindle","Kindle","Reading"),
        new SupportedApp("com.google.android.apps.books","Google Play Books","Reading"),
        new SupportedApp("org.wikipedia","Wikipedia","Reference")
    );
    public static final Set<String> SUPPORTED=CATALOGUE.stream().map(SupportedApp::packageName)
        .collect(Collectors.toUnmodifiableSet());
    public static String appLabel(String app){
        if(app==null)return null;
        return CATALOGUE.stream().filter(item->item.packageName().equals(app))
            .map(SupportedApp::label).findFirst().orElse(null);
    }
    public static final long SESSION_MILLIS=60*60_000L;
    /** Never accepted by the old timed API. Requires a distinct, reviewed durable grant. */
    public static final int ALWAYS=-1;
    public static final long ALWAYS_EXPIRY=Long.MAX_VALUE;
    public static final Set<Integer> SUPPORTED_MINUTES=Set.of(15,30,60);
    public record State(boolean optedIn,boolean permission,boolean notifications,boolean unlocked,
            boolean screenOn,boolean normalMode,boolean defaultHome,long expires,long now,boolean paused,boolean alwaysApproved) {
        public State(boolean optedIn,boolean permission,boolean notifications,boolean unlocked,
                boolean screenOn,boolean normalMode,boolean defaultHome,long expires,long now,boolean paused) {
            this(optedIn,permission,notifications,unlocked,screenOn,normalMode,defaultHome,expires,now,paused,false);
        }
        public State(boolean optedIn,boolean permission,boolean notifications,boolean unlocked,
                boolean screenOn,boolean normalMode,boolean defaultHome,long expires,long now) {
            this(optedIn,permission,notifications,unlocked,screenOn,normalMode,defaultHome,expires,now,false);
        }
    }

    /** Immutable reviewed scope, with no session authority or expiry token. */
    public static final class StartSelection {
        private final Set<String> apps;
        private final int minutes;
        private StartSelection(Set<String> apps,int minutes){this.apps=Set.copyOf(apps);this.minutes=minutes;}
        public Set<String> apps(){return apps;}
        public int minutes(){return minutes;}
    }
    public static StartSelection reviewSelection(Set<String> apps,int minutes) {
        return validApps(apps)&&(minutes==ALWAYS||SUPPORTED_MINUTES.contains(minutes))?new StartSelection(apps,minutes):null;
    }
    public static boolean canConfirmStart(State current,StartSelection reviewed,Set<String> selected,int minutes,
            boolean explicitlyConfirmed) {
        return explicitlyConfirmed&&canRun(current)&&!current.paused()&&reviewed!=null&&validApps(selected)&&
            reviewed.apps().equals(selected)&&reviewed.minutes()==minutes&&
            (minutes==ALWAYS)==current.alwaysApproved();
    }
    /** An explicitly selected duration may only shorten the existing one-hour cap. */
    public static long expiryFor(long now,int minutes) {
        if(now<0||!SUPPORTED_MINUTES.contains(minutes)||now>Long.MAX_VALUE-minutes*60_000L)return -1L;
        return now+minutes*60_000L;
    }
    /** Rounded-up minutes avoid suggesting an active session has already expired. */
    public static int remainingMinutes(long expires,long now) {
        if(now<0||expires<=now||expires-now>SESSION_MILLIS)return 0;
        return (int)((expires-now+59_999L)/60_000L);
    }
    /** Revisions and expiry are immutable for one explicit command; old controls cannot act. */
    public static boolean matchesPauseCommand(String currentToken,long currentExpiry,long currentRevision,
            String commandToken,long commandExpiry,long commandRevision) {
        return currentToken!=null&&!currentToken.isEmpty()&&currentExpiry>0&&currentRevision>=0&&
            currentToken.equals(commandToken)&&currentExpiry==commandExpiry&&currentRevision==commandRevision;
    }
    public static boolean canChangePause(State s,boolean paused){
        return canRun(s)&&s.paused()!=paused;
    }
    public static boolean validApps(Set<String> apps){return apps!=null&&!apps.isEmpty()&&apps.stream().allMatch(app->app!=null&&SUPPORTED.contains(app));}
    public static boolean canRun(State s){return s!=null&&s.optedIn&&s.permission&&s.notifications&&s.unlocked&&
            s.screenOn&&s.normalMode&&s.defaultHome&&s.now>=0&&s.expires>s.now&&
            (s.alwaysApproved?s.expires==ALWAYS_EXPIRY:s.expires!=ALWAYS_EXPIRY&&s.expires-s.now<=SESSION_MILLIS);}
    /** Retain only the foreground service's data-free notice while an Always-on grant is
     * suspended. This is never sufficient to observe foreground usage or show a window. */
    public static boolean canMaintainAlways(State s){
        return s!=null&&s.alwaysApproved&&s.expires==ALWAYS_EXPIRY&&s.now>=0&&s.now<s.expires&&
            s.optedIn&&s.permission&&s.notifications&&s.defaultHome;
    }
    public static boolean canShow(State s,Set<String> apps,String foreground){
        return canRun(s)&&!s.paused()&&validApps(apps)&&foreground!=null&&apps.contains(foreground);
    }
    /** A current, owner-approved foreground app context only. No title, screen pixels,
     * accessibility text, activity metadata, notification or message content is observed. */
    public static String foregroundContextLabel(State current,Set<String> apps,String foreground,long observedAt){
        if(!canAct(current,apps,foreground,observedAt))return null;
        return appLabel(foreground);
    }
    public static boolean canAct(State s,Set<String> apps,String foreground,long observedAt){
        return canShow(s,apps,foreground)&&observedAt>=0&&s.now>=observedAt&&s.now-observedAt<=1_000L;
    }
}

