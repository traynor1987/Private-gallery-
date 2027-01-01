package uk.co.traynor.privategallery.core.photointelligence;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/** Immutable CPU-qualified candidate pins; no file path, external storage or downloader.
 * Host must supply packaged assets, independently verify license/config and native
 * Android acceptance, then pass exactly these checked bytes to its runtime.
 */
public final class PhotoModelAssets {
    public static final String SEMANTIC_ASSET="photointelligence/semantic-uint8.onnx";
    public static final int SEMANTIC_BYTES=24775439;
    public static final String SEMANTIC_SHA="6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9";
    public static final String SENSITIVE_ASSET="photointelligence/sensitive.onnx";
    public static final int SENSITIVE_BYTES=6637319;
    public static final String SENSITIVE_SHA="8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507";
    public static final String TOKENIZER_ASSET="photointelligence/tokenizer.json";
    public static final int TOKENIZER_LIMIT=5_000_000;
    public static final String TOKENIZER_SHA="6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35";
    private PhotoModelAssets() {}
    /** Returns owned bytes; never reopens a path after validation. Always closes stream. */
    static byte[] readVerified(InputStream in,int limit,int exactSize,String sha) {
        if(in==null)throw new PhotoModelUnavailable(PhotoModelUnavailable.Reason.MISSING);
        byte[] data=null;
        try(InputStream stream=in) {
            if(limit<1 || limit>100_000_000 || exactSize==0 || exactSize< -1 ||
               exactSize>limit || sha==null || !sha.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Invalid model pin");
            data=stream.readNBytes((exactSize>0?exactSize:limit)+1);
            if(data.length==0 || data.length>limit || (exactSize>0 && data.length!=exactSize))
                throw new PhotoModelUnavailable(PhotoModelUnavailable.Reason.INTEGRITY);
            byte[] actual=MessageDigest.getInstance("SHA-256").digest(data);
            if(!MessageDigest.isEqual(actual,HexFormat.of().parseHex(sha)))
                throw new PhotoModelUnavailable(PhotoModelUnavailable.Reason.INTEGRITY);
            byte[] result=data;data=null;return result;
        } catch(IOException e){
            throw new PhotoModelUnavailable(PhotoModelUnavailable.Reason.UNREADABLE);
        } catch(NoSuchAlgorithmException e){
            throw new PhotoModelUnavailable(PhotoModelUnavailable.Reason.RUNTIME);
        } finally {if(data!=null)Arrays.fill(data,(byte)0);}
    }
    public static byte[] semantic(InputStream in){return readVerified(in,SEMANTIC_BYTES,SEMANTIC_BYTES,SEMANTIC_SHA);}
    public static byte[] sensitive(InputStream in){return readVerified(in,SENSITIVE_BYTES,SENSITIVE_BYTES,SENSITIVE_SHA);}
    public static byte[] tokenizer(InputStream in){return readVerified(in,TOKENIZER_LIMIT,-1,TOKENIZER_SHA);}
}
