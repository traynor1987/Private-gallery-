package uk.co.traynor.privategallery.core.guardian;

public final class AdaptiveGuardianPolicyTest {
    private static final String ID = "a".repeat(64);
    private static final long NOW = 1000000L;
    private static final long MAIN = 42L;
    private static AdaptiveGuardianPolicy.Source source(String app, String account, long profile, String conversation) {
        return new AdaptiveGuardianPolicy.Source(ID, app, account, profile, conversation);
    }
    private static AdaptiveGuardianPolicy.Input input(AdaptiveGuardianPolicy.Source source,
            AdaptiveGuardianPolicy.Assessment assessment, boolean nova, boolean optIn, boolean partial,
            boolean reviewed, long messageAt, long capturedAt, int maxMinutes) {
        return new AdaptiveGuardianPolicy.Input(source, assessment, nova, optIn, partial, reviewed,
                messageAt, capturedAt, NOW, MAIN, maxMinutes);
    }
    @org.junit.Test public void suggestionsAreExactBoundedAndOptIn() { verify(); }
    public static void verify() {
        var main = source("com.whatsapp","MAIN_WHATSAPP", MAIN,"person-key:fixture");
        var high = AdaptiveGuardianPolicy.Assessment.HIGH;
        var caution = AdaptiveGuardianPolicy.Assessment.CAUTION;
        var severe = AdaptiveGuardianPolicy.Assessment.THREAT_LIKE;
        var proposal = AdaptiveGuardianPolicy.recommend(input(main,high,true,true,false,false,NOW-5,NOW-4,60));
        require(proposal != null && proposal.source().equals(main) &&
                proposal.scope() == AdaptiveGuardianPolicy.Scope.MESSAGE_AND_MAIN_WHATSAPP &&
                proposal.minutes() == 60);
        require(!proposal.toString().contains("fixture") && !main.toString().contains("fixture"));
        require(AdaptiveGuardianPolicy.recommend(input(main,caution,true,true,false,false,NOW-5,NOW-4,8)).minutes() == 8);
        require(AdaptiveGuardianPolicy.recommend(input(main,severe,true,true,false,false,NOW-5,NOW-4,500)).minutes() == 120);
        require(AdaptiveGuardianPolicy.recommend(input(main,high,false,true,false,false,NOW-5,NOW-4,60)) == null);
        require(AdaptiveGuardianPolicy.recommend(input(main,high,true,false,false,false,NOW-5,NOW-4,60)) == null);
        require(AdaptiveGuardianPolicy.recommend(input(main,high,true,true,true,false,NOW-5,NOW-4,60)) == null);
        require(AdaptiveGuardianPolicy.recommend(input(main,high,true,true,false,true,NOW-5,NOW-4,60)) == null);
        require(AdaptiveGuardianPolicy.recommend(input(main,high,true,true,false,false,NOW-300001,NOW-4,60)) == null);
        require(AdaptiveGuardianPolicy.recommend(input(main,high,true,true,false,false,NOW+1,NOW+2,60)) == null);
        require(AdaptiveGuardianPolicy.recommend(input(main,high,true,true,false,false,NOW-5,NOW-9,60)) == null);
        require(AdaptiveGuardianPolicy.recommend(input(main,high,true,true,false,false,NOW-5,NOW-4,0)) == null);
        for (var a : new AdaptiveGuardianPolicy.Assessment[]{AdaptiveGuardianPolicy.Assessment.UNCERTAIN,
                AdaptiveGuardianPolicy.Assessment.LOW_CONCERN, AdaptiveGuardianPolicy.Assessment.UNASSESSED}) {
            require(AdaptiveGuardianPolicy.recommend(input(main,a,true,true,false,false,NOW-5,NOW-4,60)) == null);
        }
        for (var bad : new AdaptiveGuardianPolicy.Source[]{
                source("com.whatsapp","DUAL_MESSENGER",MAIN,"person-key:fixture"),
                source("com.whatsapp","MAIN_WHATSAPP",MAIN+1,"person-key:fixture"),
                source("com.facebook.orca","MAIN_WHATSAPP",MAIN,"person-key:fixture"),
                source("com.whatsapp","MAIN_WHATSAPP",MAIN,"notification:uncertain"),
                new AdaptiveGuardianPolicy.Source("bad","com.whatsapp","MAIN_WHATSAPP",MAIN,"person-key:fixture")}) {
            require(AdaptiveGuardianPolicy.recommend(input(bad,high,true,true,false,false,NOW-5,NOW-4,60)) == null);
        }
    }
    private static void require(boolean value) {
        if (!value) throw new AssertionError("Adaptive Guardian policy failed");
    }
    public static void main(String[] args) { verify(); }
}
