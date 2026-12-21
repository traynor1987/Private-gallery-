package uk.co.traynor.privategallery.novaos2;

import java.time.*;

public final class HealthConnectReadPolicyTest {
    private static int checks;
    private static void check(boolean ok) { if (!ok) throw new AssertionError("Health read assertion " + (checks+1)); checks++; }
    @org.junit.Test public void boundedExactDateAndPermission() { verify(); }
    public static void verify() {
        var london=ZoneId.of("Europe/London");
        var now=Instant.parse("2027-03-29T10:00:00Z");
        var today=LocalDate.of(2027,3,29);
        var current=HealthConnectReadPolicy.window(today,now,london);
        check(current.start().equals(Instant.parse("2027-03-28T23:00:00Z")));
        check(current.end().equals(now));
        var gap=HealthConnectReadPolicy.window(today.minusDays(1),now,london);
        check(Duration.between(gap.start(),gap.end()).toHours()==23);
        var autumn=HealthConnectReadPolicy.window(LocalDate.of(2027,10,31),Instant.parse("2027-11-01T10:00:00Z"),london);
        check(Duration.between(autumn.start(),autumn.end()).toHours()==25);
        check(HealthConnectReadPolicy.window(today.minusDays(6),now,london)!=null);
        check(HealthConnectReadPolicy.window(today.minusDays(7),now,london)==null);
        check(HealthConnectReadPolicy.window(today.plusDays(1),now,london)==null);
        check(HealthConnectReadPolicy.window(null,now,london)==null);
        check(HealthConnectReadPolicy.window(today,null,london)==null);
        check(HealthConnectReadPolicy.window(today,now,null)==null);
        var midnight=HealthConnectReadPolicy.window(today,Instant.parse("2027-03-28T23:00:00Z"),london);
        check(midnight.start().equals(midnight.end()));
        var steps=new HealthConnectReadPolicy.Selection("STEPS",today,london);
        var heart=new HealthConnectReadPolicy.Selection("HEART",today,london);
        var older=new HealthConnectReadPolicy.Selection("STEPS",today.minusDays(1),london);
        var otherZone=new HealthConnectReadPolicy.Selection("STEPS",today,ZoneOffset.UTC);
        for(boolean auth:new boolean[]{false,true}) for(boolean permission:new boolean[]{false,true})
            for(boolean live:new boolean[]{false,true}) {
                check(HealthConnectReadPolicy.mayPublish(steps,steps,auth,permission,live)==(auth&&permission&&live));
            }
        check(!HealthConnectReadPolicy.mayPublish(steps,heart,true,true,true));
        check(!HealthConnectReadPolicy.mayPublish(steps,older,true,true,true));
        check(!HealthConnectReadPolicy.mayPublish(steps,otherZone,true,true,true));
        check(!HealthConnectReadPolicy.mayPublish(null,steps,true,true,true));
        check(!HealthConnectReadPolicy.mayPublish(steps,null,true,true,true));
        check(!HealthConnectReadPolicy.mayPublish(new HealthConnectReadPolicy.Selection("",today,london),
            new HealthConnectReadPolicy.Selection("",today,london),true,true,true));
    }
    public static void main(String[] args) { verify(); System.out.println(checks+" Health Connect read assertions passed"); }
}
