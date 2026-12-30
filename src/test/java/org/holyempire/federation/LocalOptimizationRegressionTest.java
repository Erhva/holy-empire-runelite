/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.border.CompoundBorder;
import javax.swing.border.LineBorder;
import net.runelite.api.Client;
import net.runelite.api.widgets.Widget;
import org.junit.Test;
import static org.junit.Assert.*;

public class LocalOptimizationRegressionTest
{
	@Test public void optionalCollectionsRetainTheirTolerantDisplaySemantics()
	{
		JsonObject root = JsonFields.parseObject("{\"null\":null,\"wrong\":42,\"rows\":[1],\"object\":{\"x\":2}}");
		for (String key : List.of("missing", "null", "wrong"))
		{
			assertEquals(0, JsonFields.arrayOrEmpty(root, key).size());
			assertEquals(0, JsonFields.objectOrEmpty(root, key).size());
		}
		assertSame(root.get("rows"), JsonFields.arrayOrEmpty(root, "rows"));
		assertSame(root.get("object"), JsonFields.objectOrEmpty(root, "object"));
		JsonArray firstEmpty = JsonFields.arrayOrEmpty(root, "missing");
		firstEmpty.add(9);
		assertEquals("Fallbacks cannot leak mutations between responses", 0,
			JsonFields.arrayOrEmpty(root, "missing").size());
	}

	@Test public void skillMapsPreserveOrderAndStillRejectInvalidValues()
	{
		JsonObject root = JsonFields.parseObject("{\"skills\":{\"Mining\":99,\"Smithing\":88}}");
		Map<String, Integer> skills = JsonFields.intMap(root, "skills");
		assertEquals(List.of("Mining", "Smithing"), new ArrayList<>(skills.keySet()));
		assertEquals(Integer.valueOf(99), skills.get("Mining"));
		for (String json : List.of("{}", "{\"skills\":null}", "{\"skills\":false}"))
			assertTrue(JsonFields.intMap(JsonFields.parseObject(json), "skills").isEmpty());
		assertThrows(RuntimeException.class, () -> JsonFields.intMap(
			JsonFields.parseObject("{\"skills\":{\"Mining\":\"invalid\"}}"), "skills"));
		assertThrows(RuntimeException.class, () -> JsonFields.intMap(
			JsonFields.parseObject("{\"skills\":{\"Mining\":null}}"), "skills"));
	}

	@Test public void optionalConfigurationDoesNotHideInvalidRequiredFields() throws Exception
	{
		ChapterConfigClient.Config config = ChapterConfigClient.parse(JsonFields.parseObject(
			"{\"points\":{\"progression\":null},\"recruitment\":false,\"attendance\":{\"channel_id\":null}}"));
		assertTrue(config.progression.isEmpty());
		assertEquals("", config.recruitmentChannelId);
		assertEquals("", config.attendanceChannelId);
		PointsClient.Overview points = PointsClient.parse(JsonFields.parseObject(
			"{\"enabled\":true,\"members\":false,\"reports\":null}"));
		assertTrue(points.members.isEmpty());
		assertTrue(points.reports.isEmpty());
		assertThrows(IOException.class, () -> PointsClient.parse(JsonFields.parseObject(
			"{\"members\":[{\"rsn\":\"Harohad\",\"points\":\"invalid\"}]}")));
		assertThrows(IOException.class, () -> ChapterConfigClient.parse(JsonFields.parseObject(
			"{\"points\":{\"progression\":[{\"rank\":\"Member\"}]}}")));
	}

	@Test public void absentOnlyFieldsRetainStrictNullAndMalformedValueHandling()
	{
		JsonObject root = JsonFields.parseObject("{\"null\":null,\"wrong\":false,\"number\":7,\"text\":\"value\",\"array\":[1],\"object\":{}}");
		assertEquals("", JsonFields.stringIfAbsent(root, "missing"));
		assertEquals("value", JsonFields.stringIfAbsent(root, "text"));
		assertEquals(-1, JsonFields.intIfAbsent(root, "missing", -1));
		assertEquals(7, JsonFields.intIfAbsent(root, "number", -1));
		assertEquals(new JsonArray(), JsonFields.arrayIfAbsent(root, "missing"));
		assertEquals(new JsonObject(), JsonFields.objectIfAbsent(root, "missing"));
		assertSame(root.get("array"), JsonFields.arrayIfAbsent(root, "array"));
		assertSame(root.get("object"), JsonFields.objectIfAbsent(root, "object"));
		assertThrows(RuntimeException.class, () -> JsonFields.stringIfAbsent(root, "null"));
		assertThrows(RuntimeException.class, () -> JsonFields.intIfAbsent(root, "null", -1));
		for (String invalid : List.of("null", "wrong"))
		{
			assertThrows(RuntimeException.class, () -> JsonFields.objectIfAbsent(root, invalid));
			assertThrows(RuntimeException.class, () -> JsonFields.arrayIfAbsent(root, invalid));
		}
	}

	@Test public void partyInvitationsAndJoinRequestsKeepDistinctFields() throws Exception
	{
		JsonObject root = JsonFields.parseObject("{\"invites\":[],\"join_requests\":[],\"messages\":[]}");
		JsonObject invitation = JsonFields.parseObject("{\"id\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"name\":\"Alice\",\"activity\":\"nex\",\"member_count\":4,\"combat\":\"ignored\",\"skills\":{\"Attack\":89}}");
		JsonObject request = JsonFields.parseObject("{\"id\":\"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb\",\"name\":\"Bob\",\"activity\":\"nex\",\"member_count\":\"ignored\",\"combat\":110,\"skills\":{\"Hitpoints\":90}}");
		request.addProperty("requirement_warning", "x".repeat(310));
		root.getAsJsonArray("invites").add(invitation);
		root.getAsJsonArray("join_requests").add(request);
		EmpirePartyClient.Snapshot result = EmpirePartyClient.parse(root);
		EmpirePartyClient.Person invited = result.invites.get(0);
		EmpirePartyClient.Person requested = result.joinRequests.get(0);
		assertEquals(4, invited.memberCount);
		assertEquals(0, invited.combat);
		assertEquals("", invited.requirementWarning);
		assertEquals(Map.of("Attack", 89), invited.skills);
		assertEquals(0, requested.memberCount);
		assertEquals(110, requested.combat);
		assertEquals(300, requested.requirementWarning.length());
		assertEquals(Map.of("Hitpoints", 90), requested.skills);
		assertNull(JsonFields.nullableInt(request, "missing"));
		request.add("combat", com.google.gson.JsonNull.INSTANCE);
		assertNull(JsonFields.nullableInt(request, "combat"));
		request.addProperty("combat", "invalid");
		assertThrows(RuntimeException.class, () -> JsonFields.nullableInt(request, "combat"));
	}

	@Test public void compactJsonUtf8SerializationRetainsNonAsciiAndNullFields()
	{
		JsonObject document = JsonFields.actionPayload("save_points");
		document.addProperty("name", "Ærhva · 勇");
		document.add("null", com.google.gson.JsonNull.INSTANCE);
		assertArrayEquals(document.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),
			JsonFields.utf8(document));
		assertEquals(document, JsonFields.parseObject(JsonFields.utf8(document)));
	}

	@Test public void actionPayloadPreservesJsonAndDoesNotReuseMutableObjects()
	{
		JsonObject payload = JsonFields.actionPayload("save_points");
		assertEquals("save_points", payload.get("action").getAsString());
		assertEquals(1, payload.size());
		payload.addProperty("extra", true);
		assertEquals(1, JsonFields.actionPayload("save_points").size());
		assertTrue(JsonFields.actionPayload(null).get("action").isJsonNull());
	}

	@Test public void sharedRsvpFormattingClearsOldBorderWhenStatusChanges() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			JButton button = EmpireTheme.button("RSVP", false);
			String[] states = {"going", "declined", "maybe", ""};
			String[] labels = {"RSVP · Going", "RSVP · Can't Go", "RSVP · Maybe", "RSVP"};
			java.awt.Color[] colors = {EmpireTheme.RSVP_GOING_EDGE, EmpireTheme.RSVP_DECLINED_EDGE,
				EmpireTheme.GOLD_EDGE, EmpireTheme.GOLD_EDGE};
			for (int i = 0; i < states.length; i++)
			{
				assertEquals(labels[i] + " ▼", FederationPanel.rsvpButtonText(states[i], false));
				assertEquals(labels[i] + " ▲", FederationPanel.rsvpButtonText(states[i], true));
				FederationPanel.styleRsvpBorder(button, states[i]);
				LineBorder edge = (LineBorder)((CompoundBorder)button.getBorder()).getOutsideBorder();
				assertEquals(colors[i], edge.getLineColor());
				assertEquals(i < 2 ? 2 : 1, edge.getThickness());
				if (i >= 2)
					assertNull(button.getClientProperty("holyEmpireAccentEdge"));
			}
		});
	}

	@Test public void chapterAppearanceTableUsesEveryOriginalLiveConfigGetter()
	{
		java.util.concurrent.atomic.AtomicReference<String> getter = new java.util.concurrent.atomic.AtomicReference<>();
		FederationConfig config = (FederationConfig) Proxy.newProxyInstance(
			FederationConfig.class.getClassLoader(), new Class<?>[] {FederationConfig.class},
			(proxy, method, args) -> {
				String name = method.getName();
				if ("useChapterDotColors".equals(name)) return true;
				getter.set(name);
				if (name.startsWith("dotColor")) return java.awt.Color.PINK;
				if (name.startsWith("tagName")) return "Custom";
				if ("memberColor".equals(name)) return java.awt.Color.BLUE;
				throw new AssertionError(name);
			});
		for (String chapter : List.of("Holy Empire", "World 465", "House of 465", "Holy Guard",
			"Holy Kingdom", "Sacred Order", "Holy Heart", "Six Shooters", "Cadia", "Holy Cow",
			"Holy Soul", "Holy Calf", "Holy Lights", "Holy Smokes", "Sacred Blade",
			"Ultramarines", "Holy Chaos", "Holy Mafia"))
		{
			StringBuilder suffix = new StringBuilder();
			for (String word : chapter.split(" "))
				suffix.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
			assertEquals(java.awt.Color.PINK, ChapterIndicatorColors.dotColor(config, List.of(chapter)));
			assertEquals("dotColor" + suffix, getter.get());
			assertEquals("Custom", ChapterTagNames.affiliation(config, List.of(chapter)));
			assertEquals("tagName" + suffix, getter.get());
		}
		assertEquals(java.awt.Color.BLUE, ChapterIndicatorColors.dotColor(config, List.of("Unknown")));
		assertEquals("Unknown", ChapterTagNames.affiliation(config, List.of("Unknown")));
	}

	@Test public void hiscoreModeTablePreservesTheOriginalMetricAndDisplayOrder() throws Exception
	{
		java.lang.reflect.Field field = LfgRaidCounts.class.getDeclaredField("RAID_HISCORES");
		field.setAccessible(true);
		Map<?, ?> actual = (Map<?, ?>) field.get(null);
		assertEquals(Map.of(
			"chambers_of_xeric", List.of(
				Map.entry("normal", net.runelite.client.hiscore.HiscoreSkill.CHAMBERS_OF_XERIC),
				Map.entry("cm", net.runelite.client.hiscore.HiscoreSkill.CHAMBERS_OF_XERIC_CHALLENGE_MODE)),
			"theatre_of_blood", List.of(
				Map.entry("normal", net.runelite.client.hiscore.HiscoreSkill.THEATRE_OF_BLOOD),
				Map.entry("hard", net.runelite.client.hiscore.HiscoreSkill.THEATRE_OF_BLOOD_HARD_MODE)),
			"tombs_of_amascut", List.of(
				Map.entry("normal", net.runelite.client.hiscore.HiscoreSkill.TOMBS_OF_AMASCUT),
				Map.entry("expert", net.runelite.client.hiscore.HiscoreSkill.TOMBS_OF_AMASCUT_EXPERT)),
			"the_fractured_archive", List.of(
				Map.entry("normal", net.runelite.client.hiscore.HiscoreSkill.THE_FRACTURED_ARCHIVE))
		), actual);
	}

	@Test public void indexedActivityLookupPreservesNullAndDifficultyBehavior()
	{
		assertNull(LfgClient.activity(null));
		assertNull(LfgClient.activity("unknown"));
		for (LfgClient.Activity activity : LfgClient.ACTIVITIES)
		{
			assertSame(activity, LfgClient.activity(activity.id));
			String[] titleParts = activity.title.split(" · ", 2);
			assertEquals(titleParts[0], activity.raidTitle());
			assertEquals(titleParts.length == 1 ? "" : titleParts[1], activity.difficulty());
		}
	}

	@Test public void raidObservationSharesTotalsAcrossDifficultiesAndClearsOnAccountChange()
	{
		AtomicReference<String> text = new AtomicReference<>(
			"Chambers of Xeric<br>Completions: 12<br>Challenge Mode completions: 3");
		Widget header = (Widget) Proxy.newProxyInstance(Widget.class.getClassLoader(),
			new Class<?>[] {Widget.class}, (proxy, method, args) -> {
				switch (method.getName())
				{
				case "getText": return text.get();
				case "isHidden": return false;
				case "getDynamicChildren": return null;
				default: throw new AssertionError(method.getName());
				}
			});
		Client client = (Client) Proxy.newProxyInstance(Client.class.getClassLoader(),
			new Class<?>[] {Client.class}, (proxy, method, args) -> {
				if ("getWidget".equals(method.getName())) return text.get() == null ? null : header;
				throw new AssertionError(method.getName());
			});
		LfgRaidCounts counts = new LfgRaidCounts();
		counts.observe(client, "harohad");
		LfgRaidCounts.Count raid = counts.cached("harohad", "chambers_of_xeric");
		assertNotNull(raid);
		assertEquals(15, raid.value);
		assertEquals(Map.of("normal", 12, "cm", 3), raid.modes);
		counts.observe(client, "harohad");
		assertSame("Unchanged collection log should not be parsed again", raid,
			counts.cached("harohad", "chambers_of_xeric"));
		text.set("<col=ffff00>  CHAMBERS OF XERIC </col><br/>Completions: 13<br>Challenge Mode completions: 3");
		counts.observe(client, "harohad");
		LfgRaidCounts.Count changed = counts.cached("harohad", "chambers_of_xeric");
		assertEquals(16, changed.value);
		assertEquals(Map.of("normal", 13, "cm", 3), changed.modes);
		assertNotSame(raid, changed);
		text.set("Chambers of Xeric<br>Completions: 99999999999999");
		counts.observe(client, "harohad");
		assertSame(changed, counts.cached("harohad", "chambers_of_xeric"));
		text.set("Chambers of Xeric<br>Completions: 12<br>Challenge Mode completions: 3");
		counts.observe(client, "harohad");
		LfgRaidCounts.Count beforeSwitch = counts.cached("harohad", "chambers_of_xeric");
		assertNull(counts.cached("aerhva", "chambers_of_xeric"));
		counts.observe(client, "aerhva");
		assertNull(counts.cached("harohad", "chambers_of_xeric"));
		assertNotSame(beforeSwitch, counts.cached("aerhva", "chambers_of_xeric"));
		assertEquals(15, counts.cached("aerhva", "chambers_of_xeric").value);
		text.set(null);
		counts.observe(client, "harohad");
		assertNull(counts.cached("harohad", "chambers_of_xeric"));
		assertNull(counts.cached("aerhva", "chambers_of_xeric"));
	}

	@Test public void validationPatternsRetainExactCharacterAndLengthRules()
	{
		for (String value : List.of("", "a", "a".repeat(31), "f".repeat(32),
			"0".repeat(33), "0a".repeat(32), "A".repeat(64), "g".repeat(64),
			"0".repeat(65), "a".repeat(128), "a".repeat(129),
			"_".repeat(32), "-".repeat(32), "é".repeat(32), "a".repeat(32) + "\n"))
		{
			assertEquals(value.matches("[0-9a-f]{32}"), ValidationChecks.hex32(value));
			assertEquals(value.matches("[0-9a-f]{64}"), ValidationChecks.hex64(value));
			assertEquals(value.matches("[A-Za-z0-9_-]{32,128}"), ValidationChecks.opaqueToken(value));
		}
		assertThrows(NullPointerException.class, () -> ValidationChecks.hex32(null));
		assertThrows(NullPointerException.class, () -> ValidationChecks.hex64(null));
		assertThrows(NullPointerException.class, () -> ValidationChecks.opaqueToken(null));
	}

	@Test public void sharedSkillGridRetainsListingAndInvitationPresentation() throws Exception
	{
		Method render = FederationPanel.class.getDeclaredMethod("addSkillGrid", JPanel.class,
			Iterable.class, Map.class, boolean.class);
		render.setAccessible(true);
		SwingUtilities.invokeAndWait(() -> {
			FederationPanel panel = new FederationPanel();
			JPanel listing = new JPanel();
			JPanel invitation = new JPanel();
			try
			{
				render.invoke(panel, listing, List.of("Mining", "Smithing", "Fishing"),
					Map.of("Mining", 99, "Fishing", 87), true);
				render.invoke(panel, invitation, List.of("Fishing", "invalid", "Mining"),
					Map.of("Mining", 99, "invalid", 99, "Fishing", 87), false);
				JPanel empty = new JPanel();
				render.invoke(panel, empty, List.of(), Map.of(), false);
				assertEquals(0, empty.getComponentCount());
			}
			catch (ReflectiveOperationException failure)
			{
				throw new AssertionError(failure);
			}
			assertEquals(2, listing.getComponentCount());
			assertEquals(2, invitation.getComponentCount());
			JPanel listings = (JPanel) listing.getComponent(1);
			JPanel invitations = (JPanel) invitation.getComponent(1);
			assertEquals(4, ((GridLayout) listings.getLayout()).getHgap());
			assertEquals(3, ((GridLayout) invitations.getLayout()).getHgap());
			assertEquals(2, listings.getComponentCount());
			assertEquals(2, invitations.getComponentCount());
			JLabel first = (JLabel) listings.getComponent(0);
			JLabel second = (JLabel) invitations.getComponent(0);
			assertEquals("99", first.getText());
			assertEquals("87", second.getText());
			assertEquals("Mining 99", first.getToolTipText());
			assertEquals("Fishing", second.getToolTipText());
			assertEquals(14f, first.getFont().getSize2D(), 0f);
			assertEquals(12f, second.getFont().getSize2D(), 0f);
			assertNotNull(first.getIcon());
			assertNotNull(second.getIcon());
		});
	}

	@Test public void bundledIconsReuseTheExistingArtworkAndDimensions() throws Exception
	{
		for (String name : List.of("guest-party", "volcanic-mine"))
		{
			BufferedImage expected = ImageIO.read(getClass().getResource("/activity-icons/" + name + ".png"));
			Icon icon = EmpireAssets.activityIcon(name);
			assertNotNull(icon);
			assertSame(icon, EmpireAssets.activityIcon(name));
			assertEquals(expected.getWidth(), icon.getIconWidth());
			assertEquals(expected.getHeight(), icon.getIconHeight());
			assertImagePixels(expected, (BufferedImage) ((ImageIcon) icon).getImage());
		}
		for (String name : List.of("discord", "clanfinder"))
		{
			BufferedImage source = ImageIO.read(getClass().getResource("/social-icons/" + name + ".png"));
			BufferedImage expected = new BufferedImage(22, 22, BufferedImage.TYPE_INT_ARGB);
			Graphics2D graphics = expected.createGraphics();
			graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			graphics.drawImage(source, 0, 0, 22, 22, null);
			graphics.dispose();
			Icon icon = EmpireAssets.socialIcon(name);
			assertSame(icon, EmpireAssets.socialIcon(name));
			assertEquals(22, icon.getIconWidth());
			assertEquals(22, icon.getIconHeight());
			assertImagePixels(expected, (BufferedImage) ((ImageIcon) icon).getImage());
		}
		assertNull(EmpireAssets.activityIcon("unknown"));
		assertNull(EmpireAssets.socialIcon("unknown"));
	}

	private static void assertImagePixels(BufferedImage expected, BufferedImage actual)
	{
		assertEquals(expected.getWidth(), actual.getWidth());
		assertEquals(expected.getHeight(), actual.getHeight());
		assertArrayEquals(expected.getRGB(0, 0, expected.getWidth(), expected.getHeight(), null, 0, expected.getWidth()),
			actual.getRGB(0, 0, actual.getWidth(), actual.getHeight(), null, 0, actual.getWidth()));
	}

	@Test public void sizedSpritesAreSharedBetweenLabelsAndButtons() throws Exception
	{
		Method render = FederationPanel.class.getDeclaredMethod("applySprite", int.class, int.class, Consumer.class);
		render.setAccessible(true);
		java.lang.reflect.Field cache = FederationPanel.class.getDeclaredField("spriteImgCache");
		cache.setAccessible(true);
		SwingUtilities.invokeAndWait(() -> {
			FederationPanel panel = new FederationPanel();
			try
			{
				BufferedImage source = new BufferedImage(11, 17, BufferedImage.TYPE_INT_ARGB);
				@SuppressWarnings("unchecked")
				Map<Integer, BufferedImage> images = (Map<Integer, BufferedImage>) cache.get(panel);
				images.put(12345, source);
				JButton button = new JButton();
				JLabel label = new JLabel();
				render.invoke(panel, 12345, 0, (Consumer<Icon>)button::setIcon);
				render.invoke(panel, 12345, 0, (Consumer<Icon>)label::setIcon);
				assertSame(button.getIcon(), label.getIcon());
				assertSame(source, ((ImageIcon) label.getIcon()).getImage());
				render.invoke(panel, 12345, 29, (Consumer<Icon>)button::setIcon);
				render.invoke(panel, 12345, 29, (Consumer<Icon>)label::setIcon);
				assertSame(button.getIcon(), label.getIcon());
				assertEquals(29, label.getIcon().getIconWidth());
				assertEquals(29, label.getIcon().getIconHeight());
				render.invoke(panel, 12345, 16, (Consumer<Icon>)button::setIcon);
				assertNotSame(button.getIcon(), label.getIcon());
				assertEquals(16, button.getIcon().getIconWidth());
				Icon before = button.getIcon();
				render.invoke(panel, -1, 16, (Consumer<Icon>)button::setIcon);
				assertSame(before, button.getIcon());
			}
			catch (ReflectiveOperationException error)
			{
				throw new AssertionError(error);
			}
			finally
			{
				panel.stopPrivateCacheTimer();
			}
		});
	}

	@Test public void stringSetsPreserveMissingFieldAndJoinedActivitySemantics() throws Exception
	{
		JsonObject fields = JsonFields.parseObject("{\"entries\":[\"a\",\"a\",\"b\"],\"empty\":[],\"null\":null,\"invalid\":false,\"invalid_entry\":[null]}");
		assertEquals(Set.of("a", "b"), JsonFields.stringSetIfAbsent(fields, "entries"));
		assertTrue(JsonFields.stringSetIfAbsent(fields, "empty").isEmpty());
		JsonFields.stringSetIfAbsent(fields, "missing").add("independent");
		assertTrue(JsonFields.stringSetIfAbsent(fields, "missing").isEmpty());
		for (String key : List.of("null", "invalid", "invalid_entry"))
			assertThrows(RuntimeException.class, () -> JsonFields.stringSetIfAbsent(fields, key));

		JsonObject lfg = JsonFields.parseObject("{\"activity\":\"nex\",\"members\":[],\"counts\":{},\"joined\":[\"nex\",\"nex\",\"unknown\",\"yama\"]}");
		assertEquals(Set.of("nex", "yama"), LfgClient.parse(LfgClient.activity("nex"), lfg).joinedIds);
		JsonObject party = JsonFields.parseObject("{\"invites\":[],\"messages\":[],\"joined\":[\"nex\",\"nex\",\"unknown\"]}");
		assertEquals(Set.of("nex", "unknown"), EmpirePartyClient.parse(party).joined);
		party.remove("joined");
		assertTrue(EmpirePartyClient.parse(party).joined.isEmpty());
	}
	@Test public void attendanceThresholdsUseExactObservedTicksAndFloorSeconds()
	{
		for (int minimum = 0; minimum <= 120; minimum++)
		{
			long threshold = minimum * 100L;
			assertTrue(AttendanceTracker.meetsMinimum(threshold, minimum));
			assertTrue(AttendanceTracker.meetsMinimum(threshold + 1, minimum));
			if (minimum > 0)
				assertFalse(AttendanceTracker.meetsMinimum(threshold - 1, minimum));
		}
		assertEquals(0, AttendanceTracker.seconds(1));
		assertEquals(1, AttendanceTracker.seconds(2));
		assertEquals(59, AttendanceTracker.seconds(99));
		assertEquals(60, AttendanceTracker.seconds(100));
		assertEquals(86400, AttendanceTracker.seconds(AttendanceTracker.MAX_TICKS));
	}

	@Test public void attendanceReportPreservesExactSectionsOrderingAndRounding() throws Exception
	{
		JsonObject report = JsonFields.parseObject("{\"title\":\"Event 100%\",\"host\":\"combined\","
			+ "\"hosts\":[\"Erhva\",\"Harohad\"],\"minimum_minutes\":1,\"attendees\":["
			+ "{\"rsn\":\"zeta\",\"chapter\":\"Beta\",\"ticks\":101},"
			+ "{\"rsn\":\"alice\",\"chapter\":\"alpha\",\"ticks\":100},"
			+ "{\"rsn\":\"bob\",\"chapter\":\"ALPHA\",\"ticks\":102},"
			+ "{\"rsn\":\"delta\",\"chapter\":\"Beta\",\"ticks\":99},"
			+ "{\"rsn\":\"charlie\",\"chapter\":\"alpha\",\"ticks\":1}]}");
		String expected = "Event 100%\nTaken by: Erhva | Harohad\nTotal: 5 | Present: 3 | Below: 2\n\n"
			+ "PRESENT MEMBERS (01:00 Minimum)\n================================\n"
			+ "\nalpha (2)\n------------------------------\nName          | Time\n"
			+ "alice         | 01:00\nbob           | 01:01\n"
			+ "\nBeta (1)\n------------------------------\nName          | Time\nzeta          | 01:00\n"
			+ "\nBELOW MINIMUM (01:00 Minimum)\n================================\n"
			+ "\nalpha (1)\n------------------------------\nName          | Time\ncharlie       | 00:00\n"
			+ "\nBeta (1)\n------------------------------\nName          | Time\ndelta         | 00:59\n";
		assertEquals(expected, AttendanceReportClient.formatStored(report, 19));
		report.addProperty("minimum_minutes", 0);
		assertTrue(AttendanceReportClient.formatStored(report, 19).contains("Present: 5 | Below: 0"));
		report.addProperty("minimum_minutes", 120);
		assertTrue(AttendanceReportClient.formatStored(report, 19).contains("Present: 0 | Below: 5"));
	}

	@Test public void attendanceIdentifiersKeepTheirOriginalDistinctGrammars()
	{
		for (String value : List.of("", "12345678901234", "123456789012345",
			"1".repeat(22), "1".repeat(23), "7".repeat(32), "a".repeat(32),
			"A".repeat(32), "manual:" + "a".repeat(36), "manual:" + "-".repeat(36),
			"manual:" + "a".repeat(35), "manual:" + "A".repeat(36),
			"manual:" + "a".repeat(36) + "\n", "abc 123", "a_b-c", "x".repeat(13), "User"))
		{
			assertEquals(value.matches("(?:[0-9]{15,22}|[0-9a-f]{32})"),
				ValidationChecks.scheduledEventId(value));
			assertEquals(value.matches("manual:[0-9a-f-]{36}"), ValidationChecks.manualAttendanceId(value));
			assertEquals(value.matches("(?:[0-9a-f]{32}|[0-9]{15,22}|manual:[0-9a-f-]{36})"),
				ValidationChecks.attendanceId(value));
			assertEquals(value.matches("[a-z0-9 _-]{1,12}"), ValidationChecks.normalizedRsn(value));
		}
	}

	@Test public void eventIdSnapshotsRemainScopeSpecificAndImmutable()
	{
		DiscordEventsClient.Event empire = event("empire", "", "empire-1");
		DiscordEventsClient.Event first = event("chapter", "Holy Chaos", "chapter-1");
		DiscordEventsClient.Event second = event("chapter", "Holy Mafia", "chapter-2");
		List<DiscordEventsClient.Event> events = new ArrayList<>(List.of(empire, first, second, first));
		Set<String> ids = FederationPanel.eventIds(events,
			e -> "chapter".equals(e.scope) && "Holy Chaos".equals(e.chapter));
		assertEquals(Set.of("chapter-1"), ids);
		assertEquals(Set.of("empire-1", "chapter-1", "chapter-2"),
			FederationPanel.eventIds(events, e -> true));
		assertThrows(UnsupportedOperationException.class, () -> ids.add("forged"));
		events.clear();
		assertEquals(Set.of("chapter-1"), ids);
	}

	private static DiscordEventsClient.Event event(String scope, String chapter, String id)
	{
		return new DiscordEventsClient.Event(scope, chapter, id, "Event", "", "active", "",
			java.time.Instant.EPOCH, java.time.Instant.EPOCH.plusSeconds(3600),
			"", "", 0, 0, 0, "");
	}

	@Test public void scrollSnapshotsPreservePagePositionAndRespectExplicitReset() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			JViewport viewport = new JViewport();
			JPanel view = new JPanel();
			viewport.setView(view);
			viewport.setViewSize(new Dimension(300, 1000));
			viewport.setExtentSize(new Dimension(200, 200));
			viewport.setViewPosition(new Point(20, 250));
			Point captured = FederationPanel.scrollPosition(viewport, true, false);
			assertEquals(new Point(20, 250), captured);
			assertEquals(new Point(0, 0), FederationPanel.scrollPosition(viewport, true, true));
			assertEquals(new Point(20, 250), viewport.getViewPosition());
			assertNull(FederationPanel.scrollPosition(viewport, false, false));
			assertNull(FederationPanel.scrollPosition(viewport, false, true));
			assertNull(FederationPanel.scrollPosition(null, true, true));
			viewport.setViewPosition(new Point(40, 400));
			assertEquals(new Point(20, 250), captured);
		});
	}

	@Test public void navigationConstraintsAndHeaderHeightsSurviveRepeatedRefreshes() throws Exception
	{
		java.lang.reflect.Field navigation = FederationPanel.class.getDeclaredField("navigationTabs");
		java.lang.reflect.Field headers = FederationPanel.class.getDeclaredField("headerCards");
		java.lang.reflect.Field chapter = FederationPanel.class.getDeclaredField("selectedChapter");
		java.lang.reflect.Field events = FederationPanel.class.getDeclaredField("showingEvents");
		Method refresh = FederationPanel.class.getDeclaredMethod("refresh");
		for (java.lang.reflect.AccessibleObject field : List.of(navigation, headers, chapter, events, refresh))
			field.setAccessible(true);

		AtomicReference<FederationPanel> panelRef = new AtomicReference<>();
		SwingUtilities.invokeAndWait(() -> panelRef.set(new FederationPanel()));
		FederationPanel panel = panelRef.get();
		try
		{
			panel.update(Map.of("tester", List.of("Holy Empire")), Map.of());
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				try
				{
					JPanel tabs = (JPanel)navigation.get(panel);
					JPanel cards = (JPanel)headers.get(panel);
					assertActiveHeader(cards, 0);
					chapter.set(panel, "Holy Empire");
					refresh.invoke(panel);
					assertActiveHeader(cards, 2);
					events.set(panel, true);
					refresh.invoke(panel);
					assertActiveHeader(cards, 5);
					events.set(panel, false);
					chapter.set(panel, null);
					refresh.invoke(panel);
					assertActiveHeader(cards, 0);

					int[][] cells = {{1, 1, 1}, {0, 1, 1}, {0, 2, 1}, {1, 2, 1},
						{1, 3, 1}, {0, 0, 2}, {0, 3, 1}, {0, 4, 2}};
					Insets[] edges = {new Insets(0, 2, 2, 0), new Insets(0, 0, 2, 2),
						new Insets(1, 0, 2, 2), new Insets(1, 2, 2, 0), new Insets(1, 2, 2, 0),
						new Insets(0, 0, 3, 0), new Insets(1, 0, 2, 2), new Insets(2, 0, 0, 0)};
					assertEquals(cells.length, tabs.getComponentCount());
					GridBagLayout layout = (GridBagLayout)tabs.getLayout();
					for (int i = 0; i < cells.length; i++)
					{
						GridBagConstraints cell = layout.getConstraints(tabs.getComponent(i));
						assertArrayEquals(cells[i], new int[]{cell.gridx, cell.gridy, cell.gridwidth});
						assertEquals(edges[i], cell.insets);
						assertEquals(GridBagConstraints.HORIZONTAL, cell.fill);
						assertEquals(1.0, cell.weightx, 0.0);
					}
				}
				catch (ReflectiveOperationException failure)
				{
					throw new AssertionError(failure);
				}
			});
		}
		finally
		{
			SwingUtilities.invokeAndWait(panel::stopPrivateCacheTimer);
		}
	}

	private static void assertActiveHeader(JPanel cards, int index)
	{
		Component expected = cards.getComponent(index);
		assertTrue(expected.isVisible());
		assertEquals(new Dimension(0, expected.getPreferredSize().height), cards.getPreferredSize());
		for (Component card : cards.getComponents())
			assertEquals(card == expected, card.isVisible());
	}

	@Test public void unchangedPartyPollPreservesComponentsAndPendingRefreshesAreApplied() throws Exception
	{
		AtomicReference<FederationPanel> ref = new AtomicReference<>();
		SwingUtilities.invokeAndWait(() -> ref.set(new FederationPanel()));
		FederationPanel panel = ref.get();
		java.lang.reflect.Field tab = accessibleField("partyTab");
		java.lang.reflect.Field history = accessibleField("partyChatHistory");
		java.lang.reflect.Field dirty = accessibleField("partyRenderPending");
		java.lang.reflect.Field input = accessibleField("partyChatInput");
		try
		{
			panel.update(Map.of("tester", List.of("Holy Empire")), Map.of());
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> ((javax.swing.JToggleButton)readField(tab, panel)).doClick());
			EmpirePartyClient.Snapshot first = partyFixture("a", false);
			panel.displayParty(first, "poll", () -> true);
			SwingUtilities.invokeAndWait(() -> {});
			Object originalChat = readField(history, panel);
			assertNotNull(originalChat);
			javax.swing.JTextField text = (javax.swing.JTextField)readField(input, panel);
			assertEquals(1, text.getActionListeners().length);
			panel.displayParty(partyFixture("a", false), "poll", () -> true);
			SwingUtilities.invokeAndWait(() -> {});
			assertSame(originalChat, readField(history, panel));
			// Model an earlier update deferred while the real text field owned focus.
			SwingUtilities.invokeAndWait(() -> {
				try { dirty.setBoolean(panel, true); }
				catch (IllegalAccessException e) { throw new AssertionError(e); }
			});
			panel.displayParty(partyFixture("a", false), "poll", () -> true);
			SwingUtilities.invokeAndWait(() -> {});
			Object refreshed = readField(history, panel);
			assertNotSame(originalChat, refreshed);
			assertEquals(Boolean.FALSE, readField(dirty, panel));
			assertEquals(1, text.getActionListeners().length);

			panel.displayParty(partyFixture("b", true), "poll", () -> false);
			SwingUtilities.invokeAndWait(() -> {});
			assertSame(refreshed, readField(history, panel));
			panel.displayParty(partyFixture("b", true), "poll", () -> true);
			SwingUtilities.invokeAndWait(() -> {});
			javax.swing.JToggleButton partyTab = (javax.swing.JToggleButton)readField(tab, panel);
			Icon badge = partyTab.getIcon();
			assertNotNull(badge);
			assertNotSame(refreshed, readField(history, panel));
			panel.displayParty(partyFixture("c", true), "poll", () -> true);
			SwingUtilities.invokeAndWait(() -> {});
			assertSame(badge, partyTab.getIcon());
			panel.clearParty();
			SwingUtilities.invokeAndWait(() -> {});
			assertNull(partyTab.getIcon());
			assertNull(readField(history, panel));
			assertEquals("", text.getText());
		}
		finally
		{
			SwingUtilities.invokeAndWait(panel::stopPrivateCacheTimer);
		}
	}


	@Test public void livePartyTelemetryUpdatesExistingInventoryEquipmentPrayerAndSkillCells() throws Exception
	{
		AtomicReference<FederationPanel> ref = new AtomicReference<>();
		SwingUtilities.invokeAndWait(() -> ref.set(new FederationPanel()));
		FederationPanel panel = ref.get();
		String id = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
		try
		{
			panel.update(Map.of("tester", List.of("Holy Empire")), Map.of());
			SwingUtilities.invokeAndWait(() -> {});
			var tabField = accessibleField("partyTab");
			SwingUtilities.invokeAndWait(() -> ((javax.swing.JToggleButton)readField(tabField, panel)).doClick());
			panel.displayParty(telemetryFixture(false), "poll", () -> true);
			SwingUtilities.invokeAndWait(() -> {});
			for (String tab : List.of("Inventory", "Equipment", "Prayers", "Skills"))
			{
				panel.displayParty(telemetryFixture(false), "poll", () -> true);
				SwingUtilities.invokeAndWait(() -> {});
				AtomicReference<Component> originalCard = new AtomicReference<>(), originalCell = new AtomicReference<>();
				SwingUtilities.invokeAndWait(() -> {
					var card = (JPanel)findPartyComponent(panel, "holyEmpirePartyMember:" + id, null, null);
					assertNotNull(card);
					var selector = (JButton)findPartyComponent(card, null, "tooltip", tab);
					assertNotNull(selector);
					selector.doClick();
					card = (JPanel)findPartyComponent(panel, "holyEmpirePartyMember:" + id, null, null);
					originalCard.set(card);
					var body = findPartyComponent(card, "holyEmpirePartyTabBody:" + id, null, null);
					String property = tab.equals("Prayers") ? "partyBackgroundSprite" : tab.equals("Skills") ? "partySkillBoost" : "partyItem";
					Object expected = tab.equals("Prayers") ? -1 : tab.equals("Skills") ? 70 : "1:1";
					originalCell.set(findPartyComponent(body, null, property, expected));
					assertNotNull("Initial cell for " + tab, originalCell.get());
				});
				panel.displayParty(telemetryFixture(true), "poll", () -> true);
				SwingUtilities.invokeAndWait(() -> {
					var card = findPartyComponent(panel, "holyEmpirePartyMember:" + id, null, null);
					assertSame("Telemetry must not detach the " + tab + " card", originalCard.get(), card);
					var cell = (javax.swing.JComponent)originalCell.get();
					String property = tab.equals("Prayers") ? "partyBackgroundSprite" : tab.equals("Skills") ? "partySkillBoost" : "partyItem";
					Object expected = tab.equals("Prayers") ? net.runelite.api.SpriteID.ACTIVATED_PRAYER_BACKGROUND : tab.equals("Skills") ? 47 : "2:1";
					assertEquals("The existing " + tab + " cell must update", expected, cell.getClientProperty(property));
				});
			}
			var before = telemetryFixture(true);
			var revoked = telemetryFixture(true);
			revoked.members.get(1).state = new JsonObject();
			assertFalse("Revoked sharing must rebuild the card without telemetry", revoked.sameLayout(before));
		}
		finally
		{
			SwingUtilities.invokeAndWait(panel::stopPrivateCacheTimer);
		}
	}

	private static Component findPartyComponent(Component root, String name, String property, Object value)
	{
		if (root == null) return null;
		if (name != null && name.equals(root.getName())) return root;
		if (property != null && root instanceof javax.swing.JComponent)
		{
			var c = (javax.swing.JComponent)root;
			Object actual = property.equals("tooltip") ? c.getToolTipText() : c.getClientProperty(property);
			if (value.equals(actual) || (property.equals("tooltip") && actual != null && actual.equals(SwingTextSafety.boxedTooltip(value.toString())))) return root;
		}
		if (root instanceof java.awt.Container)
			for (Component child : ((java.awt.Container)root).getComponents())
			{
				Component found = findPartyComponent(child, name, property, value);
				if (found != null) return found;
			}
		return null;
	}

	private static EmpirePartyClient.Snapshot telemetryFixture(boolean changed)
	{
		var base = partyFixture(changed ? "new" : "old", false);
		var peer = new EmpirePartyClient.Person("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "Other", false, false, "Holy Empire", "", 0, 0, Map.of(), "");
		var snap = new EmpirePartyClient.Snapshot("12345", "", List.of(base.members.get(0), peer), List.of(), List.of(), List.of(), base.signature);
		String item = changed ? "2" : "1";
		int prayer = changed ? 47 : 70;
		peer.state = JsonFields.parseObject(
			"{\"world\":465,\"combat\":100,\"spellbook\":0,\"inventory\":[[" + item + ",1]]," +
			"\"equipment\":[[" + item + ",1]],\"skills\":{\"PRAYER\":[70," + prayer + "]}," +
			"\"prayers\":" + (changed ? "[\"THICK_SKIN\"]" : "[]") + ",\"run\":100,\"spec\":100}");
		return snap;
	}

	private static java.lang.reflect.Field accessibleField(String name) throws Exception
	{
		java.lang.reflect.Field field = FederationPanel.class.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private static Object readField(java.lang.reflect.Field field, Object owner)
	{
		try { return field.get(owner); }
		catch (IllegalAccessException e) { throw new AssertionError(e); }
	}

	private static EmpirePartyClient.Snapshot partyFixture(String signature, boolean request)
	{
		var me = new EmpirePartyClient.Person("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "Tester",
			true, true, "Holy Empire", "", 0, 0, Map.of(), "");
		var other = new EmpirePartyClient.Person("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "Other",
			false, false, "Holy Empire", "", 0, 0, Map.of(), "");
		var snapshot = new EmpirePartyClient.Snapshot("12345", "", List.of(me), List.of(),
			request ? List.of(other) : List.of(), List.of(), signature);
		snapshot.chat = List.of("Tester: " + signature);
		return snapshot;
	}

	@Test public void activityBoardRedrawsOnlyForChangedQueueState() throws Exception
	{
		AtomicReference<FederationPanel> ref = new AtomicReference<>();
		SwingUtilities.invokeAndWait(() -> ref.set(new FederationPanel()));
		FederationPanel panel = ref.get();
		try
		{
			panel.update(Map.of("tester", List.of("Holy Empire")), Map.of());
			SwingUtilities.invokeAndWait(() -> {});
			java.lang.reflect.Field tab = accessibleField("lfgTab");
			java.lang.reflect.Field content = accessibleField("content");
			SwingUtilities.invokeAndWait(() -> ((javax.swing.JToggleButton)readField(tab, panel)).doClick());
			JPanel body = (JPanel)readField(content, panel);
			Component header = body.getComponent(0);
			var summary = new LfgClient.Snapshot(LfgClient.ACTIVITIES.get(0), List.of());
			summary.joinedIds = Set.of();
			summary.counts = new JsonObject();
			panel.displayLfg(summary);
			SwingUtilities.invokeAndWait(() -> {});
			assertSame(header, body.getComponent(0));
			var changed = new LfgClient.Snapshot(summary.activity, List.of());
			changed.joinedIds = Set.of(summary.activity.id);
			changed.counts = new JsonObject();
			changed.counts.addProperty(summary.activity.id, 1);
			panel.displayLfg(changed);
			SwingUtilities.invokeAndWait(() -> {});
			assertNotSame(header, body.getComponent(0));

			panel.displayParty(partyFixture("a", false), "poll", () -> true);
			SwingUtilities.invokeAndWait(() -> {});
			Component withoutRequests = body.getComponent(0);
			panel.displayParty(partyFixture("b", true), "poll", () -> true);
			SwingUtilities.invokeAndWait(() -> {});
			Component withRequests = body.getComponent(0);
			assertNotSame(withoutRequests, withRequests);
			panel.displayParty(partyFixture("c", true), "poll", () -> true);
			SwingUtilities.invokeAndWait(() -> {});
			assertSame("Unrelated chat changes should not rebuild the activity board", withRequests, body.getComponent(0));
		}
		finally
		{
			SwingUtilities.invokeAndWait(panel::stopPrivateCacheTimer);
		}
	}

	@Test public void equipmentPaperDollRetainsAllSlotAndPlaceholderPairs() throws Exception
	{
		java.lang.reflect.Field field = accessibleField("PARTY_EQUIPMENT_LAYOUT");
		List<?> cells = (List<?>)readField(field, null);
		String[] names = {"", "HEAD", "", "CAPE", "AMULET", "AMMO", "WEAPON", "BODY", "SHIELD",
			"", "LEGS", "", "GLOVES", "BOOTS", "RING"};
		int[] sprites = {-1, net.runelite.api.SpriteID.EQUIPMENT_SLOT_HEAD, -1,
			net.runelite.api.SpriteID.EQUIPMENT_SLOT_CAPE, net.runelite.api.SpriteID.EQUIPMENT_SLOT_NECK,
			net.runelite.api.SpriteID.EQUIPMENT_SLOT_AMMUNITION, net.runelite.api.SpriteID.EQUIPMENT_SLOT_WEAPON,
			net.runelite.api.SpriteID.EQUIPMENT_SLOT_TORSO, net.runelite.api.SpriteID.EQUIPMENT_SLOT_SHIELD,
			-1, net.runelite.api.SpriteID.EQUIPMENT_SLOT_LEGS, -1, net.runelite.api.SpriteID.EQUIPMENT_SLOT_HANDS,
			net.runelite.api.SpriteID.EQUIPMENT_SLOT_FEET, net.runelite.api.SpriteID.EQUIPMENT_SLOT_RING};
		assertEquals(names.length, cells.size());
		for (int i = 0; i < names.length; i++)
		{
			if (names[i].isEmpty())
				assertNull(cells.get(i));
			else
				assertEquals(Map.entry(names[i], sprites[i]), cells.get(i));
		}
	}

	@Test public void pointsFilterReusesChapterRankAndKeepsScopedLedgerOrder()
	{
		var main = new WomDirectoryClient.ChapterMember("Main", "gold", false, "");
		var alt = new WomDirectoryClient.ChapterMember("Alt One", "bronze", true, "Main");
		var sibling = new WomDirectoryClient.ChapterMember("Alt Two", "bronze", true, "Main");
		var fallback = new WomDirectoryClient.ChapterMember("Extra", "bronze", true, "External");
		var chapter = Map.of("Holy Chaos", List.of(main, alt, sibling, fallback));
		var indexed = ChapterRankIndex.build(chapter).get("Holy Chaos");
		var links = RosterIndex.altLinks(chapter);
		Map<String, List<String>> roster = Map.of("main", List.of("Holy Chaos"),
			"alt one", List.of("Holy Chaos"), "alt two", List.of("Holy Chaos"),
			"outside", List.of("Holy Mafia"));
		var m = new PointsClient.MemberEntry("Main", 40, "gold", "Gold", "Gold", false);
		var a = new PointsClient.MemberEntry("Alt One", 40, "bronze", "Bronze", "Gold", true);
		var b = new PointsClient.MemberEntry("Alt Two", 40, "bronze", "Bronze", "Gold", true);
		var f = new PointsClient.MemberEntry("Extra", 15, "bronze", "Bronze", "Bronze", false);
		var standalone = new PointsClient.MemberEntry("No Roster", 1, "", "", "", false);
		var overview = new PointsClient.Overview(true, "Holy Chaos", 2, List.of(b, m, a, f, standalone), List.of(), "");
		assertSame(overview.members, FederationPanel.filterPointMembers(overview, indexed, roster, links, ""));
		assertEquals(List.of(b, m, a), FederationPanel.filterPointMembers(overview, indexed, roster, links, "main"));
		assertEquals(List.of(b, m, a), FederationPanel.filterPointMembers(overview, indexed, roster, links, "alt one"));
		assertEquals(List.of(f), FederationPanel.filterPointMembers(overview, indexed, roster, links, "external"));
		assertEquals(List.of(standalone), FederationPanel.filterPointMembers(overview, indexed, roster, links, "no roster"));
		assertTrue(FederationPanel.filterPointMembers(overview, indexed, roster, links, "outside").isEmpty());
		Map<String, List<String>> canonical = new java.util.HashMap<>(roster)
		{
			@Override public Set<String> keySet()
			{
				throw new AssertionError("Ledger search must not scan unrelated roster entries");
			}
		};
		assertEquals(List.of(b, m, a), FederationPanel.filterPointMembers(overview, indexed, canonical, links, "main"));
		assertEquals(List.of(b, m, a), FederationPanel.filterPointMembers(overview, indexed, canonical, links, "alt one"));
		Map<String, List<String>> mixed = Map.of("MAIN", List.of("Holy Chaos"), "ALT_ONE", List.of("Holy Chaos"),
			"ALT_TWO", List.of("Holy Chaos"));
		assertEquals(List.of(b, m, a), FederationPanel.filterPointMembers(overview, indexed, mixed, links, "alt one"));
	}

	@Test public void readableRankFormattingIsStableForAllSpecialAndEmptyRanks()
	{
		var member = new WomDirectoryClient.ChapterMember("Tester", "  tzkal__tztok   OWNER ", false, "");
		assertEquals("TzKal TzTok Owner", member.readableRank());
		assertSame(member.readableRank(), member.readableRank());
		for (String rank : new String[]{null, "", "   ", "___"})
			assertEquals("Unranked", new WomDirectoryClient.ChapterMember("Tester", rank, false, "").readableRank());
		assertEquals("Deputy Owner", new WomDirectoryClient.ChapterMember("Tester", "deputy_owner", false, "").readableRank());
	}

	@Test public void bannedNameIndexPreservesOriginalChapterOrderAndDeduplication()
	{
		var one = new BanDirectoryClient.Entry("Holy Chaos", "Banned One", "tracked", 1L, "", "", "", false);
		var two = new BanDirectoryClient.Entry("Holy Mafia", "banned one", "tracked", 1L, "", "", "", false);
		var three = new BanDirectoryClient.Entry("Holy Empire", "Unrelated", "tracked", 1L, "", "", "", false);
		var snapshot = new BanDirectoryClient.Snapshot(List.of(two, one, two, three), Map.of());
		List<String> matches = RecruitmentGuard.matchingChapters(snapshot, "Banned One");
		assertEquals(List.of("Holy Mafia", "Holy Chaos"), matches);
		assertSame(matches, RecruitmentGuard.matchingChapters(snapshot, "banned   one"));
		assertThrows(UnsupportedOperationException.class, () -> matches.add("Other"));
		assertTrue(RecruitmentGuard.matchingChapters(snapshot, "Banned").isEmpty());
		assertTrue(RecruitmentGuard.matchingChapters(snapshot, "").isEmpty());
		assertTrue(RecruitmentGuard.matchingChapters(null, "Banned One").isEmpty());
	}

	@Test public void revokedPointsAccessClearsCardsAndRejectsLateOverview() throws Exception
	{
		AtomicReference<FederationPanel> ref = new AtomicReference<>();
		SwingUtilities.invokeAndWait(() -> ref.set(new FederationPanel()));
		FederationPanel panel = ref.get();
		var member = new PointsClient.MemberEntry("Tester", 25, "bronze", "Bronze", "Bronze", false);
		var overview = new PointsClient.Overview(true, "Holy Chaos", 0, List.of(member), List.of(), "");
		java.lang.reflect.Field data = accessibleField("pointsOverview");
		java.lang.reflect.Field box = accessibleField("pointsMembersBox");
		Method rebuild = FederationPanel.class.getDeclaredMethod("rebuildPointsMemberCards");
		rebuild.setAccessible(true);
		try
		{
			panel.update(Map.of("tester", List.of("Holy Chaos")), Map.of());
			panel.setPointsEligible(true);
			panel.displayPointsOverview(overview);
			SwingUtilities.invokeAndWait(() -> {
				try { rebuild.invoke(panel); }
				catch (ReflectiveOperationException e) { throw new AssertionError(e); }
			});
			JPanel cards = (JPanel)readField(box, panel);
			assertSame(overview, readField(data, panel));
			assertTrue(cards.getComponentCount() > 0);
			panel.setPointsEligible(false);
			panel.displayPointsOverview(overview);
			SwingUtilities.invokeAndWait(() -> {});
			assertNull(readField(data, panel));
			assertEquals(0, cards.getComponentCount());
		}
		finally
		{
			SwingUtilities.invokeAndWait(panel::stopPrivateCacheTimer);
		}
	}

	@Test public void attendancePreviewReportsOmittedMembersAtExactSectionBoundary() throws Exception
	{
		Map<String, List<String>> roster = new java.util.LinkedHashMap<>();
		Set<String> firstHundred = new java.util.LinkedHashSet<>();
		roster.put("host", List.of("Holy Empire"));
		for (int i = 0; i < 101; i++)
		{
			String name = "m" + i;
			roster.put(name, List.of("Holy Chaos"));
			if (i < 100)
				firstHundred.add(name);
		}
		Set<String> all = new java.util.LinkedHashSet<>(firstHundred);
		all.add("m100");
		AttendanceTracker tracker = new AttendanceTracker();
		tracker.start("manual:00000000-0000-0000-0000-000000000099", "manual", "", "Boundary",
			"host", roster, 1000, 1);
		tracker.observe(all, 1600);
		for (int i = 1; i < 100; i++)
			tracker.observe(firstHundred, 1600 + i * 600L);
		AttendanceTracker.Report report = tracker.finish(62000);

		AtomicReference<FederationPanel> ref = new AtomicReference<>();
		SwingUtilities.invokeAndWait(() -> ref.set(new FederationPanel()));
		FederationPanel panel = ref.get();
		Method show = FederationPanel.class.getDeclaredMethod("showAttendanceReport");
		show.setAccessible(true);
		java.lang.reflect.Field content = accessibleField("content");
		try
		{
			panel.update(roster, Map.of());
			panel.setAttendanceEligible(true);
			panel.displayAttendance(report, null, false);
			SwingUtilities.invokeAndWait(() -> {
				JPanel body = (JPanel)readField(content, panel);
				body.removeAll();
				try { show.invoke(panel); }
				catch (ReflectiveOperationException e) { throw new AssertionError(e); }
				int displayed = 0, notices = 0;
				for (Component child : body.getComponents())
				{
					if (child.getName() != null && child.getName().startsWith("holyEmpireAttendanceMember:"))
						displayed++;
					if (child instanceof JLabel &&
						"More attendees included in the saved report.".equals(((JLabel)child).getText()))
						notices++;
				}
				assertEquals(100, displayed);
				assertEquals(1, notices);
			});
		}
		finally
		{
			SwingUtilities.invokeAndWait(panel::stopPrivateCacheTimer);
		}
	}


	@Test public void indicatorPriorityStopsWhenPartyAlreadyWins()
	{
		net.runelite.api.Player player = (net.runelite.api.Player) Proxy.newProxyInstance(
			net.runelite.api.Player.class.getClassLoader(), new Class<?>[]{net.runelite.api.Player.class},
			(obj, method, args) -> { throw new AssertionError("Unnecessary lookup " + method.getName()); });
		net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig config =
			new net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig()
			{
				@Override public HighlightSetting highlightPartyMembers()
				{
					return HighlightSetting.ENABLED;
				}
			};
		assertEquals(6, EmpireHighlightPriority.activeCategory(player, 1, true, config, false));
	}

	@Test public void menuRankCleanupKeepsForeignIconAndDoesNotDuplicateEmpireIcon()
	{
		Set<Integer> owned = Set.of(12, 13);
		String before = "<col=ff0000><img=12><img=99>Tester</col> <col=0000ff>[<img=13>Holy Empire]</col>";
		String expected = "<col=ff0000><img=99>Tester</col> <col=0000ff>[Holy Empire]</col>";
		assertEquals(expected, MenuRankIcons.apply(before, 12, owned, true));
		assertTrue(MenuRankIcons.hasNativeRankIcon(expected, owned));
		assertEquals(expected, MenuRankIcons.apply(expected, 12, owned, true));
		String noForeign = "<col=ff0000>Tester</col> <col=0000ff>[Holy Empire]</col>";
		assertEquals("<img=12>" + noForeign, MenuRankIcons.apply(noForeign, 12, owned, true));
		assertEquals(noForeign, MenuRankIcons.apply("<img=12>" + noForeign, 12, owned, false));
	}

	@Test public void menuColorPreservesSixDigitsAndCanonicalTags()
	{
		assertEquals("000001", MenuTags.colorHex(new java.awt.Color(0, 0, 1, 0)));
		assertEquals("000000", MenuTags.colorHex(java.awt.Color.BLACK));
		assertEquals("abcdef", MenuTags.colorHex(new java.awt.Color(0xab, 0xcd, 0xef, 1)));
		assertEquals("ffffff", MenuTags.colorHex(java.awt.Color.WHITE));
		assertEquals("A, B", MenuTags.canonical(List.of("A<", "B>\n")));
		assertEquals("Tester <col=ffffff>[Holy Empire]</col>",
			MenuTags.apply("Tester [HE: Holy Empire]", List.of("Holy Empire"), java.awt.Color.WHITE, true));
	}

	@Test public void omittedGuestIndicatorsUsesInactivePolicy()
	{
		GuestIndicatorsCompatibility inactive = GuestIndicatorsCompatibility.read(null, null, null);
		assertFalse(inactive.claimsName(false, net.runelite.api.clan.ClanRank.GUEST, null));
		assertSame(inactive, GuestIndicatorsCompatibility.read(null, null, null));
	}

	@Test public void stablePohPartitionEvaluatesEachRowExactlyOnce()
	{
		List<String> rows = List.of("third", "empire1", "fifth", "empire2");
		java.util.concurrent.atomic.AtomicInteger evaluations = new java.util.concurrent.atomic.AtomicInteger();
		assertEquals(List.of("empire1", "empire2", "third", "fifth"),
			HouseAdvertisementSorter.empireFirst(rows, row ->
			{
				evaluations.incrementAndGet();
				return row.startsWith("empire");
			}));
		assertEquals(rows.size(), evaluations.get());
		assertEquals(List.of("third", "empire1", "fifth", "empire2"), rows);
	}

	@Test public void canonicalJournalUUIDMatchesExistingJavaRoundTrip()
	{
		for (String candidate : java.util.Arrays.asList(null, "", "1-1-1-1-1",
			"00000000-0000-0000-0000-000000000001", "12345678-1234-5678-9876-aabbccddeeff",
			"12345678-1234-5678-9876-AABBCCDDEEFF", "../00000000-0000-0000-0000-000000000001",
			"00000000-0000-0000-0000-000000000001.json", "00000000000000000000000000000001"))
		{
			boolean canonical;
			try
			{
				canonical = java.util.UUID.fromString(candidate).toString().equals(candidate);
			}
			catch (RuntimeException invalid)
			{
				canonical = false;
			}
			assertEquals(canonical, ValidationChecks.canonicalUuid(candidate));
		}
	}

	@Test public void ownSessionCheckRetainsExistingNullAndExpiryGuards() throws Exception
	{
		assertFalse(ChapterEventsClient.MemberSession.current(null));
		long now = java.time.Instant.now().getEpochSecond();
		String token = "abcdefghijklmnopqrstuvwxyz1234567890";
		var active = new ChapterEventsClient.MemberSession(token, "Holy Empire", now + 3600);
		var expired = new ChapterEventsClient.MemberSession(token, "Holy Empire", now - 1);
		assertTrue(ChapterEventsClient.MemberSession.current(active));
		assertFalse(ChapterEventsClient.MemberSession.current(expired));
		assertFalse(ChapterEventsClient.MemberSession.current(
			new ChapterEventsClient.MemberSession("short", "Holy Empire", now + 3600)));
		assertFalse(active.valid("Holy Chaos"));
		assertEquals(ChapterEventsClient.origin(), ChapterEventsClient.requireOrigin("untrusted"));
		assertTrue(ChapterEventsClient.acceptedChapterOrigin(ChapterEventsClient.requireOrigin("untrusted")));
	}

	@Test public void partyPrayerAndSkillTabsRetainGridAndFooterValues() throws Exception
	{
		AtomicReference<FederationPanel> ref = new AtomicReference<>();
		SwingUtilities.invokeAndWait(() -> ref.set(new FederationPanel()));
		FederationPanel panel = ref.get();
		Method render = FederationPanel.class.getDeclaredMethod("buildPartyTabContent", EmpirePartyClient.Person.class, int.class);
		render.setAccessible(true);
		var person = new EmpirePartyClient.Person("other", "Other", false, false, "Holy Chaos", "", 0, 0, Map.of(), "");
		person.state = JsonFields.parseObject("{\"skills\":{\"PRAYER\":[70,47],\"ATTACK\":[99,100]},\"prayers\":[\"THICK_SKIN\"],\"unlocked_prayers\":[\"THICK_SKIN\"]}");
		try
		{
			SwingUtilities.invokeAndWait(() ->
			{
				try
				{
					JPanel prayers = (JPanel) render.invoke(panel, person, 2);
					JPanel prayerBox = (JPanel) ((java.awt.BorderLayout) prayers.getLayout()).getLayoutComponent(java.awt.BorderLayout.CENTER);
					java.awt.BorderLayout prayerLayout = (java.awt.BorderLayout) prayerBox.getLayout();
					JPanel prayerGrid = (JPanel) prayerLayout.getLayoutComponent(java.awt.BorderLayout.CENTER);
					JLabel prayerFooter = (JLabel) prayerLayout.getLayoutComponent(java.awt.BorderLayout.SOUTH);
					assertEquals(5, ((GridLayout) prayerGrid.getLayout()).getColumns());
					assertEquals("47/70", prayerFooter.getText());
					assertEquals("Prayer", prayerFooter.getToolTipText());
					assertEquals(PartyPrayer.values().length, prayerGrid.getComponentCount());
					assertEquals(SwingTextSafety.boxedTooltip("THICK SKIN (Active)"), ((JLabel) prayerGrid.getComponent(0)).getToolTipText());
					assertEquals(SwingTextSafety.boxedTooltip("BURST OF STRENGTH (Locked)"), ((JLabel) prayerGrid.getComponent(1)).getToolTipText());
					JPanel skills = (JPanel) render.invoke(panel, person, 3);
					JPanel skillBox = (JPanel) ((java.awt.BorderLayout) skills.getLayout()).getLayoutComponent(java.awt.BorderLayout.CENTER);
					java.awt.BorderLayout skillLayout = (java.awt.BorderLayout) skillBox.getLayout();
					JPanel skillGrid = (JPanel) skillLayout.getLayoutComponent(java.awt.BorderLayout.CENTER);
					JLabel total = (JLabel) skillLayout.getLayoutComponent(java.awt.BorderLayout.SOUTH);
					assertEquals(3, ((GridLayout) skillGrid.getLayout()).getColumns());
					assertEquals(2, skillGrid.getComponentCount());
					assertEquals("Total level: 169", total.getText());
					assertEquals(SwingTextSafety.boxedTooltip("ATTACK 100/99"), ((JPanel) skillGrid.getComponent(0)).getToolTipText());
					assertEquals(SwingTextSafety.boxedTooltip("PRAYER 47/70"), ((JPanel) skillGrid.getComponent(1)).getToolTipText());
				}
				catch (ReflectiveOperationException e)
				{
					throw new AssertionError(e);
				}
			});
		}
		finally
		{
			SwingUtilities.invokeAndWait(panel::stopPrivateCacheTimer);
		}
	}

	@Test public void partySpellbookTooltipsRetainValidAndFallbackLabels() throws Exception
	{
		AtomicReference<FederationPanel> ref = new AtomicReference<>();
		SwingUtilities.invokeAndWait(() -> ref.set(new FederationPanel()));
		FederationPanel panel = ref.get();
		Method render = FederationPanel.class.getDeclaredMethod("buildPartyMemberCard", EmpirePartyClient.Person.class, boolean.class);
		render.setAccessible(true);
		var person = new EmpirePartyClient.Person("other", "Other", false, false, "Holy Chaos", "", 0, 0, Map.of(), "");
		String[] expected = {"Standard Spellbook", "Ancient Magicks", "Lunar Spellbook", "Arceuus Spellbook"};
		try
		{
			SwingUtilities.invokeAndWait(() ->
			{
				try
				{
					for (int book : new int[] {-1, 0, 1, 2, 3, 4, Integer.MAX_VALUE})
					{
						person.state.addProperty("spellbook", book);
						JPanel card = (JPanel) render.invoke(panel, person, false);
						JPanel banner = (JPanel) card.getComponent(0);
						JPanel header = (JPanel) banner.getComponent(0);
						JPanel right = (JPanel) ((java.awt.BorderLayout) header.getLayout()).getLayoutComponent(java.awt.BorderLayout.EAST);
						JLabel spellbook = (JLabel) right.getComponent(1);
						assertEquals(SwingTextSafety.boxedTooltip(expected[book < 0 || book >= expected.length ? 0 : book]), spellbook.getToolTipText());
					}
				}
				catch (ReflectiveOperationException e)
				{
					throw new AssertionError(e);
				}
			});
		}
		finally
		{
			SwingUtilities.invokeAndWait(panel::stopPrivateCacheTimer);
		}
	}

	@Test public void partyNoticeArtworkIsPixelIdenticalAndCached()
	{
		for (boolean invitation : new boolean[] {false, true})
		{
			BufferedImage icon = EmpireAssets.partyNoticeIcon(invitation);
			assertEquals(32, icon.getWidth());
			assertEquals(32, icon.getHeight());
			assertSame(icon, EmpireAssets.partyNoticeIcon(invitation));
			var bytes = java.nio.ByteBuffer.allocate(32 * 32 * 4);
			for (int y = 0; y < 32; y++)
				for (int x = 0; x < 32; x++)
					bytes.putInt(icon.getRGB(x, y));
			// Digests of the existing Java2D artwork before conversion to PNG.
			assertEquals(invitation
				? "df09d8c56149e635a9eef44cd6f69fd4ae81f421bc340f768d161ff8148bbbc9"
				: "2402889a85f9662f6882273e41c9a0b0125df049df16c0b2f433ea4680abb4aa",
				com.google.common.hash.Hashing.sha256().hashBytes(bytes.array()).toString());
		}
	}

	@Test public void partyNoticesRetainTextOrderAndIndependentDeduplication()
	{
		var first = new EmpirePartyClient.Person("same", "First Player", false, false,
			"Holy Chaos", "tempoross", 0, 0, Map.of(), "");
		var second = new EmpirePartyClient.Person("other", "Other Player", false, false,
			"Holy Empire", "", 0, 0, Map.of(), "");
		Set<String> seen = new java.util.HashSet<>();
		List<String> messages = new ArrayList<>();
		List<EmpirePartyClient.Person> people = List.of(first, second, first);
		FederationPlugin.newPartyNotices(people, seen, false, messages::add);
		FederationPlugin.newPartyNotices(people, seen, false, messages::add);
		FederationPlugin.newPartyNotices(people, seen, true, messages::add);
		FederationPlugin.newPartyNotices(people, seen, true, messages::add);
		assertEquals(List.of(
			"Party invitation from First Player for tempoross. Open the Holy Empire plugin to respond.",
			"Party invitation from Other Player. Open the Holy Empire plugin to respond.",
			"Party join request from First Player for tempoross. Open the Holy Empire plugin to respond.",
			"Party join request from Other Player. Open the Holy Empire plugin to respond."), messages);
		assertEquals(Set.of("inv:same", "inv:other", "req:same", "req:other"), seen);
	}

	@Test public void partyTelemetrySnapshotsPreservePayloadAndDetectChanges()
	{
		net.runelite.api.Item[] inventory = new net.runelite.api.Item[30];
		inventory[0] = new net.runelite.api.Item(995, 123);
		inventory[1] = new net.runelite.api.Item(42, -2);
		inventory[28] = new net.runelite.api.Item(999, 99);
		net.runelite.api.Item[] equipment = new net.runelite.api.Item[15];
		equipment[0] = new net.runelite.api.Item(1201, 1);
		net.runelite.api.ItemContainer inv = (net.runelite.api.ItemContainer) Proxy.newProxyInstance(
			net.runelite.api.ItemContainer.class.getClassLoader(), new Class<?>[]{net.runelite.api.ItemContainer.class},
			(obj, method, args) -> {
				assertEquals("getItems", method.getName());
				return inventory;
			});
		net.runelite.api.ItemContainer equip = (net.runelite.api.ItemContainer) Proxy.newProxyInstance(
			net.runelite.api.ItemContainer.class.getClassLoader(), new Class<?>[]{net.runelite.api.ItemContainer.class},
			(obj, method, args) -> {
				assertEquals("getItems", method.getName());
				return equipment;
			});
		net.runelite.api.Player player = (net.runelite.api.Player) Proxy.newProxyInstance(
			net.runelite.api.Player.class.getClassLoader(), new Class<?>[]{net.runelite.api.Player.class},
			(obj, method, args) -> {
				assertEquals("getCombatLevel", method.getName());
				return 126;
			});
		Client client = (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class},
			(obj, method, args) -> {
				switch (method.getName())
				{
					case "getWorld": return 465;
					case "getItemContainer": return args[0] == net.runelite.api.InventoryID.INVENTORY ? inv : equip;
					case "isPrayerActive": return args[0] == net.runelite.api.Prayer.THICK_SKIN;
					case "getRealSkillLevel": return args[0] == net.runelite.api.Skill.PRAYER ? 80
						: args[0] == net.runelite.api.Skill.DEFENCE ? 70 : 50;
					case "getBoostedSkillLevel": return args[0] == net.runelite.api.Skill.PRAYER ? 47 : 51;
					case "getVarpValue": return 1234;
					case "getEnergy": return 8350;
					case "getVarbitValue":
						int id = (Integer) args[0];
						if (id == net.runelite.api.Varbits.SPELLBOOK) return 2;
						if (id == net.runelite.api.gameval.VarbitID.KR_KNIGHTWAVES_STATE) return 8;
						return 0;
					case "getLocalPlayer": return player;
					default: throw new AssertionError("Unexpected telemetry lookup: " + method.getName());
				}
			});
		JsonObject first = FederationPlugin.capturePartyTelemetry(client);
		assertEquals(List.of("world", "inventory", "equipment", "prayers", "skills", "spec", "run",
			"spellbook", "combat", "unlocked_prayers"), new ArrayList<>(first.keySet()));
		assertEquals(465, first.get("world").getAsInt());
		assertEquals(28, first.getAsJsonArray("inventory").size());
		assertEquals(14, first.getAsJsonArray("equipment").size());
		assertEquals("[995,123]", first.getAsJsonArray("inventory").get(0).toString());
		assertEquals("[42,0]", first.getAsJsonArray("inventory").get(1).toString());
		assertEquals("[-1,0]", first.getAsJsonArray("inventory").get(2).toString());
		assertEquals("[1201,1]", first.getAsJsonArray("equipment").get(0).toString());
		assertEquals("[\"THICK_SKIN\"]", first.getAsJsonArray("prayers").toString());
		assertEquals("[80,47]", first.getAsJsonObject("skills").getAsJsonArray("PRAYER").toString());
		assertFalse(first.getAsJsonObject("skills").has("OVERALL"));
		assertEquals(100, first.get("spec").getAsInt());
		assertEquals(80, first.get("run").getAsInt());
		assertEquals(2, first.get("spellbook").getAsInt());
		assertEquals(126, first.get("combat").getAsInt());
		assertTrue(first.getAsJsonArray("unlocked_prayers").contains(new com.google.gson.JsonPrimitive("PIETY")));
		assertFalse(first.getAsJsonArray("unlocked_prayers").contains(new com.google.gson.JsonPrimitive("RIGOUR")));
		JsonObject same = FederationPlugin.capturePartyTelemetry(client);
		assertNotSame(first, same);
		assertEquals(first.toString(), same.toString());
		assertEquals(first, same);
		inventory[0] = new net.runelite.api.Item(995, 124);
		JsonObject changed = FederationPlugin.capturePartyTelemetry(client);
		assertNotEquals(first, changed);
		assertEquals("[995,123]", first.getAsJsonArray("inventory").get(0).toString());
		assertEquals("[995,124]", changed.getAsJsonArray("inventory").get(0).toString());
	}

	@Test public void partyTelemetryStillClearsWhenSharingIsOffOrLoggedOut() throws Exception
	{
		FederationPlugin plugin = new FederationPlugin();
		var clientField = FederationPlugin.class.getDeclaredField("client");
		var sharing = FederationPlugin.class.getDeclaredField("partySharing");
		var state = FederationPlugin.class.getDeclaredField("partyState");
		Method capture = FederationPlugin.class.getDeclaredMethod("capturePartyState");
		for (var field : List.of(clientField, sharing, state))
			field.setAccessible(true);
		capture.setAccessible(true);
		var reads = new java.util.concurrent.atomic.AtomicInteger();
		Client client = (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class},
			(obj, method, args) -> {
				assertEquals("getGameState", method.getName());
				reads.incrementAndGet();
				return net.runelite.api.GameState.LOGIN_SCREEN;
			});
		clientField.set(plugin, client);
		sharing.setBoolean(plugin, false);
		state.set(plugin, new JsonObject());
		capture.invoke(plugin);
		assertNull(state.get(plugin));
		assertEquals(0, reads.get());
		sharing.setBoolean(plugin, true);
		state.set(plugin, new JsonObject());
		capture.invoke(plugin);
		assertNull(state.get(plugin));
		assertEquals(1, reads.get());
	}

	@Test public void lfgWatchBellAssetsMatchOriginalPixelsAndReuseIcons()
	{
		for (boolean watching : new boolean[] {false, true})
		{
			Icon icon = EmpireAssets.watchBell(watching);
			assertSame(icon, EmpireAssets.watchBell(watching));
			assertEquals(16, icon.getIconWidth());
			assertEquals(16, icon.getIconHeight());
			BufferedImage image = (BufferedImage) ((ImageIcon) icon).getImage();
			var bytes = java.nio.ByteBuffer.allocate(16 * 16 * 4);
			for (int y = 0; y < 16; y++)
				for (int x = 0; x < 16; x++)
					bytes.putInt(image.getRGB(x, y));
			assertEquals(watching
				? "0908dd34ca0e3ddc50033f46cfdcba6ee8c2a300eaffe9d1bb604f9abab8503a"
				: "f3bcd157edac2f369c02d947ded07be0062d12438dbf7f589f7e0d8c12335cbd",
				com.google.common.hash.Hashing.sha256().hashBytes(bytes.array()).toString());
		}
	}
}
