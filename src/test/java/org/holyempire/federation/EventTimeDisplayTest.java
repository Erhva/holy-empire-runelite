/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.junit.Test;

import static org.junit.Assert.*;

public class EventTimeDisplayTest
{
	@Test public void ongoingHasPrecedenceOverDateAndCountdown()
	{
		Instant now = Instant.parse("2026-11-22T23:30:00Z");
		assertEquals("HAPPENING NOW",
					 EventTimeDisplay.label(now.minusSeconds(15), now.plusSeconds(150), now,
											ZoneId.of("America/Chicago")));
	}

	@Test public void countdownBeginsAtFourHoursAndUpdatesToOneMinute()
	{
		Instant start = Instant.parse("2026-11-23T04:00:00Z");
		ZoneId zone = ZoneId.of("America/New_York");
		assertEquals("Starts in 4h 0m", EventTimeDisplay.label(start, start.plusSeconds(3600),
															   start.minusSeconds(14400), zone));
		assertEquals("Starts in 3h 59m", EventTimeDisplay.label(start, start.plusSeconds(3600),
																start.minusSeconds(14340), zone));
		assertEquals("Starts in 1m", EventTimeDisplay.label(start, start.plusSeconds(3600),
															start.minusSeconds(12), zone));
		assertFalse(
			EventTimeDisplay.label(start, start.plusSeconds(3600), start.minusSeconds(14401), zone)
				.startsWith("Starts in"));
	}

	@Test public void distantDatesAreShownInThePlayersOwnTimeZone()
	{
		Instant starts = Instant.parse("2026-12-03T02:00:00Z");
		Instant now = Instant.parse("2026-11-22T00:00:00Z");
		String chicago = EventTimeDisplay.label(starts, starts.plusSeconds(3600), now,
												ZoneId.of("America/Chicago"));
		String london = EventTimeDisplay.label(starts, starts.plusSeconds(3600), now,
											   ZoneId.of("Europe/London"));
		assertTrue(chicago.contains("8:00 PM"));
		assertTrue(london.contains("2:00 AM"));
		assertNotEquals(chicago, london);
	}

	@Test public void missingEndTimestampIsOneCalendarDayNotAnException()
	{
		Instant start = Instant.parse("2026-11-23T01:00:00Z");
		ZoneId zone = ZoneId.of("America/Chicago");
		assertEquals("HAPPENING NOW",
					 EventTimeDisplay.label(start, null, start.plusSeconds(3600), zone));
		assertFalse("A one-day event must eventually stop being current",
					"HAPPENING NOW".equals(EventTimeDisplay.label(
						start, null, start.plusSeconds(86400 + 3600), zone)));
		assertEquals("Date unavailable", EventTimeDisplay.label(null, null, start, zone));
	}
	@Test public void compactTimeUsesDateInsteadOfCountdownButRetainsLiveState()
	{
		Instant start = Instant.parse("2026-03-08T06:30:00Z");
		ZoneId zone = ZoneId.of("America/Chicago");
		Instant end = start.atZone(zone).plusDays(1).toInstant();
		assertEquals(23 * 3600L, end.getEpochSecond() - start.getEpochSecond());
		assertEquals("Starts in 1m", EventTimeDisplay.label(start, null, start.minusSeconds(1), zone));
		String date = DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a z", Locale.getDefault())
			.withZone(zone).format(start);
		assertEquals(date, EventTimeDisplay.label(start, null, start.minusSeconds(1), zone, false));
		assertEquals("HAPPENING NOW", EventTimeDisplay.label(start, null, end.minusSeconds(1), zone, false));
		assertEquals(date, EventTimeDisplay.label(start, null, end, zone, false));
		assertEquals("Date unavailable", EventTimeDisplay.label(null, null, start, zone, false));
	}

	@Test public void compiledEventDateFormatContinuesToHonorLocaleChanges()
	{
		Locale original = Locale.getDefault();
		Locale format = Locale.getDefault(Locale.Category.FORMAT);
		Locale display = Locale.getDefault(Locale.Category.DISPLAY);
		Instant date = Instant.parse("2026-11-23T04:00:00Z");
		try
		{
			for (Locale locale : new Locale[]{Locale.US, Locale.FRANCE, Locale.JAPAN})
			{
				Locale.setDefault(locale);
				for (String name : new String[]{"America/Chicago", "Europe/London", "Asia/Tokyo"})
				{
					ZoneId zone = ZoneId.of(name);
					assertEquals(DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a z", locale)
							.withZone(zone).format(date), EventTimeDisplay.date(date, zone));
				}
			}
		}
		finally
		{
			Locale.setDefault(original);
			Locale.setDefault(Locale.Category.FORMAT, format);
			Locale.setDefault(Locale.Category.DISPLAY, display);
		}
	}

}
