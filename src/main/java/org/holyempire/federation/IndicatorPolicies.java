/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.Icon;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.EnumID;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.FriendsChatManager;
import net.runelite.api.FriendsChatMember;
import net.runelite.api.FriendsChatRank;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.WorldType;
import net.runelite.api.clan.ClanChannel;
import net.runelite.api.clan.ClanChannelMember;
import net.runelite.api.clan.ClanRank;
import net.runelite.api.clan.ClanSettings;
import net.runelite.api.clan.ClanTitle;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ChatIconManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig.HighlightSetting;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig;
import net.runelite.client.plugins.playerindicators.PlayerNameLocation;
import net.runelite.client.util.Text;
import org.holyempire.federation.WomDirectoryClient.ChapterMember;

import static com.google.common.base.Strings.isNullOrEmpty;
import static com.google.common.base.Strings.nullToEmpty;
import static org.holyempire.federation.WomDirectoryClient.normalize;

// Related package-private implementations share this compilation unit.
// Each type retains its original class name and class-file identity.

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Deterministic per-chapter indicator colors; older blue settings remain the fallback. */
final class ChapterIndicatorColors
{
	private ChapterIndicatorColors()
	{
	}

	static String primaryChapter(List<String> clans)
	{
		if (clans == null)
			return null;
		for (ChapterCatalog.Chapter chapter : ChapterCatalog.ORDERED)
		{
			if (clans.contains(chapter.name))
				return chapter.name;
		}
		for (String clan : clans)
		{
			if (!isNullOrEmpty(clan))
				return clan;
		}
		return null;
	}

	static Color dotColor(FederationConfig config, List<String> clans)
	{
		if (!config.useChapterDotColors())
			return config.memberColor();
		String chapter = primaryChapter(clans);
		if (chapter == null)
			return config.memberColor();
		switch (chapter)
		{
		case "Holy Empire":
			return config.dotColorHolyEmpire();
		case "World 465":
			return config.dotColorWorld465();
		case "House of 465":
			return config.dotColorHouseOf465();
		case "Holy Guard":
			return config.dotColorHolyGuard();
		case "Holy Kingdom":
			return config.dotColorHolyKingdom();
		case "Sacred Order":
			return config.dotColorSacredOrder();
		case "Holy Heart":
			return config.dotColorHolyHeart();
		case "Six Shooters":
			return config.dotColorSixShooters();
		case "Cadia":
			return config.dotColorCadia();
		case "Holy Cow":
			return config.dotColorHolyCow();
		case "Holy Soul":
			return config.dotColorHolySoul();
		case "Holy Calf":
			return config.dotColorHolyCalf();
		case "Holy Lights":
			return config.dotColorHolyLights();
		case "Holy Smokes":
			return config.dotColorHolySmokes();
		case "Sacred Blade":
			return config.dotColorSacredBlade();
		case "Ultramarines":
			return config.dotColorUltramarines();
		case "Holy Chaos":
			return config.dotColorHolyChaos();
		case "Holy Mafia":
			return config.dotColorHolyMafia();
		default:
			return config.memberColor();
		}
	}

	/** All enabled chapter indicators use the same configured color. */
	static Color overheadColor(FederationConfig config, List<String> clans)
	{
		return dotColor(config, clans);
	}

	static Color menuColor(FederationConfig config, List<String> clans)
	{
		return dotColor(config, clans);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * User-facing right-click abbreviations. The original WOM chapter identities
 * and names never change; options are active only with the advanced toggle.
 */
final class ChapterTagNames
{
	private ChapterTagNames()
	{
	}

	static String affiliation(FederationConfig config, List<String> chapters)
	{
		if (chapters == null || chapters.isEmpty())
			return "";
		List<String> display = new ArrayList<>();
		for (String chapter : chapters)
		{
			if (isNullOrEmpty(chapter))
				continue;
			display.add(config != null && config.useChapterDotColors() ? forChapter(config, chapter)
																	   : chapter);
		}
		return String.join(", ", display);
	}

	static String safe(String configured, String defaultName)
	{
		if (configured == null)
			return defaultName;
		if (configured.codePoints().anyMatch(Character::isISOControl))
			return defaultName;
		String trimmed = configured.trim().replaceAll("\\s+", " ");
		// Disallow markup/control delimiters and excessively long menu text.
		// A blank/invalid setting falls back to the real chapter name.
		return trimmed.length() >= 1 && trimmed.length() <= 24 &&
				trimmed.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} ._'-]{0,23}")
			? trimmed
			: defaultName;
	}

	private static String forChapter(FederationConfig config, String chapter)
	{
		switch (chapter)
		{
		case "Holy Empire":
			return safe(config.tagNameHolyEmpire(), chapter);
		case "World 465":
			return safe(config.tagNameWorld465(), chapter);
		case "House of 465":
			return safe(config.tagNameHouseOf465(), chapter);
		case "Holy Guard":
			return safe(config.tagNameHolyGuard(), chapter);
		case "Holy Kingdom":
			return safe(config.tagNameHolyKingdom(), chapter);
		case "Sacred Order":
			return safe(config.tagNameSacredOrder(), chapter);
		case "Holy Heart":
			return safe(config.tagNameHolyHeart(), chapter);
		case "Six Shooters":
			return safe(config.tagNameSixShooters(), chapter);
		case "Cadia":
			return safe(config.tagNameCadia(), chapter);
		case "Holy Cow":
			return safe(config.tagNameHolyCow(), chapter);
		case "Holy Soul":
			return safe(config.tagNameHolySoul(), chapter);
		case "Holy Calf":
			return safe(config.tagNameHolyCalf(), chapter);
		case "Holy Lights":
			return safe(config.tagNameHolyLights(), chapter);
		case "Holy Smokes":
			return safe(config.tagNameHolySmokes(), chapter);
		case "Sacred Blade":
			return safe(config.tagNameSacredBlade(), chapter);
		case "Ultramarines":
			return safe(config.tagNameUltramarines(), chapter);
		case "Holy Chaos":
			return safe(config.tagNameHolyChaos(), chapter);
		case "Holy Mafia":
			return safe(config.tagNameHolyMafia(), chapter);
		default:
			return chapter;
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Resolve chat-menu player names without relying on a world Player object.
 * Only RuneLite's native chat-player actions qualify; unrelated widgets and
 * chat-message content are never interpreted as a player identity.
 */
final class ChatMenuTags
{
	private static final Pattern OUR_CHAPTER_SUFFIX =
		Pattern.compile(" <col=[0-9a-fA-F]{6}>\\[([^<>\\]\\r\\n]{1,128})\\]</col>$");

	private ChatMenuTags()
	{
	}

	/** Identify chat-player actions without changing native targets. */
	static boolean isChatPlayerIdentityAction(MenuAction action, int packedWidget, String option)
	{
		if (action != MenuAction.CC_OP && action != MenuAction.CC_OP_LOW_PRIORITY)
			return false;
		int group = WidgetUtil.componentToInterface(packedWidget);
		if (group != InterfaceID.CHATBOX && group != InterfaceID.PM_CHAT &&
			group != InterfaceID.CHATCHANNEL_CURRENT)
			return false;
		return java.util.Arrays.asList("Add friend", "Remove friend",
			"Add ignore", "Remove ignore", "Message", "Reply",
			"Report", "Kick", "Ban", "Lookup").contains(option);
	}

	static boolean isChatPlayerMenu(MenuAction action, int packedWidget, String option)
	{
		if (action != MenuAction.CC_OP && action != MenuAction.CC_OP_LOW_PRIORITY)
			return false;
		int group = WidgetUtil.componentToInterface(packedWidget);
		if (group != InterfaceID.CHATBOX && group != InterfaceID.PM_CHAT &&
			group != InterfaceID.CHATCHANNEL_CURRENT)
			return false;
		if (option == null)
			return false;
		switch (option)
		{
		// Native social, moderation and messaging handlers can consume the
		// menu target as the actual account name. Never add a chapter suffix
		// or rank icon to these entries: it can corrupt "Add friend" and
		// other original RuneScape actions.
		case "Add friend":
		case "Remove friend":
		case "Add ignore":
		case "Remove ignore":
		case "Message":
		case "Reply":
		case "Report":
		case "Kick":
		case "Ban":
			return false;
		case "Lookup":
			return true;
		default:
			return false;
		}
	}

	/**
	 * Return a normalized roster key only when the displayed chat target is
	 * exactly a registered RSN. On repeated decoration accept only an existing
	 * chapter suffix that matches that same account's roster chapters.
	 */

	static String rosterName(String target, Map<String, List<String>> roster,
							 Map<String, Set<String>> knownLabels)
	{
		if (target == null || target.length() > 280 || roster == null || roster.isEmpty())
			return null;
		String key = WomDirectoryClient.normalize(Text.removeTags(target));
		if (member(key, roster))
			return key;
		Matcher matcher = OUR_CHAPTER_SUFFIX.matcher(target);
		if (!matcher.find())
			return null;
		String bare = target.substring(0, matcher.start());
		key = WomDirectoryClient.normalize(Text.removeTags(bare));
		if (!member(key, roster))
			return null;
		String expected = String.join(", ", roster.get(key)).replaceAll("[<>\\r\\n]", "");
		Set<String> aliases = knownLabels == null ? null : knownLabels.get(expected);
		return expected.equals(matcher.group(1)) ||
				aliases != null && aliases.contains(matcher.group(1))
			? key
			: null;
	}

	private static boolean member(String key, Map<String, List<String>> roster)
	{
		List<String> chapters = roster.get(key);
		return !isNullOrEmpty(key) && chapters != null && !chapters.isEmpty();
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Native minimap markers win unless the user expressly elevates Empire dots. */
final class DotPriority
{
	private DotPriority()
	{
	}


	static boolean allowFederationDot(boolean isFriend, boolean friendsChat, boolean clanMember,
									  int localTeam, int playerTeam,
									  EmpireHighlightPriority selected)
	{
		EmpireHighlightPriority priority = EmpireHighlightPriority.selected(selected);
		return (!isFriend || priority.outranksNativeFriendDot()) &&
			(!friendsChat || priority.outranksNativeFriendsChatDot()) &&
			(!clanMember || priority.outranksNativeClanDot()) &&
			(localTeam == 0 || localTeam != playerTeam || priority.outranksNativeTeamDot());
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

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
			return false;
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

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Recolor only the world-player identity, leaving ranks and other menu styling intact. */
final class MenuNameColor
{
	private static final Pattern PREFIX_TAG = Pattern.compile("<(?:img=[0-9]+|col=[0-9a-fA-F]{1,6}|/col)>");

	private MenuNameColor()
	{
	}

	static Color winner(boolean empireEligible, EmpireHighlightPriority priority, int nativeCategory,
					  boolean empirePartyHighlight, Color empireColor, Color partyColor)
	{
		if (PartyIndicators.empireWins(empireEligible, priority, nativeCategory, empirePartyHighlight))
			return empireColor;
		return empirePartyHighlight && nativeCategory != 6 ? partyColor : null;
	}

	static String apply(String target, String playerName, Color color)
	{
		if (target == null || isNullOrEmpty(playerName) || color == null)
			return target;

		// Item/spell-on-player targets carry the selected action before an arrow.
		// Never recolor the action, or remove its own rank/formatting tokens.
		int arrow = target.lastIndexOf(" -> ");
		int start = arrow < 0 ? 0 : arrow + 4;
		Matcher tags = PREFIX_TAG.matcher(target);
		tags.region(start, target.length());
		int offset = start;
		var icons = new StringBuilder();
		while (tags.find() && tags.start() == offset)
		{
			if (tags.group().startsWith("<img="))
				icons.append(tags.group());
			offset = tags.end();
		}

		int end = offset + playerName.length();
		if (end > target.length() ||
			!WomDirectoryClient.normalize(target.substring(offset, end)).equals(WomDirectoryClient.normalize(playerName)) ||
			(end < target.length() && target.charAt(end) != '<' && !Character.isWhitespace(target.charAt(end)) &&
				target.charAt(end) != '\u00a0'))
			return target;

		String name = target.substring(offset, end);
		String rest = target.substring(end);
		if (rest.startsWith("</col>"))
			rest = rest.substring(6);
		String hex = String.format(Locale.ROOT, "%06x", color.getRGB() & 0xffffff);
		return target.substring(0, start) + icons + "<col=" + hex + ">" + name + "</col>" + rest;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Prefix our rank icon before the player name; retain existing native and Guest Indicators icons. */
final class MenuRankIcons
{
	private static final Pattern OLD_INSIDE_BRACKET =
		Pattern.compile("( <col=[0-9a-fA-F]{6}>\\[)<img=([0-9]+)> ?");

	private static final Pattern LEADING_TAG =
		Pattern.compile("<(?:img=([0-9]+)|col=[0-9a-fA-F]+|/col)>");

	private MenuRankIcons()
	{
	}

	/** Existing foreign rank icons take priority, including color-wrapped prefixes. */
	static boolean hasNativeRankIcon(String text, Set<Integer> owned)
	{
		if (text == null)
			return false;
		Matcher tags = LEADING_TAG.matcher(text);
		int offset = 0;
		while (tags.find() && tags.start() == offset)
		{
			int index = parseIndex(tags.group(1));
			if (index >= 0 && (owned == null || !owned.contains(index)))
				return true;
			offset = tags.end();
		}
		return false;
	}

	private static int parseIndex(String value)
	{
		if (value == null)
			return -1;
		try
		{
			return Integer.parseInt(value);
		}
		catch (NumberFormatException invalid)
		{
			return -1;
		}
	}

	static String apply(String text, int iconIndex, Set<Integer> owned, boolean enabled)
	{
		if (text == null)
			return null;
		Matcher tags = LEADING_TAG.matcher(text);
		int offset = 0;
		var prefix = new StringBuilder();
		while (tags.find() && tags.start() == offset)
		{
			// Keep other plugins' icons and formatting in their original order.
			if (owned == null || !owned.contains(parseIndex(tags.group(1))))
				prefix.append(tags.group());
			offset = tags.end();
		}
		String cleaned = prefix.append(text.substring(offset)).toString();
		// Also clean up tags produced by earlier developer versions that embedded
		// our icon within [Chapter]; the icon now belongs before the player name.
		Matcher old = OLD_INSIDE_BRACKET.matcher(cleaned);
		if (old.find())
		{
			int prior;
			try
			{
				prior = Integer.parseInt(old.group(2));
			}
			catch (NumberFormatException e)
			{
				prior = -1;
			}
			if (owned != null && owned.contains(prior))
			{
				cleaned =
					cleaned.substring(0, old.start()) + old.group(1) + cleaned.substring(old.end());
			}
		}
		return enabled && iconIndex >= 0 && !hasNativeRankIcon(cleaned, owned)
			? "<img=" + iconIndex + ">" + cleaned : cleaned;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Render selected blue CC tags after Player Indicators preserves player-name styling. */
final class MenuTags
{
	private MenuTags()
	{
	}

	static String apply(String target, List<String> clans, Color color, boolean enabled)
	{
		return apply(target, clans, color, enabled, clans == null ? "" : String.join(", ", clans),
					 Collections.emptySet());
	}

	/**
	 * Keep canonical roster identities for recognition, while showing an
	 * optional user-facing abbreviation. Known former labels allow edits to
	 * update a menu in place instead of piling up old bracketed tags.
	 */
	static String apply(String target, List<String> clans, Color color, boolean enabled,
						String displayName, Set<String> knownNames)
	{
		if (target == null || clans == null || clans.isEmpty())
			return target;
		String canonical = String.join(", ", clans).replaceAll("[<>\\r\\n]", "");
		String display = isNullOrEmpty(displayName) ? canonical : displayName;
		if (canonical.isEmpty())
			return target;
		// Remove only a suffix known to have been produced by Holy Empire.
		// Leave other plugins' colored brackets alone.
		String clean = target;
		Matcher suffix =
			Pattern
				.compile(
					" <col=[0-9a-fA-F]{6}>\\[(?:<img=[0-9]+> ?)?([^<>\\r\\n]{1,240})\\]</col>$")
				.matcher(target);
		if (suffix.find() &&
			(canonical.equals(suffix.group(1)) || display.equals(suffix.group(1)) ||
			 knownNames != null && knownNames.contains(suffix.group(1))))
		{
			clean = target.substring(0, suffix.start());
		}
		clean = clean.replaceFirst(" \\[HE: " + Pattern.quote(canonical) + "\\]$", "");
		if (!enabled || color == null)
			return clean;
		String hex = String.format(Locale.ROOT, "%06x", color.getRGB() & 0xffffff);
		return clean + " <col=" + hex + ">[" + display + "]</col>";
	}

	static String append(String target, List<String> clans, Color color)
	{
		return apply(target, clans, color, true);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Match the 4x5 dot silhouette used by RuneLite's built-in Minimap plugin.
 *  Unlike built-in category sprites, this is per-player and doesn't change global map dots.
 */
final class MinimapDot
{
	private MinimapDot()
	{
	}

	static void draw(Graphics2D graphics, int x, int y, Color color)
	{
		if (color == null)
			return;
		final int left = x - 2, top = y - 2;
		graphics.setColor(color);
		graphics.fillRect(left + 1, top, 2, 1);
		graphics.fillRect(left, top + 1, 4, 2);
		graphics.fillRect(left + 1, top + 3, 2, 1);
		graphics.setColor(Color.BLACK);
		graphics.fillRect(left, top + 3, 1, 1);
		graphics.fillRect(left + 3, top + 3, 1, 1);
		graphics.fillRect(left + 1, top + 4, 2, 1);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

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
			settings = client.getGuestClanSettings();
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
			return new Snapshot(images, false);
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
				add(images, title.getName(), byId.get(title.getId()));
		}
		return new Snapshot(images, complete && !images.isEmpty());
	}

	private static void add(Map<String, BufferedImage> images, String name, BufferedImage image)
	{
		String key = key(name);
		if (image != null && !key.isEmpty() && !"null".equals(key) && !"unranked".equals(key))
			images.putIfAbsent(key, image);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Local opt-in party indicators; never joins or modifies a RuneLite party. */
final class PartyIndicators
{
	private static final long EXPIRY_MS = 30_000L;
	static final PartyIndicators EMPTY =
		new PartyIndicators("", Collections.emptySet(), 0L);
	private final String account;
	private final Set<String> names;
	private final long expiresAt;

	private PartyIndicators(String account, Set<String> names, long expiresAt)
	{
		this.account = account;
		this.names = Collections.unmodifiableSet(names);
		this.expiresAt = expiresAt;
	}

	static PartyIndicators from(String account, EmpirePartyClient.Snapshot snapshot, long now)
	{
		String local = normalize(account);
		if (local.isEmpty() || snapshot == null || !snapshot.inParty() ||
			snapshot.members.stream().noneMatch(member -> member.mine &&
				local.equals(normalize(member.name))))
			return EMPTY;
		Set<String> names = new HashSet<>();
		for (EmpirePartyClient.Person member : snapshot.members)
		{
			String name = normalize(member.name);
			if (!name.isEmpty() && !member.mine && !local.equals(name))
				names.add(name);
		}
		return new PartyIndicators(local, names, now + EXPIRY_MS);
	}

	boolean contains(String local, String player, long now)
	{
		return now < expiresAt && account.equals(normalize(local)) &&
			names.contains(normalize(player));
	}

	static boolean enabled(boolean inEmpireParty, boolean indicatorsRunning,
						   PlayerIndicatorsConfig config, boolean inPvp)
	{
		return inEmpireParty && indicatorsRunning && config != null &&
			EmpireHighlightPriority.enabled(config.highlightPartyMembers(), inPvp);
	}

	static boolean empireWins(boolean empireEligible, EmpireHighlightPriority priority,
							  int nativeCategory, boolean empirePartyHighlight)
	{
		return empireEligible && EmpireHighlightPriority.selected(priority)
			.mayHighlightCategory(empirePartyHighlight ? 6 : nativeCategory);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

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
			return null;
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
				return rank == FriendsChatRank.UNRANKED ? 0 : width(friendsIcon.apply(rank));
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

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Idempotent, purely advisory world-player menu annotations. */
final class PlayerWarnings
{
	static final Color DEFAULT_ENEMY_COLOR = new Color(0xff9f43);

	private PlayerWarnings()
	{
	}


	static String append(String target, boolean banned, boolean enemy, Color enemyColor)
	{
		if (target == null)
			return null;
		String result = target;
		if (banned && !result.contains("[BAN-LIST WARNING]"))
			result += " <col=ff5555>[BAN-LIST WARNING]</col>";
		if (enemy && !result.contains("[ENEMY CLAN]"))
		{
			Color color = enemyColor == null ? DEFAULT_ENEMY_COLOR : enemyColor;
			String hex = String.format("%06x", color.getRGB() & 0xffffff);
			result += " <col=" + hex + ">[ENEMY CLAN]</col>";
		}
		return result;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Holy Empire-specific player identification is never drawn in PvP.
 * Unlike ordinary friends/clan indicators, cross-chapter roster data could
 * identify opponents, including members of other Holy Empire clans.
 */
final class PvpPolicy
{
	private PvpPolicy()
	{
	}

	static boolean suppressPlayerIndicators(Client client)
	{
		if (client == null)
			return true;
		return suppressPlayerIndicators(client.getVarbitValue(VarbitID.INSIDE_WILDERNESS),
										client.getVarbitValue(VarbitID.PVP_AREA_CLIENT),
										client.getWorldType());
	}

	static boolean suppressPlayerIndicators(int wilderness, int pvpArea,
											Collection<WorldType> worldTypes)
	{
		// When the current world isn't known yet, hide the indicators until it is.
		if (worldTypes == null || wilderness != 0 || pvpArea != 0)
			return true;
		return WorldType.isPvpWorld(worldTypes) || worldTypes.contains(WorldType.PVP) ||
			worldTypes.contains(WorldType.HIGH_RISK) || worldTypes.contains(WorldType.DEADMAN) ||
			worldTypes.contains(WorldType.BOUNTY) || worldTypes.contains(WorldType.PVP_ARENA) ||
			worldTypes.contains(WorldType.LAST_MAN_STANDING) ||
			worldTypes.contains(WorldType.TOURNAMENT_WORLD);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** A single display policy for chapter rows and global member search results. */
final class RankDisplay
{
	static final Color GOLD = new Color(255, 215, 0);

	private RankDisplay()
	{
	}

	static boolean isEmperor(String playerName)
	{
		return "not needed".equals(WomDirectoryClient.normalize(playerName));
	}

	static String title(ChapterMember member)
	{
		return isEmperor(member.name) ? "Emperor" : member.readableRank();
	}

	static Icon icon(ChapterMember member)
	{
		return isEmperor(member.name) ? EmpireAssets.emperorIcon()
									  : EmpireAssets.rankIcon(member.rank);
	}

	static Color titleColor(ChapterMember member)
	{
		return isEmperor(member.name) ? GOLD : new Color(173, 188, 208);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Shared membership of any verified Holy Empire chapter, not surname/tag matching. */
final class SameChapterVisibility
{
	private SameChapterVisibility()
	{
	}

	static boolean isSameChapter(List<String> localChapters, List<String> targetChapters)
	{
		if (localChapters == null || localChapters.isEmpty() || targetChapters == null ||
			targetChapters.isEmpty())
			return false;
		for (String chapter : localChapters)
		{
			if (chapter == null)
				continue;
			for (String target : targetChapters)
			{
				if (WomDirectoryClient.normalize(chapter).equals(
						WomDirectoryClient.normalize(target)))
					return true;
			}
		}
		return false;
	}

	/** Independent Empire rank settings; an existing foreign rank always wins. */
	static boolean showRankIcon(boolean globalEnabled, boolean sameChapter,
								boolean sameChapterEnabled, boolean nativeRankIconPresent)
	{
		return !nativeRankIconPresent && (sameChapter ? sameChapterEnabled : globalEnabled);
	}

	/** Same-chapter CC visibility is independent of the Empire-wide CC setting. */
	static boolean showMenuTag(boolean globalEnabled, boolean sameChapter, boolean showSame)
	{
		return sameChapter ? showSame : globalEnabled;
	}

	static boolean showOverhead(boolean enabled, boolean sameChapter, boolean allowSame)
	{
		return enabled && (!sameChapter || allowSame);
	}

	static boolean showDot(boolean enabled, boolean sameChapter, boolean allowSame)
	{
		return enabled && (!sameChapter || allowSame);
	}
}

/**
 * Optional POH board presentation sorting. Moves ALL cells in each row as a
 * unit, including the native Enter House button. Click handlers are never
 * altered. Leaves the game ordering untouched unless explicitly enabled.
 */
final class HouseAdvertisementSorter
{
	static final int[] COLUMNS = {InterfaceID.PohBoard.NAME,	  InterfaceID.PohBoard.LOCATION,
								  InterfaceID.PohBoard.TIME,	  InterfaceID.PohBoard.LEVEL,
								  InterfaceID.PohBoard.ALTAR,	  InterfaceID.PohBoard.NEXUS,
								  InterfaceID.PohBoard.GLORY,	  InterfaceID.PohBoard.POOL,
								  InterfaceID.PohBoard.SPELLBOOK, InterfaceID.PohBoard.ARMOUR};
	private final Map<Widget, Integer> savedOriginalY = new WeakHashMap<>();

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Row
	{
		final String name;
		final int y;
		final boolean member;
		final Widget nameWidget;


	}

	/** Stable partition: preserve the original ordering within each group. */
	static <T> List<T> empireFirst(List<T> rows, java.util.function.Predicate<T> isMember)
	{
		List<T> result = new ArrayList<>(rows);
		result.sort(Comparator.comparing(value -> !isMember.test(value)));
		return result;
	}

	void clear()
	{
		savedOriginalY.clear();
	}

	void restore()
	{
		for (Map.Entry<Widget, Integer> entry : savedOriginalY.entrySet())
		{
			Widget widget = entry.getKey();
			if (widget != null)
			{
				widget.setOriginalY(entry.getValue());
				widget.revalidate();
			}
		}
		savedOriginalY.clear();
	}

	/**
	 * Invoke only on the client render thread. Skip inconsistent boards
	 * rather than risk separating a name from its clickable house button.
	 */
	void pinEmpireHosts(Client client, Map<String, List<String>> roster)
	{
		if (roster == null || roster.isEmpty())
			return;
		Widget names = client.getWidget(InterfaceID.PohBoard.NAME);
		Widget arrows = client.getWidget(InterfaceID.PohBoard.BUTTON);
		if (names == null || arrows == null)
			return;
		Widget[] nameWidgets = names.getDynamicChildren();
		Widget[] arrowWidgets = arrows.getDynamicChildren();
		if (nameWidgets == null || arrowWidgets == null)
			return;
		List<Row> rows = new ArrayList<>();
		Set<String> namesSeen = new HashSet<>();
		Set<Integer> ysSeen = new HashSet<>();
		for (Widget widget : nameWidgets)
		{
			if (widget == null || widget.isHidden() || widget.getOpacity() == 255)
				continue;
			String name = WomDirectoryClient.normalize(
				HolyEmpireHouseAdvertisementOverlay.plainHostName(widget.getText()));
			if (name.isEmpty())
				continue;
			int y = widget.getRelativeY();
			if (!namesSeen.add(name) || !ysSeen.add(y))
			{
				return; // Ambiguous list; do not modify native click targets.
			}
			rows.add(new Row(
				name, y, HolyEmpireHouseAdvertisementOverlay.isRosterHost(widget.getText(), roster),
				widget));
		}
		if (rows.size() < 2 || rows.size() > 75)
			return;
		rows.sort(Comparator.comparingInt(row -> row.y));
		List<Row> order = empireFirst(rows, row -> row.member);
		if (order.equals(rows))
			return;

		Map<Integer, Row> byY = new HashMap<>();
		Map<String, Row> byName = new HashMap<>();
		Map<Row, Integer> originalIndex = new HashMap<>();
		Map<Row, Integer> targetIndex = new HashMap<>();
		for (int i = 0; i < rows.size(); i++)
		{
			Row row = rows.get(i);
			byY.put(row.y, row);
			byName.put(row.name, row);
			originalIndex.put(row, i);
			targetIndex.put(order.get(i), i);
		}

		// Validate native Enter House click targets before touching ANY
		// coordinates. Reordering only the names would mislead the player.
		Map<Row, Widget> buttonsByRow = new HashMap<>();
		for (Widget arrow : arrowWidgets)
		{
			if (arrow == null || arrow.isHidden() || arrow.getOpacity() == 255)
				continue;
			String host =
				HolyEmpireHouseAdvertisementOverlay.enterButtonHost(arrow.getOnOpListener());
			Row row = byName.get(host);
			if (row != null && buttonsByRow.putIfAbsent(row, arrow) != null)
				return;
		}
		if (buttonsByRow.size() != rows.size())
			return;

		// Collect all movements before changing widget positions.
		Map<Widget, Integer> newOriginalYs = new HashMap<>();
		for (int column : COLUMNS)
		{
			Widget container = client.getWidget(column);
			if (container == null)
				return;
			Widget[] cells = container.getDynamicChildren();
			if (cells == null)
				return;
			for (Widget cell : cells)
			{
				if (cell == null)
					continue;
				Row source = byY.get(cell.getRelativeY());
				if (source != null && cell.getHeight() > 0)
					newOriginalYs.put(cell, targetIndex.get(source) * cell.getHeight());
			}
		}
		for (Row row : rows)
		{
			Widget arrow = buttonsByRow.get(row);
			int oldIndex = originalIndex.get(row);
			int newIndex = targetIndex.get(row);
			int height = arrow.getHeight();
			if (height < 1)
				return;
			int oldY = arrow.getRelativeY();
			int padding = (oldY - height * oldIndex) / (2 * oldIndex + 1);
			int targetY = newIndex * height + (2 * newIndex + 1) * padding;
			newOriginalYs.put(arrow, targetY);
		}
		if (!newOriginalYs.keySet().containsAll(
				new java.util.HashSet<>(Arrays.asList(nameWidgets))))
		{
			// Hidden/padded native widgets can be unrelated to rows. Require
			// every actual visible host row to have a planned position.
			for (Row row : rows)
			{
				if (!newOriginalYs.containsKey(row.nameWidget))
					return;
			}
		}
		for (Map.Entry<Widget, Integer> move : newOriginalYs.entrySet())
		{
			Widget widget = move.getKey();
			if (widget.getOriginalY() != move.getValue())
			{
				savedOriginalY.putIfAbsent(widget, widget.getOriginalY());
				widget.setOriginalY(move.getValue());
				widget.revalidate();
			}
		}
	}
}

/**
 * Observes equipment changes only. Never clicks, equips, or changes game items.
 * Every genuine unequipped -> equipped transition triggers at most one refresh.
 */
final class ClanVexillumEquipTrigger
{
	private static final long MIN_INTERVAL_MS = 15_000L;
	private boolean equipped;
	private long lastTriggeredAt = -1L;

	static boolean isClanVexillum(int itemId)
	{
		switch (itemId)
		{
		case ItemID.CLAN_VEXILLUM_BLACK:
		case ItemID.CLAN_VEXILLUM_ORANGE:
		case ItemID.CLAN_VEXILLUM_BLUE:
		case ItemID.CLAN_VEXILLUM_RED:
		case ItemID.CLAN_VEXILLUM_GREEN:
		case ItemID.CLAN_VEXILLUM_YELLOW:
		case ItemID.CLAN_VEXILLUM_LIGHTBLUE:
		case ItemID.CLAN_VEXILLUM_PINK:
			return true;
		default:
			return false;
		}
	}

	boolean onContainerChanged(int containerId, ItemContainer equipment, long now)
	{
		if (containerId != InventoryID.WORN || equipment == null)
			return false;
		Item[] items = equipment.getItems();
		int weaponIndex = EquipmentInventorySlot.WEAPON.getSlotIdx();
		boolean nowEquipped = items != null && items.length > weaponIndex &&
							  items[weaponIndex] != null &&
							  isClanVexillum(items[weaponIndex].getId());
		boolean newlyEquipped = nowEquipped && !equipped;
		equipped = nowEquipped;
		if (!newlyEquipped)
			return false;
		if (lastTriggeredAt >= 0 && now >= lastTriggeredAt &&
			now - lastTriggeredAt < MIN_INTERVAL_MS)
			return false;
		lastTriggeredAt = now;
		return true;
	}

	void reset()
	{
		equipped = false;
		lastTriggeredAt = -1L;
	}
}

/** One safe Jagex-chat formatting path for all user-visible Empire notices. */
final class EmpireChatText
{
	private EmpireChatText()
	{
	}

	/** OSRS game chat cannot render emoji and many Discord Unicode symbols.
	 * Keep the full Unicode title in the Events panel and native notifications;
	 * only game-chat messages are converted to readable ASCII. */
	static String readableGameText(String source)
	{
		if (isNullOrEmpty(source))
			return "";
		String decomposed = Normalizer.normalize(source, Normalizer.Form.NFKD);
		var result = new StringBuilder(decomposed.length());
		for (int offset = 0; offset < decomposed.length();)
		{
			int character = decomposed.codePointAt(offset);
			offset += Character.charCount(character);
			switch (character)
			{
				case '\u2018':
				case '\u2019':
				case '\u201a':
				case '\u201b':
				case '\u2032':
					result.append('\'');
					break;
				case '\u201c':
				case '\u201d':
				case '\u201e':
				case '\u201f':
				case '\u2033':
					result.append('"');
					break;
				case '\u2010':
				case '\u2011':
				case '\u2012':
				case '\u2013':
				case '\u2014':
				case '\u2015':
				case '\u2212':
					result.append('-');
					break;
				case '\u2026':
					result.append("...");
					break;
				default:
					int type = Character.getType(character);
					if (character >= 0x20 && character <= 0x7e)
						result.append((char)character);
					else if (type == Character.NON_SPACING_MARK ||
						type == Character.COMBINING_SPACING_MARK ||
						type == Character.ENCLOSING_MARK ||
						character == 0x200d || character == 0x200c)
					{
						// Remove accents following NFKD, emoji modifiers,
						// variation selectors and zero-width joiners.
					}
					else
					{
						// Replace unsupported emoji/symbols with a separator,
						// not the visible question marks emitted by game chat.
						result.append(' ');
					}
			}
		}
		return result.toString().replaceAll("\\s+", " ").trim();
	}

	static QueuedMessage coloredGameMessage(String message, Color color)
	{
		// Game chat uses Jagex markup, not Swing HTML entities. Strip only
		// unrenderable Unicode, then escape markup while preserving quotes.
		String readable = readableGameText(message);
		String formatted = new ChatMessageBuilder()
			.append(color, Text.escapeJagex(readable))
			.build();
		return QueuedMessage.builder()
			.type(ChatMessageType.GAMEMESSAGE)
			.value(readable)
			.runeLiteFormattedMessage(formatted)
			.build();
	}
}
