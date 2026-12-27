package org.holyempire.federation;

import org.junit.Test;
import static org.junit.Assert.*;

public class HolyEmpirePlayerWarningsTest
{
    @Test public void worldPlayerWarningIsIndependentOfRecruitOption()
    {
        String label = "Harohad (level-126)";
        String text = HolyEmpirePlayerWarnings.append(label, true, false);
        assertTrue(text.contains("[BAN-LIST WARNING]"));
        assertFalse(text.contains("[ENEMY CLAN]"));
    }

    @Test public void enemyMembershipWarnsWithoutBanDisclosure()
    {
        String text = HolyEmpirePlayerWarnings.append("Enemy (level-120)", false, true);
        assertTrue(text.contains("[ENEMY CLAN]"));
        assertFalse(text.contains("BAN-LIST"));
    }

    @Test public void bothWarningsAreIdempotentAndNonInteractive()
    {
        String once = HolyEmpirePlayerWarnings.append("Player (level-99)", true, true);
        String twice = HolyEmpirePlayerWarnings.append(once, true, true);
        assertEquals(once, twice);
        assertTrue(once.contains("[BAN-LIST WARNING]"));
        assertTrue(once.contains("[ENEMY CLAN]"));
    }

    @Test public void noWarningLeavesOtherPluginsAlone()
    {
        String input = "<col=0000ff>Player [Friend]</col>";
        assertEquals(input, HolyEmpirePlayerWarnings.append(input, false, false));
        assertNull(HolyEmpirePlayerWarnings.append(null, true, true));
    }

    @Test public void publicBansRemainHiddenForRosterMembers()
    {
        java.util.Set<String> hashes = java.util.Set.of(FederationPublicBanWarnings.hash("Rostered"));
        java.util.Map<String, java.util.List<String>> roster =
            java.util.Map.of(WomDirectoryClient.normalize("Rostered"), java.util.List.of("Holy Soul"));
        assertFalse(FederationPublicBanWarnings.matches("Rostered", hashes, roster));
        assertTrue(FederationPublicBanWarnings.matches("Rostered", hashes,
            java.util.Collections.emptyMap()));
    }
}
