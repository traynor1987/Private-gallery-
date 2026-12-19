package uk.co.traynor.privategallery.core.photointelligence;
public final class PhotoModelMathTest {
    private static int count;
    private static void near(double a,double b) {
        if (!Double.isFinite(a) || Math.abs(a-b)>1e-5) throw new AssertionError(a+" != "+b);
        count++;
    }
    private static void refuses(Runnable r) {
        try { r.run(); } catch (IllegalArgumentException expected) { count++; return; }
        throw new AssertionError("Invalid tensor accepted");
    }
    public static void main(String[] args) {
        near(PhotoModelMath.sensitiveProbability(new float[]{1000,1000}),.5);
        near(PhotoModelMath.sensitiveProbability(new float[]{1000,-1000}),1);
        near(PhotoModelMath.sensitiveProbability(new float[]{-1000,1000}),0);
        refuses(()->PhotoModelMath.sensitiveProbability(new float[]{Float.NaN,1}));
        refuses(()->PhotoModelMath.sensitiveProbability(new float[]{1}));
        near(PhotoModelMath.cosine(new float[]{1,0},new float[]{2,0}),1);
        near(PhotoModelMath.cosine(new float[]{1,0},new float[]{-2,0}),-1);
        near(PhotoModelMath.cosine(new float[]{1,0},new float[]{0,2}),0);
        refuses(()->PhotoModelMath.cosine(new float[]{0,0},new float[]{1,0}));
        refuses(()->PhotoModelMath.cosine(new float[]{1},new float[]{1,2}));
        refuses(()->PhotoModelMath.cosine(new float[]{Float.POSITIVE_INFINITY},new float[]{1}));
        float[] x=PhotoModelMath.marqoPixels(new int[]{0xFFFF0000,0xFF00FF00});
        near(x[0],1); near(x[1],-1); near(x[2],-1); near(x[3],1); near(x[4],-1); near(x[5],-1);
        float[] y=PhotoModelMath.clipPixels(new int[]{0xFF000000});
        near(y[0],-0.48145466/0.26862954);near(y[1],-0.4578275/0.26130258);near(y[2],-0.40821073/0.27577711);
        refuses(()->PhotoModelMath.clipPixels(new int[0]));
        System.out.println(count+" assertions passed");
    }
}
