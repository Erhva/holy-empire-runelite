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
import net.runelite.api.gameval.VarbitID;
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
		if (HolyEmpirePvpPolicy.suppressPlayerIndicators(client) || !config.showFederationDots())
		{
			return null;
		}
		Map<String, List<String>> lookup = plugin.members();
		Player local = client.getLocalPlayer();
		int localTeam = local == null ? 0 : local.getTeam();
		boolean inPvp = client.getVarbitValue(VarbitID.INSIDE_WILDERNESS) == 1 ||
						client.getVarbitValue(VarbitID.PVP_AREA_CLIENT) == 1;
		boolean indicatorsRunning = EmpireHighlightPriority.playerIndicatorsRunning(pluginManager);
		List<String> localChapters =
			local == null ? Collections.emptyList()
						  : lookup.getOrDefault(WomDirectoryClient.normalize(local.getName()),
												Collections.emptyList());
		for (Player player : client.getTopLevelWorldView().players())
		{
			if (player == null || player == local || player.getName() == null)
			{
				continue;
			}
			String name = WomDirectoryClient.normalize(player.getName());
			List<String> playerClans = lookup.getOrDefault(name, Collections.emptyList());
			boolean same = SameChapterVisibility.isSameChapter(localChapters, playerClans);
			boolean empireEligible = !playerClans.isEmpty() &&
				SameChapterVisibility.showDot(config.showFederationDots(), same, config.showSameChapterDots());
			EmpireHighlightPriority priority = config.empireHighlightPriority();
			boolean inParty = party.isInParty() && party.getMemberByDisplayName(player.getName()) != null;
			boolean empireParty = local != null && HolyEmpirePartyIndicators.enabled(
				plugin.isEmpirePartyMember(local.getName(), player.getName()),
				indicatorsRunning, indicators, inPvp);
			int nativeCategory = indicatorsRunning ?
				EmpireHighlightPriority.activeCategory(player, localTeam, inParty, indicators, inPvp) : 0;
			boolean empireDot = HolyEmpirePartyIndicators.empireWins(
				empireEligible, priority, nativeCategory, empireParty);
			boolean partyDot = empireParty && !empireDot;
			if (!empireDot && !partyDot)
			{
				continue;
			}
			// Only explicitly elevated Empire dots cover the native
			// friend/friends-chat/team/clan dot, except the existing independent
			// same-chapter opt-in which can replace the native clan dot.
			if (!partyDot && !FederationDotPriority.allowFederationDot(
					player.isFriend(), player.isFriendsChatMember(), player.isClanMember() && !same,
					localTeam, player.getTeam(), priority))
			{
				continue;
			}
			net.runelite.api.Point location =
				Perspective.localToMinimap(client, player.getLocalLocation());
			if (location != null)
			{
				FederationMinimapDot.draw(g, location.getX(), location.getY(),
										  partyDot ? indicators.getPartyMemberColor() : ChapterIndicatorColors.dotColor(config, playerClans));
			}
		}
		return null;
	}
}
