/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.*;

public class WomChapterRosterTest
{
	private JsonObject member(String name, String rank)
	{
		JsonObject m = new JsonObject();
		JsonObject player = new JsonObject();
		player.addProperty("displayName", name);
		m.add("player", player);
		if (rank != null)
		{
			m.addProperty("role", rank);
		}
		return m;
	}

	@Test public void ownerFirstAndChapterSpecificRankOrder()
	{
		JsonObject group = new JsonObject();
		group.addProperty("id", 4586);
		JsonArray members = new JsonArray();
		members.add(member("Low Member", "bronze"));
		members.add(member("Staff Member", "captain"));
		members.add(member("Owner Member", "owner"));
		members.add(member("Top Member", "deputy_owner"));
		group.add("memberships", members);
		Map<String, Set<String>> merged = new HashMap<>();
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters = new HashMap<>();
		try
		{
			WomDirectoryClient.mergeGroup(group, WomDirectoryClient.GROUPS[0], WomDirectoryClient.CLANS[0], merged, chapters);
		}
		catch (java.io.IOException e)
		{
			throw new AssertionError(e);
		}
		List<WomDirectoryClient.ChapterMember> ordered = chapters.get("Holy Empire");
		assertEquals(4, ordered.size());
		assertEquals("Owner Member", ordered.get(0).name);
		assertEquals("Staff Member", ordered.get(2).name);
		assertEquals("Deputy Owner", ordered.get(3).readableRank());
		assertEquals("Bronze", ordered.get(1).readableRank());
	}

	@Test public void markedAltPreservesNativeWomBronzeRank() throws Exception
	{
		JsonObject group = new JsonObject();
		group.addProperty("id", 26050);
		JsonArray roster = new JsonArray();
		JsonObject harohad = member("Harohad", "bronze");
		harohad.addProperty("alt", true);
		harohad.addProperty("altOf", "Erhva");
		roster.add(harohad);
		roster.add(member("Other Member", "bronze"));
		group.add("memberships", roster);
		Map<String, Set<String>> merged = new HashMap<>();
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters = new HashMap<>();
		WomDirectoryClient.mergeGroup(group, WomDirectoryClient.GROUPS[1], WomDirectoryClient.CLANS[1], merged, chapters);
		List<WomDirectoryClient.ChapterMember> result = chapters.get("Holy Chaos");
		assertEquals(2, result.size());
		assertEquals("Harohad", result.get(0).name);
		assertTrue(result.get(0).alt);
		assertEquals("Erhva", result.get(0).altOf);
		assertEquals("Alt of Erhva", result.get(0).altSubtitle());
		assertEquals("Bronze", result.get(0).readableRank());
		assertFalse(result.get(1).alt);
	}

	@Test public void legacyAltMarkerWithoutMainGetsNeutralSubtitle() throws Exception
	{
		JsonObject group = new JsonObject();
		group.addProperty("id", 26050);
		JsonArray roster = new JsonArray();
		JsonObject legacy = member("Legacy Alt", "bronze");
		legacy.addProperty("alt", true);
		roster.add(legacy);
		group.add("memberships", roster);
		Map<String, Set<String>> members = new HashMap<>();
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters = new HashMap<>();
		WomDirectoryClient.mergeGroup(group, WomDirectoryClient.GROUPS[1], WomDirectoryClient.CLANS[1], members, chapters);
		assertEquals("Alt", chapters.get("Holy Chaos").get(0).altSubtitle());
	}

	@Test(expected=java.io.IOException.class)
	public void altMainCannotContainMarkup() throws Exception
	{
		JsonObject group = new JsonObject();
		group.addProperty("id", 26050);
		JsonArray roster = new JsonArray();
		JsonObject invalid = member("Harohad", "bronze");
		invalid.addProperty("alt", true);
		invalid.addProperty("altOf", "<script>");
		roster.add(invalid);
		group.add("memberships", roster);
		WomDirectoryClient.mergeGroup(group, WomDirectoryClient.GROUPS[1], WomDirectoryClient.CLANS[1], new HashMap<>(), new HashMap<>());
	}

	@Test public void nullRankIsStillVisible()
	{
		assertEquals("Unranked",
					 new WomDirectoryClient.ChapterMember("Someone", "unranked", false, "").readableRank());
	}

	@Test public void chapterSearchPreservesRankOrder()
	{
		List<WomDirectoryClient.ChapterMember> members =
			Arrays.asList(new WomDirectoryClient.ChapterMember("Owner", "owner", false, ""),
						  new WomDirectoryClient.ChapterMember("Deputy One", "deputy_owner", false, ""),
						  new WomDirectoryClient.ChapterMember("Deputy Two", "deputy_owner", false, ""),
						  new WomDirectoryClient.ChapterMember("Bronze User", "bronze", false, ""));
		Map<String, List<String>> roster = new HashMap<>();
		for (WomDirectoryClient.ChapterMember member : members)
			roster.put(member.name, List.of("Holy Empire"));
		List<WomDirectoryClient.ChapterMember> found =
			RosterIndex.searchChapterIndexed(members, "deputy", roster, Map.of());
		assertEquals(2, found.size());
		assertEquals("Deputy One", found.get(0).name);
		assertEquals("Deputy Two", found.get(1).name);
		assertEquals(1, RosterIndex.searchChapterIndexed(members, "bronze user", roster, Map.of()).size());
	}

	@Test public void chatsStayAlignedWithAll16Groups()
	{
		assertEquals(WomDirectoryClient.GROUPS.length, WomDirectoryClient.CLANS.length);
		assertEquals(WomDirectoryClient.GROUPS.length, WomDirectoryClient.CLAN_CHATS.length);
		assertEquals("holy kingdom", WomDirectoryClient.CLAN_CHATS[15]);
	}
	@Test public void rosterFallbackAndAltValidationRetainStrictTypes() throws Exception
	{
		JsonObject group = new JsonObject();
		group.addProperty("id", 26050);
		JsonArray roster = new JsonArray();
		JsonObject record = member("Ignored", "bronze");
		JsonObject player = record.getAsJsonObject("player");
		player.add("displayName", com.google.gson.JsonNull.INSTANCE);
		player.addProperty("username", "Fallback");
		record.addProperty("alt", "true");
		roster.add(record);
		group.add("memberships", roster);
		Map<String, Set<String>> merged = new HashMap<>();
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters = new HashMap<>();
		WomDirectoryClient.mergeGroup(group, 26050, "Holy Chaos", merged, chapters);
		assertEquals("Fallback", chapters.get("Holy Chaos").get(0).name);
		assertFalse(chapters.get("Holy Chaos").get(0).alt);
		record.addProperty("altOf", "Main");
		assertThrows(java.io.IOException.class, () -> WomDirectoryClient.mergeGroup(group, 26050, "Holy Chaos", new HashMap<>(), new HashMap<>()));
		record.addProperty("alt", true);
		WomDirectoryClient.mergeGroup(group, 26050, "Holy Chaos", new HashMap<>(), chapters);
		assertEquals("Alt of Main", chapters.get("Holy Chaos").get(0).altSubtitle());
	}

}
