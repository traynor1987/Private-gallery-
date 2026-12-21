package uk.co.traynor.privategallery.core.backup;

import java.time.Instant;
import java.time.ZoneId;

public final class PreferredBackupClockPolicyTest {
    private static final ZoneId LONDON=ZoneId.of("Europe/London");
    private static final ZoneId UTC=ZoneId.of("UTC");
    private static long at(String value){return Instant.parse(value).toEpochMilli();}
    private static void require(boolean b){if(!b)throw new AssertionError();}
    private static boolean reached(String due,String now,Integer minute,ZoneId zone){
        return AutomaticBackupPolicy.preferredReached(at(due),at(now),minute,zone);
    }
    @org.junit.Test public void strictLocalClockDraftAndLegacyAnyTime(){
        require(AutomaticBackupPolicy.parsePreferredMinute("00:00")==0);
        require(AutomaticBackupPolicy.parsePreferredMinute("23:59")==1439);
        require(AutomaticBackupPolicy.parsePreferredMinute("09:30")==570);
        for(String bad:new String[]{null,"","9:30","24:00","12:60","00:00:00"," 09:30","09.30"})
            require(AutomaticBackupPolicy.parsePreferredMinute(bad)==null);
        require(reached("2026-01-02T10:00:00Z","2026-01-02T10:00:00Z",null,UTC));
        require(!reached("2026-01-02T10:00:00Z","2026-01-02T09:59:59Z",null,UTC));
        require(!reached("2026-01-02T10:00:00Z","2026-01-02T11:00:00Z",-1,UTC));
        require(!reached("2026-01-02T10:00:00Z","2026-01-02T11:00:00Z",1440,UTC));
    }
    @org.junit.Test public void firstClockAfterDueAndMissedEligibleSession(){
        require(!reached("2026-01-02T08:00:00Z","2026-01-02T08:59:59.999Z",540,UTC));
        require(reached("2026-01-02T08:00:00Z","2026-01-02T09:00:00Z",540,UTC));
        require(reached("2026-01-02T08:00:00Z","2026-01-04T03:00:00Z",540,UTC));
        require(!reached("2026-01-02T09:00:00.001Z","2026-01-03T08:59:59Z",540,UTC));
        require(reached("2026-01-02T09:00:00.001Z","2026-01-03T09:00:00Z",540,UTC));
        require(!reached("2026-01-02T23:59:00Z","2026-01-02T23:59:59Z",0,UTC));
        require(reached("2026-01-02T23:59:00Z","2026-01-03T00:00:00Z",0,UTC));
    }
    @org.junit.Test public void daylightSavingGapAndOverlapDoNotStartEarly(){
        // UK spring gap: local 01:30 does not exist; advances to local 02:30 (01:30Z).
        require(!reached("2026-03-29T00:00:00Z","2026-03-29T01:29:59Z",90,LONDON));
        require(reached("2026-03-29T00:00:00Z","2026-03-29T01:30:00Z",90,LONDON));
        // UK autumn overlap: 01:30 occurs twice, earliest occurrence after due wins.
        require(!reached("2026-10-25T00:00:00Z","2026-10-25T00:29:59Z",90,LONDON));
        require(reached("2026-10-25T00:00:00Z","2026-10-25T00:30:00Z",90,LONDON));
        require(!reached("2026-10-25T00:45:00Z","2026-10-25T01:29:59Z",90,LONDON));
        require(reached("2026-10-25T00:45:00Z","2026-10-25T01:30:00Z",90,LONDON));
        require(reached("2026-06-01T06:00:00Z","2026-06-01T08:00:00Z",540,LONDON));
        require(!reached("2026-06-01T06:00:00Z","2026-06-01T08:00:00Z",540,UTC));
    }
    @org.junit.Test public void preferredClockCannotReplaceExistingAuthorityAndConstraintChecks(){
        long due=at("2026-01-02T08:00:00Z"), now=at("2026-01-02T09:00:00Z");
        require(AutomaticBackupPolicy.preferredReached(due,now,540,UTC));
        require(!AutomaticBackupPolicy.eligible(false,true,true,due,now,0,false,true,false,true));
        require(!AutomaticBackupPolicy.eligible(true,false,true,due,now,0,false,true,false,true));
        require(!AutomaticBackupPolicy.eligible(true,true,false,due,now,0,false,true,false,true));
        require(!AutomaticBackupPolicy.eligible(true,true,true,due,now,0,true,false,false,true));
        require(!AutomaticBackupPolicy.eligible(true,true,true,due,now,0,false,true,true,false));
        require(!AutomaticBackupPolicy.eligible(true,true,true,due,now,now-100,false,true,false,true));
    }
    public static void main(String[] args){
        var t=new PreferredBackupClockPolicyTest();
        t.strictLocalClockDraftAndLegacyAnyTime();
        t.firstClockAfterDueAndMissedEligibleSession();
        t.daylightSavingGapAndOverlapDoNotStartEarly();
        t.preferredClockCannotReplaceExistingAuthorityAndConstraintChecks();
        System.out.println("4 PreferredBackupClockPolicy tests passed");
    }
}
