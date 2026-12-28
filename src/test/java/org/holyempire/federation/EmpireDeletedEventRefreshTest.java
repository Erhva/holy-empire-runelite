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
import java.util.List;
import java.util.Map;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import org.junit.Test;
import static org.junit.Assert.*;

public class EmpireDeletedEventRefreshTest
{
	private static Component find(Component root, String name)
	{
		if (name.equals(root.getName())) return root;
		if (root instanceof Container)
			for (Component child : ((Container)root).getComponents())
			{
				Component found = find(child, name);
				if (found != null) return found;
			}
		return null;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, DiscordEventsClient.Event> remembered(FederationPanel panel)
		throws Exception
	{
		java.lang.reflect.Field field =
			FederationPanel.class.getDeclaredField("attendanceKnownEvents");
		field.setAccessible(true);
		return (Map<String, DiscordEventsClient.Event>)field.get(panel);
	}

	private static DiscordEventsClient.Event futureEvent(String id)
	{
		Instant start = Instant.now().plusSeconds(3600);
		return new DiscordEventsClient.Event("empire", "", id, "Deleted Empire Event",
			"Previously scheduled", "scheduled", "World 465", start,
			start.plusSeconds(1800),
			"https://discord.com/events/736564064834289774/" + id, "", 0, 0, 0, "");
	}

	@Test public void successfulEmptyEmpireRefreshEvictsDeletedEventAndAttendanceCache()
		throws Exception
	{
		FederationPanel[] panel = new FederationPanel[1];
		SwingUtilities.invokeAndWait(() -> panel[0] = new FederationPanel());
		String id = "1573933979667538011";
		try
		{
			panel[0].update(Collections.singletonMap("tester", List.of("Holy Empire")),
				Collections.emptyMap());
			SwingUtilities.invokeAndWait(() -> {
				((JToggleButton)find(panel[0], "holyEmpireEventsTab")).doClick();
			});
			panel[0].displayEvents(new DiscordEventsClient.Snapshot(
				Instant.now().getEpochSecond(), List.of(futureEvent(id))), () -> true, false);
			SwingUtilities.invokeAndWait(() -> {});
			assertNotNull(find(panel[0], "holyEmpireEvent:" + id));
			assertTrue(remembered(panel[0]).containsKey(id));

			// The scheduled event is deleted in Discord and absent in the next
			// successful public feed. It must not reappear from attendance cache.
			panel[0].displayEvents(new DiscordEventsClient.Snapshot(
				Instant.now().getEpochSecond(), Collections.emptyList()), () -> true, false);
			SwingUtilities.invokeAndWait(() -> {});
			assertNull("Deleted event must disappear from Events",
				find(panel[0], "holyEmpireEvent:" + id));
			assertFalse("Deleted event must be removed from attendance event cache",
				remembered(panel[0]).containsKey(id));

			// Another paint cycle must not resurrect the card.
			SwingUtilities.invokeAndWait(() ->
				((JToggleButton)find(panel[0], "holyEmpireEventsTab")).doClick());
			SwingUtilities.invokeAndWait(() ->
				((JToggleButton)find(panel[0], "holyEmpireEventsTab")).doClick());
			assertNull(find(panel[0], "holyEmpireEvent:" + id));
		}
		finally { panel[0].stopPrivateCacheTimer(); }
	}

	@Test public void failedEmpireRefreshDoesNotEraseLastGoodEvent() throws Exception
	{
		FederationPanel[] panel = new FederationPanel[1];
		SwingUtilities.invokeAndWait(() -> panel[0] = new FederationPanel());
		String id = "1573933979667538012";
		try
		{
			panel[0].update(Collections.singletonMap("tester", List.of("Holy Empire")),
				Collections.emptyMap());
			SwingUtilities.invokeAndWait(() ->
				((JToggleButton)find(panel[0], "holyEmpireEventsTab")).doClick());
			panel[0].displayEvents(new DiscordEventsClient.Snapshot(
				Instant.now().getEpochSecond(), List.of(futureEvent(id))), () -> true, false);
			SwingUtilities.invokeAndWait(() -> {});
			panel[0].failEvents("Temporary HTTP failure", () -> true);
			SwingUtilities.invokeAndWait(() -> {});
			assertNotNull("Failed fetch must not clear authoritative last-good events",
				find(panel[0], "holyEmpireEvent:" + id));
			assertTrue(remembered(panel[0]).containsKey(id));
		}
		finally { panel[0].stopPrivateCacheTimer(); }
	}
}
