package uk.co.traynor.privategallery.core.camera;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public final class CaptureCallbackGateTest {
    private static void check(boolean value) { if(!value)throw new AssertionError("capture callback ownership"); }

    @Test public void staleAndDuplicateEventsCannotRetireNewCapture() {
        var gate=new CaptureCallbackGate<String>();
        var first=new String("capture");var second=new String("capture");
        check(!gate.begin(null));
        check(gate.begin(first)&&gate.eventCurrent(first));
        check(!gate.begin(second)&&!gate.eventCurrent(second));
        check(!gate.finish(first));
        check(gate.claimFinalize(first)&&!gate.eventCurrent(first));
        check(!gate.claimFinalize(first)&&!gate.claimFinalize(second));
        check(!gate.begin(second)&&!gate.finish(second));
        check(gate.finish(first)&&!gate.finish(first));
        check(gate.begin(second)&&gate.eventCurrent(second));
        check(!gate.eventCurrent(first)&&!gate.claimFinalize(first)&&!gate.finish(first));
        check(gate.claimFinalize(second)&&gate.finish(second));
    }

    @Test public void oneFinalizeWinner() throws InterruptedException {
        var gate=new CaptureCallbackGate<Object>();var ticket=new Object();
        check(gate.begin(ticket));
        var ready=new CountDownLatch(1);var wins=new AtomicInteger();
        Runnable finalize=()->{try{ready.await();}catch(InterruptedException e){throw new AssertionError(e);}
            if(gate.claimFinalize(ticket))wins.incrementAndGet();};
        Thread a=new Thread(finalize),b=new Thread(finalize);
        a.start();b.start();ready.countDown();a.join(3000);b.join(3000);
        check(!a.isAlive()&&!b.isAlive()&&wins.get()==1);
        check(gate.finish(ticket));
    }

    public static void main(String[] args)throws Exception {
        var test=new CaptureCallbackGateTest();
        test.staleAndDuplicateEventsCannotRetireNewCapture();
        test.oneFinalizeWinner();
        System.out.println("14 exact capture callback ownership checks passed");
    }
}
