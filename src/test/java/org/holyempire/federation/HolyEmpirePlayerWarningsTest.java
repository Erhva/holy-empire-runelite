package org.holyempire.federation;

import org.junit.Test;
import static org.junit.Assert.*;

public class HolyEmpirePlayerWarningsTest
{
    @Test public void worldPlayerWarningIsIndependentOfRecruitOption()
    {
        String label = "Harohad (level-126)";
        String text = PlayerWarnings.append(label, true, false, PlayerWarnings.DEFAULT_ENEMY_COLOR);
        assertTrue(text.contains("[BAN-LIST WARNING]"));
        assertFalse(text.contains("[ENEMY CLAN]"));
    }

    @Test public void enemyMembershipWarnsWithoutBanDisclosure()
    {
        String text = PlayerWarnings.append("Enemy (level-120)", false, true, PlayerWarnings.DEFAULT_ENEMY_COLOR);
        assertTrue(text.contains("[ENEMY CLAN]"));
        assertFalse(text.contains("BAN-LIST"));
    }

    @Test public void bothWarningsAreIdempotentAndNonInteractive()
    {
        String once = PlayerWarnings.append("Player (level-99)", true, true, PlayerWarnings.DEFAULT_ENEMY_COLOR);
        String twice = PlayerWarnings.append(once, true, true, PlayerWarnings.DEFAULT_ENEMY_COLOR);
        assertEquals(once, twice);
        assertTrue(once.contains("[BAN-LIST WARNING]"));
        assertTrue(once.contains("[ENEMY CLAN]"));
    }

    @Test public void noWarningLeavesOtherPluginsAlone()
    {
        String input = "<col=0000ff>Player [Friend]</col>";
        assertEquals(input, PlayerWarnings.append(input, false, false, PlayerWarnings.DEFAULT_ENEMY_COLOR));
        assertNull(PlayerWarnings.append(null, true, true, PlayerWarnings.DEFAULT_ENEMY_COLOR));
    }

    @Test public void publicBansRemainHiddenForRosterMembers()
    {
        java.util.Set<String> hashes = java.util.Set.of(PublicBanWarnings.hash("Rostered"));
        java.util.Map<String, java.util.List<String>> roster =
            java.util.Map.of(WomDirectoryClient.normalize("Rostered"), java.util.List.of("Holy Soul"));
        assertFalse(PublicBanWarnings.matches("Rostered", hashes, roster));
        assertTrue(PublicBanWarnings.matches("Rostered", hashes,
            java.util.Collections.emptyMap()));
    }

	@Test public void customEnemyColorIsAppliedAndDefaultsCorrectly() throws Exception
	{
		String custom = PlayerWarnings.append(
			"Enemy (level-120)", false, true, new java.awt.Color(0x1234ab));
		assertTrue(custom.contains("<col=1234ab>[ENEMY CLAN]</col>"));

		String fallback = PlayerWarnings.append("Enemy (level-120)", false, true, null);
		assertTrue(fallback.contains("<col=ff9f43>[ENEMY CLAN]</col>"));

		FederationConfig defaults = new FederationConfig()
		{
		};
		assertEquals(PlayerWarnings.DEFAULT_ENEMY_COLOR, defaults.enemyClanColor());
		net.runelite.client.config.ConfigItem item =
			FederationConfig.class.getMethod("enemyClanColor")
				.getAnnotation(net.runelite.client.config.ConfigItem.class);
		assertNotNull(item);
		assertEquals("minimapDotSection", item.section());
	}
}
