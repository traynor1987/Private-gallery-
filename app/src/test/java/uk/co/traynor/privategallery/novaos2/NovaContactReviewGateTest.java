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

    @org.junit.Test public void oneSearchIsBoundToExactTermAndCannotBeReissued(){
        var g=new NovaContactReviewGate();
        check(g.openOnce("",0,true,true,true)==null);
        check(g.openOnce(" a ",0,true,true,true)==null);
        check(g.openOnce("a",0,true,false,true)==null);
        var t=g.openOnce("synthetic",10,true,true,true);
        check(t!=null && t.once());
        check(g.beginQuery(t,"other",11,true,true,true)==null);
        var p=g.beginQuery(t,"synthetic",12,true,true,true);
        check(p!=null && g.reading(p,13,true,true,true));
        check(g.beginQuery(t,"synthetic",14,true,true,true)==null);
        check(g.finish(p,15,true,true,true));
        check(!g.reading(p,16,true,true,true));
        check(!g.finish(p,17,true,true,true));
        check(g.beginQuery(t,"synthetic",18,true,true,true)==null);
        check(g.current(t,10+NovaContactReviewGate.ONCE_MILLIS-1,true,true,true));
        check(!g.current(t,10+NovaContactReviewGate.ONCE_MILLIS,true,true,true));
    }
    @org.junit.Test public void actualPermissionAndReplacementRetireQueryBeforePublication(){
        var g=new NovaContactReviewGate();
        var old=g.open(10,true,true,true);
        var a=g.beginQuery(old,"old",11,true,true,true);
        check(g.reading(a,12,true,true,true));
        var b=g.beginQuery(old,"new",13,true,true,true);
        check(!g.reading(a,14,true,true,true));
        check(!g.finish(a,15,true,true,true));
        check(g.reading(b,16,true,true,true));
        check(!g.reading(b,17,true,false,true));
        check(!g.finish(b,18,true,true,true));
        var t=g.openOnce("exact",20,true,true,true);
        var p=g.beginQuery(t,"exact",21,true,true,true);
        check(!new NovaContactReviewGate().reading(p,22,true,true,true));
        check(!g.finish(p,22,false,true,true));
        check(!g.finish(p,23,true,true,true));
        check(g.beginQuery(t,"exact",24,true,true,true)==null);
        g.revoke();
        check(!g.reading(p,25,true,true,true));
    }
    @org.junit.Test public void onceQueryConcurrentClaimsHaveOneWinner() throws InterruptedException {
        var g=new NovaContactReviewGate();
        var t=g.openOnce("exact",0,true,true,true);
        var count=new java.util.concurrent.atomic.AtomicInteger();
        var start=new java.util.concurrent.CountDownLatch(1);
        Runnable claim=()->{
            try { start.await(); } catch(InterruptedException e) { throw new AssertionError(e); }
            if(g.beginQuery(t,"exact",1,true,true,true)!=null)count.incrementAndGet();
        };
        Thread a=new Thread(claim), b=new Thread(claim);
        a.start();b.start();start.countDown();a.join(3000);b.join(3000);
        check(!a.isAlive()&&!b.isAlive()&&count.get()==1);
    }
    public static void main(String[] args) throws InterruptedException {
        var t=new NovaContactReviewGateTest();
        t.explicitCurrentReviewRequiresAllActualGuards();
        t.guardLossIsIrreversibleForThatReview();
        t.expiryRollbackReplacementAndProcessRestartFailClosed();
        t.oneSearchIsBoundToExactTermAndCannotBeReissued();
        t.actualPermissionAndReplacementRetireQueryBeforePublication();
        t.onceQueryConcurrentClaimsHaveOneWinner();
        System.out.println("6 NovaContactReviewGate host tests passed");
    }
}
