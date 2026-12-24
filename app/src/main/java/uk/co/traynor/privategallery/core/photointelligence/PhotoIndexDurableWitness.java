package uk.co.traynor.privategallery.core.photointelligence;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Independent rotating key marker for the actual encrypted photo catalogue.
 * Rejects ordinary application-file rollback only while the external keyring
 * survives. Does not prove hardware or whole-device rollback resistance.
 * A staged key is intentionally retained on ambiguity: never auto-repair.
 */
final class PhotoIndexDurableWitness {
    interface Keys {
        Set<UUID> markers() throws Exception;
        void create(UUID marker) throws Exception;
        byte[] sign(UUID marker,byte[] transcript) throws Exception;
        void delete(UUID marker) throws Exception;
    }
    private static final int MAGIC=0x4e504457, HEADER=Integer.BYTES+16+32;
    private static final int MAX_PAYLOAD=600*1024;
    private static final byte[] DOMAIN="NovaOS:F03:catalogue-witness:v1".getBytes(StandardCharsets.US_ASCII);
    private final Keys keys;
    private final boolean explicitEnrollment;
    private UUID observed;
    private boolean hasObservation;
    PhotoIndexDurableWitness(Keys keys,boolean explicitEnrollment){
        this.keys=java.util.Objects.requireNonNull(keys);this.explicitEnrollment=explicitEnrollment;
    }
    private static void require(boolean ok){if(!ok)throw new SecurityException("Index freshness unavailable");}
    private static void wipe(byte[] bytes){if(bytes!=null)Arrays.fill(bytes,(byte)0);}
    private static Set<UUID> scope(UUID marker){return marker==null?Set.of():Set.of(marker);}
    void observeAbsent()throws Exception{
        hasObservation=false;
        require(explicitEnrollment&&keys.markers().isEmpty());
        observed=null;hasObservation=true;
    }
    byte[] open(byte[] encoded)throws Exception{
        hasObservation=false;
        UUID marker=marker(encoded);
        require(keys.markers().equals(scope(marker)));
        byte[] payload=verify(encoded,marker);
        try {
            require(keys.markers().equals(scope(marker)));
            observed=marker;hasObservation=true;
            return payload;
        }catch(Exception failure){wipe(payload);throw failure;}
    }
    private static UUID marker(byte[] encoded){
        require(encoded!=null&&encoded.length>=HEADER&&encoded.length<=HEADER+MAX_PAYLOAD);
        ByteBuffer in=ByteBuffer.wrap(encoded);
        require(in.getInt()==MAGIC);
        return new UUID(in.getLong(),in.getLong());
    }
    private byte[] verify(byte[] encoded,UUID marker)throws Exception{
        require(marker.equals(marker(encoded)));
        byte[] payload=Arrays.copyOfRange(encoded,HEADER,encoded.length);
        byte[] proof=Arrays.copyOfRange(encoded,HEADER-32,HEADER), actual=null;
        try{
            actual=sign(marker,payload);
            require(MessageDigest.isEqual(proof,actual));
            return payload;
        }catch(Exception failure){wipe(payload);throw failure;}
        finally{wipe(proof);wipe(actual);}
    }
    private byte[] sign(UUID marker,byte[] payload)throws Exception{
        byte[] transcript=ByteBuffer.allocate(DOMAIN.length+16+4+payload.length)
            .put(DOMAIN).putLong(marker.getMostSignificantBits()).putLong(marker.getLeastSignificantBits())
            .putInt(payload.length).put(payload).array();
        try{
            byte[] signed=keys.sign(marker,transcript);
            require(signed!=null&&signed.length==32);
            return signed;
        }finally{wipe(transcript);}
    }
    static final class Prepared implements AutoCloseable {
        private final UUID before,after;
        private final byte[] envelope;
        private Prepared(UUID before,UUID after,byte[] envelope){this.before=before;this.after=after;this.envelope=envelope;}
        byte[] envelope(){return envelope;}
        Set<UUID> staged(){return before==null?Set.of(after):Set.of(before,after);}
        public void close(){wipe(envelope);}
    }
    Prepared prepare(byte[] payload,BooleanSupplier live)throws Exception{
        require(payload!=null&&payload.length<=MAX_PAYLOAD&&hasObservation&&live.getAsBoolean());
        UUID before=observed;hasObservation=false;
        require(keys.markers().equals(scope(before))&&live.getAsBoolean());
        UUID after=UUID.randomUUID();require(!after.equals(before));
        keys.create(after);
        // Do not delete a staged marker on failure. It makes ambiguity detectable.
        Set<UUID> staged=before==null?Set.of(after):Set.of(before,after);
        require(keys.markers().equals(staged)&&live.getAsBoolean());
        byte[] proof=sign(after,payload);
        try{
            byte[] envelope=ByteBuffer.allocate(HEADER+payload.length).putInt(MAGIC)
                .putLong(after.getMostSignificantBits()).putLong(after.getLeastSignificantBits())
                .put(proof).put(payload).array();
            return new Prepared(before,after,envelope);
        }finally{wipe(proof);}
    }
    void finish(Prepared prepared,byte[] readback,BooleanSupplier live)throws Exception{
        require(live.getAsBoolean()&&MessageDigest.isEqual(prepared.envelope,readback));
        byte[] payload=verify(readback,prepared.after);
        wipe(payload);
        require(keys.markers().equals(prepared.staged())&&live.getAsBoolean());
        if(prepared.before!=null)keys.delete(prepared.before);
        require(keys.markers().equals(scope(prepared.after))&&live.getAsBoolean());
        observed=prepared.after;hasObservation=true;
    }
}
