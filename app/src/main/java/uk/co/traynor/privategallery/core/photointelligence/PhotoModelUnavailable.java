package uk.co.traynor.privategallery.core.photointelligence;

/** Fixed, non-sensitive failure descriptions: never propagate native paths, prompts or image details. */
final class PhotoModelUnavailable extends IllegalStateException {
    enum Reason {
        MISSING("Offline photo models are not included in this installation."),
        UNREADABLE("Offline photo model assets could not be read."),
        INTEGRITY("Offline photo model verification failed."),
        FORMAT("The included offline photo model format is unsupported."),
        RUNTIME("The on-device photo model runtime could not start.");
        private final String description;
        Reason(String description){this.description=description;}
    }
    private final Reason reason;
    PhotoModelUnavailable(Reason reason){
        super(reason.description+" Originals unchanged.");
        this.reason=reason;
    }
    Reason reason(){return reason;}
}
