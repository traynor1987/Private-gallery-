package uk.co.traynor.privategallery.core.permissions;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import uk.co.traynor.privategallery.core.hidden.HiddenRecordStore;

/**
 * Local owner-scoped, encrypted DENY-only durable catalogue. No read/allow ticket,
 * network, reset-to-Ask or automatic migration. Unknown is always restrictive,
 * including a missing/rolled-back catalogue or an absent scope. This intentional
 * asymmetry prevents rollback from opening authority. Absolute rollback detection
 * and a trusted profile/account resolver remain outstanding.
 */
public final class CapabilityDenialStore {
    public enum Status { RECORDED_DENY, UNAVAILABLE_DENY }
    public interface LeaseFactory { Lease acquire() throws Exception; }
    public interface Commit { void run() throws Exception; }
    public interface Lease extends AutoCloseable {
        /** Caller-owned 32-byte copy, wiped by this store. */
        byte[] key();
        boolean current();
        void commit(Commit action) throws Exception;
        @Override void close();
    }
    public record Identity(LocalCapabilityPolicy.Space space, String profileId,
                           LocalCapabilityPolicy.Scope scope) {
        public Identity {
            // Reuse the restrictive envelope's exact identity and eligibility validation.
            new CapabilityRestrictionEnvelope.Binding(space, profileId, scope, 1, 1);
        }
        @Override public String toString() { return "CapabilityDenialIdentity(redacted)"; }
    }

    private static final int MAX_ENTRIES=128, DIGEST_BYTES=32, HEADER_SIZE=7;
    private static final int MAX_BYTES=HEADER_SIZE+MAX_ENTRIES*DIGEST_BYTES;
    private static final byte[] MAGIC={'N','C','D','1'};
    private static final String RECORD="00000000-0000-4000-8000-000000010703";
    private static final String KIND="metadata";
    // One bounded process-wide monitor for short catalogue transactions (crypto/fsync outside auth gates).
    private static final Object LOCK=new Object();
    private final LocalCapabilityPolicy.Space space;
    private final LeaseFactory leases;
    private final HiddenRecordStore records;

    public CapabilityDenialStore(File ownerRoot, LocalCapabilityPolicy.Space space, LeaseFactory leases) {
        this.space=Objects.requireNonNull(space);
        this.leases=Objects.requireNonNull(leases);
        try {
            File parent=Objects.requireNonNull(ownerRoot).getCanonicalFile();
            String directory=space==LocalCapabilityPolicy.Space.PRIMARY?
                "novaos107-capability-denials-primary":"novaos107-capability-denials-hidden";
            File isolated=new File(parent,directory);
            if (!isolated.getCanonicalFile().equals(isolated.getAbsoluteFile()))
                throw new IllegalArgumentException("Unexpected restriction directory");
            records=new HiddenRecordStore(isolated);
        } catch(IOException failure){throw new IllegalArgumentException("Restriction storage unavailable");}
    }

    private static void requireLive(Lease lease, BooleanSupplier current) {
        if (!lease.current() || current==null || !current.getAsBoolean())
            throw new SecurityException("Restriction authority retired");
    }
    private static byte[] mac(byte[] key, byte[] message) throws Exception {
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key,"HmacSHA256"));
        return mac.doFinal(message);
    }
    private static byte[] domain(byte[] root, String purpose, LocalCapabilityPolicy.Space space) throws Exception {
        if(root==null || root.length!=32)throw new SecurityException("Invalid restriction key");
        return mac(root,("novaos107:c03:denial:v1:"+purpose+":"+space.name()).getBytes(StandardCharsets.US_ASCII));
    }
    private static String digest(byte[] key, Identity id) throws Exception {
        // Opaque identifiers have a strict ASCII alphabet excluding the delimiter.
        String parts=id.space().name()+":"+id.profileId()+":"+id.scope().applicationId()+":"+
            id.scope().accountId()+":"+id.scope().providerId()+":"+id.scope().capability().name();
        byte[] hash=mac(key,parts.getBytes(StandardCharsets.US_ASCII));
        try { return hex(hash); } finally { wipe(hash); }
    }
    private static String hex(byte[] bytes){
        char[] out=new char[bytes.length*2];String alphabet="0123456789abcdef";
        for(int i=0;i<bytes.length;i++){int value=bytes[i]&255;out[i*2]=alphabet.charAt(value>>>4);out[i*2+1]=alphabet.charAt(value&15);}
        return new String(out);
    }
    private static byte[] fromHex(String value){
        byte[] b=new byte[DIGEST_BYTES];
        for(int i=0;i<b.length;i++)b[i]=(byte)((Character.digit(value.charAt(i*2),16)<<4)|Character.digit(value.charAt(i*2+1),16));
        return b;
    }
    private TreeSet<String> read(byte[] key) throws Exception {
        File file=records.file(KIND,RECORD);
        TreeSet<String> values=new TreeSet<>();
        if(!file.exists()) return values; // Missing never becomes Ask; only allows recording a new Deny.
        if(!file.getCanonicalFile().equals(file.getAbsoluteFile()) || !file.isFile() ||
                file.length()<HEADER_SIZE+33L || file.length()>MAX_BYTES+33L)
            throw new IOException("Invalid denial catalogue");
        byte[] bytes=records.read(KIND,RECORD,key);
        try{
            if(bytes.length<HEADER_SIZE||bytes.length>MAX_BYTES)throw new IOException("Invalid denial catalogue");
            ByteBuffer b=ByteBuffer.wrap(bytes);
            for(byte value:MAGIC)if(b.get()!=value)throw new IOException("Invalid denial catalogue");
            if(b.get()!=1)throw new IOException("Invalid denial schema");
            int count=b.getShort()&65535;
            if(count>MAX_ENTRIES || b.remaining()!=count*DIGEST_BYTES)throw new IOException("Invalid denial count");
            String previous=null;
            for(int i=0;i<count;i++){
                byte[] row=new byte[DIGEST_BYTES];
                b.get(row);
                String value=hex(row);wipe(row);
                if(previous!=null && previous.compareTo(value)>=0)throw new IOException("Noncanonical denial catalogue");
                values.add(value);previous=value;
            }
            return values;
        }finally{wipe(bytes);}
    }
    private static byte[] encode(TreeSet<String> values) {
        ByteBuffer b=ByteBuffer.allocate(HEADER_SIZE+values.size()*DIGEST_BYTES);
        b.put(MAGIC).put((byte)1).putShort((short)values.size());
        for(String value:values){byte[] row=fromHex(value);b.put(row);wipe(row);}
        return b.array();
    }
    private static void wipe(byte[] b){if(b!=null)Arrays.fill(b,(byte)0);}

    /** This status can never be used as an allow decision, even after restart/rollback. */
    public Status status(Identity identity, BooleanSupplier current) {
        if(identity==null||identity.space()!=space)return Status.UNAVAILABLE_DENY;
        synchronized(LOCK){
            byte[] root=null,stateKey=null,scopeKey=null;
            try(Lease lease=Objects.requireNonNull(leases.acquire())){
                requireLive(lease,current);root=lease.key();
                stateKey=domain(root,"catalogue",space);scopeKey=domain(root,"scope",space);
                String hash=digest(scopeKey,identity);
                boolean recorded=read(stateKey).contains(hash);
                requireLive(lease,current);
                return recorded?Status.RECORDED_DENY:Status.UNAVAILABLE_DENY;
            }catch(Exception failure){return Status.UNAVAILABLE_DENY;}
            finally{wipe(root);wipe(stateKey);wipe(scopeKey);}
        }
    }
    /**
     * Record one reviewed Deny. The caller must supply an exact trusted identity and
     * a fresh affirmative review, and must serialize identity/session changes with
     * the same real commit gate. current must only inspect nonblocking local facts.
     * Failures throw; a sync failure after promotion means uncertain durability.
     */
    public Status recordDeny(Identity identity, boolean explicitDenyReview, BooleanSupplier current) {
        if(!explicitDenyReview||identity==null||identity.space()!=space)
            throw new SecurityException("Explicit exact-scope deny review required");
        synchronized(LOCK){
            byte[] root=null,stateKey=null,scopeKey=null,encoded=null;File stage=null;
            try(Lease lease=Objects.requireNonNull(leases.acquire())){
                requireLive(lease,current);root=lease.key();
                stateKey=domain(root,"catalogue",space);scopeKey=domain(root,"scope",space);
                String hash=digest(scopeKey,identity);
                TreeSet<String> values=read(stateKey);
                requireLive(lease,current);
                if(values.contains(hash)){records.syncPromotions();requireLive(lease,current);return Status.RECORDED_DENY;}
                if(values.size()>=MAX_ENTRIES)throw new IllegalStateException("Denial catalogue full");
                values.add(hash);
                encoded=encode(values);
                records.clearStaging();
                stage=records.stage(KIND,RECORD,encoded,stateKey);
                requireLive(lease,current);
                File prepared=stage;
                // Only atomic same-directory promotion is performed at the owner commit gate.
                lease.commit(()->{requireLive(lease,current);records.promote(prepared,KIND,RECORD);});
                records.syncPromotions();
                requireLive(lease,current);
                return Status.RECORDED_DENY;
            }catch(Exception failure){throw new IllegalStateException("Denial storage refused; reread before retry");}
            finally{wipe(root);wipe(stateKey);wipe(scopeKey);wipe(encoded);if(stage!=null)stage.delete();}
        }
    }
}
