/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class HolyEmpireRosterIndex
{
	private HolyEmpireRosterIndex()
	{
	}

	static List<String> search(Map<String, List<String>> roster, String query)
	{
		String normalized = WomDirectoryClient.normalize(query);
		List<String> found = new ArrayList<>();
		for (Map.Entry<String, List<String>> e : roster.entrySet())
		{
			if (normalized.isEmpty() ||
				WomDirectoryClient.normalize(e.getKey()).contains(normalized))
			{
				found.add(e.getKey());
			}
		}
		found.sort(String.CASE_INSENSITIVE_ORDER);
		return found;
	}

	/**
	 * Expand name-only searches through the attested altOf information carried
	 * by WOM chapter rosters. Never infer ownership from rank, Discord role,
	 * chapter affiliation, or similar names.
	 *
	 * A group contains one main and every alternate pointing to that main.
	 * Conflicting main declarations for the same alternate are ignored.
	 * The main name can be searched even if it isn't currently on a roster,
	 * but only actual WOM-listed characters are returned.
	 */
	static List<String> searchLinked(Map<String, List<String>> roster,
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters, String query)
	{
		String normalized = WomDirectoryClient.normalize(query);
		if (normalized.isEmpty() || chapters == null || chapters.isEmpty())
		{
			return search(roster, query);
		}

		Map<String, String> altToMain = new HashMap<>();
		Set<String> contradictory = new HashSet<>();
		for (List<WomDirectoryClient.ChapterMember> members : chapters.values())
		{
			if (members == null)
				continue;
			for (WomDirectoryClient.ChapterMember member : members)
			{
				if (!member.alt || member.altOf.isEmpty())
					continue;
				String alt = WomDirectoryClient.normalize(member.name);
				String main = WomDirectoryClient.normalize(member.altOf);
				if (alt.isEmpty() || main.isEmpty() || alt.equals(main))
					continue;
				String previous = altToMain.putIfAbsent(alt, main);
				if (previous != null && !previous.equals(main))
					contradictory.add(alt);
			}
		}
		for (String conflict : contradictory)
			altToMain.remove(conflict);
		Map<String, Set<String>> families = new HashMap<>();
		for (Map.Entry<String, String> entry : altToMain.entrySet())
		{
			Set<String> family = families.computeIfAbsent(entry.getValue(),
				ignored -> new LinkedHashSet<>());
			family.add(entry.getKey());
			family.add(entry.getValue());
		}
		Set<String> included = new HashSet<>();
		for (String name : roster.keySet())
		{
			if (WomDirectoryClient.normalize(name).contains(normalized))
				included.add(WomDirectoryClient.normalize(name));
		}
		for (Set<String> family : families.values())
		{
			if (family.stream().anyMatch(name -> name.contains(normalized)))
				included.addAll(family);
		}
		List<String> found = new ArrayList<>();
		for (String name : roster.keySet())
		{
			if (included.contains(WomDirectoryClient.normalize(name)))
				found.add(name);
		}
		found.sort(String.CASE_INSENSITIVE_ORDER);
		return found;
	}

	/** Keep the original WOM rank order and limit results to the selected CC. */
	static List<WomDirectoryClient.ChapterMember> searchChapter(
		List<WomDirectoryClient.ChapterMember> ranked, String query,
		Map<String, List<String>> roster,
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters)
	{
		String needle = WomDirectoryClient.normalize(query);
		if (needle.isEmpty())
			return new ArrayList<>(ranked);
		Set<String> related = new HashSet<>();
		for (String name : searchLinked(roster, chapters, query))
			related.add(WomDirectoryClient.normalize(name));
		List<WomDirectoryClient.ChapterMember> result = new ArrayList<>();
		for (WomDirectoryClient.ChapterMember member : ranked)
		{
			if (related.contains(WomDirectoryClient.normalize(member.name)) ||
				WomDirectoryClient.normalize(member.readableRank()).contains(needle))
				result.add(member);
		}
		return result;
	}

	static List<WomDirectoryClient.ChapterMember>
	searchChapter(List<WomDirectoryClient.ChapterMember> ranked, String query)
	{
		String needle = WomDirectoryClient.normalize(query);
		if (needle.isEmpty())
		{
			return new ArrayList<>(ranked);
		}
		List<WomDirectoryClient.ChapterMember> found = new ArrayList<>();
		for (WomDirectoryClient.ChapterMember member : ranked)
		{
			if (WomDirectoryClient.normalize(member.name).contains(needle) ||
				WomDirectoryClient.normalize(member.readableRank()).contains(needle))
			{
				found.add(member);
			}
		}
		// Preserve WOM rank order when searching.
		return found;
	}

	static List<String> inClan(Map<String, List<String>> roster, String clan)
	{
		List<String> found = new ArrayList<>();
		for (Map.Entry<String, List<String>> e : roster.entrySet())
		{
			if (e.getValue().contains(clan))
			{
				found.add(e.getKey());
			}
		}
		found.sort(String.CASE_INSENSITIVE_ORDER);
		return found;
	}
}
