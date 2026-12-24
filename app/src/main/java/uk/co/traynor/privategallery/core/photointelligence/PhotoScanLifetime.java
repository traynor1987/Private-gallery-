package uk.co.traynor.privategallery.core.photointelligence;

import java.util.Objects;

/** Owns only the live inference input and engine, never the scored review.
 * The surrounding authenticated session serializes access and owns its rows.
 * Finishing is terminal: no new query or inference can enter a retained review. */
final class PhotoScanLifetime implements AutoCloseable {
    private enum Phase { SCANNING, REVIEW, CLOSED }
    private final PhotoInferenceSession inference;
    private Phase phase=Phase.SCANNING;
    private String query;
    PhotoScanLifetime(PhotoInferenceSession inference,String initialQuery){
        this.inference=Objects.requireNonNull(inference);
        if(initialQuery!=null)bindQuery(initialQuery);
    }
    void requireScanning(){
        if(phase!=Phase.SCANNING)throw new IllegalStateException("Photo scan ended");
    }
    void requireReview(){
        if(phase!=Phase.REVIEW)throw new IllegalStateException("Photo review unavailable");
    }
    void bindQuery(String value){
        requireScanning();
        if(value==null||value.isBlank()||value.length()>512)
            throw new IllegalArgumentException("Invalid photo model input");
        if(query!=null&&!query.equals(value))
            throw new IllegalStateException("Start a new review for a different search");
        query=value;
    }
    PhotoInferenceSession.Scores evaluate(PhotoReviewPolicy.Source source,int[] semantic,int[] sensitive){
        requireScanning();
        return inference.evaluate(source,semantic,sensitive,Objects.requireNonNull(query));
    }
    PhotoInferenceSession.Scores evaluateAndCapture(PhotoReviewPolicy.Source source,int[] semantic,int[] sensitive,
                                                     PhotoInferenceSession.Capture capture){
        requireScanning();
        return inference.evaluateAndCapture(source,semantic,sensitive,Objects.requireNonNull(query),capture);
    }
    PhotoInferenceSession.Scores evaluateCached(PhotoReviewPolicy.Source source,PhotoIndexRecordCipher.Record record){
        requireScanning();
        return inference.evaluateCached(source,record,Objects.requireNonNull(query));
    }
    void finish(){
        requireScanning();
        // Deny every subsequent operation even if native retirement throws.
        phase=Phase.CLOSED;
        query=null;
        inference.close();
        phase=Phase.REVIEW;
    }
    @Override public void close(){
        phase=Phase.CLOSED;
        query=null;
        inference.close();
    }
}
