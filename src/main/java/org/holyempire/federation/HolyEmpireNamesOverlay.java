/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ChatIconManager;
import net.runelite.client.party.PartyService;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig;
import net.runelite.client.plugins.playerindicators.PlayerNameLocation;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

public class HolyEmpireNamesOverlay extends Overlay
{
	private final Client client;
	private final FederationPlugin plugin;
	private final FederationConfig config;
	private final PlayerIndicatorsConfig indicators;
	private final ConfigManager configManager;
	private final PartyService party;
	private final ChatIconManager chatIcons;
	@Inject private PluginManager pluginManager;

	@Inject
	public HolyEmpireNamesOverlay(Client client, FederationPlugin plugin, FederationConfig config,
								  ConfigManager manager, PartyService party, ChatIconManager chatIcons)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.party = party;
		this.chatIcons = chatIcons;
		this.configManager = manager;
		this.indicators = manager.getConfig(PlayerIndicatorsConfig.class);
		setPosition(OverlayPosition.DYNAMIC);
		// Player Indicators draws at MED. Rendering last allows a selected
		// Empire priority to take visual precedence where configured.
		setPriority(PRIORITY_HIGH);
	}

	@Override public Dimension render(Graphics2D graphics)
	{
		if (PvpPolicy.suppressPlayerIndicators(client) || !config.showOverheadNames())
			return null;
		Map<String, List<String>> roster = plugin.members();
		Player local = client.getLocalPlayer();
		if (local == null)
			return null;
		String localName = local.getName();
		int team = local.getTeam();
		PlayerNameLocation nativePosition = indicators.playerNamePosition();
		boolean indicatorsRunning = EmpireHighlightPriority.playerIndicatorsRunning(pluginManager);
		boolean nativeNames = PlayerIndicatorsNameLayout.namesEnabled(indicatorsRunning, nativePosition);
		boolean partyHighlight = nativeNames && PartyIndicators.enabled(true, indicatorsRunning, indicators, false);
		if (roster.isEmpty() && !partyHighlight)
			return null;
		WorldView worldView = client.getTopLevelWorldView();
		if (worldView == null)
			return null;
		boolean nativeParty = party.isInParty();
		boolean allowSame = config.showSameChapterOverhead();
		boolean showRank = config.showOverheadRankIcons();
		EmpireHighlightPriority priority = EmpireHighlightPriority.selected(config.empireHighlightPriority());
		GuestIndicatorsCompatibility guest = config.respectGuestIndicators()
			? GuestIndicatorsCompatibility.read(pluginManager, configManager, indicators) : null;
		List<String> localChapters = roster.getOrDefault(
			WomDirectoryClient.normalize(localName), Collections.emptyList());
		for (Player player : worldView.players())
		{
			if (player == null || player == local)
				continue;
			String playerName = player.getName();
			if (playerName == null)
				continue;
			List<String> playerClans = roster.getOrDefault(
				WomDirectoryClient.normalize(playerName), Collections.emptyList());
			boolean empireEligible = !playerClans.isEmpty() && (allowSame ||
				!SameChapterVisibility.isSameChapter(localChapters, playerClans));
			boolean empireParty = partyHighlight && plugin.isEmpirePartyMember(localName, playerName);
			if (!empireEligible && !empireParty)
				continue;
			boolean inParty = nativeParty && party.getMemberByDisplayName(playerName) != null;
			if (guest != null && guest.claimsName(player, client.getClanChannel(),
				client.getGuestClanChannel(), team, inParty, indicators))
				continue;
			int nativeCategory = nativeNames && worldView.contains(player.getLocalLocation())
				? EmpireHighlightPriority.activeCategory(player, team, inParty, indicators, false) : 0;
			boolean empireName = PartyIndicators.empireWins(
				empireEligible, priority, nativeCategory, empireParty);
			boolean partyName = empireParty && nativeCategory != 6 && !empireName;
			boolean rankEnabled = empireEligible && showRank;
			if (!empireName && !partyName && !rankEnabled)
				continue;
			int rankWidth = nativeCategory == 0 ? 0 :
				PlayerIndicatorsNameLayout.rankWidth(client, chatIcons, player, indicators);
			BufferedImage fallbackRank = PlayerIndicatorsNameLayout.needsFallbackRank(
				rankEnabled, rankWidth) ? plugin.overheadRankImage(playerName) : null;
			if (!empireName && !partyName && fallbackRank == null)
				continue;
			String name = net.runelite.client.util.Text.sanitize(playerName);
			// If RuneLite drew a name, preserve its exact position even when
			// we supply a missing rank. For Empire-only names center the group.
			int layoutWidth = nativeCategory == 0 && fallbackRank != null ?
				fallbackRank.getWidth() : rankWidth;
			Point pos = PlayerIndicatorsNameLayout.textLocation(graphics, player, name,
				PlayerIndicatorsNameLayout.positionFor(partyName ? 6 : nativeCategory, nativePosition), layoutWidth);
			if (pos == null)
				continue;
			if (fallbackRank != null)
			{
				OverlayUtil.renderImageLocation(graphics,
					PlayerIndicatorsNameLayout.rankLocation(graphics, pos, fallbackRank), fallbackRank);
			}
			if (empireName || partyName)
			{
				OverlayUtil.renderTextLocation(graphics, pos, name, partyName
					? indicators.getPartyMemberColor() : ChapterIndicatorColors.overheadColor(config, playerClans));
			}
		}
		return null;
	}
}
