package uk.co.traynor.privategallery.core.guardian;

/** Read-only explanation of existing local evidence; never a confidence score or a new assessment. */
public final class GuardianTagEvidencePolicy {
    private GuardianTagEvidencePolicy() {}
    public enum Basis {
        ACTIVE_PROTECTION("Existing protection is active or review is required."),
        UNASSESSED("There is no local assessment yet."),
        OWNER_FEEDBACK("An owner label is recorded; existing protection still applies."),
        LIMITED_CAPTURE("The source capture is incomplete or its completeness is unknown."),
        OLDER_ASSESSMENT("An earlier local assessment has not been verified against the current rules."),
        UNCERTAIN("The local assessment is uncertain or has insufficient context."),
        ROUTINE("The local assessment recognized an ordinary message pattern."),
        OWNER_EXAMPLES("The local assessment matched owner-approved examples."),
        CONCERNING_CUE("The local assessment detected a concerning wording cue."),
        UNKNOWN_BASIS("The basis of this assessment was not recorded.");
        private final String description;
        Basis(String description){this.description=description;}
        public String description(){return description;}
    }
    public enum Reason { ROUTINE, OWNER_EXAMPLES, CONCERNING_CUE, INSUFFICIENT_CONTEXT }
    public static Basis basis(boolean protectedRow,boolean assessed,boolean ownerLabel,
            boolean complete,boolean currentModel,boolean uncertain,Reason reason) {
        if(protectedRow)return Basis.ACTIVE_PROTECTION;
        if(!assessed)return Basis.UNASSESSED;
        if(ownerLabel)return Basis.OWNER_FEEDBACK;
        if(!complete)return Basis.LIMITED_CAPTURE;
        if(!currentModel)return Basis.OLDER_ASSESSMENT;
        if(uncertain||reason==Reason.INSUFFICIENT_CONTEXT)return Basis.UNCERTAIN;
        if(reason==null)return Basis.UNKNOWN_BASIS;
        return switch(reason){
            case ROUTINE -> Basis.ROUTINE;
            case OWNER_EXAMPLES -> Basis.OWNER_EXAMPLES;
            case CONCERNING_CUE -> Basis.CONCERNING_CUE;
            case INSUFFICIENT_CONTEXT -> Basis.UNCERTAIN;
        };
    }
}
