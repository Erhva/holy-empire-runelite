/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.kit.KitType;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/**
 * Nearby clan-banner counts by Empire roster affiliation. RuneLite exposes
 * the equipped clan vexillum item, but not reliable foreign-clan heraldry;
 * "Empire" means the carrier belongs to any synchronized Empire chapter.
 */
public class HolyEmpireBannerCountOverlay extends OverlayPanel
{
	private final Client client;
	private final FederationPlugin plugin;
	private final FederationConfig config;

	@Inject
	public HolyEmpireBannerCountOverlay(Client client, FederationPlugin plugin, FederationConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.TOP_RIGHT);
	}

	static String style(int itemId)
	{
		switch (itemId)
		{
			case ItemID.CLAN_VEXILLUM_BLACK: return "Black";
			case ItemID.CLAN_VEXILLUM_ORANGE: return "Orange";
			case ItemID.CLAN_VEXILLUM_BLUE: return "Blue";
			case ItemID.CLAN_VEXILLUM_RED: return "Red";
			case ItemID.CLAN_VEXILLUM_GREEN: return "Green";
			case ItemID.CLAN_VEXILLUM_YELLOW: return "Yellow";
			case ItemID.CLAN_VEXILLUM_LIGHTBLUE: return "Light blue";
			case ItemID.CLAN_VEXILLUM_PINK: return "Pink";
			default: return null;
		}
	}

	static final class Counts
	{
		int empire;
		int other;

		void add(int itemId, boolean empireMember)
		{
			if (style(itemId) == null)
				return;
			if (empireMember)
				empire++;
			else
				other++;
		}
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showClanBannerCounts() || client.getGameState() != GameState.LOGGED_IN ||
			PvpPolicy.suppressPlayerIndicators(client))
			return null;
		Map<String, List<String>> roster = plugin.members();
		Player local = client.getLocalPlayer();
		WorldPoint origin = local == null ? null : local.getWorldLocation();
		WorldView world = client.getTopLevelWorldView();
		if (origin == null || world == null || roster.isEmpty())
			return null;
		int radius = config.bannerCountRadius();
		var counts = new Counts();
		for (Player player : world.players())
		{
			if (player == null)
				continue;
			PlayerComposition appearance = player.getPlayerComposition();
			if (appearance == null)
				continue;
			int weapon = appearance.getEquipmentId(KitType.WEAPON);
			if (style(weapon) == null)
				continue;
			WorldPoint location = player.getWorldLocation();
			if (location != null && location.distanceTo(origin) <= radius)
				counts.add(weapon, roster.containsKey(WomDirectoryClient.normalize(player.getName())));
		}
		getPanelComponent().getChildren().clear();
		getPanelComponent().getChildren().add(
			TitleComponent.builder().text("Clan Banners (" + radius + " tiles)").build());
		getPanelComponent().getChildren().add(LineComponent.builder()
			.left("Empire banners").right(Integer.toString(counts.empire)).build());
		getPanelComponent().getChildren().add(LineComponent.builder()
			.left("Non-Empire banners").right(Integer.toString(counts.other)).build());
		return super.render(graphics);
	}
}
