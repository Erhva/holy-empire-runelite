/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import net.runelite.api.Player;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig.HighlightSetting;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsPlugin;

/**
 * A configurable slot in RuneLite Player Indicators' ordering:
 * Party > Friends > Friends Chat > Team > Clan > Others.
 * The slot affects visual highlighting, not the independently toggled
 * [Chapter] menu label or native Player Indicators rank icons.
 */
public enum EmpireHighlightPriority
{
	ABOVE_ALL("Above party / all highlights", 7),
	BELOW_PARTY("Below party", 6),
	BELOW_FRIENDS("Below friends", 5),
	BELOW_FRIENDS_CHAT("Below friends chat", 4),
	BELOW_TEAM("Below team", 3),
	BELOW_CLAN("Below clan (default)", 2),
	// Retained only to decode existing user preferences; no longer selectable.
	BELOW_OTHERS("Legacy: below others (deprecated)", 1);

	private final String label;
	private final int level;

	EmpireHighlightPriority(String label, int level)
	{
		this.label = label;
		this.level = level;
	}

	@Override public String toString()
	{
		return label;
	}

	/** Ordered highest to lowest, including the Empire row at its saved slot. */
	String[] order()
	{
		String[] names = {"Party", "Friends", "Friends Chat", "Team", "Clan", "Others"};
		String[] result = new String[7];
		int empirePosition = selected(this).ordinal();
		for (int pos = 0; pos < result.length; pos++)
		{
			result[pos] =
				pos == empirePosition ? "Holy Empire" : names[pos < empirePosition ? pos : pos - 1];
		}
		return result;
	}

	int position()
	{
		return selected(this).ordinal() + 1;
	}

	EmpireHighlightPriority moveUp()
	{
		return values()[Math.max(0, selected(this).ordinal() - 1)];
	}

	EmpireHighlightPriority moveDown()
	{
		// The final row is always Others; never move Holy Empire beneath it.
		return values()[Math.min(BELOW_CLAN.ordinal(), selected(this).ordinal() + 1)];
	}

	String positionLabel()
	{
		return position() + " of 7";
	}

	/**
	 * A higher-priority enabled category wins; disabled and PvP-only
	 * categories don't suppress Empire highlights outside their scope.
	 */
	boolean mayHighlight(boolean party, boolean friend, boolean friendsChat, boolean team,
						 boolean clan, boolean others)
	{
		return mayHighlightCategory(highestCategory(party, friend, friendsChat, team, clan, others));
	}

	/** The same category drives both precedence and native-name placement. */
	boolean mayHighlightCategory(int category)
	{
		return selected(this).level > category;
	}

	private static int highestCategory(boolean party, boolean friend, boolean friendsChat, boolean team,
									   boolean clan, boolean others)
	{
		if (party)
		{
			return 6;
		}
		if (friend)
		{
			return 5;
		}
		if (friendsChat)
		{
			return 4;
		}
		if (team)
		{
			return 3;
		}
		if (clan)
		{
			return 2;
		}
		return others ? 1 : 0;
	}

	boolean outranksNativeFriendDot()
	{
		return level > 5;
	}

	boolean outranksNativeFriendsChatDot()
	{
		return level > 4;
	}

	boolean outranksNativeTeamDot()
	{
		return level > 3;
	}

	boolean outranksNativeClanDot()
	{
		return level > 2;
	}

	static boolean enabled(HighlightSetting setting, boolean inPvp)
	{
		return setting == HighlightSetting.ENABLED || (setting == HighlightSetting.PVP && inPvp);
	}

	/**
	 * Use the running plugin, not its persisted category settings. RuneLite
	 * retains configuration after a plugin is toggled off.
	 */
	static boolean playerIndicatorsRunning(PluginManager manager)
	{
		if (manager == null)
		{
			return true; // Safe fallback during injector initialization.
		}
		for (net.runelite.client.plugins.Plugin plugin : manager.getPlugins())
		{
			if (plugin instanceof PlayerIndicatorsPlugin)
			{
				return manager.isPluginActive(plugin);
			}
		}
		return false;
	}

	static boolean canHighlight(EmpireHighlightPriority priority, Player target, int localTeam,
								boolean inParty, PlayerIndicatorsConfig config, boolean inPvp,
								boolean playerIndicatorsRunning)
	{
		if (target == null)
		{
			return false;
		}
		// A disabled Player Indicators plugin cannot claim any priority slot.
		if (!playerIndicatorsRunning)
		{
			return true;
		}
		if (config == null)
		{
			return false;
		}
		return selected(priority).mayHighlightCategory(
			activeCategory(target, localTeam, inParty, config, inPvp));
	}

	static int activeCategory(Player target, int localTeam, boolean inParty,
							  PlayerIndicatorsConfig config, boolean inPvp)
	{
		if (target == null || config == null)
		{
			return 0;
		}
		boolean friend = target.isFriend();
		boolean friendsChat = target.isFriendsChatMember();
		boolean clan = target.isClanMember();
		boolean team = localTeam > 0 && target.getTeam() == localTeam;
		return highestCategory(inParty && enabled(config.highlightPartyMembers(), inPvp),
			friend && enabled(config.highlightFriends(), inPvp),
			friendsChat && enabled(config.highlightFriendsChat(), inPvp),
			team && enabled(config.highlightTeamMembers(), inPvp),
			clan && enabled(config.highlightClanMembers(), inPvp),
			!friendsChat && !clan && enabled(config.highlightOthers(), inPvp));
	}

	static EmpireHighlightPriority selected(EmpireHighlightPriority value)
	{
		return value == null || value == BELOW_OTHERS ? BELOW_CLAN : value;
	}
}
