/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import static com.google.common.base.Strings.isNullOrEmpty;

/**
 * Login-scoped, chapter-scoped notification gate for officers.
 * A zero-entry chapter with a snapshot is synchronized; missing metadata is
 * not. Failed/private-directory network requests must never be reported as
 * proof of a missing sync.
 */
final class FederationBanLoginReminder
{
	static final String MESSAGE =
		"Holy Empire: Your chapter's ban-list is not synchronized. Open Clans > "
		+ "Settings > Bans and click Sync Ban List.";

	private String account = "";
	private String chapter = "";
	private long generation = -1;
	private boolean claimed;
	private boolean synced;

	synchronized void reset()
	{
		account = "";
		chapter = "";
		generation = -1;
		claimed = false;
		synced = false;
	}

	synchronized boolean claim(String name, long currentGeneration, String currentChapter)
	{
		if (isNullOrEmpty(name) || isNullOrEmpty(currentChapter) || FederationBanRegistry.officialChapter(currentChapter) == null)
		{
			return false;
		}
		if (!same(name, currentGeneration, currentChapter))
		{
			account = name;
			chapter = currentChapter;
			generation = currentGeneration;
			claimed = false;
			synced = false;
		}
		if (claimed)
		{
			return false;
		}
		claimed = true;
		return true;
	}

	synchronized boolean shouldDeliver(String name, long currentGeneration, String currentChapter)
	{
		return claimed && !synced && same(name, currentGeneration, currentChapter);
	}

	synchronized void synced(String name, long currentGeneration, String currentChapter)
	{
		if (same(name, currentGeneration, currentChapter))
		{
			synced = true;
		}
	}

	private boolean same(String name, long currentGeneration, String currentChapter)
	{
		return generation == currentGeneration && account.equals(name) &&
			chapter.equals(currentChapter);
	}

	static boolean lacksConfirmedSync(FederationBanDirectoryClient.Snapshot data, String chapter)
	{
		String recognized = FederationBanRegistry.officialChapter(chapter);
		return data != null && recognized != null && !data.chapters.containsKey(recognized);
	}
}
