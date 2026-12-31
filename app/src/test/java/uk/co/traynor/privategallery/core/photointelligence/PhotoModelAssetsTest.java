package uk.co.traynor.privategallery.core.photointelligence;
import java.io.*;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
public final class PhotoModelAssetsTest {
  static int passed;
  static void check(boolean b){if(!b)throw new AssertionError();passed++;}
  static void rejects(Runnable r){try{r.run();}catch(IllegalArgumentException|IllegalStateException expected){passed++;return;}throw new AssertionError("Accepted invalid asset");}
  static void reason(PhotoModelUnavailable.Reason expected,Runnable operation){
    try{operation.run();}catch(PhotoModelUnavailable failure){
      check(failure.reason()==expected);
      check(failure.getCause()==null&&failure.getMessage().endsWith("Originals unchanged."));
      return;
    }
    throw new AssertionError("Expected typed model failure");
  }
  public static void main(String[] a)throws Exception{
    check(PhotoModelAssets.SEMANTIC_BYTES==24775439);
    check(PhotoModelAssets.SEMANTIC_SHA.equals("6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9"));
    check(PhotoModelAssets.SENSITIVE_BYTES==6637319);
    check(PhotoModelAssets.SENSITIVE_SHA.equals("8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507"));
    byte[] data={1,2,3};
    String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    check(Arrays.equals(PhotoModelAssets.readVerified(new ByteArrayInputStream(data),3,3,hash),data));
    check(Arrays.equals(PhotoModelAssets.readVerified(new ByteArrayInputStream(data),4,-1,hash),data));
    rejects(()->PhotoModelAssets.readVerified(new ByteArrayInputStream(data),2,-1,hash));
    rejects(()->PhotoModelAssets.readVerified(new ByteArrayInputStream(data),4,4,hash));
    rejects(()->PhotoModelAssets.readVerified(new ByteArrayInputStream(new byte[]{1,2,4}),3,3,hash));
    rejects(()->PhotoModelAssets.readVerified(new ByteArrayInputStream(data),3,3,"invalid"));
    rejects(()->PhotoModelAssets.readVerified(new ByteArrayInputStream(new byte[0]),3,-1,hash));
    rejects(()->PhotoModelAssets.readVerified(new InputStream(){public int read()throws IOException{throw new IOException("fixture");}},3,3,hash));
    reason(PhotoModelUnavailable.Reason.MISSING,()->PhotoModelAssets.readVerified(null,3,3,hash));
    reason(PhotoModelUnavailable.Reason.INTEGRITY,()->PhotoModelAssets.readVerified(new ByteArrayInputStream(data),4,4,hash));
    reason(PhotoModelUnavailable.Reason.INTEGRITY,()->PhotoModelAssets.readVerified(new ByteArrayInputStream(new byte[]{1,2,4}),3,3,hash));
    reason(PhotoModelUnavailable.Reason.UNREADABLE,()->PhotoModelAssets.readVerified(new InputStream(){
      public int read()throws IOException{throw new IOException("/private/owner/fixture");}
    },3,3,hash));
    System.out.println(passed+" assertions passed");
  }
}
