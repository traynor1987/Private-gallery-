package uk.co.traynor.privategallery.core.photointelligence;

/** Pure numeric preprocessing and scoring for candidate model contracts.
 * Resizing, EXIF orientation, native session and model identity are host responsibilities. */
public final class PhotoModelMath {
    private PhotoModelMath() {}
    /** Marqo candidate output order [NSFW, SFW]; not a calibrated nudity probability. */
    public static double sensitiveProbability(float[] logits) {
        if (logits == null || logits.length != 2 || !Float.isFinite(logits[0]) || !Float.isFinite(logits[1]))
            throw new IllegalArgumentException("Invalid classifier output");
        double max = Math.max(logits[0], logits[1]);
        double sensitive = Math.exp(logits[0] - max);
        double ordinary = Math.exp(logits[1] - max);
        return sensitive / (sensitive + ordinary);
    }
    /** Ranking only: cosine similarity is not a probability or proof of gender. */
    public static double cosine(float[] image, float[] text) {
        if (image == null || text == null || image.length == 0 || image.length != text.length)
            throw new IllegalArgumentException("Incompatible embeddings");
        double dot=0, a=0, b=0;
        for (int i=0;i<image.length;i++) {
            double x=image[i], y=text[i];
            if (!Double.isFinite(x) || !Double.isFinite(y))
                throw new IllegalArgumentException("Invalid embedding");
            dot += x*y; a += x*x; b += y*y;
        }
        if (a == 0 || b == 0) throw new IllegalArgumentException("Empty embedding");
        return Math.max(-1, Math.min(1, dot / (Math.sqrt(a)*Math.sqrt(b))));
    }
    /** Marqo 384px RGB NCHW normalized to [-1,1]. */
    public static float[] marqoPixels(int[] pixels) {
        return normalized(pixels, new float[]{.5f,.5f,.5f},new float[]{.5f,.5f,.5f});
    }
    /** CLIP RGB NCHW channel normalization, after model-specific crop/resize. */
    public static float[] clipPixels(int[] pixels) {
        return normalized(pixels,new float[]{.48145466f,.4578275f,.40821073f},
            new float[]{.26862954f,.26130258f,.27577711f});
    }
    private static float[] normalized(int[] pixels,float[] mean,float[] std) {
        if (pixels == null || pixels.length == 0 || pixels.length > 384*384)
            throw new IllegalArgumentException("Invalid preprocessed image size");
        int n=pixels.length;
        float[] result=new float[n*3];
        for(int i=0;i<n;i++) {
            int pixel=pixels[i];
            // Host must composite transparent images before preprocessing.
            if ((pixel>>>24) != 255) {
                java.util.Arrays.fill(result,0);
                throw new IllegalArgumentException("Image must be opaque");
            }
            for(int c=0;c<3;c++) {
                int v=(pixel >>> (16-c*8))&255;
                result[c*n+i]=(v/255f-mean[c])/std[c];
            }
        }
        return result;
    }
}
