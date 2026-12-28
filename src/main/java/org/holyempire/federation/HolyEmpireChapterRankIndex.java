/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.holyempire.federation.WomDirectoryClient.ChapterMember;

/** Indexed rank lookup avoids a linear roster scan for every global search result. */
final class HolyEmpireChapterRankIndex
{
	private HolyEmpireChapterRankIndex()
	{
	}

	static Map<String, Map<String, ChapterMember>>
	build(Map<String, List<ChapterMember>> chapters)
	{
		Map<String, Map<String, ChapterMember>> indexed = new HashMap<>();
		for (Map.Entry<String, List<ChapterMember>> chapter :
			 chapters.entrySet())
		{
			Map<String, ChapterMember> names = new LinkedHashMap<>();
			for (ChapterMember member : chapter.getValue())
			{
				names.putIfAbsent(WomDirectoryClient.normalize(member.name), member);
			}
			indexed.put(chapter.getKey(), Collections.unmodifiableMap(names));
		}
		return Collections.unmodifiableMap(indexed);
	}

	static ChapterMember
	find(Map<String, Map<String, ChapterMember>> index, String chapter,
		 String name)
	{
		return index.getOrDefault(chapter, Collections.emptyMap())
			.get(WomDirectoryClient.normalize(name));
	}
}
