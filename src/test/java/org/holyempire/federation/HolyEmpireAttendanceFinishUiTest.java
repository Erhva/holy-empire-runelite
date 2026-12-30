/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.Component;
import java.awt.Container;
import java.time.Instant;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTextArea;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import org.junit.Assert;
import org.junit.Test;

public class HolyEmpireAttendanceFinishUiTest
{
	private static Component find(Component root, String name)
	{
		if (name.equals(root.getName()))
			return root;
		if (root instanceof Container)
			for (Component child : ((Container)root).getComponents())
			{
				Component result = find(child, name);
				if (result != null)
					return result;
			}
		return null;
	}

	private static String tooltip(JButton button)
	{
		// EmpireTheme wraps tooltips in RuneLite's HTML table markup.
		// Check the exact readable wording rather than implementation HTML.
		return button.getToolTipText()
			.replace("<br>", " ")
			.replaceAll("<[^>]*>", "")
			.replaceAll("\\s+", " ").trim();
	}

	@Test public void announcementCounterLimitsInputAndKeepsControls() throws Exception
	{
		FederationPanel[] p = {null};
		SwingUtilities.invokeAndWait(() -> {
			p[0] = new FederationPanel();
			p[0].setAdminPublishing((kind, title, body) -> {}, () -> true, () -> true, () -> {});
			p[0].setDiscordAuthorization(() -> true);
			p[0].setAnnouncementActions(
				(kind, title, body, url) -> {}, (action, id, title, body, url) -> {});
		});
		try
		{
			p[0].update(
				Collections.singletonMap("tester", Collections.singletonList("Holy Empire")),
				Collections.emptyMap());
			p[0].setAdminEligible(true);
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				((JToggleButton)find(p[0], "holyEmpireAdminControlsTab")).doClick();
				((JToggleButton)find(p[0], "holyEmpireAdminAnnouncementsSubtab")).doClick();
				JTextArea body = (JTextArea)find(p[0], "holyEmpireAdminBody:announcement");
				Assert.assertNotNull(body);
				body.setText("x".repeat(600));
				Assert.assertEquals(350, body.getText().length());
				JLabel counter = (JLabel)find(p[0], "holyEmpireAnnouncementCharacterCounter");
				Assert.assertTrue(counter.getText().contains("350 / 350"));
				Assert.assertNotNull(find(p[0], "holyEmpireAdminPublish:announcement"));
			});
		}
		finally
		{
			p[0].stopPrivateCacheTimer();
		}
	}

	@Test public void archivedEventOffersCopyAttendance() throws Exception
	{
		FederationPanel[] p = {null};
		AtomicBoolean callback = new AtomicBoolean();
		String eventId = "1573933979667538011";
		SwingUtilities.invokeAndWait(() -> {
			p[0] = new FederationPanel();
			p[0].setDiscordAuthorization(() -> true);
			p[0].setAttendanceHistoryAction(id -> {
				Assert.assertEquals(eventId, id);
				callback.set(true);
			});
		});
		try
		{
			p[0].update(
				Collections.singletonMap("tester", Collections.singletonList("Holy Empire")),
				Collections.emptyMap());
			Instant ended = Instant.now().minusSeconds(1800);
			DiscordEventsClient.Event event = new DiscordEventsClient.Event(
				"empire", "", eventId, "Past Event", "", "scheduled", "", ended.minusSeconds(3600),
				ended, "https://discord.com/events/293070715706671104/" + eventId, "", 0, 0, 0, "");
			String emptyEventId = "1573933979667538012";
			DiscordEventsClient.Event noAttendance = new DiscordEventsClient.Event(
				"empire", "", emptyEventId, "Past Event Without Attendance", "", "scheduled", "",
				ended.minusSeconds(4000), ended.minusSeconds(400),
				"https://discord.com/events/293070715706671104/" + emptyEventId, "", 0, 0, 0, "");
			p[0].displayEvents(new DiscordEventsClient.Snapshot(System.currentTimeMillis(),
				java.util.Arrays.asList(event, noAttendance)), () -> true, false);
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				((JToggleButton)find(p[0], "holyEmpireEventsTab")).doClick();
				((JButton)find(p[0], "holyEmpireEventsHistoryOpen")).doClick();
				JButton copy = (JButton)find(p[0], "holyEmpireEventCopyAttendance:" + eventId);
				Assert.assertNotNull(copy);
				Assert.assertNull("Past Empire events must not offer RSVP",
					find(p[0], "holyEmpireEventRSVP:" + eventId));
				Assert.assertNull("Past Empire events must not display the Discord bell",
					find(p[0], "holyEmpireEventDiscordBell:" + eventId));
				Assert.assertNull("Past Empire events must not have an RSVP action row",
					find(p[0], "holyEmpireEventDiscordActionRow:" + eventId));
				Assert.assertEquals("Attendance button row must have a centered layout",
					java.awt.FlowLayout.CENTER,
					((java.awt.FlowLayout)((Container)find(p[0],
						"holyEmpireEventCopyAttendanceRow:" + eventId)).getLayout()).getAlignment());
				Assert.assertSame("Copy Attendance must be inside its centered row",
					find(p[0], "holyEmpireEventCopyAttendanceRow:" + eventId),
					copy.getParent());
				Assert.assertFalse("No saved report is confirmed until the index loads", copy.isEnabled());
				Assert.assertEquals(
					"No event attendance recorded, check manual attendance records.",
					tooltip(copy));
				Assert.assertFalse(callback.get());
			});
			java.util.concurrent.atomic.AtomicReference<Component> original = new java.util.concurrent.atomic.AtomicReference<>();
			SwingUtilities.invokeAndWait(() -> original.set(find(p[0], "holyEmpireEventCopyAttendance:" + eventId)));
			p[0].displayAttendanceHistoryNumbers(Collections.singletonMap(eventId, 27));
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				JButton available = (JButton)find(p[0], "holyEmpireEventCopyAttendance:" + eventId);
				JButton unavailable = (JButton)find(p[0], "holyEmpireEventCopyAttendance:" + emptyEventId);
				Assert.assertSame("History report refresh preserves existing button", original.get(), available);
				Assert.assertNotNull(unavailable);
				Assert.assertTrue("Recorded event attendance remains copyable", available.isEnabled());
				Assert.assertFalse("Unrecorded attendance is disabled", unavailable.isEnabled());
				Assert.assertEquals("No event attendance recorded, check manual attendance records.",
					tooltip(unavailable));
				Assert.assertNotNull(find(p[0], "holyEmpireEventAttendanceNumber:" + eventId));
				Assert.assertFalse(find(p[0], "holyEmpireEventAttendanceNumber:" + emptyEventId).isVisible());
				unavailable.doClick();
				Assert.assertFalse("No report means no download", callback.get());
				available.doClick();
				Assert.assertTrue(callback.get());
			});
		}
		finally
		{
			p[0].stopPrivateCacheTimer();
		}
	}
}
