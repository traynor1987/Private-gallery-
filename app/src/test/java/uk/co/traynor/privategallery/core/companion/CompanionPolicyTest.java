package uk.co.traynor.privategallery.core.companion;

public final class CompanionPolicyTest {
    @org.junit.Test public void requiresEveryCapabilityAndRechecksRoutes() { verify(); }
    public static void verify() {
        var allowed = new CompanionPolicy.State(true,true,true,true,true,true,true,true);
        require(CompanionPolicy.canShow(allowed));
        for (var destination : CompanionPolicy.Destination.values())
            require(CompanionPolicy.canNavigate(allowed, destination));
        require(!CompanionPolicy.canShow(null));
        require(CompanionPolicy.canNavigate(allowed, CompanionPolicy.Destination.NEW_REMINDER));
        require(CompanionPolicy.canNavigate(allowed, CompanionPolicy.Destination.BRIEFING));
        require(CompanionPolicy.canNavigate(allowed, CompanionPolicy.Destination.CALENDAR));
        require(CompanionPolicy.canNavigate(allowed, CompanionPolicy.Destination.NOTIFICATIONS));
        require(CompanionPolicy.canNavigate(allowed, CompanionPolicy.Destination.HELD));
        require(CompanionPolicy.ownsPointer(allowed, 20, 10, 70, 60, 30, 20));
        require(!CompanionPolicy.ownsPointer(allowed, 20, 10, 70, 60, 19, 20));
        require(!CompanionPolicy.ownsPointer(allowed, 20, 10, 70, 60, 70, 60));
        require(!CompanionPolicy.ownsPointer(allowed, 20, 10, 20, 10, 20, 10));
        require(!CompanionPolicy.ownsPointer(allowed, Float.NaN, 10, 70, 60, 30, 20));
        require(!CompanionPolicy.canNavigate(allowed, null));
        for (int missing = 0; missing < 8; missing++) {
            var denied = new CompanionPolicy.State(missing!=0,missing!=1,missing!=2,missing!=3,
                    missing!=4,missing!=5,missing!=6,missing!=7);
            require(!CompanionPolicy.canShow(denied));
            require(!CompanionPolicy.ownsPointer(denied, 20, 10, 70, 60, 30, 20));
            for (var destination : CompanionPolicy.Destination.values())
                require(!CompanionPolicy.canNavigate(denied, destination));
        }
    }
    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Companion capability gate failed");
    }
    public static void main(String[] args) { verify(); }
}
