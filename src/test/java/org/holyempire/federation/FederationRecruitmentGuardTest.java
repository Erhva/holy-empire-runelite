/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.MenuAction;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import org.junit.Test;

import static org.junit.Assert.*;

public class FederationRecruitmentGuardTest
{
	private BanDirectoryClient.Snapshot snapshot()
	{
		Map<String, BanDirectoryClient.Chapter> chapters = new LinkedHashMap<>();
		chapters.put("Holy Chaos",
					 new BanDirectoryClient.Chapter("Holy Chaos", 1795000000, 1));
		chapters.put("Holy Empire",
					 new BanDirectoryClient.Chapter("Holy Empire", 1795000001, 2));
		return new BanDirectoryClient.Snapshot(
			Arrays.asList(new BanDirectoryClient.Entry("Holy Chaos", "Banned One",
																 "tracked", 1795000000, "", "", "", false),
						  new BanDirectoryClient.Entry("Holy Empire", "Banned One",
																 "unresolved", 1795000001, "", "", "", false),
						  new BanDirectoryClient.Entry("Holy Chaos", "Other Name",
																 "tracked", 1795000000, "", "", "", false)),
			chapters);
	}

	@Test public void matchesOnlyNativeRecruitMenuOption()
	{
		assertEquals("Banned One", RecruitmentGuard.recruitmentTarget(
									   "Recruit", "Banned One", "Other Name"));
		assertEquals("Banned One",
					 RecruitmentGuard.recruitmentTarget(
						 "<col=fff>Recruit</col>", null, "<col=fff>Banned One</col> (level-126)"));
		assertEquals("Banned One", RecruitmentGuard.recruitmentTarget(
									   "Recruit", null, "Banned One [Holy Chaos]"));
		for (String other : Arrays.asList("Invite", "Invite to party", "Trade with", "Follow",
										  "Recruit to party", "Accept", "Kick", "Examine", "Apply"))
		{
			assertNull(
				"Never intercept unrelated menu action: " + other,
				RecruitmentGuard.recruitmentTarget(other, "Banned One", "Banned One"));
		}
	}

	@Test public void inventoryVexillumUseOnPlayerSharesNativeRecruitWarning()
	{
		int[] vexillums = {ItemID.CLAN_VEXILLUM_BLACK, ItemID.CLAN_VEXILLUM_ORANGE,
			ItemID.CLAN_VEXILLUM_BLUE, ItemID.CLAN_VEXILLUM_RED, ItemID.CLAN_VEXILLUM_GREEN,
			ItemID.CLAN_VEXILLUM_YELLOW, ItemID.CLAN_VEXILLUM_LIGHTBLUE, ItemID.CLAN_VEXILLUM_PINK};
		for (int id : vexillums)
		{
			Widget selected = selectedWidget(InterfaceID.Inventory.ITEMS, -1, id);
			for (MenuAction action : Arrays.asList(MenuAction.WIDGET_TARGET_ON_PLAYER, MenuAction.ITEM_USE_ON_PLAYER))
			{
				String player = RecruitmentGuard.recruitmentTarget("Use", action, selected, "Banned One", "Other Name");
				assertEquals("Banned One", player);
				assertEquals(RecruitmentGuard.recruitPopupWarningText("Banned One",
					RecruitmentGuard.matchingChapters(snapshot(), "Banned One")),
					RecruitmentGuard.recruitPopupWarningText(player, RecruitmentGuard.matchingChapters(snapshot(), player)));
				assertEquals("Banned One", RecruitmentGuard.recruitmentTarget("Use", action, selected, null,
					"<col=ff9040>Clan vexillum</col> -> <col=fff>Banned One</col> (level-126) [Holy Chaos]"));
			}
		}
		Widget child = selectedWidget(123, InterfaceID.Inventory.ITEMS, ItemID.CLAN_VEXILLUM_BLACK);
		assertEquals("Banned One", RecruitmentGuard.recruitmentTarget("Use", MenuAction.WIDGET_TARGET_ON_PLAYER,
			child, "Banned One", ""));
		assertNull(RecruitmentGuard.recruitPopupWarningText("Not Banned",
			RecruitmentGuard.matchingChapters(snapshot(), "Not Banned")));
	}

	@Test public void unrelatedSelectionsAndUseActionsDoNotTriggerRecruitmentWarning()
	{
		Widget vex = selectedWidget(InterfaceID.Inventory.ITEMS, -1, ItemID.CLAN_VEXILLUM_BLUE);
		Widget unrelated = selectedWidget(InterfaceID.Inventory.ITEMS, -1, 995);
		Widget spell = selectedWidget(123, 456, -1);
		Widget nonInventory = selectedWidget(123, 456, ItemID.CLAN_VEXILLUM_BLUE);
		for (MenuAction action : Arrays.asList(MenuAction.WIDGET_TARGET, MenuAction.ITEM_USE,
			MenuAction.WIDGET_TARGET_ON_NPC, MenuAction.WIDGET_TARGET_ON_WIDGET,
			MenuAction.WIDGET_TARGET_ON_GAME_OBJECT, MenuAction.WIDGET_TARGET_ON_GROUND_ITEM,
			MenuAction.PLAYER_FIRST_OPTION))
			assertNull(RecruitmentGuard.recruitmentTarget("Use", action, vex, "Banned One", "Banned One"));
		for (Widget selected : Arrays.asList(null, unrelated, spell, nonInventory))
			assertNull(RecruitmentGuard.recruitmentTarget("Use", MenuAction.WIDGET_TARGET_ON_PLAYER,
				selected, "Banned One", "Clan vexillum -> Banned One"));
		assertNull(RecruitmentGuard.recruitmentTarget("Use", MenuAction.WIDGET_TARGET_ON_PLAYER,
			vex, "Invalid#Name", "Banned One"));
	}

	private static Widget selectedWidget(int id, int parent, int item)
	{
		return (Widget)Proxy.newProxyInstance(Widget.class.getClassLoader(), new Class<?>[]{Widget.class},
			(proxy, method, args) -> {
				switch (method.getName())
				{
					case "getId": return id;
					case "getParentId": return parent;
					case "getItemId": return item;
					default: throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	@Test public void exactCaseInsensitiveNameAndAllMatchedChapters()
	{
		List<String> matches =
			RecruitmentGuard.matchingChapters(snapshot(), "banned   one");
		assertEquals(Arrays.asList("Holy Chaos", "Holy Empire"), matches);
		assertTrue(RecruitmentGuard.matchingChapters(snapshot(), "Banned").isEmpty());
		assertTrue(RecruitmentGuard.matchingChapters(snapshot(), "Not Banned").isEmpty());
		assertTrue(RecruitmentGuard.matchingChapters(null, "Banned One").isEmpty());
	}

	@Test public void keyMemberRecruitPopupUsesExactRequestedWording()
	{
		assertEquals("HOLY EMPIRE BAN-LIST WARNING\n\n"
						 + "Banned One is banned in:\nHoly Chaos\nHoly Empire\n\n"
						 + "Confirm their ban status before recruiting.",
					 RecruitmentGuard.recruitPopupWarningText(
						 "Banned One",
						 RecruitmentGuard.matchingChapters(snapshot(), "Banned One")));
		assertNull(RecruitmentGuard.recruitPopupWarningText("Not Banned",
																	  Collections.emptyList()));
		assertNull(RecruitmentGuard.recruitPopupWarningText(
			"Invalid#Name", Collections.singletonList("Holy Chaos")));
	}

	@Test public void warnedRecruitmentDisplaysChaptersOnlyToApprovedOfficer()
	{
		String matching = RecruitmentGuard.warningText(
			"Banned One", RecruitmentGuard.matchingChapters(snapshot(), "Banned One"),
			true);
		assertTrue(matching.contains("BAN-LIST WARNING"));
		assertTrue(matching.contains("Holy Chaos"));
		assertTrue(matching.contains("Holy Empire"));
		assertNull(
			"A verified non-match causes no false accusation",
			RecruitmentGuard.warningText("Not Banned", Collections.emptyList(), true));
		String hidden =
			RecruitmentGuard.warningText("Banned One", Collections.emptyList(), false);
		assertTrue(hidden.contains("could not be verified"));
		assertFalse(hidden.contains("Holy Chaos"));
		assertFalse(hidden.contains("is banned"));
		assertNull(RecruitmentGuard.recruitmentTarget("Recruit", "Invalid#Name",
																"Invalid#Name"));
	}
}
