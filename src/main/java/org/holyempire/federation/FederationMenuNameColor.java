/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.Color;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static com.google.common.base.Strings.isNullOrEmpty;

/** Recolor only the world-player identity, leaving ranks and other menu styling intact. */
final class FederationMenuNameColor
{
	private static final Pattern PREFIX_TAG = Pattern.compile("<(?:img=[0-9]+|col=[0-9a-fA-F]{1,6}|/col)>");

	private FederationMenuNameColor()
	{
	}

	static Color winner(boolean empireEligible, EmpireHighlightPriority priority, int nativeCategory,
					  boolean empirePartyHighlight, Color empireColor, Color partyColor)
	{
		if (HolyEmpirePartyIndicators.empireWins(empireEligible, priority, nativeCategory, empirePartyHighlight))
		{
			return empireColor;
		}
		return empirePartyHighlight && nativeCategory != 6 ? partyColor : null;
	}

	static String apply(String target, String playerName, Color color)
	{
		if (target == null || isNullOrEmpty(playerName) || color == null)
		{
			return target;
		}

		// Item/spell-on-player targets carry the selected action before an arrow.
		// Never recolor the action, or remove its own rank/formatting tokens.
		int arrow = target.lastIndexOf(" -> ");
		int start = arrow < 0 ? 0 : arrow + 4;
		Matcher tags = PREFIX_TAG.matcher(target);
		tags.region(start, target.length());
		int offset = start;
		StringBuilder icons = new StringBuilder();
		while (tags.find() && tags.start() == offset)
		{
			if (tags.group().startsWith("<img="))
			{
				icons.append(tags.group());
			}
			offset = tags.end();
		}

		int end = offset + playerName.length();
		if (end > target.length() ||
			!WomDirectoryClient.normalize(target.substring(offset, end)).equals(WomDirectoryClient.normalize(playerName)) ||
			(end < target.length() && target.charAt(end) != '<' && !Character.isWhitespace(target.charAt(end)) &&
				target.charAt(end) != '\u00a0'))
		{
			return target;
		}

		String name = target.substring(offset, end);
		String rest = target.substring(end);
		if (rest.startsWith("</col>"))
		{
			rest = rest.substring(6);
		}
		String hex = String.format(Locale.ROOT, "%06x", color.getRGB() & 0xffffff);
		return target.substring(0, start) + icons + "<col=" + hex + ">" + name + "</col>" + rest;
	}
}
