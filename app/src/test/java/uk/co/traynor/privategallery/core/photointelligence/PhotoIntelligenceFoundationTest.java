package uk.co.traynor.privategallery.core.photointelligence;

import org.junit.Test;

/** Run the same model-independent assertions in normal Gradle JVM verification. */
public final class PhotoIntelligenceFoundationTest {
    @Test public void authenticatedReviewSelection() { PhotoReviewPolicyTest.main(new String[0]); }
    @Test public void candidateScoringAndPreprocessing() { PhotoModelMathTest.main(new String[0]); }
    @Test public void authorityBoundInferenceBoundary() { PhotoInferenceSessionTest.main(new String[0]); }
    @Test public void immutableModelAssetPins() throws Exception { PhotoModelAssetsTest.main(new String[0]); }
    @Test public void boundedAsciiTokenization() { TinyClipAsciiTokenizerTest.main(new String[0]); }
    @Test public void reviewPresentationDoesNotAuthorizeTransfers() { PhotoReviewDisplayPolicyTest.main(new String[0]); }
    @Test public void foregroundReviewLifecycleAndCloseRace() throws Exception { PhotoReviewLifecyclePolicyTest.main(new String[0]); }
    @Test public void reviewSourceRevisionAdmission() { PhotoTransferRevisionGateTest.main(new String[0]); }
    @Test public void exactVaultRevisionBindsReviewedPrimaryMove() { PhotoVaultRevisionTest.main(new String[0]); }
    @Test public void vaultReviewIsReadOnly() { PhotoVaultReadOnlyPolicyTest.main(new String[0]); }
}
