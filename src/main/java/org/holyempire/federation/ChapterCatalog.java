/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** Presentation order and descriptions; WOM GROUPS/CLANS remain indexed by their existing IDs. */
final class ChapterCatalog
{
	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Chapter
	{
		final int groupId;
		final String name;
		final String clanChat;
		final String iconKey;
		final String access;
		final String detail;
		final int order;
		final String iconSha256;

		Chapter(int groupId, String name, String clanChat, String iconKey, String access,
				String detail, int order)
		{
			this(groupId, name, clanChat, iconKey, access, detail, order, null);
		}


		boolean hasWomRoster()
		{
			return groupId > 0;
		}

		String subtitle()
		{
			return detail.isEmpty() ? access : access + " · " + detail;
		}
	}

	static final List<String[]> FALLBACK_ROWS = BundledTables.rows("chapters.tsv", 7);
	static final List<Chapter> DEFAULT_ORDERED = FALLBACK_ROWS.stream()
		.sorted(java.util.Comparator.comparingInt(row -> Integer.parseInt(row[6])))
		.map(row -> new Chapter(Integer.parseInt(row[0]), row[1], row[2], row[3], row[4], row[5], 0))
		.collect(java.util.stream.Collectors.toUnmodifiableList());

	static volatile List<Chapter> ORDERED = DEFAULT_ORDERED;

	static void update(ChapterDirectory directory)
	{
		ORDERED = directory.ordered;
	}

	private ChapterCatalog()
	{
	}

	static Chapter get(String name)
	{
		for (Chapter chapter : ORDERED)
		{
			if (chapter.name.equals(name))
			{
				return chapter;
			}
		}
		return null;
	}
}
