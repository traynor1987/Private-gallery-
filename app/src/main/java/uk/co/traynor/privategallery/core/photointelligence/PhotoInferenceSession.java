package uk.co.traynor.privategallery.core.photointelligence;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Boundary for a generation-bound offline native adapter. No implementation
 * or provider is shipped by this class. Callers must wipe owned decoded pixels,
 * recheck authority before presentation/transfer, and close on lock/cancel.
 * Engine must return fresh, caller-owned outputs and never retain input tensors.
 */
public final class PhotoInferenceSession implements AutoCloseable {
    public interface Engine extends AutoCloseable {
        float[] sensitive(float[] normalizedNchw);
        Embeddings semantic(float[] normalizedNchw, String query);
        @Override void close();
    }
    public record Embeddings(float[] image, float[] text) {}
    public record Scores(double sensitiveScore, double semanticScore) {}
    private final BooleanSupplier hidden, primary;
    private final Engine engine;
    private boolean closed, primarySeen;
    public PhotoInferenceSession(BooleanSupplier hidden, BooleanSupplier primary, Engine engine) {
        this.hidden=Objects.requireNonNull(hidden);
        this.primary=Objects.requireNonNull(primary);
        this.engine=Objects.requireNonNull(engine);
    }
    private void requireActive(PhotoReviewPolicy.Source source) {
        if (closed || !hidden.getAsBoolean() || (primarySeen && !primary.getAsBoolean())) {
            close();
            throw new IllegalStateException("Inference authority ended");
        }
        if (source == PhotoReviewPolicy.Source.PRIMARY && !primary.getAsBoolean())
            throw new IllegalStateException("Primary authentication required");
    }
    /** Inputs are already correctly cropped/resized, opaque and EXIF-oriented. */
    public synchronized Scores evaluate(PhotoReviewPolicy.Source source, int[] semanticPixels,
                                         int[] sensitivePixels, String query) {
        Objects.requireNonNull(source);
        requireActive(source);
        if (semanticPixels==null || semanticPixels.length!=224*224 ||
            sensitivePixels==null || sensitivePixels.length!=384*384 ||
            query==null || query.isBlank() || query.length()>512)
            throw new IllegalArgumentException("Invalid photo model input");
        if(source==PhotoReviewPolicy.Source.PRIMARY) primarySeen=true;
        float[] sensitiveTensor=null, semanticTensor=null, logits=null;
        Embeddings embeddings=null;
        try {
            sensitiveTensor=PhotoModelMath.marqoPixels(sensitivePixels);
            requireActive(source);
            logits=engine.sensitive(sensitiveTensor);
            requireActive(source);
            double score=PhotoModelMath.sensitiveProbability(logits);
            semanticTensor=PhotoModelMath.clipPixels(semanticPixels);
            requireActive(source);
            embeddings=engine.semantic(semanticTensor,query);
            requireActive(source);
            if(embeddings==null || embeddings.image()==null || embeddings.text()==null ||
               embeddings.image().length!=512 || embeddings.text().length!=512)
                throw new IllegalArgumentException("Unexpected embedding dimensions");
            double match=PhotoModelMath.cosine(embeddings.image(),embeddings.text());
            requireActive(source);
            return new Scores(score,match);
        } finally {
            wipe(sensitiveTensor);wipe(semanticTensor);wipe(logits);
            if(embeddings!=null){wipe(embeddings.image());wipe(embeddings.text());}
        }
    }
    private static void wipe(float[] values){if(values!=null)Arrays.fill(values,0f);}
    @Override public synchronized void close(){if(!closed){closed=true;engine.close();}}
}
