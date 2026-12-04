/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.util.Collections;
import java.util.LinkedHashMap;
import org.junit.Test;
import static org.junit.Assert.*;

public class FederationBanLoginReminderTest
{
	private static FederationBanDirectoryClient.Snapshot snapshot(boolean includesChapter)
	{
		var chapters = new LinkedHashMap<String, FederationBanDirectoryClient.Chapter>();
		if (includesChapter)
		{
			chapters.put("Holy Chaos",
				new FederationBanDirectoryClient.Chapter("Holy Chaos", 1796000000L, 1));
		}
		return new FederationBanDirectoryClient.Snapshot(Collections.emptyList(), chapters);
	}

	@Test public void aConfirmedEmptyListIsNotReportedUnsynchronized()
	{
		assertFalse(FederationBanLoginReminder.lacksConfirmedSync(snapshot(true), "Holy Chaos"));
		assertTrue(FederationBanLoginReminder.lacksConfirmedSync(snapshot(false), "Holy Chaos"));
		assertFalse(FederationBanLoginReminder.lacksConfirmedSync(null, "Holy Chaos"));
		assertFalse(FederationBanLoginReminder.lacksConfirmedSync(snapshot(false), "Unknown"));
	}

	@Test public void onlyOncePerSessionAndOnlyForConfirmedCurrentChapter()
	{
		FederationBanLoginReminder gate = new FederationBanLoginReminder();
		assertFalse(gate.claim("", 1L, "Holy Chaos"));
		assertFalse(gate.claim("account", 1L, "Unknown Chapter"));
		assertTrue(gate.claim("account", 1L, "Holy Chaos"));
		assertFalse(gate.claim("account", 1L, "Holy Chaos"));
		assertTrue(gate.shouldDeliver("account", 1L, "Holy Chaos"));
		assertFalse(gate.shouldDeliver("account", 1L, "Holy Guard"));
		assertFalse(gate.shouldDeliver("account", 2L, "Holy Chaos"));
		gate.synced("account", 2L, "Holy Chaos");
		assertTrue("Different generations cannot suppress the live login",
			gate.shouldDeliver("account", 1L, "Holy Chaos"));
		gate.synced("account", 1L, "Holy Chaos");
		assertFalse("Successful upload suppresses a pending login notification",
			gate.shouldDeliver("account", 1L, "Holy Chaos"));
		assertTrue("The next login can check again", gate.claim("account", 2L, "Holy Chaos"));
		assertTrue(gate.shouldDeliver("account", 2L, "Holy Chaos"));
		gate.reset();
		assertFalse(gate.shouldDeliver("account", 2L, "Holy Chaos"));
		assertTrue(gate.claim("account", 2L, "Holy Chaos"));
	}
}
