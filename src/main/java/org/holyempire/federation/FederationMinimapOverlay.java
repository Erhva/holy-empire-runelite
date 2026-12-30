/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.party.PartyService;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

public class FederationMinimapOverlay extends Overlay
{
	private final Client client;
	private final FederationPlugin plugin;
	private final FederationConfig config;
	private final PlayerIndicatorsConfig indicators;
	private final PartyService party;
	@Inject private PluginManager pluginManager;

	@Inject
	public FederationMinimapOverlay(Client client, FederationPlugin plugin, FederationConfig config,
									ConfigManager manager, PartyService party)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.indicators = manager == null ? null : manager.getConfig(PlayerIndicatorsConfig.class);
		this.party = party;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override public Dimension render(Graphics2D g)
	{
		if (PvpPolicy.suppressPlayerIndicators(client) || !config.showFederationDots())
			return null;
		Map<String, List<String>> lookup = plugin.members();
		WorldView view = client.getTopLevelWorldView();
		if (view == null)
			return null;
		Player local = client.getLocalPlayer();
		String localName = local == null ? null : local.getName();
		int localTeam = local == null ? 0 : local.getTeam();
		boolean indicatorsRunning = EmpireHighlightPriority.playerIndicatorsRunning(pluginManager);
		// PvpPolicy above has already excluded every PvP area and world.
		boolean partyHighlight = local != null && PartyIndicators.enabled(true, indicatorsRunning, indicators, false);
		if (lookup.isEmpty() && !partyHighlight)
			return null;
		boolean nativeParty = indicatorsRunning && party.isInParty();
		boolean allowSame = config.showSameChapterDots();
		EmpireHighlightPriority priority = EmpireHighlightPriority.selected(config.empireHighlightPriority());
		List<String> localChapters = lookup.getOrDefault(WomDirectoryClient.normalize(localName), Collections.emptyList());
		for (Player player : view.players())
		{
			if (player == null || player == local)
				continue;
			String name = player.getName();
			if (name == null)
				continue;
			List<String> playerClans = lookup.getOrDefault(WomDirectoryClient.normalize(name), Collections.emptyList());
			boolean same = SameChapterVisibility.isSameChapter(localChapters, playerClans);
			boolean empireEligible = !playerClans.isEmpty() && (!same || allowSame);
			boolean empireParty = partyHighlight && plugin.isEmpirePartyMember(localName, name);
			if (!empireEligible && !empireParty)
				continue;
			int nativeCategory = indicatorsRunning && !empireParty
				? EmpireHighlightPriority.activeCategory(player, localTeam,
					nativeParty && party.getMemberByDisplayName(name) != null, indicators, false) : 0;
			boolean empireDot = PartyIndicators.empireWins(
				empireEligible, priority, nativeCategory, empireParty);
			boolean partyDot = empireParty && !empireDot;
			if (!empireDot && !partyDot)
				continue;
			// Only explicitly elevated Empire dots cover the native
			// friend/friends-chat/team/clan dot, except the existing independent
			// same-chapter opt-in which can replace the native clan dot.
			if (!partyDot && !DotPriority.allowFederationDot(
					player.isFriend(), player.isFriendsChatMember(), player.isClanMember() && !same,
					localTeam, player.getTeam(), priority))
				continue;
			net.runelite.api.Point location =
				Perspective.localToMinimap(client, player.getLocalLocation());
			if (location != null)
			{
				MinimapDot.draw(g, location.getX(), location.getY(),
										  partyDot ? indicators.getPartyMemberColor() : ChapterIndicatorColors.dotColor(config, playerClans));
			}
		}
		return null;
	}
}
