package uk.co.traynor.privategallery.core.photointelligence;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class PhotoTransferRevisionGateTest {
    private static void verify(boolean condition){if(!condition)throw new AssertionError("Revision gate contract");}
    public static void main(String[] args){
        AtomicBoolean live=new AtomicBoolean(true);
        AtomicInteger reads=new AtomicInteger();
        verify(PhotoTransferRevisionGate.current(live::get,()->{reads.incrementAndGet();return true;}));
        verify(reads.get()==1);
        live.set(false);
        verify(!PhotoTransferRevisionGate.current(live::get,()->{reads.incrementAndGet();return true;}));
        verify(reads.get()==1);
        live.set(true);
        verify(!PhotoTransferRevisionGate.current(live::get,()->false));
        verify(!PhotoTransferRevisionGate.current(live::get,()->{throw new IllegalStateException("Changed");}));
        verify(!PhotoTransferRevisionGate.current(live::get,()->{live.set(false);return true;}));
        verify(!PhotoTransferRevisionGate.current(live::get,()->true));
        System.out.println("8 transfer revision gate assertions passed");
    }
}
