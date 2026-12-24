package uk.co.traynor.privategallery.core.brain;

import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.Test;

public class PrimaryMemoryDurableOutboxTest {
    private static int checks;
    private static void check(boolean result) {
        if (!result) throw new AssertionError("Memory durable outbox check " + (checks + 1));
        checks++;
    }
    /** Simulates an independent keyring surviving process death and ordinary app-file replay. */
    private static final class Keyring implements PrimaryMemoryDurableWitness.Keys {
        final Map<UUID,SecretKeySpec> keys = new HashMap<>();
        boolean failDelete;
        @Override public Set<UUID> markers() { return Set.copyOf(keys.keySet()); }
        @Override public void create(UUID marker) {
            byte[] seed = new byte[32]; new SecureRandom().nextBytes(seed);
            try { if (keys.putIfAbsent(marker,new SecretKeySpec(seed,"HmacSHA256"))!=null) throw new IllegalStateException(); }
            finally { Arrays.fill(seed,(byte)0); }
        }
        @Override public byte[] sign(UUID marker, byte[] data) throws Exception {
            Mac mac = Mac.getInstance("HmacSHA256"); mac.init(keys.get(marker)); return mac.doFinal(data);
        }
        @Override public void delete(UUID marker) {
            if (failDelete) throw new IllegalStateException();
            keys.remove(marker);
        }
    }
    private static final class Disk implements PrimaryMemoryDurableWitness.Disk {
        PrimaryMemoryDurableWitness.Record value;
        boolean failWrite;
        Runnable duringWrite = () -> {};
        @Override public PrimaryMemoryDurableWitness.Record read() { return value; }
        @Override public boolean write(PrimaryMemoryDurableWitness.Record record) {
            duringWrite.run();
            if (failWrite) return false;
            value = record; return true;
        }
    }
    private static final class Fixture {
        final Keyring keys = new Keyring();
        final Disk disk = new Disk();
        final AtomicBoolean live = new AtomicBoolean(true);
        final UUID owner = UUID.randomUUID(), consent = UUID.randomUUID(), stream = UUID.randomUUID();
        final PrimaryMemoryPolicy.Authority authority = authority();
        final PrimaryMemoryPolicy.State state = PrimaryMemoryPolicy.empty(owner);
        final SecretKeySpec key = new SecretKeySpec(new byte[32],"AES");
        PrimaryMemoryPolicy.Authority authority() {
            return new PrimaryMemoryPolicy.Authority(owner,PrimaryMemoryPolicy.Space.PRIMARY,1,UUID.randomUUID(),consent,true);
        }
        PrimaryMemoryDurableWitness open() { return new PrimaryMemoryDurableWitness(keys,disk,live::get); }
        PrimaryMemoryDurableOutbox outbox() { return new PrimaryMemoryDurableOutbox(open()); }
        PrimaryMemorySyncPolicy.Session reviewed(PrimaryMemoryPolicy.Authority who, long ack, long localRevision) {
            var cursor = new PrimaryMemorySyncPolicy.Cursor(stream,1,ack);
            var session = new PrimaryMemorySyncPolicy.Session(who,cursor);
            check(session.stage(who,state,localRevision,new PrimaryMemorySyncPolicy.Review(who,state,localRevision,cursor,true),key));
            return session;
        }
    }
    @Test public void currentIndependentMarkerRetiresReplayedAndMissingAppFilesAcrossFreshObjects() {
        Fixture f = new Fixture();
        var first = f.open();
        check(first.initialize(new byte[]{1},false)==null);
        var a = first.initialize(new byte[]{1},true);
        check(a!=null && a.revision()==1 && !a.retired());
        check(f.open().read().exact(a));
        var b = f.open().replace(a,new byte[]{2},true);
        check(b!=null && b.revision()==2 && f.keys.markers().equals(Set.of(b.marker())));
        check(f.open().replace(a,new byte[]{3},true)==null);
        f.disk.value=a;
        check(f.open().read()==null && f.open().initialize(new byte[]{3},true)==null);
        f.disk.value=null;
        check(f.open().read()==null && f.open().initialize(new byte[]{3},true)==null);
        f.disk.value=b;
        var altered = new PrimaryMemoryDurableWitness.Record(b.marker(),b.revision(),b.retired(),new byte[]{3},b.proof());
        f.disk.value=altered;
        check(f.open().read()==null);
        f.disk.value=b;
        var terminal = f.open().retire(b,new byte[]{4},true);
        check(terminal!=null && terminal.retired());
        check(f.open().replace(terminal,new byte[]{5},true)==null);
        f.disk.value=b;
        check(f.open().read()==null);
        f.disk.value=terminal;
        f.live.set(false);
        check(f.open().read()==null);
        f.live.set(true);
        check(f.open().read().exact(terminal));
    }
    @Test public void crashWindowsQuarantineInsteadOfRevivingAnOlderApproval() {
        Fixture f = new Fixture();
        var a = f.open().initialize(new byte[]{1},true);
        f.disk.failWrite=true;
        check(f.open().replace(a,new byte[]{2},true)==null);
        check(f.keys.markers().size()==2);
        f.disk.failWrite=false;
        check(f.open().read()==null && f.open().initialize(new byte[]{9},true)==null);
        Fixture second = new Fixture();
        var b = second.open().initialize(new byte[]{1},true);
        second.keys.failDelete=true;
        check(second.open().replace(b,new byte[]{2},true)==null);
        check(second.keys.markers().size()==2 && second.open().read()==null);
        second.disk.value=b;
        check(second.open().read()==null);
        Fixture firstWrite = new Fixture();
        firstWrite.disk.failWrite=true;
        check(firstWrite.open().initialize(new byte[]{1},true)==null);
        firstWrite.disk.failWrite=false;
        check(firstWrite.keys.markers().size()==1 && firstWrite.open().initialize(new byte[]{2},true)==null);
        Fixture lost = new Fixture();
        var start = lost.open().initialize(new byte[]{1},true);
        lost.disk.duringWrite = () -> lost.live.set(false);
        check(lost.open().retire(start,new byte[]{2},true)==null);
        lost.live.set(true);
        check(lost.open().read()==null);
    }
    @Test public void explicitPendingRetryReceiptAndTerminalMetadataSurviveReopen() {
        Fixture f = new Fixture();
        var reviewed=f.reviewed(f.authority,0,2);
        var sealed=reviewed.retry(f.authority,2);
        var outbox=f.outbox();
        check(!outbox.stage(f.authority,reviewed,2,false));
        check(outbox.stage(f.authority,reviewed,2,true));
        var pendingDisk=f.disk.value;
        check(outbox.stage(f.authority,reviewed,2,true));
        check(f.disk.value.exact(pendingDisk));
        var newSession=f.authority();
        check(f.outbox().pending(newSession,2,false)==null);
        check(f.outbox().pending(newSession,3,true)==null);
        check(f.outbox().pending(newSession,2,true).equals(sealed));
        var wrong=new PrimaryMemoryPolicy.Authority(f.owner,PrimaryMemoryPolicy.Space.HIDDEN,1,UUID.randomUUID(),f.consent,true);
        check(f.outbox().pending(wrong,2,true)==null);
        check(!f.outbox().acknowledge(newSession,2,new PrimaryMemorySyncPolicy.Receipt(sealed.cursor(),"wrong","active"),true));
        check(!f.outbox().acknowledge(newSession,2,new PrimaryMemorySyncPolicy.Receipt(sealed.cursor(),sealed.digest(),"revoked"),true));
        check(f.outbox().acknowledge(newSession,2,new PrimaryMemorySyncPolicy.Receipt(sealed.cursor(),sealed.digest(),"active"),true));
        var ackDisk=f.disk.value;
        check(f.outbox().pending(newSession,2,true)==null);
        check(!new String(ackDisk.payload(),java.nio.charset.StandardCharsets.ISO_8859_1).contains(sealed.envelope()));
        f.disk.value=pendingDisk;
        check(f.outbox().pending(newSession,2,true)==null);
        f.disk.value=ackDisk;
        var next=f.reviewed(newSession,1,3);
        check(f.outbox().stage(newSession,next,3,true));
        var secondPending=f.disk.value;
        check(f.outbox().revoke(newSession,true));
        var revoked=f.disk.value;
        var finalSession=f.authority();
        check(f.outbox().revocationCandidate(finalSession,false)==null);
        check(f.outbox().revocationCandidate(finalSession,true).equals(f.stream));
        check(f.outbox().pending(finalSession,3,true)==null);
        check(!f.outbox().stage(newSession,next,3,true));
        check(!new String(revoked.payload(),java.nio.charset.StandardCharsets.ISO_8859_1).contains(next.retry(newSession,3).envelope()));
        f.disk.value=secondPending;
        check(f.outbox().pending(finalSession,3,true)==null);
    }
    @Test public void exactRouteBindingSurvivesReopenAcknowledgementAndRevocation() {
        Fixture f = new Fixture();
        String origin = "https://synthetic.invalid", bearer = "fixture-".repeat(7);
        String binding = PrimaryMemoryRouteBinding.digest(f.stream, origin, bearer);
        check(binding != null && binding.length() == 64);
        check(PrimaryMemoryRouteBinding.matches(f.stream, origin, bearer, binding));
        check(!PrimaryMemoryRouteBinding.matches(f.stream, origin, bearer + "changed", binding));
        check(!PrimaryMemoryRouteBinding.matches(f.stream, "https://other.invalid", bearer, binding));
        check(!PrimaryMemoryRouteBinding.matches(UUID.randomUUID(), origin, bearer, binding));
        check(!PrimaryMemoryRouteBinding.matches(f.stream, origin, bearer, null));
        var reviewed = f.reviewed(f.authority,0,2);
        var sealed = reviewed.retry(f.authority,2);
        check(!f.outbox().stage(f.authority,reviewed,2,true,"invalid"));
        check(f.outbox().stage(f.authority,reviewed,2,true,binding));
        var first = f.disk.value;
        String stored = new String(first.payload(),java.nio.charset.StandardCharsets.ISO_8859_1);
        check(!stored.contains(origin) && !stored.contains(bearer));
        check(f.outbox().reviewContext(true).routeBinding().equals(binding));
        check(!f.outbox().stage(f.authority,reviewed,2,true,null));
        check(!f.outbox().stage(f.authority,reviewed,2,true,PrimaryMemoryRouteBinding.digest(f.stream,origin,bearer+"changed")));
        check(f.disk.value.exact(first));
        var next = f.authority();
        check(f.outbox().acknowledge(next,2,new PrimaryMemorySyncPolicy.Receipt(sealed.cursor(),sealed.digest(),"active"),true));
        check(f.outbox().reviewContext(true).routeBinding().equals(binding));
        check(f.outbox().revoke(next,true));
        check(f.outbox().reviewContext(true).routeBinding().equals(binding));
        check(f.outbox().revocationCandidate(next,true).equals(f.stream));
        f.disk.value = first;
        check(f.outbox().reviewContext(true) == null);
    }
    @Test public void legacyUnboundOutboxCannotAcquireNewRouteIdentity() {
        Fixture f = new Fixture();
        var session = f.reviewed(f.authority,0,2);
        check(f.outbox().stage(f.authority,session,2,true));
        byte[] modern = f.disk.value.payload();
        // v1 pre-route format has the same fields but no trailing null route field.
        byte[] legacy = Arrays.copyOf(modern,modern.length-4);
        java.nio.ByteBuffer.wrap(legacy).putInt(1);
        f.keys.keys.clear(); f.disk.value = null;
        check(f.open().initialize(legacy,true) != null);
        var context = f.outbox().reviewContext(true);
        check(context != null && context.routeBinding() == null);
        String binding = PrimaryMemoryRouteBinding.digest(f.stream,"https://synthetic.invalid","x".repeat(40));
        check(!f.outbox().stage(f.authority,session,2,true,binding));
        check(f.outbox().revoke(f.authority,true));
        check(f.outbox().reviewContext(true).routeBinding() == null);
        Arrays.fill(modern,(byte)0); Arrays.fill(legacy,(byte)0);
    }
    public static void main(String[] args) {
        var test = new PrimaryMemoryDurableOutboxTest();
        test.currentIndependentMarkerRetiresReplayedAndMissingAppFilesAcrossFreshObjects();
        test.crashWindowsQuarantineInsteadOfRevivingAnOlderApproval();
        test.explicitPendingRetryReceiptAndTerminalMetadataSurviveReopen();
        test.exactRouteBindingSurvivesReopenAcknowledgementAndRevocation();
        test.legacyUnboundOutboxCannotAcquireNewRouteIdentity();
        System.out.println(checks+" durable memory outbox checks passed");
    }
}
