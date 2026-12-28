/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Point;
import java.time.Instant;
import java.util.Collections;
import javax.swing.JScrollPane;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import org.junit.Test;
import static org.junit.Assert.*;

public class HolyEmpireAnnouncementsScrollTest
{
    private static Component named(Component root, String name)
    {
        if (name.equals(root.getName()))
            return root;
        if (root instanceof Container)
            for (Component c : ((Container)root).getComponents())
            {
                Component found = named(c, name);
                if (found != null)
                    return found;
            }
        return null;
    }

    @Test public void announcementsTabStartsAtTopRatherThanInheritedScroll() throws Exception
    {
        final FederationPanel[] view = new FederationPanel[1];
        final JScrollPane[] scroll = new JScrollPane[1];
        SwingUtilities.invokeAndWait(() -> {
            view[0] = new FederationPanel();
            view[0].setEventsLoader(() -> {});
        });
        try
        {
            view[0].update(Collections.singletonMap("tester",
                Collections.singletonList("Holy Empire")), Collections.emptyMap());
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {
                JScrollPane pane = new JScrollPane(view[0]);
                view[0].setPreferredSize(new Dimension(280, 1600));
                pane.setSize(310, 240);
                pane.doLayout();
                scroll[0] = pane;
                ((JToggleButton)named(view[0], "holyEmpireEventsTab")).doClick();
                pane.getViewport().setViewPosition(new Point(0, 360));
                assertEquals(360, pane.getViewport().getViewPosition().y);
                ((JToggleButton)named(view[0], "holyEmpireAnnouncementsTab")).doClick();
            });
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {
                assertEquals("Announcements must open at the top, not retain the prior page's position",
                    0, scroll[0].getViewport().getViewPosition().y);
                assertNotNull(named(view[0], "holyEmpireAnnouncementsHeading"));
                // Once the user scrolls within Announcements, an asynchronous
                // feed refresh must not yank their view to the bottom or top.
                scroll[0].getViewport().setViewPosition(new Point(0, 230));
            });
            view[0].displayCommunications(
                new EmpireCommunicationsClient.Snapshot(
                    Instant.now().getEpochSecond(), 1,
                    Collections.emptyList(), Collections.emptyList(), null, java.util.Collections.emptySet()),
                () -> true);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() ->
                assertEquals("Announcements updates should keep deliberate user scrolling",
                    230, scroll[0].getViewport().getViewPosition().y));
            SwingUtilities.invokeAndWait(() ->
                ((JToggleButton)named(view[0], "holyEmpireAnnouncementsTab")).doClick());
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() ->
                assertEquals("Reclicking Announcements should return to the top",
                    0, scroll[0].getViewport().getViewPosition().y));
        }
        finally
        {
            view[0].stopPrivateCacheTimer();
        }
    }
}
