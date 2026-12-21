package uk.co.traynor.privategallery.core.photointelligence;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;

public final class PhotoScanLimitsTest {
    private static void check(boolean value){if(!value)throw new AssertionError();}
    @Test public void thermalStopAndBoundedAttempts(){
        var limits=new PhotoScanLimits();
        var hot=new PhotoScanLimits();
        check(hot.boundary(false,false,false,0)==PhotoScanLimits.Stop.THERMAL);
        check(hot.boundary(false,true,false,1)==PhotoScanLimits.Stop.THERMAL&&!hot.beginAttempt());
        check(new PhotoScanLimits().boundary(true,false,true,0)==PhotoScanLimits.Stop.OWNER);
        for(int i=0;i<10_000;i++)check(limits.beginAttempt());
        check(!limits.beginAttempt());
        check(!limits.beginAttempt());
    }
    @Test public void pauseDoesNotResumeAutomaticallyAndExpires(){
        var limits=new PhotoScanLimits();
        check(limits.boundary(false,true,true,1000)==PhotoScanLimits.Stop.NONE);
        check(limits.boundary(false,true,true,30_999)==PhotoScanLimits.Stop.NONE);
        check(limits.boundary(false,true,true,31_000)==PhotoScanLimits.Stop.PAUSE_TIMEOUT);
        check(limits.boundary(false,true,false,31_000)==PhotoScanLimits.Stop.PAUSE_TIMEOUT&&!limits.beginAttempt());
        var lateResume=new PhotoScanLimits();
        check(lateResume.boundary(false,true,true,1000)==PhotoScanLimits.Stop.NONE);
        check(lateResume.boundary(false,true,false,31_000)==PhotoScanLimits.Stop.PAUSE_TIMEOUT);
        check(!lateResume.beginAttempt());
        var rollbackResume=new PhotoScanLimits();
        check(rollbackResume.boundary(false,true,true,1000)==PhotoScanLimits.Stop.NONE);
        check(rollbackResume.boundary(false,true,false,999)==PhotoScanLimits.Stop.PAUSE_TIMEOUT);
        check(!rollbackResume.beginAttempt());
        var resumed=new PhotoScanLimits();
        check(resumed.boundary(false,true,true,1000)==PhotoScanLimits.Stop.NONE);
        check(resumed.boundary(false,true,false,30_999)==PhotoScanLimits.Stop.NONE);
        check(resumed.boundary(false,true,true,32_000)==PhotoScanLimits.Stop.NONE);
        check(resumed.boundary(false,true,true,31_999)==PhotoScanLimits.Stop.PAUSE_TIMEOUT);
        check(new PhotoScanLimits().boundary(false,false,true,32_001)==PhotoScanLimits.Stop.THERMAL);
    }
    @Test public void pausedGateCannotSelectAndRevocationIsTerminal(){
        AtomicBoolean current=new AtomicBoolean(true);
        var gate=new PhotoReviewLifecyclePolicy(current::get);
        gate.pauseScan();check(gate.pauseRequested()&&!gate.canSelect());
        gate.resumeScan();check(!gate.pauseRequested()&&!gate.canSelect());
        gate.pauseScan();gate.stopScan();gate.resumeScan();
        check(gate.stopRequested()&&!gate.pauseRequested()&&!gate.canSelect());
        gate.scanEnded();gate.pauseScan();check(!gate.pauseRequested()&&gate.canSelect());
        var revoked=new PhotoReviewLifecyclePolicy(current::get);
        revoked.pauseScan();current.set(false);
        check(revoked.retireIfRevoked(()->{}));
        current.set(true);revoked.resumeScan();
        check(!revoked.active()&&!revoked.canSelect()&&!revoked.pauseRequested());
    }
    public static void main(String[] args){
        var test=new PhotoScanLimitsTest();
        test.thermalStopAndBoundedAttempts();
        test.pauseDoesNotResumeAutomaticallyAndExpires();
        test.pausedGateCannotSelectAndRevocationIsTerminal();
        System.out.println("PASS 3 PhotoScanLimits fixtures");
    }
}
