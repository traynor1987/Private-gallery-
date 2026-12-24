package uk.co.traynor.privategallery.core.guardian;
import static uk.co.traynor.privategallery.core.guardian.GuardianTagEvidencePolicy.*;
public final class GuardianTagEvidencePolicyTest {
    @org.junit.Test public void onlyExistingEvidenceAndNoConfidenceScore(){verify();}
    public static void verify(){
        check(basis(true,true,true,true,true,false,Reason.ROUTINE)==Basis.ACTIVE_PROTECTION);
        check(basis(false,false,false,true,true,false,Reason.ROUTINE)==Basis.UNASSESSED);
        check(basis(false,true,true,false,false,true,null)==Basis.OWNER_FEEDBACK);
        check(basis(false,true,false,false,true,false,Reason.ROUTINE)==Basis.LIMITED_CAPTURE);
        check(basis(false,true,false,true,false,false,Reason.ROUTINE)==Basis.OLDER_ASSESSMENT);
        check(basis(false,true,false,true,true,true,Reason.OWNER_EXAMPLES)==Basis.UNCERTAIN);
        check(basis(false,true,false,true,true,false,Reason.INSUFFICIENT_CONTEXT)==Basis.UNCERTAIN);
        check(basis(false,true,false,true,true,false,Reason.ROUTINE)==Basis.ROUTINE);
        check(basis(false,true,false,true,true,false,Reason.OWNER_EXAMPLES)==Basis.OWNER_EXAMPLES);
        check(basis(false,true,false,true,true,false,Reason.CONCERNING_CUE)==Basis.CONCERNING_CUE);
        check(basis(false,true,false,true,true,false,null)==Basis.UNKNOWN_BASIS);
        for(Basis value:Basis.values())check(!value.description().matches(".*[0-9%].*"));
    }
    private static void check(boolean value){if(!value)throw new AssertionError("tag evidence policy");}
    public static void main(String[] args){verify();System.out.println("21 assessment-basis checks passed");}
}
