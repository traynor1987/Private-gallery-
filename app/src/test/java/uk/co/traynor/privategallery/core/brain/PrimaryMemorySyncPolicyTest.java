package uk.co.traynor.privategallery.core.brain;

import java.util.UUID;
import java.util.Base64;
import javax.crypto.spec.SecretKeySpec;
import org.junit.Test;
import static uk.co.traynor.privategallery.core.brain.PrimaryMemorySyncPolicy.*;
import static uk.co.traynor.privategallery.core.brain.PrimaryMemoryPolicy.*;

public class PrimaryMemorySyncPolicyTest {
    private static int count;
    private static void check(boolean value) {
        if (!value) throw new AssertionError("Memory sync check " + (count+1));
        count++;
    }
    private static final class Fixture {
        final UUID owner=UUID.randomUUID(), consent=UUID.randomUUID(), session=UUID.randomUUID(), id=UUID.randomUUID();
        final Authority a = new Authority(owner,Space.PRIMARY,1,session,consent,true);
        final Cursor cursor = new Cursor(UUID.randomUUID(),1,0);
        final SecretKeySpec key = new SecretKeySpec(new byte[32],"AES");
        final Entry entry = new Entry(owner,Space.PRIMARY,1,id,1,Kind.OWNER_TASK,Operation.UPSERT,"SYNTHETIC fixture marker");
        final State state = apply(empty(owner),a,entry,new PrimaryMemoryPolicy.Review(a,entry,true)).state();
        PrimaryMemorySyncPolicy.Review review() { return new PrimaryMemorySyncPolicy.Review(a,state,2,cursor,true); }
    }
    @Test public void explicitReviewOwnsTheExactSingleRetryAndReceipt() {
        Fixture f = new Fixture();
        Session s = new Session(f.a,f.cursor);
        check(!s.stage(f.a,f.state,2,null,f.key));
        check(!s.stage(f.a,f.state,3,f.review(),f.key));
        check(!s.stage(f.a,empty(f.owner),2,f.review(),f.key));
        check(!s.stage(f.a,f.state,2,new PrimaryMemorySyncPolicy.Review(f.a,f.state,2,f.cursor,false),f.key));
        check(s.stage(f.a,f.state,2,f.review(),f.key));
        Sealed p=s.retry(f.a,2);
        check(p != null && p.cursor().revision()==1);
        check(p == s.retry(f.a,2));
        check(s.retry(f.a,3)==null);
        check(!s.stage(f.a,f.state,2,f.review(),f.key));
        check(!s.acknowledge(f.a,2,new Receipt(p.cursor(),"wrong","active")));
        check(!s.acknowledge(f.a,2,new Receipt(p.cursor(),p.digest(),"revoked")));
        check(!s.acknowledge(f.a,2,new Receipt(new Cursor(UUID.randomUUID(),1,1),p.digest(),"active")));
        check(!s.acknowledge(f.a,3,new Receipt(p.cursor(),p.digest(),"active")));
        check(s.acknowledge(f.a,2,new Receipt(p.cursor(),p.digest(),"active")));
        check(s.cursor(f.a).equals(p.cursor()));
        check(s.retry(f.a,2)==null);
        check(!s.acknowledge(f.a,2,new Receipt(p.cursor(),p.digest(),"active")));
        check(!s.stage(f.a,f.state,2,f.review(),f.key));
    }
    @Test public void encryptedEnvelopeBindsCursorAndOwnerWithoutPlaintextOrAutomaticRestore() {
        Fixture f = new Fixture();
        Session s = new Session(f.a,f.cursor);
        check(s.stage(f.a,f.state,2,f.review(),f.key));
        Sealed p=s.retry(f.a,2);
        Receipt receipt=new Receipt(p.cursor(),p.digest(),"active");
        check(!new String(Base64.getDecoder().decode(p.envelope()),java.nio.charset.StandardCharsets.ISO_8859_1)
                .contains(f.entry.value()));
        check(!p.toString().contains(p.envelope()));
        check(p.digest().matches("[0-9a-f]{64}"));
        check(decodeSynthetic(p,receipt,f.a,false,f.key)==null);
        check(decodeSynthetic(p,new Receipt(p.cursor(),p.digest(),"reset"),f.a,true,f.key)==null);
        check(decodeSynthetic(p,receipt,Authority.disabled(f.owner,1),true,f.key)==null);
        check(decodeSynthetic(p,receipt,new Authority(f.owner,Space.HIDDEN,1,f.session,f.consent,true),true,f.key)==null);
        check(decodeSynthetic(p,receipt,new Authority(UUID.randomUUID(),Space.PRIMARY,1,f.session,f.consent,true),true,f.key)==null);
        check(decodeSynthetic(p,receipt,f.a,true,new SecretKeySpec(new byte[16],"AES"))==null);
        Cursor wrong=new Cursor(UUID.randomUUID(),1,1);
        check(decodeSynthetic(new Sealed(wrong,p.envelope(),p.digest()),new Receipt(wrong,p.digest(),"active"),f.a,true,f.key)==null);
        byte[] bytes=Base64.getDecoder().decode(p.envelope()); bytes[bytes.length-1]^=1;
        check(decodeSynthetic(new Sealed(p.cursor(),Base64.getEncoder().encodeToString(bytes),p.digest()),receipt,f.a,true,f.key)==null);
        check(visibleEntry(decodeSynthetic(p,receipt,f.a,true,f.key),f.a,f.id).equals(f.entry));
        Session another=new Session(f.a,f.cursor);
        check(another.stage(f.a,f.state,2,f.review(),f.key));
        check(!another.retry(f.a,2).envelope().equals(p.envelope())); // fresh provider nonce
    }
    @Test public void retirementRejectsLateReceiptsAndOldAuthority() {
        Fixture f = new Fixture();
        Session s=new Session(f.a,f.cursor);
        check(s.stage(f.a,f.state,2,f.review(),f.key));
        Sealed p=s.retry(f.a,2);
        Authority retired=new Authority(f.owner,Space.PRIMARY,1,UUID.randomUUID(),f.consent,true);
        check(s.retry(retired,2)==null);
        check(!s.acknowledge(retired,2,new Receipt(p.cursor(),p.digest(),"active")));
        s.retire();
        check(s.retry(f.a,2)==null);
        check(s.cursor(f.a)==null);
        check(!s.acknowledge(f.a,2,new Receipt(p.cursor(),p.digest(),"active")));
        check(!s.stage(f.a,f.state,2,f.review(),f.key));
    }
    public static void main(String[] args) {
        if (args.length==1 && "--wire-fixture".equals(args[0])) {
            Fixture f=new Fixture(); Session s=new Session(f.a,f.cursor);
            check(s.stage(f.a,f.state,2,f.review(),f.key));
            Sealed p=s.retry(f.a,2);
            System.out.printf("{\"op\":\"put\",\"stream\":\"%s\",\"generation\":%d,\"revision\":%d,\"sealed\":\"%s\"}%n",
                    p.cursor().stream(),p.cursor().generation(),p.cursor().revision(),p.envelope());
            return;
        }
        PrimaryMemorySyncPolicyTest t=new PrimaryMemorySyncPolicyTest();
        t.explicitReviewOwnsTheExactSingleRetryAndReceipt();
        t.encryptedEnvelopeBindsCursorAndOwnerWithoutPlaintextOrAutomaticRestore();
        t.retirementRejectsLateReceiptsAndOldAuthority();
        System.out.println(count+" memory sync policy assertions passed");
    }
}
