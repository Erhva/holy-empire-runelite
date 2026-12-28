/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import org.junit.Test;
import static org.junit.Assert.*;

/** Theme-only regressions. No new game input, data access or authorization. */
public class HolyEmpireThemeTest
{
	private static Component named(Container root, String id)
	{
		for (Component child : root.getComponents())
		{
			if (id.equals(child.getName()))
			{
				return child;
			}
			if (child instanceof Container)
			{
				Component found = named((Container)child, id);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}

	private static void hover(AbstractButton button, boolean enter)
	{
		MouseEvent event =
			new MouseEvent(button, enter ? MouseEvent.MOUSE_ENTERED : MouseEvent.MOUSE_EXITED, 0, 0,
						   4, 4, 0, false);
		for (java.awt.event.MouseListener listener : button.getMouseListeners())
		{
			if (enter)
			{
				listener.mouseEntered(event);
			}
			else
			{
				listener.mouseExited(event);
			}
		}
	}

	private static int paintedPixel(JButton button, int x, int y)
	{
		button.setSize(64, 48);
		java.awt.image.BufferedImage image =
			new java.awt.image.BufferedImage(64, 48, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D graphics = image.createGraphics();
		try
		{
			button.paint(graphics);
			return image.getRGB(x, y);
		}
		finally
		{
			graphics.dispose();
		}
	}

	@Test public void lfgActivityOutlineAndHighlightRemainIndependentOnHover() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			for (boolean listed : new boolean[] {false, true})
			{
				for (boolean watching : new boolean[] {false, true})
				{
					JButton button = HolyEmpireTheme.lfgActivityButton("0", listed, watching);
					assertEquals((listed ? HolyEmpireTheme.LFG_LISTED : HolyEmpireTheme.PANEL).getRGB(),
						paintedPixel(button, 12, 12));
					assertEquals((watching ? HolyEmpireTheme.LFG_WATCH_EDGE
						: listed ? HolyEmpireTheme.RSVP_GOING_EDGE : HolyEmpireTheme.GOLD_EDGE).getRGB(),
						paintedPixel(button, 32, 0));
					hover(button, true);
					assertEquals((listed ? HolyEmpireTheme.LFG_LISTED_HOVER : HolyEmpireTheme.HOVER).getRGB(),
						paintedPixel(button, 12, 12));
					assertEquals((watching ? HolyEmpireTheme.LFG_WATCH_EDGE
						: listed ? HolyEmpireTheme.RSVP_GOING_EDGE : HolyEmpireTheme.GOLD).getRGB(),
						paintedPixel(button, 32, 0));
					hover(button, false);
					assertEquals((listed ? HolyEmpireTheme.LFG_LISTED : HolyEmpireTheme.PANEL).getRGB(),
						paintedPixel(button, 12, 12));
				}
			}
		});
	}

	private static void assertLfgActivity(FederationPanel panel, String id, boolean listed,
										 boolean watching)
	{
		JButton button = (JButton)named(panel, "holyEmpireLfgActivity:" + id);
		assertNotNull(button);
		assertEquals(listed, button.getToolTipText().contains("(Listed)"));
		assertEquals(watching, button.getToolTipText().contains("(Notifications on)"));
		assertEquals((listed ? HolyEmpireTheme.LFG_LISTED : HolyEmpireTheme.PANEL).getRGB(),
			paintedPixel(button, 12, 12));
		assertEquals((watching ? HolyEmpireTheme.LFG_WATCH_EDGE
			: listed ? HolyEmpireTheme.RSVP_GOING_EDGE : HolyEmpireTheme.GOLD_EDGE).getRGB(),
			paintedPixel(button, 32, 0));
	}

	@Test public void lfgBoardReflectsCurrentWatchAndListingState() throws Exception
	{
		FederationPanel[] ref = new FederationPanel[1];
		SwingUtilities.invokeAndWait(() -> ref[0] = new FederationPanel());
		try
		{
			FederationPanel panel = ref[0];
			panel.update(Collections.singletonMap("Member", Collections.singletonList("Holy Empire")),
				Collections.emptyMap());
			SwingUtilities.invokeAndWait(() -> {
				((JToggleButton)named(panel, "holyEmpireLookingForGroupTab")).doClick();
				assertLfgActivity(panel, "gwd_graardor", false, false);
			});
			panel.setWatchedLfgActivities(new java.util.HashSet<>(Arrays.asList("gwd_graardor",
				"tombs_of_amascut_entry")));
			HolyEmpireLfgClient.Snapshot listed = new HolyEmpireLfgClient.Snapshot(
				HolyEmpireLfgClient.activity("gwd_graardor"), Collections.emptyList());
			listed.joinedIds = new java.util.HashSet<>(Arrays.asList("gwd_graardor", "tempoross"));
			listed.counts = new com.google.gson.JsonObject();
			listed.counts.addProperty("gwd_graardor", 1);
			panel.displayLfg(listed);
			SwingUtilities.invokeAndWait(() -> {
				assertLfgActivity(panel, "gwd_graardor", true, true);
				assertLfgActivity(panel, "tombs_of_amascut_entry", false, true);
				assertLfgActivity(panel, "tempoross", true, false);
				assertLfgActivity(panel, "wintertodt", false, false);
			});
			panel.setWatchedLfgActivities(Collections.singleton("tombs_of_amascut_entry"));
			SwingUtilities.invokeAndWait(() -> assertLfgActivity(panel, "gwd_graardor", true, false));
			HolyEmpireLfgClient.Snapshot removed = new HolyEmpireLfgClient.Snapshot(
				HolyEmpireLfgClient.activity("gwd_graardor"), Collections.emptyList());
			removed.joinedIds = Collections.singleton("tempoross");
			removed.counts = new com.google.gson.JsonObject();
			panel.displayLfg(removed);
			SwingUtilities.invokeAndWait(() -> assertLfgActivity(panel, "gwd_graardor", false, false));
			panel.clearParty();
			SwingUtilities.invokeAndWait(() -> {
				assertLfgActivity(panel, "tempoross", false, false);
				assertLfgActivity(panel, "tombs_of_amascut_entry", false, true);
			});
		}
		finally
		{
			SwingUtilities.invokeAndWait(() -> ref[0].stopPrivateCacheTimer());
		}
	}

	@Test public void mottoAndImperialChapterHoverKeepHolyEmpireBlue() throws Exception
	{
		FederationPanel[] ref = new FederationPanel[1];
		SwingUtilities.invokeAndWait(() -> ref[0] = new FederationPanel());
		try
		{
			ref[0].update(
				Collections.singletonMap("Not Needed", Collections.singletonList("Holy Empire")),
				Collections.singletonMap(
					"Holy Empire",
					Arrays.asList(new WomDirectoryClient.ChapterMember("Not Needed", "owner", false, ""))));
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				JLabel title = (JLabel)named(ref[0], "holyEmpireHeader");
				JLabel motto = (JLabel)named(ref[0], "holyEmpireImperialMotto");
				assertEquals("Holy Empire", title.getText());
				assertEquals(HolyEmpireRankDisplay.GOLD, title.getForeground());
				assertEquals("For the Emperor!", motto.getText());
				assertEquals(HolyEmpireTheme.BLUE, motto.getForeground());
				JTextField search = (JTextField)named(ref[0], "holyEmpireGlobalSearch");
				assertEquals(HolyEmpireTheme.BLUE, search.getCaretColor());
				JButton chapter = (JButton)named(ref[0], "holyEmpireChapter:Holy Empire");
				assertEquals("imperial", chapter.getClientProperty("holyEmpireThemeRole"));
				assertEquals(Cursor.HAND_CURSOR, chapter.getCursor().getType());
				hover(chapter, true);
				assertEquals(Boolean.TRUE, chapter.getClientProperty("holyEmpireHover"));
				hover(chapter, false);
				assertEquals(Boolean.FALSE, chapter.getClientProperty("holyEmpireHover"));
				search.setText("not needed");
				JPanel emperor = (JPanel)named(ref[0], "holyEmpireGlobalRow:Not Needed");
				assertNotNull(emperor);
				assertEquals("emperor", emperor.getClientProperty("holyEmpireThemeRole"));
				JLabel rank = (JLabel)named(ref[0], "holyEmpireGlobalRank:Not Needed:Holy Empire");
				assertEquals("Holy Empire · Emperor", rank.getText());
				assertEquals(HolyEmpireRankDisplay.GOLD, rank.getForeground());
			});
		}
		finally
		{
			SwingUtilities.invokeAndWait(() -> ref[0].stopPrivateCacheTimer());
		}
	}

	@Test public void restrictedBanStylingDoesNotChangeOfficerGate() throws Exception
	{
		FederationPanel[] ref = new FederationPanel[1];
		SwingUtilities.invokeAndWait(() -> {
			ref[0] = new FederationPanel();
			ref[0].setBanDirectoryLoader(force -> {});
		});
		try
		{
			ref[0].update(
				Collections.singletonMap("Officer", Collections.singletonList("Holy Chaos")),
				Collections.emptyMap());
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(
				()
					-> assertFalse(
						((JToggleButton)named(ref[0], "holyEmpireBanListTab")).isVisible()));
			ref[0].setOfficerSettingsEligible(true);
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				JToggleButton bans = (JToggleButton)named(ref[0], "holyEmpireBanListTab");
				assertEquals("restricted", bans.getClientProperty("holyEmpireThemeRole"));
				bans.doClick();
				JLabel sub = (JLabel)named(ref[0], "holyEmpireRestrictedSubtitle");
				assertEquals("Restricted Chapter Records", sub.getText());
				JButton refresh = (JButton)named(ref[0], "holyEmpireBanRefresh");
				assertEquals("restricted", refresh.getClientProperty("holyEmpireThemeRole"));
			});
			Map<String, FederationBanDirectoryClient.Chapter> chapters = new LinkedHashMap<>();
			chapters.put("Holy Chaos",
						 new FederationBanDirectoryClient.Chapter("Holy Chaos", 1795000000, 1));
			FederationBanDirectoryClient.Snapshot snapshot =
				new FederationBanDirectoryClient.Snapshot(
					Arrays.asList(new FederationBanDirectoryClient.Entry(
						"Holy Chaos", "Example Player", "tracked", 1795000000, "", "", "", false)),
					chapters);
			ref[0].displayBanDirectory(snapshot, () -> true);
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				JButton chapter = (JButton)named(ref[0], "holyEmpireBanChapter:Holy Chaos");
				assertEquals("restricted", chapter.getClientProperty("holyEmpireThemeRole"));
				JTextField search = (JTextField)named(ref[0], "holyEmpireBanGlobalSearch");
				search.setText("Example");
				JPanel entry = (JPanel)named(ref[0], "holyEmpireBanEntry");
				assertEquals("restrictedRow", entry.getClientProperty("holyEmpireThemeRole"));
			});
			ref[0].setOfficerSettingsEligible(false);
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				assertFalse(((JToggleButton)named(ref[0], "holyEmpireBanListTab")).isVisible());
				assertNull(named(ref[0], "holyEmpireBanEntry"));
			});
		}
		finally
		{
			SwingUtilities.invokeAndWait(() -> ref[0].stopPrivateCacheTimer());
		}
	}
}
