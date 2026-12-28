package org.holyempire.federation;

import org.junit.Test;
import static org.junit.Assert.*;

public class HolyEmpireRecruitmentSignalTest
{
    @Test public void nativeClanRecruitmentHasBothNames()
    {
        HolyEmpireRecruitmentSignal found=HolyEmpireRecruitmentSignal.parse(
            "<col=ff9021>New Player has been invited into the clan by Recruiter</col>");
        assertNotNull(found);
        assertEquals("New Player",found.recruited);
        assertEquals("Recruiter",found.recruiter);
    }
    @Test public void doesNotConfuseClanChannelJoinWithRecruitment()
    {
        assertNull(HolyEmpireRecruitmentSignal.parse("New Player has joined the clan."));
        assertNull(HolyEmpireRecruitmentSignal.parse("New Player has logged in."));
        assertNull(HolyEmpireRecruitmentSignal.parse("has been invited into the clan by"));
        assertNull(HolyEmpireRecruitmentSignal.parse("Alice has been invited into the clan by Alice"));
        assertNull(HolyEmpireRecruitmentSignal.parse("Player1 has been invited into the clan by administrator name that is too long"));
    }
}
