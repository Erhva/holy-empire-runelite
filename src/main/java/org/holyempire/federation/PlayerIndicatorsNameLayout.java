/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.function.Function;
import net.runelite.api.Client;
import net.runelite.api.FriendsChatManager;
import net.runelite.api.FriendsChatMember;
import net.runelite.api.FriendsChatRank;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.clan.ClanChannel;
import net.runelite.api.clan.ClanChannelMember;
import net.runelite.api.clan.ClanSettings;
import net.runelite.api.clan.ClanTitle;
import net.runelite.client.game.ChatIconManager;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig;
import net.runelite.client.plugins.playerindicators.PlayerNameLocation;
import net.runelite.client.util.Text;

/** Align Empire's winning name with RuneLite's existing name and rank layout. */
final class PlayerIndicatorsNameLayout
{
	private PlayerIndicatorsNameLayout()
	{
	}

	static boolean namesEnabled(boolean running, PlayerNameLocation position)
	{
		return running && position != null && position != PlayerNameLocation.DISABLED;
	}

	static PlayerNameLocation positionFor(int nativeCategory, PlayerNameLocation nativePosition)
	{
		return nativeCategory > 0 && namesEnabled(true, nativePosition)
			? nativePosition : PlayerNameLocation.ABOVE_HEAD;
	}

	static Point textLocation(Graphics2D graphics, Player player, String name,
							  PlayerNameLocation position, int nativeRankWidth)
	{
		boolean besideModel = position == PlayerNameLocation.MODEL_RIGHT;
		boolean atModel = besideModel || position == PlayerNameLocation.MODEL_CENTER;
		int height = atModel ? player.getLogicalHeight() / 2 : player.getLogicalHeight() + 40;
		Point anchor = player.getCanvasTextLocation(graphics, besideModel ? "" : name, height);
		if (anchor == null)
		{
			return null;
		}
		// RuneLite centers the combined name/rank group, or places the group to
		// the right of the model. Use the real icon width, not a fixed guess.
		int rankWidth = Math.max(0, nativeRankWidth);
		int offset = besideModel ? 10 + rankWidth : rankWidth / 2;
		return new Point(anchor.getX() + offset, anchor.getY());
	}

	/** The foreign name can win priority while Empire supplies its missing rank. */
	static boolean needsFallbackRank(boolean enabled, int nativeRankWidth)
	{
		return enabled && nativeRankWidth <= 0;
	}

	static Point rankLocation(Graphics2D graphics, Point name, BufferedImage image)
	{
		java.awt.FontMetrics metrics = graphics.getFontMetrics();
		int textHeight = metrics.getHeight() - metrics.getMaxDescent();
		return new Point(name.getX() - image.getWidth() - 1,
			name.getY() - textHeight / 2 - image.getHeight() / 2);
	}

	static int rankWidth(Client client, ChatIconManager icons, Player player,
						 PlayerIndicatorsConfig config)
	{
		return rankWidth(client, player, config, icons::getRankImage, icons::getRankImage);
	}

	static int rankWidth(Client client, Player player, PlayerIndicatorsConfig config,
						 Function<FriendsChatRank, BufferedImage> friendsIcon,
						 Function<ClanTitle, BufferedImage> clanIcon)
	{
		// Rank choice is independent of the winning highlight category. A
		// friend's chat rank (even UNRANKED) takes precedence over a clan title.
		if (player.isFriendsChatMember() && config.showFriendsChatRanks())
		{
			FriendsChatManager chat = client.getFriendsChatManager();
			FriendsChatMember member = chat == null ? null :
				(FriendsChatMember)chat.findByName(Text.removeTags(player.getName()));
			FriendsChatRank rank = member == null ? FriendsChatRank.UNRANKED : member.getRank();
			if (rank != null)
			{
				return rank == FriendsChatRank.UNRANKED ? 0 : width(friendsIcon.apply(rank));
			}
		}
		if (player.isClanMember() && config.showClanChatRanks())
		{
			ClanChannel channel = client.getClanChannel();
			ClanSettings settings = client.getClanSettings();
			ClanChannelMember member = channel == null ? null : channel.findMember(player.getName());
			if (member != null && settings != null && member.getRank() != null)
			{
				ClanTitle title = settings.titleForRank(member.getRank());
				return title == null ? 0 : width(clanIcon.apply(title));
			}
		}
		return 0;
	}

	private static int width(BufferedImage image)
	{
		return image == null ? 0 : image.getWidth();
	}
}
