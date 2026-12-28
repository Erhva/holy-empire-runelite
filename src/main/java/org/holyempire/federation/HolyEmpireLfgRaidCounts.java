/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.hiscore.HiscoreClient;
import net.runelite.client.hiscore.HiscoreResult;
import net.runelite.client.hiscore.HiscoreSkill;

final class HolyEmpireLfgRaidCounts
{
	static final class Count
	{
		final int value;
		final String source;
		final Map<String, Integer> modes;

		Count(int value, String source)
		{
			this(value, source, Collections.emptyMap());
		}

		Count(int value, String source, Map<String, Integer> modes)
		{
			this.value = value;
			this.source = source;
			this.modes = Collections.unmodifiableMap(new LinkedHashMap<>(modes));
		}
	}

	private final Map<String, Count> collection = new HashMap<>();
	private String account = "";
	private static final Pattern TOTAL =
		Pattern.compile("(?i)\\btotal\\s+(?:completions?|clears?|kill count)\\s*:\\s*([0-9,]+)");
	private static final Pattern COUNT =
		Pattern.compile("(?i)^([^:\\n]*?(?:completions?|clears?|kill count))\\s*:\\s*([0-9,]+)\\s*$");

	void observe(Client client, String current)
	{
		if (!account.equals(current))
		{
			account = current;
			collection.clear();
		}
		if (current.isEmpty())
		{
			return;
		}
		Widget header = client.getWidget(InterfaceID.Collection.HEADER_TEXT);
		if (header == null || header.isHidden())
		{
			return;
		}
		StringBuilder text = new StringBuilder();
		append(header, text, 0);
		for (HolyEmpireLfgClient.Activity a : HolyEmpireLfgClient.ACTIVITIES)
		{
			if (a.raid)
			{
				Count c = parse(a, title(text.toString()), text.toString());
				if (c != null)
				{
					collection.put(a.raidBase(), c);
				}
			}
		}
	}

	private static void append(Widget w, StringBuilder text, int depth)
	{
		if (w == null || w.isHidden() || depth > 3)
		{
			return;
		}
		String s = w.getText();
		if (s != null && !s.isEmpty())
		{
			text.append(s).append('\n');
		}
		Widget[] children = w.getDynamicChildren();
		if (children != null)
		{
			for (Widget child : children)
			{
				append(child, text, depth + 1);
			}
		}
	}

	private static String clean(String s)
	{
		return s.replaceAll("(?i)<br\\s*/?>", "\n")
			.replaceAll("<[^>]+>", "")
			.replace('\u00a0', ' ');
	}

	private static String title(String s)
	{
		for (String line : clean(s).split("\\R"))
		{
			if (!line.trim().isEmpty())
			{
				return line.trim();
			}
		}
		return "";
	}

	static Count parse(HolyEmpireLfgClient.Activity activity, String title, String raw)
	{
		if (!activity.raid || !activity.raidTitle().equalsIgnoreCase(title.trim()))
		{
			return null;
		}
		String text = clean(raw);
		try
		{
			Matcher total = TOTAL.matcher(text);
			Integer all = total.find() ? Integer.parseInt(total.group(1).replace(",", "")) : null;
			Map<String, Integer> modes = new LinkedHashMap<>();
			for (String line : text.split("\\R"))
			{
				Matcher m = COUNT.matcher(line.trim());
				if (!m.matches())
				{
					continue;
				}
				String label = m.group(1).trim().toLowerCase(Locale.ROOT);
				if (label.contains("total"))
				{
					continue;
				}
				String mode = label.contains("entry") || label.contains("story") ? "entry"
					: label.contains("challenge") ? "cm"
					: label.contains("expert") ? "expert"
					: label.contains("hard") ? "hard" : "normal";
				if (activity.modes().contains(mode))
				{
					modes.put(mode, Integer.parseInt(m.group(2).replace(",", "")));
				}
			}
			if (all != null && activity.modes().size() == 1 && modes.isEmpty())
			{
				modes.put("normal", all);
			}
			if (modes.isEmpty() && all == null)
			{
				return null;
			}
			long sum = 0;
			for (int v : modes.values())
			{
				sum += v;
			}
			long result = all != null ? all : sum;
			return result <= 10000000 ? new Count((int) result, "collection_log", modes) : null;
		}
		catch (NumberFormatException e)
		{
			return null;
		}
	}

	Count cached(String current, String activity)
	{
		return account.equals(current) ? collection.get(activity) : null;
	}

	static Count hiscores(HiscoreClient client, String rsn, String activity)
	{
		HiscoreSkill[] modes;
		switch (activity)
		{
			case "chambers_of_xeric":
				modes = new HiscoreSkill[] {
					HiscoreSkill.CHAMBERS_OF_XERIC,
					HiscoreSkill.CHAMBERS_OF_XERIC_CHALLENGE_MODE
				};
				break;
			case "theatre_of_blood":
				modes = new HiscoreSkill[] {
					HiscoreSkill.THEATRE_OF_BLOOD,
					HiscoreSkill.THEATRE_OF_BLOOD_HARD_MODE
				};
				break;
			case "tombs_of_amascut":
				modes = new HiscoreSkill[] {
					HiscoreSkill.TOMBS_OF_AMASCUT,
					HiscoreSkill.TOMBS_OF_AMASCUT_EXPERT
				};
				break;
			case "the_fractured_archive":
				modes = new HiscoreSkill[] {
					HiscoreSkill.THE_FRACTURED_ARCHIVE
				};
				break;
			default:
				return null;
		}
		try
		{
			HiscoreResult result = client.lookup(rsn);
			if (result == null)
			{
				return null;
			}
			int total = 0;
			int ranked = 0;
			Map<String, Integer> counts = new LinkedHashMap<>();
			for (HiscoreSkill mode : modes)
			{
				net.runelite.client.hiscore.Skill value = result.getSkill(mode);
				if (value != null && value.getLevel() >= 0)
				{
					total += value.getLevel();
					ranked++;
					String id = mode == HiscoreSkill.CHAMBERS_OF_XERIC_CHALLENGE_MODE ? "cm"
						: mode == HiscoreSkill.THEATRE_OF_BLOOD_HARD_MODE ? "hard"
						: mode == HiscoreSkill.TOMBS_OF_AMASCUT_EXPERT ? "expert" : "normal";
					counts.put(id, value.getLevel());
				}
			}
			return ranked > 0 && total >= 0 && total <= 10000000
				? new Count(total, "hiscores", counts) : null;
		}
		catch (java.io.IOException | RuntimeException unavailable)
		{
			return null;
		}
	}
}
