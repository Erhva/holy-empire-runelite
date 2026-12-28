package org.holyempire.federation;

import org.junit.Test;
import static org.junit.Assert.*;

public class HolyEmpirePlayerWarningsTest
{
    @Test public void worldPlayerWarningIsIndependentOfRecruitOption()
    {
        String label = "Harohad (level-126)";
        String text = HolyEmpirePlayerWarnings.append(label, true, false, HolyEmpirePlayerWarnings.DEFAULT_ENEMY_COLOR);
        assertTrue(text.contains("[BAN-LIST WARNING]"));
        assertFalse(text.contains("[ENEMY CLAN]"));
    }

    @Test public void enemyMembershipWarnsWithoutBanDisclosure()
    {
        String text = HolyEmpirePlayerWarnings.append("Enemy (level-120)", false, true, HolyEmpirePlayerWarnings.DEFAULT_ENEMY_COLOR);
        assertTrue(text.contains("[ENEMY CLAN]"));
        assertFalse(text.contains("BAN-LIST"));
    }

    @Test public void bothWarningsAreIdempotentAndNonInteractive()
    {
        String once = HolyEmpirePlayerWarnings.append("Player (level-99)", true, true, HolyEmpirePlayerWarnings.DEFAULT_ENEMY_COLOR);
        String twice = HolyEmpirePlayerWarnings.append(once, true, true, HolyEmpirePlayerWarnings.DEFAULT_ENEMY_COLOR);
        assertEquals(once, twice);
        assertTrue(once.contains("[BAN-LIST WARNING]"));
        assertTrue(once.contains("[ENEMY CLAN]"));
    }

    @Test public void noWarningLeavesOtherPluginsAlone()
    {
        String input = "<col=0000ff>Player [Friend]</col>";
        assertEquals(input, HolyEmpirePlayerWarnings.append(input, false, false, HolyEmpirePlayerWarnings.DEFAULT_ENEMY_COLOR));
        assertNull(HolyEmpirePlayerWarnings.append(null, true, true, HolyEmpirePlayerWarnings.DEFAULT_ENEMY_COLOR));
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

	@Test public void customEnemyColorIsAppliedAndDefaultsCorrectly() throws Exception
	{
		String custom = HolyEmpirePlayerWarnings.append(
			"Enemy (level-120)", false, true, new java.awt.Color(0x1234ab));
		assertTrue(custom.contains("<col=1234ab>[ENEMY CLAN]</col>"));

		String fallback = HolyEmpirePlayerWarnings.append("Enemy (level-120)", false, true, null);
		assertTrue(fallback.contains("<col=ff9f43>[ENEMY CLAN]</col>"));

		FederationConfig defaults = new FederationConfig()
		{
		};
		assertEquals(HolyEmpirePlayerWarnings.DEFAULT_ENEMY_COLOR, defaults.enemyClanColor());
		net.runelite.client.config.ConfigItem item =
			FederationConfig.class.getMethod("enemyClanColor")
				.getAnnotation(net.runelite.client.config.ConfigItem.class);
		assertNotNull(item);
		assertEquals("minimapDotSection", item.section());
	}
}
