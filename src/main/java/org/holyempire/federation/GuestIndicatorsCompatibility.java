/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import net.runelite.api.Player;
import net.runelite.api.clan.ClanChannel;
import net.runelite.api.clan.ClanChannelMember;
import net.runelite.api.clan.ClanRank;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig.HighlightSetting;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig;
import net.runelite.client.plugins.playerindicators.PlayerNameLocation;

/** Read-only interoperability with the optional Guest Indicators plugin. */
final class GuestIndicatorsCompatibility
{
	private final boolean active;
	private final boolean ownGuests;
	private final boolean guestMembers;
	private final boolean guestGuests;

	GuestIndicatorsCompatibility(boolean active, boolean namesEnabled, boolean ownGuests,
								 boolean guestMembers, boolean guestGuests)
	{
		this.active = active && namesEnabled;
		this.ownGuests = ownGuests;
		this.guestMembers = guestMembers;
		this.guestGuests = guestGuests;
	}

	static GuestIndicatorsCompatibility read(PluginManager manager, ConfigManager configs,
											PlayerIndicatorsConfig indicators)
	{
		boolean running = false;
		if (manager != null)
		{
			for (Plugin candidate : manager.getPlugins())
			{
				if ("Guest Indicators".equals(candidate.getName()) && manager.isPluginActive(candidate))
				{
					running = true;
					break;
				}
			}
		}
		return new GuestIndicatorsCompatibility(running,
			indicators.playerNamePosition() != PlayerNameLocation.DISABLED,
			enabled(configs, "drawClanChatGuestNames"),
			enabled(configs, "drawGuestClanChatMemberNames"),
			enabled(configs, "drawGuestClanChatGuestNames"));
	}

	private static boolean enabled(ConfigManager configs, String key)
	{
		return Boolean.TRUE.equals(configs.getConfiguration("guestindicators", key, Boolean.class));
	}

	private static boolean configured(HighlightSetting setting)
	{
		return setting != null && setting != HighlightSetting.DISABLED;
	}

	static boolean excludedByPlayerIndicators(PlayerIndicatorsConfig config, boolean party,
											  boolean friend, boolean friendsChat,
											  boolean team, boolean clan)
	{
		// Guest Indicators itself excludes these configured categories, even
		// when the core plugin is off or a category is configured as PvP-only.
		return (party && configured(config.highlightPartyMembers()))
			|| (friend && configured(config.highlightFriends()))
			|| (friendsChat && configured(config.highlightFriendsChat()))
			|| (team && configured(config.highlightTeamMembers()))
			|| (clan && configured(config.highlightClanMembers()));
	}

	boolean claimsName(boolean excluded, ClanRank ownRank, ClanRank guestRank)
	{
		return active && !excluded &&
			((ownGuests && ClanRank.GUEST.equals(ownRank))
				|| (guestRank != null &&
					(ClanRank.GUEST.equals(guestRank) ? guestGuests : guestMembers)));
	}

	boolean claimsName(Player player, ClanChannel own, ClanChannel guest, int localTeam,
					   boolean inParty, PlayerIndicatorsConfig indicators)
	{
		if (!active || (!ownGuests && !guestMembers && !guestGuests))
		{
			return false;
		}
		boolean excluded = excludedByPlayerIndicators(indicators, inParty, player.isFriend(),
			player.isFriendsChatMember(), localTeam > 0 && player.getTeam() == localTeam,
			player.isClanMember());
		return !excluded && claimsName(false,
			ownGuests ? rankFor(own, player.getName()) : null,
			(guestMembers || guestGuests) ? rankFor(guest, player.getName()) : null);
	}

	private static ClanRank rankFor(ClanChannel channel, String name)
	{
		ClanChannelMember member = channel == null ? null : channel.findMember(name);
		return member == null ? null : member.getRank();
	}
}
