/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class HolyEmpireRosterIndexTest
{
	private Map<String, List<String>> sample()
	{
		Map<String, List<String>> roster = new HashMap<>();
		roster.put("alpha", Arrays.asList("Holy Empire", "Cadia"));
		roster.put("beta", Collections.singletonList("Holy Chaos"));
		roster.put("gamma", Collections.singletonList("World 465"));
		return roster;
	}

	private static Map<String, List<String>> linkedRoster()
	{
		Map<String, List<String>> roster = new HashMap<>();
		roster.put("erhva", Collections.singletonList("Holy Empire"));
		roster.put("harohad", Collections.singletonList("Holy Chaos"));
		roster.put("second alt", Collections.singletonList("World 465"));
		roster.put("unrelated", Collections.singletonList("Holy Chaos"));
		return roster;
	}

	private static Map<String, List<WomDirectoryClient.ChapterMember>> linkedChapters()
	{
		Map<String, List<WomDirectoryClient.ChapterMember>> groups = new HashMap<>();
		groups.put("Holy Empire", List.of(
			new WomDirectoryClient.ChapterMember("Erhva", "deputy_owner", false, "")));
		groups.put("Holy Chaos", List.of(
			new WomDirectoryClient.ChapterMember("Harohad", "bronze", true, "Erhva"),
			new WomDirectoryClient.ChapterMember("Unrelated", "bronze", false, "")));
		groups.put("World 465", List.of(
			new WomDirectoryClient.ChapterMember("Second Alt", "bronze", true, "Erhva")));
		return groups;
	}

	@Test public void searchingMainOrAnyAltFindsTheEntireVerifiedFamily()
	{
		List<String> expected = Arrays.asList("erhva", "harohad", "second alt");
		assertEquals(expected, HolyEmpireRosterIndex.searchLinked(
			linkedRoster(), linkedChapters(), "Erhva"));
		assertEquals(expected, HolyEmpireRosterIndex.searchLinked(
			linkedRoster(), linkedChapters(), "Harohad"));
		assertEquals(expected, HolyEmpireRosterIndex.searchLinked(
			linkedRoster(), linkedChapters(), "second alt"));
		assertEquals(expected, HolyEmpireRosterIndex.searchLinked(
			linkedRoster(), linkedChapters(), "ERH"));
		assertEquals(Collections.singletonList("unrelated"),
			HolyEmpireRosterIndex.searchLinked(linkedRoster(), linkedChapters(), "unrelated"));
		assertEquals(Collections.emptyList(), HolyEmpireRosterIndex.searchLinked(
			linkedRoster(), linkedChapters(), "deputy_owner"));
	}

	@Test public void chapterSearchIncludesOnlyRelativesInSelectedChapter()
	{
		List<WomDirectoryClient.ChapterMember> chapter = linkedChapters().get("Holy Chaos");
		assertEquals("Harohad", HolyEmpireRosterIndex.searchChapter(
			chapter, "Erhva", linkedRoster(), linkedChapters()).get(0).name);
		assertEquals(1, HolyEmpireRosterIndex.searchChapter(
			chapter, "Erhva", linkedRoster(), linkedChapters()).size());
		assertEquals("Erhva", HolyEmpireRosterIndex.searchChapter(
			linkedChapters().get("Holy Empire"), "Harohad",
			linkedRoster(), linkedChapters()).get(0).name);
	}

	@Test public void absentMainCanBeSearchedByItsServerAttestedAltOfName()
	{
		Map<String, List<String>> roster = linkedRoster();
		roster.remove("erhva");
		assertEquals(Arrays.asList("harohad", "second alt"),
			HolyEmpireRosterIndex.searchLinked(roster, linkedChapters(), "erhva"));
	}

	@Test public void conflictingAltOwnershipIsNotUsedForLinkedSearch()
	{
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters = linkedChapters();
		chapters.put("Contradictory", List.of(
			new WomDirectoryClient.ChapterMember("Harohad", "bronze", true, "Unrelated")));
		assertEquals(Arrays.asList("erhva", "second alt"),
			HolyEmpireRosterIndex.searchLinked(linkedRoster(), chapters, "Erhva"));
		assertEquals(Collections.singletonList("harohad"),
			HolyEmpireRosterIndex.searchLinked(linkedRoster(), chapters, "Harohad"));
	}

	@Test public void globalSearchFindsPlayersAcrossCCs()
	{
		assertEquals(Collections.singletonList("gamma"),
					 HolyEmpireRosterIndex.search(sample(), "GAM"));
	}

	@Test public void globalSearchOnlyMatchesPlayerNames()
	{
		assertEquals(Collections.emptyList(), HolyEmpireRosterIndex.search(sample(), "CaDiA"));
		assertEquals(Collections.emptyList(), HolyEmpireRosterIndex.search(sample(), "World 465"));
		assertEquals(Collections.emptyList(), HolyEmpireRosterIndex.search(sample(), "Holy"));
		Map<String, List<String>> names = sample();
		names.put("holy spartan", Collections.singletonList("Cadia"));
		assertEquals(Collections.singletonList("holy spartan"),
					 HolyEmpireRosterIndex.search(names, "holy"));
	}

	@Test public void emptyQuerySearchesWholeRoster()
	{
		assertEquals(Arrays.asList("alpha", "beta", "gamma"),
					 HolyEmpireRosterIndex.search(sample(), ""));
	}

	@Test public void eachCCContainsOnlyItsOwnMembers()
	{
		assertEquals(Collections.singletonList("alpha"),
					 HolyEmpireRosterIndex.inClan(sample(), "Holy Empire"));
		assertEquals(Collections.singletonList("alpha"),
					 HolyEmpireRosterIndex.inClan(sample(), "Cadia"));
		assertEquals(Collections.emptyList(), HolyEmpireRosterIndex.inClan(sample(), "Holy Soul"));
	}

	@Test public void aPlayerInMultipleChaptersStillAppearsOnce()
	{
		assertEquals(Collections.singletonList("alpha"),
					 HolyEmpireRosterIndex.search(sample(), "alpha"));
		assertEquals(Collections.emptyList(),
					 HolyEmpireRosterIndex.search(sample(), "Holy Empire"));
	}
}
