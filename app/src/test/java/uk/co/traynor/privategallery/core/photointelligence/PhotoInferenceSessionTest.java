package uk.co.traynor.privategallery.core.photointelligence;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
public final class PhotoInferenceSessionTest {
  static int count;
  static void expect(boolean v) {if (!v) throw new AssertionError(); count++;}
  static void fails(Runnable r) { try { r.run(); } catch (IllegalStateException|IllegalArgumentException e) {count++;return;} throw new AssertionError("accepted invalid state"); }
  static final class Engine implements PhotoInferenceSession.Engine {
    int calls; boolean closed; Runnable during=()->{};
    float[] sensitiveInput, semanticInput, logits={2,1}, image=new float[512], text=new float[512];
    public float[] sensitive(float[] tensor){calls++;sensitiveInput=tensor;return logits;}
    public PhotoInferenceSession.Embeddings semantic(float[] tensor,String query){calls++;semanticInput=tensor;image[0]=1;text[0]=1;during.run();return new PhotoInferenceSession.Embeddings(image,text);}
    public void close(){closed=true;}
  }
  public static void main(String[] args){
    AtomicBoolean hidden=new AtomicBoolean(true), primary=new AtomicBoolean(true);
    Engine e=new Engine();
    var s=new PhotoInferenceSession(hidden::get,primary::get,e);
    int[] sem=new int[224*224], sens=new int[384*384];
    Arrays.fill(sem,0xff000000);Arrays.fill(sens,0xff000000);
    var result=s.evaluate(PhotoReviewPolicy.Source.DEVICE,sem,sens,"a photo of a person");
    expect(result.sensitiveScore()>.7 && result.semanticScore()==1);
    expect(e.calls==2 && e.logits[0]==0 && e.image[0]==0 && e.text[0]==0);
    expect(e.sensitiveInput[0]==0 && e.semanticInput[0]==0);
    expect(sem[0]==0xff000000 && sens[0]==0xff000000); // caller owns/wipes pixel arrays
    fails(()->s.evaluate(PhotoReviewPolicy.Source.DEVICE,new int[1],sens,"person"));
    fails(()->s.evaluate(PhotoReviewPolicy.Source.DEVICE,sem,sens," "));
    expect(e.calls==2);
    primary.set(false);
    fails(()->s.evaluate(PhotoReviewPolicy.Source.PRIMARY,sem,sens,"person"));
    expect(e.calls==2);
    primary.set(true);e.during=()->hidden.set(false);
    fails(()->s.evaluate(PhotoReviewPolicy.Source.DEVICE,sem,sens,"person"));
    expect(e.closed && e.semanticInput[0]==0 && e.image[0]==0);
    hidden.set(true);
    fails(()->s.evaluate(PhotoReviewPolicy.Source.DEVICE,sem,sens,"person"));
    s.close();
    System.out.println(count+" assertions passed");
  }
}
