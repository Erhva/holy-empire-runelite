/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.FriendsChatManager;
import net.runelite.api.FriendsChatMember;
import net.runelite.api.FriendsChatRank;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.clan.ClanChannel;
import net.runelite.api.clan.ClanChannelMember;
import net.runelite.api.clan.ClanRank;
import net.runelite.api.clan.ClanSettings;
import net.runelite.api.clan.ClanTitle;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig.HighlightSetting;
import net.runelite.client.plugins.playerindicators.PlayerNameLocation;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PlayerIndicatorsNameLayoutTest
{
	private static <T> T stub(Class<T> type, Map<String, Object> methods)
	{
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
			(instance, method, args) -> {
				if (!methods.containsKey(method.getName()))
				{
					throw new AssertionError("Unexpected method: " + method.getName());
				}
				return methods.get(method.getName());
			}));
	}

	@Test public void allNativeNamePositionsAlignWithAndWithoutRank()
	{
		Player player = (Player)Proxy.newProxyInstance(Player.class.getClassLoader(),
			new Class<?>[] {Player.class}, (instance, method, args) -> {
				if (method.getName().equals("getLogicalHeight"))
				{
					return 100;
				}
				if (method.getName().equals("getCanvasTextLocation"))
				{
					return new Point("".equals(args[1]) ? 100 : 70, (Integer)args[2]);
				}
				throw new AssertionError(method.getName());
			});
		Graphics2D g = new BufferedImage(220, 180, BufferedImage.TYPE_INT_ARGB).createGraphics();
		try
		{
			assertEquals(new Point(70, 140), PlayerIndicatorsNameLayout.textLocation(g, player,
				"Member", PlayerNameLocation.ABOVE_HEAD, 0));
			assertEquals(new Point(78, 140), PlayerIndicatorsNameLayout.textLocation(g, player,
				"Member", PlayerNameLocation.ABOVE_HEAD, 17));
			assertEquals(new Point(78, 50), PlayerIndicatorsNameLayout.textLocation(g, player,
				"Member", PlayerNameLocation.MODEL_CENTER, 17));
			assertEquals(new Point(110, 50), PlayerIndicatorsNameLayout.textLocation(g, player,
				"Member", PlayerNameLocation.MODEL_RIGHT, 0));
			assertEquals(new Point(127, 50), PlayerIndicatorsNameLayout.textLocation(g, player,
				"Member", PlayerNameLocation.MODEL_RIGHT, 17));
			Player offscreen = (Player)Proxy.newProxyInstance(Player.class.getClassLoader(),
				new Class<?>[] {Player.class}, (instance, method, args) ->
					method.getName().equals("getLogicalHeight") ? 100 : null);
			assertNull(PlayerIndicatorsNameLayout.textLocation(g, offscreen, "Member",
				PlayerNameLocation.ABOVE_HEAD, 17));
		}
		finally
		{
			g.dispose();
		}
	}

	@Test public void fallbackRankUsesExistingNameAnchorAndNeverDuplicatesNativeRank()
	{
		assertTrue(new FederationConfig() {}.showOverheadRankIcons());
		assertTrue(PlayerIndicatorsNameLayout.needsFallbackRank(true, 0));
		assertFalse(PlayerIndicatorsNameLayout.needsFallbackRank(true, 17));
		assertFalse(PlayerIndicatorsNameLayout.needsFallbackRank(false, 0));
		BufferedImage rank = new BufferedImage(13, 11, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = new BufferedImage(90, 80, BufferedImage.TYPE_INT_ARGB).createGraphics();
		try
		{
			Point anchor = new Point(40, 50);
			Point iconLocation = PlayerIndicatorsNameLayout.rankLocation(g, anchor, rank);
			assertEquals(26, iconLocation.getX());
			assertEquals(50 - (g.getFontMetrics().getHeight() - g.getFontMetrics().getMaxDescent()) / 2 - 5,
				iconLocation.getY());
		}
		finally
		{
			g.dispose();
		}
	}

	@Test public void nativePriorityOnlyAppliesToActualNameCategories()
	{
		Player target = stub(Player.class, Map.of("isFriend", true, "isFriendsChatMember", false,
			"isClanMember", true, "getTeam", 0));
		PlayerIndicatorsConfig settings = new PlayerIndicatorsConfig()
		{
			@Override public HighlightSetting highlightFriends()
			{
				return HighlightSetting.ENABLED;
			}
			@Override public HighlightSetting highlightClanMembers()
			{
				return HighlightSetting.ENABLED;
			}
		};
		int category = EmpireHighlightPriority.activeCategory(target, 0, false, settings, false);
		assertEquals(5, category);
		assertTrue(EmpireHighlightPriority.BELOW_PARTY.mayHighlightCategory(category));
		assertFalse(EmpireHighlightPriority.BELOW_FRIENDS.mayHighlightCategory(category));
		assertTrue(PlayerIndicatorsNameLayout.namesEnabled(true, PlayerNameLocation.ABOVE_HEAD));
		assertFalse(PlayerIndicatorsNameLayout.namesEnabled(true, PlayerNameLocation.DISABLED));
		assertFalse(PlayerIndicatorsNameLayout.namesEnabled(false, PlayerNameLocation.ABOVE_HEAD));
		assertEquals(PlayerNameLocation.MODEL_RIGHT,
			PlayerIndicatorsNameLayout.positionFor(category, PlayerNameLocation.MODEL_RIGHT));
		assertEquals(PlayerNameLocation.ABOVE_HEAD,
			PlayerIndicatorsNameLayout.positionFor(0, PlayerNameLocation.MODEL_RIGHT));
		assertEquals(PlayerNameLocation.ABOVE_HEAD,
			PlayerIndicatorsNameLayout.positionFor(category, PlayerNameLocation.DISABLED));
	}

	private static Client clientWithRanks(FriendsChatRank rank)
	{
		FriendsChatMember friend = stub(FriendsChatMember.class, Map.of("getRank", rank));
		FriendsChatManager chat = stub(FriendsChatManager.class, Map.of("findByName", friend));
		ClanChannelMember clan = stub(ClanChannelMember.class, Map.of("getRank", ClanRank.OWNER));
		ClanChannel channel = stub(ClanChannel.class, Map.of("findMember", clan));
		ClanSettings settings = stub(ClanSettings.class, Map.of("titleForRank", new ClanTitle(1, "Title")));
		return stub(Client.class, Map.of("getFriendsChatManager", chat, "getClanChannel", channel,
			"getClanSettings", settings));
	}

	@Test public void nativeRankWidthRespectsRankPriorityAndDisabledSettings()
	{
		Player target = stub(Player.class, Map.of("getName", "Member", "isFriendsChatMember", true,
			"isClanMember", true));
		PlayerIndicatorsConfig both = new PlayerIndicatorsConfig()
		{
			@Override public boolean showFriendsChatRanks()
			{
				return true;
			}
			@Override public boolean showClanChatRanks()
			{
				return true;
			}
		};
		PlayerIndicatorsConfig clanOnly = new PlayerIndicatorsConfig()
		{
			@Override public boolean showFriendsChatRanks()
			{
				return false;
			}
			@Override public boolean showClanChatRanks()
			{
				return true;
			}
		};
		BufferedImage friendImage = new BufferedImage(17, 12, BufferedImage.TYPE_INT_ARGB);
		BufferedImage clanImage = new BufferedImage(13, 12, BufferedImage.TYPE_INT_ARGB);
		assertEquals(17, PlayerIndicatorsNameLayout.rankWidth(clientWithRanks(FriendsChatRank.CAPTAIN),
			target, both, r -> friendImage, title -> clanImage));
		assertEquals(0, PlayerIndicatorsNameLayout.rankWidth(clientWithRanks(FriendsChatRank.UNRANKED),
			target, both, r -> friendImage, title -> clanImage));
		assertEquals(13, PlayerIndicatorsNameLayout.rankWidth(clientWithRanks(FriendsChatRank.CAPTAIN),
			target, clanOnly, r -> friendImage, title -> clanImage));
		assertEquals(0, PlayerIndicatorsNameLayout.rankWidth(clientWithRanks(FriendsChatRank.CAPTAIN),
			target, both, r -> null, title -> clanImage));
	}
}
