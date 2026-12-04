/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.Component;
import java.awt.Container;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.Test;
import static org.junit.Assert.*;

public class DiscordOnboardingPanelTest
{
    private static Component named(Component root,String name)
    {
        if (name.equals(root.getName())) return root;
        if (root instanceof Container)
            for (Component child : ((Container)root).getComponents())
            {
                Component match=named(child,name);
                if (match!=null) return match;
            }
        return null;
    }

    @Test public void restrictedPrimaryClanMemberCanStartDiscordWithoutUnlockingNavigation()
        throws Exception
    {
        final FederationPanel[] holder=new FederationPanel[1];
        AtomicInteger actions=new AtomicInteger();
        SwingUtilities.invokeAndWait(() -> {
            holder[0]=new FederationPanel();
            holder[0].setDiscordConnector(actions::incrementAndGet);
        });
        FederationPanel panel=holder[0];
        try
        {
            panel.showNotVerified();
            SwingUtilities.invokeAndWait(() -> {});
            assertNull("No unverified member may see Verify without detected native clan",
                named(panel,"holyEmpireDiscordOnboarding"));
            panel.setDiscordOnboardingCandidate(true);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {
                JButton verify=(JButton)named(panel,"holyEmpireDiscordOnboarding");
                assertNotNull(verify);
                assertTrue(verify.isVisible());
                JPanel navigation=(JPanel)named(panel,"holyEmpireNavigationTabs");
                assertNotNull(navigation);
                assertFalse("Member and admin navigation stays hidden",navigation.isVisible());
                verify.doClick();
                assertEquals(1,actions.get());
            });
            panel.setDiscordOnboardingCandidate(false);
            SwingUtilities.invokeAndWait(() -> {});
            assertNull("Lost native chapter must hide unverified Verify button",
                named(panel,"holyEmpireDiscordOnboarding"));
        }
        finally { panel.stopPrivateCacheTimer(); }
    }
}
