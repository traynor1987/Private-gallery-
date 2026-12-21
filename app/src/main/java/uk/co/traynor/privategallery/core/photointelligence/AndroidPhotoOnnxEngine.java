package uk.co.traynor.privategallery.core.photointelligence;

import android.content.res.AssetManager;

/** Synthetic-only diagnostic replacement; never loads a model or native runtime. */
final class AndroidPhotoOnnxEngine implements PhotoInferenceSession.Engine {
    private AndroidPhotoOnnxEngine() {}
    static AndroidPhotoOnnxEngine open(AssetManager ignored) {
        throw new IllegalStateException("Offline photo intelligence unavailable in Synthetic 107");
    }
    @Override public float[] sensitive(float[] input) {
        throw new IllegalStateException("Offline photo intelligence unavailable in Synthetic 107");
    }
    @Override public PhotoInferenceSession.Embeddings semantic(float[] input, String query) {
        throw new IllegalStateException("Offline photo intelligence unavailable in Synthetic 107");
    }
    @Override public float[] indexTextEmbedding(String query) {
        throw new IllegalStateException("Offline photo intelligence unavailable in Synthetic 107");
    }
    @Override public void close() {}
}
