package uk.co.traynor.privategallery.novaos2;

import static uk.co.traynor.privategallery.novaos2.NovaShareReviewGate.Operation.*;

public final class NovaShareReviewGateTest {
    private static final String TEXT="Synthetic review only";
    private static final String URI="content://fixture/document/1";
    private static void check(boolean condition){ if(!condition) throw new AssertionError(); }

    @org.junit.Test public void exactTextAndDestinationAreSingleUse(){
        var g=new NovaShareReviewGate();
        var t=g.issue(DOCUMENT_WRITE,TEXT,URI,10,true);
        check(t!=null);
        check(g.consume(t,DOCUMENT_WRITE,TEXT,URI,11,true));
        check(!g.consume(t,DOCUMENT_WRITE,TEXT,URI,12,true));
        t=g.issue(DOCUMENT_WRITE,TEXT,URI,20,true);
        check(!g.consume(t,DOCUMENT_WRITE,TEXT,URI+"2",21,true));
        check(!g.consume(t,DOCUMENT_WRITE,TEXT,URI,22,true));
        t=g.issue(ANDROID_CHOOSER,TEXT,"",30,true);
        check(!g.consume(t,ANDROID_CHOOSER,TEXT+" changed","",31,true));
        t=g.issue(ANDROID_CHOOSER,TEXT,"",40,true);
        check(!g.consume(t,DOCUMENT_WRITE,TEXT,URI,41,true));
    }
    @org.junit.Test public void expiryRevocationAndForegroundLossFailClosed(){
        var g=new NovaShareReviewGate();
        var t=g.issue(ANDROID_CHOOSER,TEXT,"",100,true);
        check(g.consume(t,ANDROID_CHOOSER,TEXT,"",100+NovaShareReviewGate.REVIEW_MILLIS-1,true));
        t=g.issue(ANDROID_CHOOSER,TEXT,"",100,true);
        check(!g.consume(t,ANDROID_CHOOSER,TEXT,"",100+NovaShareReviewGate.REVIEW_MILLIS,true));
        t=g.issue(ANDROID_CHOOSER,TEXT,"",100,true);
        check(!g.consume(t,ANDROID_CHOOSER,TEXT,"",99,true));
        t=g.issue(ANDROID_CHOOSER,TEXT,"",100,true);g.revoke();
        check(!g.consume(t,ANDROID_CHOOSER,TEXT,"",101,true));
        t=g.issue(ANDROID_CHOOSER,TEXT,"",100,true);
        check(!g.consume(t,ANDROID_CHOOSER,TEXT,"",101,false));
        check(g.issue(ANDROID_CHOOSER,TEXT,"",100,false)==null);
    }
    @org.junit.Test public void replacementAndFreshSessionCannotReuseOldApproval(){
        var g=new NovaShareReviewGate();
        var old=g.issue(ANDROID_CHOOSER,TEXT,"",10,true);
        var next=g.issue(ANDROID_CHOOSER,TEXT,"",11,true);
        check(!g.consume(old,ANDROID_CHOOSER,TEXT,"",12,true));
        check(!new NovaShareReviewGate().consume(next,ANDROID_CHOOSER,TEXT,"",12,true));
        check(g.consume(next,ANDROID_CHOOSER,TEXT,"",12,true));
        check(g.issue(DOCUMENT_WRITE,TEXT,"file:///tmp/test",5,true)==null);
        check(g.issue(ANDROID_CHOOSER,TEXT,URI,5,true)==null);
        check(g.issue(ANDROID_CHOOSER," ","",5,true)==null);
        check(g.issue(ANDROID_CHOOSER,"x".repeat(8001),"",5,true)==null);
    }
    @org.junit.Test public void clipboardReviewBindsExactTextProtectionAndDestination(){
        var g=new NovaShareReviewGate();
        var t=g.issue(ANDROID_CLIPBOARD,TEXT,"android-clipboard:protected",10,true);
        check(t!=null && !g.consume(t,ANDROID_CLIPBOARD,TEXT,"android-clipboard:plain",11,true));
        t=g.issue(ANDROID_CLIPBOARD,"x".repeat(16000),"android-clipboard:protected",10,true);
        check(t!=null && g.consume(t,ANDROID_CLIPBOARD,"x".repeat(16000),"android-clipboard:protected",11,true));
        check(g.issue(ANDROID_CLIPBOARD,"x".repeat(16001),"android-clipboard:plain",10,true)==null);
        check(g.issue(ANDROID_CLIPBOARD,TEXT,"content://fixture/1",10,true)==null);
        t=g.issue(ANDROID_CLIPBOARD,TEXT,"android-clipboard:plain",10,true);g.revoke();
        check(!g.consume(t,ANDROID_CLIPBOARD,TEXT,"android-clipboard:plain",11,true));
        t=g.issue(ANDROID_CLIPBOARD,TEXT,"android-clipboard:plain",10,true);
        check(!g.consume(t,ANDROID_CHOOSER,TEXT,"",11,true));
    }
    public static void main(String[] args){
        var t=new NovaShareReviewGateTest();
        t.exactTextAndDestinationAreSingleUse();
        t.expiryRevocationAndForegroundLossFailClosed();
        t.replacementAndFreshSessionCannotReuseOldApproval();
        t.clipboardReviewBindsExactTextProtectionAndDestination();
        System.out.println("4 NovaShareReviewGate tests passed");
    }
}
