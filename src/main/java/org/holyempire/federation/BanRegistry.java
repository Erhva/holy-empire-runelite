/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.holyempire.federation.WomDirectoryClient.normalize;

/** Local, user-initiated evidence snapshots; no HTTP or automatic uploads. */
final class BanRegistry
{
	static final int MAX_PER_CHAPTER = 100;

	static final class Snapshot
	{
		final String chapter;
		final String timestamp;
		final String source;
		final List<String> names;

		Snapshot(String chapter, String timestamp, String source, List<String> names)
		{
			this.chapter = chapter;
			this.timestamp = timestamp;
			this.source = source;
			this.names = Collections.unmodifiableList(new ArrayList<>(names));
		}
	}

	private final Map<String, Snapshot> snapshots = new LinkedHashMap<>();

	static String officialChapter(String raw)
	{
		for (ChapterCatalog.Chapter chapter : ChapterCatalog.ORDERED)
		{
			if (normalize(chapter.name)
					.equals(normalize(raw)))
			{
				return chapter.name;
			}
		}
		return null;
	}

	static String validName(String raw)
	{
		if (raw == null)
		{
			return null;
		}
		String cleaned = raw.replace('\u00a0', ' ').trim().replaceAll(" +", " ");
		return cleaned.matches("[A-Za-z0-9 _-]{1,12}") &&
			normalize(cleaned).matches("[a-z0-9 ]{1,12}") ? cleaned : null;
	}

	static Snapshot fromVisibleWidget(String chapter, List<String> rawNames, Instant capturedAt)
	{
		String canonical = officialChapter(chapter);
		if (canonical == null)
		{
			throw new IllegalArgumentException(
				"The active clan is not a configured Holy Empire chapter.");
		}
		if (rawNames == null)
		{
			throw new IllegalArgumentException("Ban-list entries are unavailable.");
		}
		Map<String, String> names = new LinkedHashMap<>();
		for (String raw : rawNames)
		{
			String name = validName(raw);
			if (name != null)
			{
				names.putIfAbsent(normalize(name), name);
			}
		}
		if (names.isEmpty() &&
			rawNames.stream().anyMatch(value -> value != null && !value.trim().isEmpty()))
		{
			throw new IllegalArgumentException("Ban-list entries could not be read.");
		}
		// An explicitly captured empty widget is authoritative and replaces
		// the previous chapter snapshot when synced by an officer.
		if (names.size() > MAX_PER_CHAPTER)
		{
			throw new IllegalArgumentException(
				"Unexpected number of ban-list entries; capture was rejected.");
		}
		return new Snapshot(canonical, capturedAt.toString(), "LIVE_WIDGET",
							new ArrayList<>(names.values()));
	}

	synchronized void put(Snapshot snapshot)
	{
		snapshots.put(snapshot.chapter, snapshot);
	}

	/** Do not carry private captures across account changes or logout. */
	synchronized void clear()
	{
		snapshots.clear();
	}

	synchronized int total()
	{
		int sum = 0;
		for (Snapshot s : snapshots.values())
		{
			sum += s.names.size();
		}
		return sum;
	}

	synchronized int chapterCount()
	{
		return snapshots.size();
	}

	synchronized List<String> matches(String rsn)
	{
		String normalized = normalize(rsn);
		if (validName(rsn) == null)
		{
			return Collections.emptyList();
		}
		List<String> matches = new ArrayList<>();
		for (Snapshot s : snapshots.values())
		{
			for (String entry : s.names)
			{
				if (normalize(entry).equals(normalized))
				{
					matches.add(s.chapter + " (" + s.timestamp + ", " + s.source + ")");
					break;
				}
			}
		}
		return Collections.unmodifiableList(matches);
	}

}
