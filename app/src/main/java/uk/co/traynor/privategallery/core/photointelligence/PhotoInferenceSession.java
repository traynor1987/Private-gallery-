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
        /** Candidate must support exact independently verified text-only reuse.
         * Default adapters deny it; ordinary inference remains unchanged. */
        default float[] indexTextEmbedding(String query){throw new SecurityException("Indexed text inference unavailable");}
        @Override void close();
    }
    public record Embeddings(float[] image, float[] text) {}
    public record Scores(double sensitiveScore, double semanticScore) {}
    private final BooleanSupplier hidden, primary;
    private final Engine engine;
    private boolean closed, primarySeen;
    private float[] indexedText;
    private String indexedQuery;
    interface Capture { void write(float[] borrowedImage,double sensitive); }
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
        return evaluateAndCapture(source,semanticPixels,sensitivePixels,query,null);
    }
    /** Capture only the existing image vector and sensitive score, not prompt,
     * text vector, semantic score or pixels. Borrowed output is wiped by this call. */
    synchronized Scores evaluateAndCapture(PhotoReviewPolicy.Source source,int[] semanticPixels,
                                            int[] sensitivePixels,String query,Capture capture) {
        Objects.requireNonNull(source);
        requireActive(source);
        if(capture!=null&&source==PhotoReviewPolicy.Source.DEVICE)
            throw new SecurityException("Device index ownership unavailable");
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
            if(capture!=null){capture.write(embeddings.image(),score);requireActive(source);}
            return new Scores(score,match);
        } finally {
            wipe(sensitiveTensor);wipe(semanticTensor);wipe(logits);
            if(embeddings!=null){wipe(embeddings.image());wipe(embeddings.text());}
        }
    }
    /** Caller must first authenticate the exact originating original and bind
     * this revocation-checked record to the source/model/generation. No original-photo
     * graph or sensitive classifier runs on a cache hit. One ephemeral prompt
     * embedding is held for the already-bound session query. */
    synchronized Scores evaluateCached(PhotoReviewPolicy.Source source,PhotoIndexRecordCipher.Record record,String query){
        Objects.requireNonNull(source);Objects.requireNonNull(record);requireActive(source);
        if(source==PhotoReviewPolicy.Source.DEVICE||query==null||query.isBlank()||query.length()>512)
            throw new SecurityException("Indexed review scope unavailable");
        if(!record.belongsTo(source==PhotoReviewPolicy.Source.PRIMARY?PhotoIndexRecordCipher.Space.PRIMARY:PhotoIndexRecordCipher.Space.HIDDEN))
            throw new SecurityException("Index owner mismatch");
        if(source==PhotoReviewPolicy.Source.PRIMARY)primarySeen=true;
        float[] image=null,text=null;
        try{
            image=record.imageCopy();
            double score=record.sensitiveScore();
            requireActive(source);
            if(indexedText==null){
                text=engine.indexTextEmbedding(query);
                requireActive(source);
                if(text==null||text.length!=512)throw new SecurityException("Indexed text embedding unavailable");
                // Validate finite nonzero before retaining the owned vector.
                PhotoModelMath.cosine(text,text);
                indexedText=text;text=null;indexedQuery=query;
            }else if(!indexedQuery.equals(query)){
                throw new SecurityException("Start a new indexed search");
            }
            double match=PhotoModelMath.cosine(image,indexedText);
            requireActive(source);
            record.sensitiveScore(); // repeat exact binding / revocation after inference
            requireActive(source);
            return new Scores(score,match);
        }finally{wipe(image);wipe(text);}
    }
    private static void wipe(float[] values){if(values!=null)Arrays.fill(values,0f);}
    @Override public synchronized void close(){if(!closed){closed=true;wipe(indexedText);indexedText=null;indexedQuery=null;engine.close();}}
}
