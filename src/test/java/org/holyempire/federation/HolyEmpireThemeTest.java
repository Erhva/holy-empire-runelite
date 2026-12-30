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

	@Test public void fixedPaletteBordersAreReusedAcrossButtonsAndHoverTransitions() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			JButton normal = EmpireTheme.button("Normal", false);
			JToggleButton tab = EmpireTheme.tab("Tab", false);
			JButton restricted = EmpireTheme.button("Restricted", true);
			javax.swing.border.Border initial = normal.getBorder();
			javax.swing.border.Border restrictedInitial = restricted.getBorder();
			assertSame(initial, tab.getBorder());
			assertNotSame(initial, restrictedInitial);
			assertEquals(new java.awt.Insets(7, 9, 7, 9), initial.getBorderInsets(normal));
			hover(normal, true);
			hover(restricted, true);
			assertSame(normal.getBorder(), restricted.getBorder());
			hover(normal, false);
			hover(restricted, false);
			assertSame(initial, normal.getBorder());
			assertSame(restrictedInitial, restricted.getBorder());

			EmpireTheme.accentBorder(normal, EmpireTheme.RSVP_GOING_EDGE);
			EmpireTheme.accentBorder(tab, EmpireTheme.RSVP_GOING_EDGE);
			javax.swing.border.Border accent = normal.getBorder();
			assertSame(accent, tab.getBorder());
			hover(normal, true);
			hover(normal, false);
			assertSame(accent, normal.getBorder());
			assertEquals(new java.awt.Insets(8, 10, 8, 10), accent.getBorderInsets(normal));
			EmpireTheme.accentBorder(normal, null);
			assertSame(initial, normal.getBorder());

			JButton link = new JButton();
			JButton otherLink = new JButton();
			for (JButton b : Arrays.asList(link, otherLink))
			{
				b.putClientProperty("holyEmpireLinkURL", "https://example.com");
				EmpireTheme.configureSocialLink(b);
				assertFalse(b.isFocusable());
				assertEquals(new java.awt.Insets(4, 4, 4, 4), b.getBorder().getBorderInsets(b));
			}
			assertSame(link.getBorder(), otherLink.getBorder());
			javax.swing.border.Border linkInitial = link.getBorder();
			hover(link, true);
			hover(otherLink, true);
			assertSame(link.getBorder(), otherLink.getBorder());
			assertEquals(EmpireTheme.HOVER, link.getBackground());
			hover(link, false);
			assertSame(linkInitial, link.getBorder());
			assertEquals(EmpireTheme.STEEL, link.getBackground());
		});
	}

	@Test public void lfgActivityOutlineAndHighlightRemainIndependentOnHover() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			for (boolean listed : new boolean[] {false, true})
			{
				for (boolean watching : new boolean[] {false, true})
				{
					JButton button = EmpireTheme.lfgActivityButton("0", listed, watching);
					assertEquals((listed ? EmpireTheme.LFG_LISTED : EmpireTheme.PANEL).getRGB(),
						paintedPixel(button, 12, 12));
					assertEquals((watching ? EmpireTheme.LFG_WATCH_EDGE
						: listed ? EmpireTheme.RSVP_GOING_EDGE : EmpireTheme.GOLD_EDGE).getRGB(),
						paintedPixel(button, 32, 0));
					hover(button, true);
					assertEquals((listed ? EmpireTheme.LFG_LISTED_HOVER : EmpireTheme.HOVER).getRGB(),
						paintedPixel(button, 12, 12));
					assertEquals((watching ? EmpireTheme.LFG_WATCH_EDGE
						: listed ? EmpireTheme.RSVP_GOING_EDGE : EmpireTheme.GOLD).getRGB(),
						paintedPixel(button, 32, 0));
					hover(button, false);
					assertEquals((listed ? EmpireTheme.LFG_LISTED : EmpireTheme.PANEL).getRGB(),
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
		assertEquals((listed ? EmpireTheme.LFG_LISTED : EmpireTheme.PANEL).getRGB(),
			paintedPixel(button, 12, 12));
		assertEquals((watching ? EmpireTheme.LFG_WATCH_EDGE
			: listed ? EmpireTheme.RSVP_GOING_EDGE : EmpireTheme.GOLD_EDGE).getRGB(),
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
				for (java.util.List<LfgClient.Activity> variants : LfgClient.RAID_ROWS)
				{
					Container row = named(panel, "holyEmpireLfgActivity:" + variants.get(0).id).getParent();
					assertEquals(3, row.getComponentCount());
					assertEquals(1, ((java.awt.GridLayout) row.getLayout()).getRows());
					for (int i = 0; i < variants.size(); i++)
						assertEquals("holyEmpireLfgActivity:" + variants.get(i).id, row.getComponent(i).getName());
					for (int i = variants.size(); i < 3; i++)
						assertTrue(row.getComponent(i) instanceof JLabel);
				}
				Container quests = named(panel, "holyEmpireLfgActivity:shield_of_arrav").getParent();
				assertEquals(3, quests.getComponentCount());
				assertEquals(0, ((java.awt.GridLayout) quests.getLayout()).getRows());
				assertEquals("holyEmpireLfgActivity:shield_of_arrav", quests.getComponent(0).getName());
				assertEquals("holyEmpireLfgActivity:heroes_quest", quests.getComponent(1).getName());
				assertTrue(quests.getComponent(2) instanceof JLabel);
			});
			panel.setWatchedLfgActivities(new java.util.HashSet<>(Arrays.asList("gwd_graardor",
				"tombs_of_amascut_entry")));
			LfgClient.Snapshot listed = new LfgClient.Snapshot(
				LfgClient.activity("gwd_graardor"), Collections.emptyList());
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
			LfgClient.Snapshot removed = new LfgClient.Snapshot(
				LfgClient.activity("gwd_graardor"), Collections.emptyList());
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
				assertEquals(RankDisplay.GOLD, title.getForeground());
				assertEquals("For the Emperor!", motto.getText());
				assertEquals(EmpireTheme.BLUE, motto.getForeground());
				JTextField search = (JTextField)named(ref[0], "holyEmpireGlobalSearch");
				assertEquals(EmpireTheme.BLUE, search.getCaretColor());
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
				assertEquals(RankDisplay.GOLD, rank.getForeground());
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
			Map<String, BanDirectoryClient.Chapter> chapters = new LinkedHashMap<>();
			chapters.put("Holy Chaos",
						 new BanDirectoryClient.Chapter("Holy Chaos", 1795000000, 1));
			BanDirectoryClient.Snapshot snapshot =
				new BanDirectoryClient.Snapshot(
					Arrays.asList(new BanDirectoryClient.Entry(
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
