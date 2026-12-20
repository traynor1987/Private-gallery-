package uk.co.traynor.privategallery.core.photointelligence;

import android.content.res.AssetManager;

/** Restore-only diagnostic replacement; never loads a model or native runtime. */
final class AndroidPhotoOnnxEngine implements PhotoInferenceSession.Engine {
    private AndroidPhotoOnnxEngine() {}
    static AndroidPhotoOnnxEngine open(AssetManager ignored) {
        throw new IllegalStateException("Offline photo intelligence unavailable in Restore Only");
    }
    @Override public float[] sensitive(float[] input) {
        throw new IllegalStateException("Offline photo intelligence unavailable in Restore Only");
    }
    @Override public PhotoInferenceSession.Embeddings semantic(float[] input, String query) {
        throw new IllegalStateException("Offline photo intelligence unavailable in Restore Only");
    }
    @Override public void close() {}
}
