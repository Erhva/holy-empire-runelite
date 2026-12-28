/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Prefix our rank icon before the player name; retain existing native and Guest Indicators icons. */
final class FederationMenuRankIcons
{
	private static final Pattern OLD_INSIDE_BRACKET =
		Pattern.compile("( <col=[0-9a-fA-F]{6}>\\[)<img=([0-9]+)> ?");

	private static final Pattern LEADING_TAG =
		Pattern.compile("<(?:img=([0-9]+)|col=[0-9a-fA-F]+|/col)>");

	private FederationMenuRankIcons()
	{
	}

	/** Existing foreign rank icons take priority, including color-wrapped prefixes. */
	static boolean hasNativeRankIcon(String text, Set<Integer> owned)
	{
		if (text == null)
		{
			return false;
		}
		Matcher tags = LEADING_TAG.matcher(text);
		int offset = 0;
		while (tags.find() && tags.start() == offset)
		{
			int index = parseIndex(tags.group(1));
			if (index >= 0 && (owned == null || !owned.contains(index)))
			{
				return true;
			}
			offset = tags.end();
		}
		return false;
	}

	private static int parseIndex(String value)
	{
		if (value == null)
		{
			return -1;
		}
		try
		{
			return Integer.parseInt(value);
		}
		catch (NumberFormatException invalid)
		{
			return -1;
		}
	}

	static String apply(String text, int iconIndex, Set<Integer> owned, boolean enabled)
	{
		if (text == null)
		{
			return null;
		}
		Matcher tags = LEADING_TAG.matcher(text);
		int offset = 0;
		StringBuilder prefix = new StringBuilder();
		while (tags.find() && tags.start() == offset)
		{
			// Keep other plugins' icons and formatting in their original order.
			if (owned == null || !owned.contains(parseIndex(tags.group(1))))
			{
				prefix.append(tags.group());
			}
			offset = tags.end();
		}
		String cleaned = prefix.append(text.substring(offset)).toString();
		// Also clean up tags produced by earlier developer versions that embedded
		// our icon within [Chapter]; the icon now belongs before the player name.
		Matcher old = OLD_INSIDE_BRACKET.matcher(cleaned);
		if (old.find())
		{
			int prior;
			try
			{
				prior = Integer.parseInt(old.group(2));
			}
			catch (NumberFormatException e)
			{
				prior = -1;
			}
			if (owned != null && owned.contains(prior))
			{
				cleaned =
					cleaned.substring(0, old.start()) + old.group(1) + cleaned.substring(old.end());
			}
		}
		return enabled && iconIndex >= 0 && !hasNativeRankIcon(cleaned, owned)
			? "<img=" + iconIndex + ">" + cleaned : cleaned;
	}
}
