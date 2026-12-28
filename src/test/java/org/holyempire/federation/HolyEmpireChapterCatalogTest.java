/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.Icon;
import org.junit.Test;
import static org.junit.Assert.*;

public class HolyEmpireChapterCatalogTest
{
	private static final String[] EXPECTED = {
		"Holy Empire",	"World 465",  "House of 465", "Holy Guard",	 "Holy Kingdom",
		"Sacred Order", "Holy Heart", "Six Shooters", "Cadia",		 "Holy Cow",
		"Holy Soul",	"Holy Calf",  "Holy Lights",  "Holy Smokes", "Sacred Blade",
		"Ultramarines", "Holy Chaos"};

	@Test public void bundledFallbackPreservesLegacyIdsAndClanChatAliases()
	{
		assertArrayEquals(new int[] {4586, 26050, 24957, 25581, 25023, 25200, 25714, 26631,
			26034, 25197, 25721, 25972, 25577, 24596, 24039, 25230}, WomDirectoryClient.GROUPS);
		assertArrayEquals(new String[] {"Holy Empire", "Holy Chaos", "Holy Guard", "Sacred Order",
			"Holy Heart", "Holy Soul", "Holy Lights", "Six Shooters", "Holy Smokes", "Holy Cow",
			"Holy Calf", "Sacred Blade", "Cadia", "House of 465", "World 465", "Holy Kingdom"}, WomDirectoryClient.CLANS);
		assertArrayEquals(new String[] {"Holy Empire", "Holy Chaos", "Holy Guard", "Sacred Order",
			"Holy Heart", "Holy Soul", "Holy Lights", "Six Shooters", "Holy Smokes", "Holy Cow",
			"Holy Calf", "Empire", "Cadia", "House of 465", "world 465", "holy kingdom"}, WomDirectoryClient.CLAN_CHATS);
	}

	@Test public void orderedChapterCardsAreUniqueAndComplete()
	{
		List<String> actual = new ArrayList<>();
		Set<String> unique = new HashSet<>();
		for (ChapterCatalog.Chapter chapter : ChapterCatalog.ORDERED)
		{
			actual.add(chapter.name);
			assertTrue("Duplicate chapter " + chapter.name, unique.add(chapter.name));
			assertFalse(chapter.subtitle().isEmpty());
			assertNotNull("Missing classpath icon " + chapter.iconKey,
						  getClass().getResource("/chapter-icons/" + chapter.iconKey + ".png"));
			assertEquals(32, EmpireAssets.chapterIcon(chapter.iconKey).getIconWidth());
		}
		assertArrayEquals(EXPECTED, actual.toArray(new String[0]));
	}

	@Test public void rosterSourceMappingIsUnchanged()
	{
		Set<String> supplied = new HashSet<>(Arrays.asList(WomDirectoryClient.CLANS));
		for (ChapterCatalog.Chapter chapter : ChapterCatalog.ORDERED)
		{
			assertEquals(!chapter.name.equals("Ultramarines"), chapter.hasWomRoster());
		}
		assertEquals(16, supplied.size());
		assertNull(ChapterCatalog.get("Unknown"));
		assertEquals("F2P friendly", ChapterCatalog.get("Ultramarines").subtitle());
		assertEquals("P2P only · EU/UK clan",
					 ChapterCatalog.get("House of 465").subtitle());
		assertEquals("P2P only · PvP clan", ChapterCatalog.get("Holy Guard").subtitle());
	}

	@Test public void properOsrsRankImagesAreBundled()
	{
		for (String role : Arrays.asList("owner", "deputy_owner", "tzkal", "vanguard", "brigadier",
										 "legend", "supervisor", "bronze", "captain"))
		{
			Icon icon = EmpireAssets.rankIcon(role);
			assertNotNull("Missing rank " + role, icon);
			assertTrue("Unexpected rank size " + role, icon.getIconWidth() > 0);
		}
		assertNull(EmpireAssets.rankIcon("unranked"));
		assertNull(EmpireAssets.rankIcon("custom_rank_with_no_known_icon"));
	}
}
