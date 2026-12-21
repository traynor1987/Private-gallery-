package uk.co.traynor.privategallery.core.photointelligence;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.BooleanSupplier;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

/**
 * Candidate independent keyring for ordinary-app-file replay. Product
 * enrollment remains hard-gated on exact independent qualification.
 * No StrongBox/whole-system rollback claims, automatic enrollment or migration.
 */
final class AndroidPhotoIndexDurableKeys implements PhotoIndexDurableWitness.Keys {
    private static final String PREFIX="nova_f03_index_witness_v1_";
    private final String prefix;
    private final BooleanSupplier current;
    AndroidPhotoIndexDurableKeys(PhotoIndexRecordCipher.Space space,String protectedScope,BooleanSupplier current)throws Exception{
        java.util.Objects.requireNonNull(space);java.util.Objects.requireNonNull(protectedScope);
        if(protectedScope.isBlank())throw new SecurityException("Missing index witness scope");
        byte[] digest=MessageDigest.getInstance("SHA-256").digest((space.name()+":"+protectedScope).getBytes(StandardCharsets.UTF_8));
        StringBuilder hex=new StringBuilder(64);for(byte b:digest)hex.append(String.format(Locale.ROOT,"%02x",b&0xff));
        prefix=PREFIX+hex+"_";
        this.current=Objects.requireNonNull(current);check();
    }
    private void check(){if(!current.getAsBoolean())throw new SecurityException("Retired index witness");}
    private KeyStore open()throws Exception{check();KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);return keys;}
    private String alias(UUID marker){return prefix+marker.toString();}
    @Override public Set<UUID> markers()throws Exception{
        Set<UUID> ids=new HashSet<>();
        Enumeration<String> names=open().aliases();
        while(names.hasMoreElements()){
            String name=names.nextElement();if(!name.startsWith(prefix))continue;
            String raw=name.substring(prefix.length());UUID id=UUID.fromString(raw);
            if(!id.toString().equals(raw)||!ids.add(id))throw new SecurityException("Index witness namespace corrupt");
        }
        check();return ids;
    }
    @Override public void create(UUID marker)throws Exception{
        String name=alias(marker);
        if(open().containsAlias(name))throw new SecurityException("Index marker exists");
        check();
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(name,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
            .setDigests(KeyProperties.DIGEST_SHA256).setKeySize(256).build());
        generator.generateKey();check();
    }
    @Override public byte[] sign(UUID marker,byte[] transcript)throws Exception{
        java.security.Key key=open().getKey(alias(marker),null);
        if(!(key instanceof SecretKey))throw new SecurityException("Missing witness key");
        check();Mac mac=Mac.getInstance("HmacSHA256");mac.init(key);
        byte[] proof=mac.doFinal(transcript);
        try{check();return proof;}catch(RuntimeException e){Arrays.fill(proof,(byte)0);throw e;}
    }
    @Override public void delete(UUID marker)throws Exception{
        KeyStore keys=open();check();keys.deleteEntry(alias(marker));check();
    }
}
