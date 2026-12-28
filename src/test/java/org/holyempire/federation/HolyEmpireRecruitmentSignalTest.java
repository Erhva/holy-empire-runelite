package org.holyempire.federation;

import org.junit.Test;
import static org.junit.Assert.*;

public class HolyEmpireRecruitmentSignalTest
{
    @Test public void nativeClanRecruitmentHasBothNames()
    {
        RecruitmentSignal found=RecruitmentSignal.parse(
            "<col=ff9021>New Player has been invited into the clan by Recruiter</col>");
        assertNotNull(found);
        assertEquals("New Player",found.recruited);
        assertEquals("Recruiter",found.recruiter);
    }
    @Test public void doesNotConfuseClanChannelJoinWithRecruitment()
    {
        assertNull(RecruitmentSignal.parse("New Player has joined the clan."));
        assertNull(RecruitmentSignal.parse("New Player has logged in."));
        assertNull(RecruitmentSignal.parse("has been invited into the clan by"));
        assertNull(RecruitmentSignal.parse("Alice has been invited into the clan by Alice"));
        assertNull(RecruitmentSignal.parse("Player1 has been invited into the clan by administrator name that is too long"));
    }
}
