package uk.co.traynor.privategallery.novaos2;

public final class NovaContactReviewGateTest {
    private static void check(boolean b) { if (!b) throw new AssertionError(); }
    @org.junit.Test public void explicitCurrentReviewRequiresAllActualGuards(){
        var g=new NovaContactReviewGate();
        check(g.open(0,false,true,true)==null);
        check(g.open(0,true,false,true)==null);
        check(g.open(0,true,true,false)==null);
        check(g.open(-1,true,true,true)==null);
        var t=g.open(1,true,true,true);
        check(t!=null && g.current(t,2,true,true,true));
        check(g.current(t,3,true,true,true));
    }
    @org.junit.Test public void guardLossIsIrreversibleForThatReview(){
        var g=new NovaContactReviewGate();
        for(int i=0;i<3;i++){
            var t=g.open(0,true,true,true);
            check(!g.current(t,1,i!=0,i!=1,i!=2));
            check(!g.current(t,2,true,true,true));
        }
        var t=g.open(0,true,true,true);g.revoke();
        check(!g.current(t,1,true,true,true));
    }
    @org.junit.Test public void expiryRollbackReplacementAndProcessRestartFailClosed(){
        var g=new NovaContactReviewGate();
        var t=g.open(5,true,true,true);
        check(g.current(t,5+NovaContactReviewGate.SESSION_MILLIS-1,true,true,true));
        check(!g.current(t,5+NovaContactReviewGate.SESSION_MILLIS,true,true,true));
        t=g.open(20,true,true,true);
        check(g.current(t,21,true,true,true));
        check(!g.current(t,20,true,true,true));
        var old=g.open(2,true,true,true);
        var fresh=g.open(3,true,true,true);
        check(!g.current(old,4,true,true,true));
        check(!new NovaContactReviewGate().current(fresh,4,true,true,true));
        check(g.current(fresh,4,true,true,true));
    }
    public static void main(String[] args){
        var t=new NovaContactReviewGateTest();
        t.explicitCurrentReviewRequiresAllActualGuards();
        t.guardLossIsIrreversibleForThatReview();
        t.expiryRollbackReplacementAndProcessRestartFailClosed();
        System.out.println("3 NovaContactReviewGate host tests passed");
    }
}
