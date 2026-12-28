/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.EnumID;
import net.runelite.api.clan.ClanRank;
import net.runelite.api.clan.ClanSettings;
import net.runelite.api.clan.ClanTitle;
import net.runelite.client.game.ChatIconManager;

import static com.google.common.base.Strings.nullToEmpty;

/** Resolve WOM rank names to the client cache's standard clan-rank artwork. */
final class NativeRankImages
{
	private NativeRankImages()
	{
	}

	static String key(String raw)
	{
		return raw == null ? "" : raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}

	static final class Snapshot
	{
		final Map<String, BufferedImage> images;
		final boolean complete;

		Snapshot(Map<String, BufferedImage> images, boolean complete)
		{
			this.images = Collections.unmodifiableMap(new HashMap<>(images));
			this.complete = complete;
		}
	}

	static Snapshot read(Client client, ChatIconManager icons)
	{
		EnumComposition names = client.getEnum(EnumID.CLAN_RANK_NAME);
		EnumComposition graphics = client.getEnum(EnumID.CLAN_RANK_GRAPHIC);
		List<ClanTitle> specialTitles = new ArrayList<>();
		ClanSettings settings = client.getClanSettings();
		if (settings == null)
		{
			settings = client.getGuestClanSettings();
		}
		if (settings != null)
		{
			ClanRank[] ranks = {ClanRank.OWNER, ClanRank.DEPUTY_OWNER,
				ClanRank.ADMINISTRATOR, ClanRank.GUEST, ClanRank.JMOD};
			String[] aliases = {"owner", "deputy owner", "administrator", "guest", "jmod"};
			for (int i = 0; i < ranks.length; i++)
			{
				try
				{
					ClanTitle title = settings.titleForRank(ranks[i]);
					if (title != null)
					{
						specialTitles.add(title);
						specialTitles.add(new ClanTitle(title.getId(), aliases[i]));
					}
				}
				catch (RuntimeException unavailable)
				{
					// Native settings may be incomplete during a world hop.
				}
			}
		}
		return read(names, graphics, specialTitles, icons::getRankImage);
	}

	static Snapshot read(EnumComposition names, EnumComposition graphics, List<ClanTitle> specialTitles,
						 Function<ClanTitle, BufferedImage> iconReader)
	{
		Map<String, BufferedImage> images = new HashMap<>();
		if (names == null || graphics == null || graphics.getKeys() == null)
		{
			return new Snapshot(images, false);
		}
		Set<Integer> graphicIds = new HashSet<>();
		Map<Integer, BufferedImage> byId = new HashMap<>();
		boolean complete = graphics.getKeys().length > 0;
		for (int id : graphics.getKeys())
		{
			graphicIds.add(id);
			String name = names.getStringValue(id);
			try
			{
				BufferedImage image = iconReader.apply(new ClanTitle(id, nullToEmpty(name)));
				if (image == null)
				{
					complete = false;
					continue;
				}
				byId.put(id, image);
				add(images, name, image);
			}
			catch (RuntimeException unavailable)
			{
				// RuneLite loads rank sprites asynchronously during login.
				complete = false;
			}
		}
		// Special native ranks may be named by ClanSettings rather than the
		// title-name enum. Only use their validated IDs from the graphic enum.
		for (ClanTitle title : specialTitles)
		{
			if (graphicIds.contains(title.getId()))
			{
				add(images, title.getName(), byId.get(title.getId()));
			}
		}
		return new Snapshot(images, complete && !images.isEmpty());
	}

	private static void add(Map<String, BufferedImage> images, String name, BufferedImage image)
	{
		String key = key(name);
		if (image != null && !key.isEmpty() && !"null".equals(key) && !"unranked".equals(key))
		{
			images.putIfAbsent(key, image);
		}
	}
}
