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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JButton;
import javax.swing.JToggleButton;
import javax.swing.JTextField;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import org.junit.Assert;
import org.junit.Test;

/** Real Swing UI acceptance for chapter-admin-only and linked event controls. */
public class HolyEmpireAttendancePanelTest
{
	private static Component find(Component root, String name)
	{
		if (name.equals(root.getName()))
			return root;
		if (root instanceof Container)
			for (Component c : ((Container)root).getComponents())
			{
				Component found = find(c, name);
				if (found != null)
					return found;
			}
		return null;
	}

	private static boolean containsText(Component root, String value)
	{
		if (root instanceof JTextArea && value.equals(((JTextArea)root).getText()))
			return true;
		if (root instanceof Container)
			for (Component child : ((Container)root).getComponents())
				if (containsText(child, value)) return true;
		return false;
	}

	@Test public void switchingManualHistoryPreservesScrollInsteadOfJumpingToBottom() throws Exception
	{
		FederationPanel panel = new FederationPanel();
		final javax.swing.JScrollPane[] holder = {null};
		try
		{
			panel.update(Collections.emptyMap(), Collections.emptyMap());
			panel.setAttendanceEligible(true);
			panel.setManualAttendanceHistoryLoader(() -> {});
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				javax.swing.JScrollPane scroller = new javax.swing.JScrollPane(panel);
				panel.setPreferredSize(new java.awt.Dimension(280, 1600));
				scroller.setSize(310, 240);
				scroller.doLayout();
				holder[0] = scroller;
				((JToggleButton)find(panel, "holyEmpireAdminControlsTab")).doClick();
				((JToggleButton)find(panel, "holyEmpireAdminAttendanceSubtab")).doClick();
				holder[0].getViewport().setViewPosition(new java.awt.Point(0, 275));
				Assert.assertEquals(275, holder[0].getViewport().getViewPosition().y);
				((JToggleButton)find(panel, "holyEmpireManualAttendanceHistory")).doClick();
			});
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() ->
				Assert.assertEquals("Manual History should stay near selected tab",
					275, holder[0].getViewport().getViewPosition().y));
			panel.displayManualAttendanceHistory(Collections.emptyList());
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() ->
				Assert.assertEquals("History loading should retain the viewport",
					275, holder[0].getViewport().getViewPosition().y));
		}
		finally
		{
			panel.stopPrivateCacheTimer();
		}
	}

	@Test public void chapterAdminSeesManualAttendanceAndEventAction() throws Exception
	{
		FederationPanel[] panel = {null};
		List<String> starts = new ArrayList<>();
		AtomicInteger stops = new AtomicInteger();
		AtomicInteger saves = new AtomicInteger();
		Map<String, List<String>> roster = new LinkedHashMap<>();
		roster.put("host", Collections.singletonList("Holy Empire"));
		roster.put("visitor", Arrays.asList("Holy Chaos", "World 465"));
		SwingUtilities.invokeAndWait(() -> {
			panel[0] = new FederationPanel();
			panel[0].setAttendanceActions(
				(id, scope, chapter, title)
					-> starts.add(id + "|" + scope + "|" + chapter + "|" + title),
				stops::incrementAndGet, saves::incrementAndGet, null);
			panel[0].setEventsLoader(() -> {});
		});
		try
		{
			panel[0].update(roster, Collections.emptyMap());
			panel[0].setAttendanceEligible(true);
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				JToggleButton admin = (JToggleButton)find(panel[0], "holyEmpireAdminControlsTab");
				Assert.assertTrue("Verified chapter admin needs Admin Controls", admin.isVisible());
				admin.doClick();
				JToggleButton attendance =
					(JToggleButton)find(panel[0], "holyEmpireAdminAttendanceSubtab");
				Assert.assertNotNull(attendance);
				attendance.doClick();
				JButton start = (JButton)find(panel[0], "holyEmpireAttendanceStartManual");
				Assert.assertTrue(start.isEnabled());
				JTextField name = (JTextField)find(panel[0], "holyEmpireAttendanceManualTitle");
				Assert.assertEquals("", name.getText());
				start.doClick();
				Assert.assertEquals(0, starts.size());
				Assert.assertNotNull(find(panel[0], "holyEmpireAttendanceNameError"));
				name.setText("Holy Empire event");
				((JButton)find(panel[0], "holyEmpireAttendanceStartManual")).doClick();
				Assert.assertEquals(1, starts.size());
				Assert.assertTrue(starts.get(0).contains("|manual||Holy Empire event"));

				JToggleButton events = (JToggleButton)find(panel[0], "holyEmpireEventsTab");
				events.doClick();
			});
			Instant start = Instant.now().plusSeconds(3600);
			String eventId = "1573933979667538011";
			DiscordEventsClient.Event event = new DiscordEventsClient.Event(
				"empire", "", eventId, "Clan Recruitment", "Welcome", "scheduled", "World 465",
				start, start.plusSeconds(3600),
				"https://discord.com/events/293070715706671104/" + eventId, "", 0, 0, 0, "");
			panel[0].displayEvents(
				new DiscordEventsClient.Snapshot(System.currentTimeMillis(),
												 Collections.singletonList(event)),
				() -> true, false);
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				JButton track = (JButton)find(panel[0], "holyEmpireEventAttendance:" + eventId);
				Assert.assertNotNull("Event card must show event-specific tracking", track);
				Assert.assertTrue(track.isEnabled());
				track.doClick();
				Assert.assertEquals(2, starts.size());
				Assert.assertEquals(eventId + "|empire||Clan Recruitment", starts.get(1));
			});

			HolyEmpireAttendanceTracker tracker = new HolyEmpireAttendanceTracker();
			tracker.start(eventId, "empire", "", "Clan Recruitment", "host", roster,
						  System.currentTimeMillis() - 2000);
			tracker.observe(Collections.singleton("visitor"), System.currentTimeMillis() - 800);
			panel[0].displayAttendance(tracker.report(), "Recording", false);
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				JToggleButton admin = (JToggleButton)find(panel[0], "holyEmpireAdminControlsTab");
				admin.doClick();
				((JToggleButton)find(panel[0], "holyEmpireAdminAttendanceSubtab")).doClick();
				JButton stop = (JButton)find(panel[0], "holyEmpireAttendanceStop");
				Assert.assertNotNull(stop);
				stop.doClick();
				Assert.assertEquals(1, stops.get());
			});
			panel[0].displayAttendance(tracker.finish(System.currentTimeMillis()),
									   "Archive pending", false);
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				JButton save = (JButton)find(panel[0], "holyEmpireAttendanceSave");
				Assert.assertNotNull(save);
				save.doClick();
				Assert.assertEquals(1, saves.get());
				Assert.assertNotNull(find(panel[0], "holyEmpireAttendanceMember:visitor"));
				Assert.assertNotNull(find(panel[0], "holyEmpireAttendanceReportId"));
				Assert.assertEquals("Save Attendance Report", save.getText());
				Component status = find(panel[0], "holyEmpireAttendanceStatus");
				Assert.assertNotNull(status);
				Assert.assertSame(save.getParent(), status.getParent());
				java.util.List<Component> items =
					java.util.Arrays.asList(save.getParent().getComponents());
				Assert.assertTrue(items.indexOf(status) > items.indexOf(save));
				JButton copy = (JButton)find(panel[0], "holyEmpireAttendanceCopyList");
				copy.doClick();
				// Clipboard feedback rebuilds the panel; reacquire its button.
				copy = (JButton)find(panel[0], "holyEmpireAttendanceCopyList");
				Component copyStatus = find(panel[0], "holyEmpireAttendanceCopyStatus");
				Assert.assertNotNull(copyStatus);
				Assert.assertSame(copy.getParent(), copyStatus.getParent());
				items = java.util.Arrays.asList(copy.getParent().getComponents());
				Assert.assertTrue(items.indexOf(copyStatus) >
								  items.indexOf(find(panel[0], "holyEmpireAttendanceCopyList")));
				JToggleButton events = (JToggleButton)find(panel[0], "holyEmpireEventsTab");
				events.doClick();
				Assert.assertNotNull("Linked Empire event reports remain visible",
									 find(panel[0], "holyEmpireAttendanceSummary"));
				((JToggleButton)find(panel[0], "holyEmpireAdminControlsTab")).doClick();
				((JToggleButton)find(panel[0], "holyEmpireAdminAttendanceSubtab")).doClick();
				JButton next = (JButton)find(panel[0], "holyEmpireAttendanceStartManual");
				Assert.assertTrue("Pending archive must not block a new report", next.isEnabled());
				JTextField newTitle = (JTextField)find(panel[0], "holyEmpireAttendanceManualTitle");
				newTitle.setText("Second event");
				next.doClick();
				Assert.assertEquals(3, starts.size());
			});
			panel[0].displayAttendance(tracker.report(),
									   "Attendance queued for the private Discord archive.", false);
			SwingUtilities.invokeAndWait(() -> {
				Component summary = find(panel[0], "holyEmpireAttendanceSummary");
				Assert.assertNotNull(summary);
				Assert.assertTrue(((JTextArea)summary).getText().contains("QUEUED FOR ARCHIVE"));
			});
			panel[0].displayAttendance(tracker.report(),
									   "Attendance archived for Discord. Report #4", true);
			SwingUtilities.invokeAndWait(() -> {
				JButton save = (JButton)find(panel[0], "holyEmpireAttendanceSave");
				Assert.assertNotNull(save);
				Assert.assertTrue("Archived reports must still allow Save for a success response",
								  save.isEnabled());
				Assert.assertTrue(((JTextArea)find(panel[0], "holyEmpireAttendanceSummary"))
									  .getText()
									  .contains("SAVED"));
				save.doClick();
				Assert.assertEquals(2, saves.get());
			});
		}
		finally
		{
			panel[0].stopPrivateCacheTimer();
		}
	}
	@Test public void manualReportIdSurvivesResetAndHistoryLoads() throws Exception
	{
		FederationPanel panel = new FederationPanel();
		try
		{
			panel.update(Collections.emptyMap(), Collections.emptyMap());
			panel.setAttendanceEligible(true);
			AtomicInteger loads = new AtomicInteger();
			panel.setManualAttendanceHistoryLoader(loads::incrementAndGet);
			SwingUtilities.invokeAndWait(() -> {});
			SwingUtilities.invokeAndWait(() -> {
				((JToggleButton)find(panel, "holyEmpireAdminControlsTab")).doClick();
				((JToggleButton)find(panel, "holyEmpireAdminAttendanceSubtab")).doClick();
				Assert.assertNull(find(panel, "holyEmpireManualAttendanceSavedId"));
			});
			panel.attendanceArchivedAndReset(false, 22);
			SwingUtilities.invokeAndWait(() -> {
				javax.swing.JLabel saved = (javax.swing.JLabel)find(panel, "holyEmpireManualAttendanceSavedId");
				Assert.assertNotNull(saved);
				Assert.assertTrue(saved.getText().contains("#22"));
				Assert.assertNotNull(find(panel, "holyEmpireManualAttendanceSavedCopy"));
				Assert.assertNotNull(find(panel, "holyEmpireManualAttendanceTabs"));
				JToggleButton tracker = (JToggleButton)find(panel, "holyEmpireManualAttendanceCurrent");
				JToggleButton history = (JToggleButton)find(panel, "holyEmpireManualAttendanceHistory");
				Assert.assertEquals("Tracker", tracker.getText());
				Assert.assertEquals("History", history.getText());
				Assert.assertTrue("Tracker starts selected", tracker.isSelected());
				Assert.assertFalse("History starts unselected", history.isSelected());
				Assert.assertEquals("restricted", tracker.getClientProperty("holyEmpireThemeRole"));
				Assert.assertEquals("restricted", history.getClientProperty("holyEmpireThemeRole"));
				history.doClick();
				Assert.assertTrue("History must remain selected after rebuilding",
					((JToggleButton)find(panel, "holyEmpireManualAttendanceHistory")).isSelected());
				Assert.assertFalse("Tracker must deselect when History opens",
					((JToggleButton)find(panel, "holyEmpireManualAttendanceCurrent")).isSelected());
				Assert.assertNull("History hides the entire tracking pane",
					find(panel, "holyEmpireAttendanceStartManual"));
				Assert.assertNull(find(panel, "holyEmpireManualAttendanceSavedId"));
				Assert.assertEquals(1, loads.get());
				Assert.assertNull("History refresh is handled by the History tab",
					find(panel, "holyEmpireManualAttendanceRefresh"));
				((JToggleButton)find(panel, "holyEmpireManualAttendanceHistory")).doClick();
				Assert.assertEquals("Clicking History again requests a fresh list", 2, loads.get());
				Assert.assertTrue(((JToggleButton)find(panel, "holyEmpireManualAttendanceHistory")).isSelected());
			});
			panel.displayManualAttendanceHistory(Collections.singletonList(
				new HolyEmpireAttendanceReportClient.ManualEntry(
					"manual:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
					"Soul Vs Cadia", "toddybear", 22, 1796515513L)));
			SwingUtilities.invokeAndWait(() -> {
				Assert.assertNotNull(find(panel, "holyEmpireManualAttendanceCopy:22"));
				Assert.assertNull(find(panel, "holyEmpireAttendanceStartManual"));
				JToggleButton active = (JToggleButton)find(panel, "holyEmpireManualAttendanceCurrent");
				Assert.assertEquals("Tracker", active.getText());
				Assert.assertFalse(active.isSelected());
				Assert.assertTrue(((JToggleButton)find(panel, "holyEmpireManualAttendanceHistory")).isSelected());
				active.doClick();
				Assert.assertTrue("Tracker stays selected after rebuilding",
					((JToggleButton)find(panel, "holyEmpireManualAttendanceCurrent")).isSelected());
				Assert.assertFalse("History is deselected when Tracker opens",
					((JToggleButton)find(panel, "holyEmpireManualAttendanceHistory")).isSelected());
				Assert.assertNull("Active hides the history entries",
					find(panel, "holyEmpireManualAttendanceCopy:22"));
				Assert.assertNotNull(find(panel, "holyEmpireAttendanceStartManual"));
			});
			SwingUtilities.invokeAndWait(() ->
				((JToggleButton)find(panel, "holyEmpireManualAttendanceHistory")).doClick());
			panel.displayManualAttendanceHistory(Collections.emptyList());
			SwingUtilities.invokeAndWait(() -> {
				Assert.assertNull(find(panel, "holyEmpireAttendanceStartManual"));
				Assert.assertTrue("History stays selected after loading",
					((JToggleButton)find(panel, "holyEmpireManualAttendanceHistory")).isSelected());
				Assert.assertFalse(((JToggleButton)find(panel, "holyEmpireManualAttendanceCurrent")).isSelected());
				Assert.assertTrue("No history must use the requested exact text",
					containsText(panel, "No attendance logged in history."));
			});
			panel.setAttendanceEligible(false);
			SwingUtilities.invokeAndWait(() -> {
				Assert.assertNull(find(panel, "holyEmpireManualAttendanceSavedId"));
			});
		}
		finally { panel.stopPrivateCacheTimer(); }
	}

}
