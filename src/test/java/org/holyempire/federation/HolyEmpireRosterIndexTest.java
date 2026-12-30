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
import java.util.Set;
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

	// Exercise the exact indexed entry points used by the panel.
	private static List<String> search(Map<String, List<String>> roster, String query)
	{
		return RosterIndex.searchIndexed(roster, Map.of(), query);
	}

	private static List<String> searchLinked(Map<String, List<String>> roster,
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters, String query)
	{
		return RosterIndex.searchIndexed(roster, RosterIndex.altLinks(chapters), query);
	}

	private static List<WomDirectoryClient.ChapterMember> searchChapter(
		List<WomDirectoryClient.ChapterMember> ranked, String query,
		Map<String, List<String>> roster, Map<String, List<WomDirectoryClient.ChapterMember>> chapters)
	{
		return RosterIndex.searchChapterIndexed(ranked, query, roster, RosterIndex.altLinks(chapters));
	}

	@Test public void cachedLinksRemainImmutableAndOnlyDirectFamiliesAreExpanded()
	{
		Map<String, List<String>> roster = Map.of("Alpha", List.of("Holy Empire"),
			"Beta", List.of("Holy Empire"), "Gamma", List.of("Holy Empire"));
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters = new HashMap<>();
		chapters.put("Holy Empire", List.of(
			new WomDirectoryClient.ChapterMember("Beta", "bronze", true, "Alpha"),
			new WomDirectoryClient.ChapterMember("Gamma", "bronze", true, "Beta")));
		Map<String, String> links = RosterIndex.altLinks(chapters);
		assertEquals(Map.of("beta", "alpha", "gamma", "beta"), links);
		assertThrows(UnsupportedOperationException.class, () -> links.put("new", "alpha"));
		assertEquals(List.of("Alpha", "Beta"), RosterIndex.searchIndexed(roster, links, "Alpha"));
		assertEquals(List.of("Beta", "Gamma"), RosterIndex.searchIndexed(roster, links, "Gamma"));
		assertEquals(List.of("Alpha", "Beta", "Gamma"), RosterIndex.searchIndexed(roster, links, "Beta"));
		assertEquals(Set.of("alpha", "beta"), RosterIndex.matchingKeys(roster, links, "alpha"));
		assertEquals(Set.of("beta"), RosterIndex.matchingKeys(
			Map.of("Beta", List.of("Holy Empire")), links, "alpha"));
		chapters.clear();
		assertEquals(List.of("Alpha", "Beta"), RosterIndex.searchIndexed(roster, links, "Alpha"));
		assertEquals(List.of("Alpha"), RosterIndex.searchIndexed(roster, RosterIndex.altLinks(chapters), "Alpha"));
	}

	@Test public void searchingMainOrAnyAltFindsTheEntireVerifiedFamily()
	{
		List<String> expected = Arrays.asList("erhva", "harohad", "second alt");
		assertEquals(expected, searchLinked(
			linkedRoster(), linkedChapters(), "Erhva"));
		assertEquals(expected, searchLinked(
			linkedRoster(), linkedChapters(), "Harohad"));
		assertEquals(expected, searchLinked(
			linkedRoster(), linkedChapters(), "second alt"));
		assertEquals(expected, searchLinked(
			linkedRoster(), linkedChapters(), "ERH"));
		assertEquals(Collections.singletonList("unrelated"),
			searchLinked(linkedRoster(), linkedChapters(), "unrelated"));
		assertEquals(Collections.emptyList(), searchLinked(
			linkedRoster(), linkedChapters(), "deputy_owner"));
	}

	@Test public void chapterSearchIncludesOnlyRelativesInSelectedChapter()
	{
		List<WomDirectoryClient.ChapterMember> chapter = linkedChapters().get("Holy Chaos");
		assertEquals("Harohad", searchChapter(
			chapter, "Erhva", linkedRoster(), linkedChapters()).get(0).name);
		assertEquals(1, searchChapter(
			chapter, "Erhva", linkedRoster(), linkedChapters()).size());
		assertEquals("Erhva", searchChapter(
			linkedChapters().get("Holy Empire"), "Harohad",
			linkedRoster(), linkedChapters()).get(0).name);
	}

	@Test public void absentMainCanBeSearchedByItsServerAttestedAltOfName()
	{
		Map<String, List<String>> roster = linkedRoster();
		roster.remove("erhva");
		assertEquals(Arrays.asList("harohad", "second alt"),
			searchLinked(roster, linkedChapters(), "erhva"));
	}

	@Test public void conflictingAltOwnershipIsNotUsedForLinkedSearch()
	{
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters = linkedChapters();
		chapters.put("Contradictory", List.of(
			new WomDirectoryClient.ChapterMember("Harohad", "bronze", true, "Unrelated")));
		assertEquals(Arrays.asList("erhva", "second alt"),
			searchLinked(linkedRoster(), chapters, "Erhva"));
		assertEquals(Collections.singletonList("harohad"),
			searchLinked(linkedRoster(), chapters, "Harohad"));
	}

	@Test public void globalSearchFindsPlayersAcrossCCs()
	{
		assertEquals(Collections.singletonList("gamma"),
					 search(sample(), "GAM"));
	}

	@Test public void globalSearchOnlyMatchesPlayerNames()
	{
		assertEquals(Collections.emptyList(), search(sample(), "CaDiA"));
		assertEquals(Collections.emptyList(), search(sample(), "World 465"));
		assertEquals(Collections.emptyList(), search(sample(), "Holy"));
		Map<String, List<String>> names = sample();
		names.put("holy spartan", Collections.singletonList("Cadia"));
		assertEquals(Collections.singletonList("holy spartan"),
					 search(names, "holy"));
	}

	@Test public void emptyQuerySearchesWholeRoster()
	{
		assertEquals(Arrays.asList("alpha", "beta", "gamma"),
					 search(sample(), ""));
	}

	@Test public void eachCCContainsOnlyItsOwnMembers()
	{
		assertEquals(Collections.singletonList("alpha"),
					 RosterIndex.inClan(sample(), "Holy Empire"));
		assertEquals(Collections.singletonList("alpha"),
					 RosterIndex.inClan(sample(), "Cadia"));
		assertEquals(Collections.emptyList(), RosterIndex.inClan(sample(), "Holy Soul"));
	}

	@Test public void aPlayerInMultipleChaptersStillAppearsOnce()
	{
		assertEquals(Collections.singletonList("alpha"),
					 search(sample(), "alpha"));
		assertEquals(Collections.emptyList(),
					 search(sample(), "Holy Empire"));
	}

	@Test public void matchingKeysNormalizeOnceWithoutLosingDisplayNamesOrBlankQuery()
	{
		Map<String, List<String>> roster = Map.of("Alpha Player", List.of("Holy Empire"),
			"Beta_Player", List.of("Holy Chaos"), "Zed", List.of("Holy Guard"));
		Map<String, String> links = Map.of("beta player", "alpha player");
		assertEquals(Set.of("alpha player", "beta player"), RosterIndex.matchingKeys(roster, links, "alpha"));
		assertEquals(Set.of("alpha player", "beta player", "zed"), RosterIndex.matchingKeys(roster, links, ""));
		assertEquals(List.of("Alpha Player", "Beta_Player"), RosterIndex.searchIndexed(roster, links, "alpha"));
	}

	@Test public void matchingFamiliesDoNotIncludeUnrelatedOrUnlistedNames()
	{
		Map<String, List<String>> roster = Map.of("First Alt", List.of("Holy Empire"),
			"Second_Alt", List.of("Holy Chaos"), "Unrelated", List.of("Holy Guard"),
			"Nested Alt", List.of("Holy Empire"));
		Map<String, String> links = Map.of("first alt", "off roster main", "second alt", "off roster main",
			"third alt", "off roster main", "nested alt", "second alt");
		assertEquals(Set.of("first alt", "second alt"), RosterIndex.matchingKeys(roster, links, "off roster"));
		assertEquals(List.of("First Alt", "Second_Alt"), RosterIndex.searchIndexed(roster, links, "third alt"));
		assertEquals(Set.of("unrelated"), RosterIndex.matchingKeys(roster, links, "unrelated"));
		assertEquals(Set.of(), RosterIndex.matchingKeys(roster, links, "missing"));
	}

	@Test public void canonicalChapterSearchDoesNotIterateTheEmpireRoster()
	{
		Map<String, List<String>> roster = new HashMap<>(linkedRoster())
		{
			@Override public Set<String> keySet()
			{
				throw new AssertionError("Canonical chapter search must not scan the Empire roster");
			}
		};
		var chapters = linkedChapters();
		var ranked = chapters.get("Holy Chaos");
		assertEquals(List.of(ranked.get(0)), searchChapter(ranked, "Erhva", roster, chapters));
		assertEquals(ranked, searchChapter(ranked, "bronze", roster, chapters));
	}

	@Test public void chapterSearchRetainsNoncanonicalMembershipFallback()
	{
		var chapters = linkedChapters();
		var ranked = chapters.get("Holy Chaos");
		Map<String, List<String>> roster = Map.of("HAROHAD", List.of("Holy Chaos"));
		assertEquals(List.of(ranked.get(0)), searchChapter(ranked, "Erhva", roster, chapters));
		assertEquals(List.of(), searchChapter(ranked, "Unrelated", roster, chapters));
		assertEquals(ranked, searchChapter(ranked, "bronze", roster, chapters));
	}

	@Test public void cachedChapterKeysRetainNameAndRankSearch()
	{
		var main = new WomDirectoryClient.ChapterMember("MAIN_Player", "deputy_owner", false, "");
		var alt = new WomDirectoryClient.ChapterMember("ALT\u00a0PLAYER", "tzkal", true, "MAIN_Player");
		var unranked = new WomDirectoryClient.ChapterMember("Other-Player", null, false, "");
		var ranked = List.of(main, alt, unranked);
		var chapters = Map.of("Holy Empire", ranked);
		Map<String, List<String>> roster = Map.of("main player", List.of("Holy Empire"),
			"alt player", List.of("Holy Empire"), "other player", List.of("Holy Empire"));
		var links = RosterIndex.altLinks(chapters);
		for (var member : ranked)
		{
			assertEquals(WomDirectoryClient.normalize(member.name), member.nameKey);
			assertEquals(WomDirectoryClient.normalize(member.readableRank()), member.rankKey);
		}
		assertEquals(List.of(main, alt), RosterIndex.searchChapterIndexed(ranked, "main player", roster, links));
		assertEquals(List.of(alt), RosterIndex.searchChapterIndexed(ranked, "TZKAL", roster, links));
		assertEquals(List.of(main), RosterIndex.searchChapterIndexed(ranked, "Deputy Owner", roster, links));
		assertEquals(List.of(unranked), RosterIndex.searchChapterIndexed(ranked, "unranked", roster, links));
		assertSame(alt, ChapterRankIndex.find(ChapterRankIndex.build(chapters), "Holy Empire", "Alt_Player"));
	}
}
