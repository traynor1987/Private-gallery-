package uk.co.traynor.privategallery.core.update;

import org.junit.Test;
import static org.junit.Assert.*;

public class UpdateJobAdmissionTest {
    @Test public void schedulingRequiresProductionExplicitNotificationAndNoActiveOwner() {
        assertTrue(UpdateJobAdmission.canSchedule(true,false,false,false,false,true));
        assertFalse(UpdateJobAdmission.canSchedule(false,false,false,false,false,true));
        assertFalse(UpdateJobAdmission.canSchedule(true,true,false,false,false,true));
        assertFalse(UpdateJobAdmission.canSchedule(true,false,true,false,false,true));
        assertFalse(UpdateJobAdmission.canSchedule(true,false,false,true,false,true));
        assertFalse(UpdateJobAdmission.canSchedule(true,false,false,false,true,true));
        assertFalse(UpdateJobAdmission.canSchedule(true,false,false,false,false,false));
    }
    @Test public void restartingAcceptsOnlyCurrentAdmittedUserInitiatedJob() {
        assertTrue(UpdateJobAdmission.canStart(true,true,false,"current","current",false));
        assertFalse(UpdateJobAdmission.canStart(true,false,false,"current","current",false));
        assertFalse(UpdateJobAdmission.canStart(false,true,false,"current","current",false));
        assertFalse(UpdateJobAdmission.canStart(true,true,true,"current","current",false));
        assertFalse(UpdateJobAdmission.canStart(true,true,false,"current","earlier",false));
        assertFalse(UpdateJobAdmission.canStart(true,true,false,null,"current",false));
        assertFalse(UpdateJobAdmission.canStart(true,true,false,"current","current",true));
    }
    @Test public void pauseCancelOrSystemStopNeverResurrectsStaleJob() {
        assertTrue(UpdateJobAdmission.currentJob("current","current",false));
        assertFalse(UpdateJobAdmission.currentJob("current",null,false));
        assertFalse(UpdateJobAdmission.currentJob(null,"current",false));
        assertFalse(UpdateJobAdmission.currentJob("new","current",false));
        assertFalse(UpdateJobAdmission.currentJob("current","current",true));
    }
}
