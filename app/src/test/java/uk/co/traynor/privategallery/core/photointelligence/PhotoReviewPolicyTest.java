package uk.co.traynor.privategallery.core.photointelligence;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PhotoReviewPolicyTest {
    private static int count;
    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        count++;
    }
    private static void refuses(Runnable action, String name) {
        try { action.run(); } catch (IllegalArgumentException | IllegalStateException expected) { count++; return; }
        throw new AssertionError(name);
    }
    public static void main(String[] args) {
        AtomicBoolean hidden = new AtomicBoolean(true);
        AtomicBoolean primary = new AtomicBoolean(true);
        var device = new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE, "device-1", "rev-1");
        var vault = new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.PRIMARY, "vault-1", "rev-2");
        var review = new PhotoReviewPolicy(hidden::get, primary::get);
        check(review.record(device, 0.9, 0.8), "device result");
        check(review.record(vault, 0.7, 0.9), "primary result");
        check(review.results().size() == 2, "two review matches");
        check(review.selectedCount() == 0, "no automatic selection");
        refuses(() -> review.select(new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"not-reviewed","x"), true), "reject unseen candidate");
        review.select(device,true);
        review.select(vault,true);
        refuses(() -> review.consume(PhotoReviewPolicy.Destination.PRIMARY), "refuse primary-to-primary; preserve selection");
        check(review.selectedCount() == 2, "invalid destination did not clear selection");
        var plan = review.consume(PhotoReviewPolicy.Destination.HIDDEN);
        check(plan.items().equals(List.of(device,vault)), "exact reviewed items and revisions");
        check(plan.destination() == PhotoReviewPolicy.Destination.HIDDEN, "exact destination");
        check(review.selectedCount() == 0, "selection consumed once");
        refuses(() -> review.consume(PhotoReviewPolicy.Destination.HIDDEN), "reject empty replay");
        review.select(device, true);
        primary.set(false);
        refuses(review::results, "primary auth revoked invalidates mixed review");
        refuses(() -> review.consume(PhotoReviewPolicy.Destination.HIDDEN), "revoked mixed session cannot transfer");
        primary.set(true);
        refuses(review::results, "revoked review cannot resurrect");
        var deviceOnly = new PhotoReviewPolicy(hidden::get, primary::get);
        check(deviceOnly.record(device, 0.9, 0.2), "device only");
        deviceOnly.select(device, true);
        primary.set(false);
        refuses(() -> deviceOnly.consume(PhotoReviewPolicy.Destination.PRIMARY), "primary destination auth required");
        // A device to hidden transfer does not require unrelated primary auth.
        check(deviceOnly.consume(PhotoReviewPolicy.Destination.HIDDEN).items().equals(List.of(device)), "device to hidden");
        hidden.set(false);
        refuses(deviceOnly::results, "hidden revoked");
        hidden.set(true);
        refuses(deviceOnly::results, "hidden not resurrected");
        var invalid = new PhotoReviewPolicy(hidden::get,primary::get);
        refuses(() -> invalid.record(device, Double.NaN, 0.5), "reject nonfinite score");
        refuses(() -> invalid.record(device, 1.1, 0.5), "reject bad probability");
        refuses(() -> invalid.record(device, 0.5, -1.1), "reject bad similarity");
        check(invalid.record(device, 0.5, -0.1), "negative similarity valid");
        refuses(() -> invalid.record(new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"device-1","changed"),0.6,0.5), "reject stale changed revision");
        invalid.close();
        refuses(invalid::results, "closed review inaccessible");
        System.out.println(count + " assertions passed");
    }
}
