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

    @Test public void approvedTemporaryMemberReceivesOnlyMemberUi() throws Exception
    {
        final FederationPanel[] holder=new FederationPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            holder[0]=new FederationPanel();
            holder[0].setDiscordAuthorization(() -> true);
        });
        FederationPanel panel=holder[0];
        try
        {
            panel.showProvisionalMember(() -> true);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {
                assertTrue(panel.provisionalMember());
                assertTrue(((JPanel)named(panel,"holyEmpireNavigationTabs")).isVisible());
                assertTrue(named(panel,"holyEmpireEventsTab").isVisible());
                assertFalse(named(panel,"holyEmpireAdminControlsTab").isVisible());
                assertFalse(named(panel,"holyEmpireBanListTab").isVisible());
                try
                {
                    java.lang.reflect.Method method=FederationPanel.class.getDeclaredMethod(
                        "viewingEventAttendance");
                    method.setAccessible(true);
                    assertEquals(Boolean.FALSE,method.invoke(panel));
                }
                catch (ReflectiveOperationException ex)
                {
                    throw new AssertionError(ex);
                }
            });
            panel.showNotVerified();
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {
                assertFalse(panel.provisionalMember());
                assertFalse(((JPanel)named(panel,"holyEmpireNavigationTabs")).isVisible());
            });
        }
        finally { panel.stopPrivateCacheTimer(); }
    }

    @Test public void womMembershipUpgradeReplacesTemporaryUi() throws Exception
    {
        FederationPanel panel=new FederationPanel();
        try
        {
            panel.showProvisionalMember(() -> true);
            SwingUtilities.invokeAndWait(() -> {});
            assertTrue(panel.provisionalMember());
            panel.update(java.util.Collections.emptyMap(),java.util.Collections.emptyMap());
            SwingUtilities.invokeAndWait(() -> {});
            assertFalse(panel.provisionalMember());
            assertTrue(((JPanel)named(panel,"holyEmpireNavigationTabs")).isVisible());
        }
        finally { panel.stopPrivateCacheTimer(); }
    }

    @Test public void oneJoinButtonCanVerifyWhenNativeClanIsDetected() throws Exception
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
            SwingUtilities.invokeAndWait(() -> {
                JButton join=(JButton)named(panel,"holyEmpireJoinHere");
                assertNotNull(join);
                assertEquals("Join The Empire",join.getText());
                assertNull(named(panel,"holyEmpireDiscordOnboarding"));
                assertNull(named(panel,"holyEmpireJoinInstructions"));
            });
            panel.setJoinEmpireContext(true,true);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {
                JButton join=(JButton)named(panel,"holyEmpireJoinHere");
                assertNotNull(join);
                assertTrue(join.isVisible());
                JPanel navigation=(JPanel)named(panel,"holyEmpireNavigationTabs");
                assertFalse("Member and admin navigation stays hidden",navigation.isVisible());
                join.doClick();
                assertEquals(1,actions.get());
                assertNull("No second Verify Discord button",
                    named(panel,"holyEmpireDiscordOnboarding"));
            });
        }
        finally { panel.stopPrivateCacheTimer(); }
    }

    @Test public void womMemberSeesVerifyDiscordAndCanConnectWithoutNativeClan() throws Exception
    {
        FederationPanel panel=new FederationPanel();
        AtomicInteger calls=new AtomicInteger();
        try
        {
            panel.setDiscordConnector(calls::incrementAndGet);
            panel.setDiscordAuthorization(() -> false);
            panel.setJoinEmpireContext(true,false);
            panel.update(java.util.Collections.emptyMap(),java.util.Collections.emptyMap());
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() -> {
                JButton button=(JButton)named(panel,"holyEmpireDiscordVerify");
                assertNotNull(button);
                assertEquals("Verify Discord",button.getText());
                assertTrue(button.isVisible());
                button.doClick();
                assertEquals(1,calls.get());
            });
        }
        finally { panel.stopPrivateCacheTimer(); }
    }

    @Test public void verifiedSessionClearsStaleOnboardingStatusWithoutErasingRsvp() throws Exception
    {
        FederationPanel panel=new FederationPanel();
        try
        {
            panel.setChapterRsvpHandler((id, choice) -> {}, () -> true);
            panel.setDiscordAuthorization(() -> false);
            panel.update(java.util.Collections.emptyMap(), java.util.Collections.emptyMap());
            SwingUtilities.invokeAndWait(() -> {});
            panel.setChapterEventsScope("Holy Empire");
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() ->
                ((javax.swing.JToggleButton)named(panel, "holyEmpireEventsTab")).doClick());
            panel.rsvpResult("Complete Discord server onboarding and choose your chapter.",
                () -> true);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() ->
                assertNotNull("Pending status shown inline",
                    named(panel, "holyEmpireRsvpStatus")));

            // Simulate the verified success response while the old status is present.
            panel.setDiscordAuthorization(() -> true);
            panel.chapterEventsConnected(() -> true);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() ->
                assertNull("Verified session clears the old pending message",
                    named(panel, "holyEmpireRsvpStatus")));

            panel.rsvpResult("Your RSVP was saved.", () -> true);
            SwingUtilities.invokeAndWait(() -> {});
            panel.chapterEventsConnected(() -> true, true);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(() ->
                assertNotNull("Preserve unrelated RSVP confirmations",
                    named(panel, "holyEmpireRsvpStatus")));
        }
        finally
        {
            panel.stopPrivateCacheTimer();
        }
    }

    @Test public void noClanMustRouteToDiscordJoinInsteadOfOAuth()
    {
        assertFalse(FederationPanel.shouldAttemptDiscordVerification(true,false));
        assertFalse(FederationPanel.shouldAttemptDiscordVerification(false,true));
        assertFalse(FederationPanel.shouldAttemptDiscordVerification(false,false));
        assertTrue(FederationPanel.shouldAttemptDiscordVerification(true,true));
    }

}
