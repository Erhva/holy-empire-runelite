/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.Test;

import static org.junit.Assert.*;

/** Visible alt attribution is secondary to the canonical RSN and WOM rank. */
public class HolyEmpireAltOfRosterUiTest
{
    private static Component named(Container parent, String name)
    {
        for (Component child : parent.getComponents())
        {
            if (name.equals(child.getName()))
            {
                return child;
            }
            if (child instanceof Container)
            {
                Component result = named((Container)child, name);
                if (result != null)
                {
                    return result;
                }
            }
        }
        return null;
    }

    @Test public void chapterRosterShowsSmallAltOfMainUnderNativeBronzeRank() throws Exception
    {
        FederationPanel[] ref = new FederationPanel[1];
        SwingUtilities.invokeAndWait(() -> ref[0] = new FederationPanel());
        try
        {
            ref[0].update(
                Collections.singletonMap("harohad", Collections.singletonList("Holy Chaos")),
                Collections.singletonMap("Holy Chaos",
                    List.of(new WomDirectoryClient.ChapterMember("Harohad", "bronze", true, "Erhva"))));
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {
                ((JButton)named(ref[0], "holyEmpireChapter:Holy Chaos")).doClick();
                JPanel row = (JPanel)named(ref[0], "holyEmpireRosterRow:Harohad");
                JLabel rank = (JLabel)named(row, "holyEmpireRank:Harohad");
                JLabel subtitle = (JLabel)named(row, "holyEmpireRosterAltOf:Harohad");
                assertNotNull(row);
                assertNotNull(rank);
                assertNotNull(subtitle);
                assertEquals("Bronze", rank.getText());
                assertEquals("Alt of Erhva", subtitle.getText());
                assertTrue(subtitle.getFont().getSize2D() < rank.getFont().getSize2D());
                assertEquals(BorderLayout.EAST,
                    ((BorderLayout)row.getLayout()).getConstraints(rank));
                assertEquals(BorderLayout.SOUTH,
                    ((BorderLayout)row.getLayout()).getConstraints(subtitle));
            });
        }
        finally
        {
            SwingUtilities.invokeAndWait(() -> ref[0].stopPrivateCacheTimer());
        }
    }

    @Test public void globalSearchShowsAltOfMainBelowChapterAndRank() throws Exception
    {
        FederationPanel[] ref = new FederationPanel[1];
        SwingUtilities.invokeAndWait(() -> ref[0] = new FederationPanel());
        try
        {
            ref[0].update(
                Collections.singletonMap("harohad", Collections.singletonList("Holy Chaos")),
                Collections.singletonMap("Holy Chaos",
                    List.of(new WomDirectoryClient.ChapterMember("Harohad", "bronze", true, "Erhva"))));
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {
                ((JTextField)named(ref[0], "holyEmpireGlobalSearch")).setText("harohad");
                JPanel row = (JPanel)named(ref[0], "holyEmpireGlobalRow:harohad");
                assertNotNull(row);
                JLabel rank = (JLabel)named(row, "holyEmpireGlobalRank:harohad:Holy Chaos");
                JLabel subtitle = (JLabel)named(row, "holyEmpireGlobalAltOf:harohad");
                assertNotNull(rank);
                assertNotNull(subtitle);
                assertEquals("Holy Chaos · Bronze", rank.getText());
                assertEquals("Alt of Erhva", subtitle.getText());
                assertTrue(subtitle.getFont().getSize2D() < rank.getFont().getSize2D());
                assertEquals(subtitle, row.getComponent(row.getComponentCount()-1));
            });
        }
        finally
        {
            SwingUtilities.invokeAndWait(() -> ref[0].stopPrivateCacheTimer());
        }
    }

    @Test public void globalSearchConnectsMainAndAltInBothDirections() throws Exception
    {
        FederationPanel[] ref = new FederationPanel[1];
        SwingUtilities.invokeAndWait(() -> ref[0] = new FederationPanel());
        try
        {
            java.util.Map<String, List<String>> names = new java.util.HashMap<>();
            names.put("erhva", List.of("Holy Empire"));
            names.put("harohad", List.of("Holy Chaos"));
            names.put("unrelated", List.of("Holy Chaos"));
            java.util.Map<String, List<WomDirectoryClient.ChapterMember>> chapterRosters =
                new java.util.HashMap<>();
            chapterRosters.put("Holy Empire",
                List.of(new WomDirectoryClient.ChapterMember("Erhva", "deputy_owner", false, "")));
            chapterRosters.put("Holy Chaos", List.of(
                new WomDirectoryClient.ChapterMember("Harohad", "bronze", true, "Erhva"),
                new WomDirectoryClient.ChapterMember("Unrelated", "bronze", false, "")));
            ref[0].update(names, chapterRosters);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {
                JTextField search = (JTextField)named(ref[0], "holyEmpireGlobalSearch");
                search.setText("Erhva");
                assertNotNull("Main included", named(ref[0], "holyEmpireGlobalRow:erhva"));
                assertNotNull("Linked alt included", named(ref[0], "holyEmpireGlobalRow:harohad"));
                assertNull("Unrelated player omitted", named(ref[0], "holyEmpireGlobalRow:unrelated"));
                assertEquals("Alt of Erhva",
                    ((JLabel)named(ref[0], "holyEmpireGlobalAltOf:harohad")).getText());
                assertNotNull("Original WOM rank preserved",
                    named(ref[0], "holyEmpireGlobalRank:harohad:Holy Chaos"));

                search.setText("Harohad");
                assertNotNull("Alt included", named(ref[0], "holyEmpireGlobalRow:harohad"));
                assertNotNull("Main included from reverse lookup",
                    named(ref[0], "holyEmpireGlobalRow:erhva"));
                assertNull(named(ref[0], "holyEmpireGlobalRow:unrelated"));

                // Chapter results remain scoped to members actually on this
                // chapter's roster despite cross-chapter linked identities.
                ((JButton)named(ref[0], "holyEmpireChapter:Holy Chaos")).doClick();
                ((JTextField)named(ref[0], "holyEmpireChapterSearch")).setText("Erhva");
                assertNotNull(named(ref[0], "holyEmpireRosterRow:Harohad"));
                assertNull(named(ref[0], "holyEmpireRosterRow:Unrelated"));
                assertNull(named(ref[0], "holyEmpireRosterRow:Erhva"));
            });
        }
        finally
        {
            SwingUtilities.invokeAndWait(ref[0]::stopPrivateCacheTimer);
        }
    }

    @Test public void linkedSearchCacheIsReplacedOnSyncAndClearedWhenAccessEnds() throws Exception
    {
        FederationPanel[] ref = new FederationPanel[1];
        SwingUtilities.invokeAndWait(() -> ref[0] = new FederationPanel());
        try
        {
            Map<String, List<String>> names = Map.of("erhva", List.of("Holy Chaos"),
                "harohad", List.of("Holy Chaos"), "newmain", List.of("Holy Chaos"));
            ref[0].update(names, Map.of("Holy Chaos", List.of(
                new WomDirectoryClient.ChapterMember("Harohad", "bronze", true, "Erhva"))));
            SwingUtilities.invokeAndWait(() -> {
                ((JTextField)named(ref[0], "holyEmpireGlobalSearch")).setText("Erhva");
                assertNotNull(named(ref[0], "holyEmpireGlobalRow:harohad"));
            });
            ref[0].update(names, Map.of("Holy Chaos", List.of(
                new WomDirectoryClient.ChapterMember("Harohad", "bronze", true, "Newmain"))));
            SwingUtilities.invokeAndWait(() -> {
                assertNull(named(ref[0], "holyEmpireGlobalRow:harohad"));
                ((JTextField)named(ref[0], "holyEmpireGlobalSearch")).setText("Newmain");
                assertNotNull(named(ref[0], "holyEmpireGlobalRow:harohad"));
            });
            ref[0].showNotVerified();
            java.lang.reflect.Field links = FederationPanel.class.getDeclaredField("rosterAltLinks");
            links.setAccessible(true);
            SwingUtilities.invokeAndWait(() -> {});
            assertEquals(Map.of(), links.get(ref[0]));
        }
        finally
        {
            SwingUtilities.invokeAndWait(ref[0]::stopPrivateCacheTimer);
        }
    }

    @Test public void ordinaryMemberHasNoAltSubtitle() throws Exception
    {
        FederationPanel[] ref = new FederationPanel[1];
        SwingUtilities.invokeAndWait(() -> ref[0] = new FederationPanel());
        try
        {
            ref[0].update(
                Collections.singletonMap("member", Collections.singletonList("Holy Chaos")),
                Collections.singletonMap("Holy Chaos",
                    List.of(new WomDirectoryClient.ChapterMember("Member", "bronze", false, ""))));
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {
                ((JTextField)named(ref[0], "holyEmpireGlobalSearch")).setText("member");
                JPanel row = (JPanel)named(ref[0], "holyEmpireGlobalRow:member");
                assertNotNull(row);
                assertNull(named(row, "holyEmpireGlobalAltOf:member"));
            });
        }
        finally
        {
            SwingUtilities.invokeAndWait(() -> ref[0].stopPrivateCacheTimer());
        }
    }
}
