/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import net.runelite.api.clan.ClanRank;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig.HighlightSetting;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GuestIndicatorsCompatibilityTest
{
	@Test public void respectsGuestCategoriesIndependently()
	{
		ClanRank member = ClanRank.OWNER;
		assertTrue(new GuestIndicatorsCompatibility(true, true, true, false, false)
			.claimsName(false, ClanRank.GUEST, null));
		assertFalse(new GuestIndicatorsCompatibility(true, true, true, false, false)
			.claimsName(false, member, null));
		assertTrue(new GuestIndicatorsCompatibility(true, true, false, true, false)
			.claimsName(false, null, member));
		assertFalse(new GuestIndicatorsCompatibility(true, true, false, true, false)
			.claimsName(false, null, ClanRank.GUEST));
		assertTrue(new GuestIndicatorsCompatibility(true, true, false, false, true)
			.claimsName(false, null, ClanRank.GUEST));
		assertFalse(new GuestIndicatorsCompatibility(true, true, false, false, true)
			.claimsName(false, null, member));
	}

	@Test public void doesNotSuppressNamesWhenInactiveOrNameDrawingDisabled()
	{
		assertFalse(new GuestIndicatorsCompatibility(false, true, true, true, true)
			.claimsName(false, ClanRank.GUEST, ClanRank.GUEST));
		assertFalse(new GuestIndicatorsCompatibility(true, false, true, true, true)
			.claimsName(false, ClanRank.GUEST, ClanRank.GUEST));
		assertFalse(new GuestIndicatorsCompatibility(true, true, true, true, true)
			.claimsName(false, null, null));
		assertFalse(new GuestIndicatorsCompatibility(true, true, true, true, true)
			.claimsName(true, ClanRank.GUEST, ClanRank.GUEST));
		assertTrue(new FederationConfig() {}.respectGuestIndicators());
	}

	@Test public void followsGuestExclusionsBasedOnConfiguredPlayerCategories()
	{
		PlayerIndicatorsConfig config = new PlayerIndicatorsConfig()
		{
			@Override public HighlightSetting highlightPartyMembers() { return HighlightSetting.ENABLED; }
			@Override public HighlightSetting highlightFriends() { return HighlightSetting.DISABLED; }
			@Override public HighlightSetting highlightFriendsChat() { return HighlightSetting.PVP; }
			@Override public HighlightSetting highlightTeamMembers() { return HighlightSetting.ENABLED; }
			@Override public HighlightSetting highlightClanMembers() { return HighlightSetting.ENABLED; }
		};
		assertTrue(GuestIndicatorsCompatibility.excludedByPlayerIndicators(config, true, false, false, false, false));
		assertFalse(GuestIndicatorsCompatibility.excludedByPlayerIndicators(config, false, true, false, false, false));
		assertTrue(GuestIndicatorsCompatibility.excludedByPlayerIndicators(config, false, false, true, false, false));
		assertTrue(GuestIndicatorsCompatibility.excludedByPlayerIndicators(config, false, false, false, true, false));
		assertTrue(GuestIndicatorsCompatibility.excludedByPlayerIndicators(config, false, false, false, false, true));
	}
}
