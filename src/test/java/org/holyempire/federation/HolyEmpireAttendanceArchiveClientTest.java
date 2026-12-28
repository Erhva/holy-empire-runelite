/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import org.junit.Assert;
import org.junit.Test;

public class HolyEmpireAttendanceArchiveClientTest
{
	@Test public void consolidatedCopyListsEveryAttendanceTakerWithPipes() throws Exception
	{
		JsonObject combined = new JsonObject();
		combined.addProperty("title", "Empire Event");
		combined.addProperty("host", "combined");
		com.google.gson.JsonArray hosts = new com.google.gson.JsonArray();
		hosts.add("Erhva");
		hosts.add("Harohad");
		hosts.add("Officer Two");
		combined.add("hosts", hosts);
		combined.add("attendees", new com.google.gson.JsonArray());
		String copy = HolyEmpireAttendanceReportClient.formatStored(combined, 44);
		Assert.assertTrue(copy.contains(
			"Taken by: Erhva | Harohad | Officer Two\n"));
		Assert.assertTrue(copy.contains("Total: 0 | Present: 0 | Below: 0"));

		JsonObject older = combined.deepCopy();
		older.remove("hosts");
		Assert.assertTrue("Legacy combined archives remain readable",
			HolyEmpireAttendanceReportClient.formatStored(older, 44)
				.contains("Taken by: combined\n"));

		JsonObject single = combined.deepCopy();
		single.addProperty("host", "Erhva");
		single.remove("hosts");
		Assert.assertTrue(HolyEmpireAttendanceReportClient.formatStored(single, 44)
			.contains("Taken by: Erhva\n"));
	}

	@Test public void invalidConsolidatedTakerListIsRejected() throws Exception
	{
		JsonObject report = new JsonObject();
		report.addProperty("title", "Empire Event");
		report.addProperty("host", "combined");
		report.add("attendees", new com.google.gson.JsonArray());
		com.google.gson.JsonArray hosts = new com.google.gson.JsonArray();
		hosts.add("Erhva");
		hosts.add("erhva"); // no duplicates hidden by alternate capitalization
		report.add("hosts", hosts);
		try
		{
			HolyEmpireAttendanceReportClient.formatStored(report, 44);
			Assert.fail("Expected invalid duplicate observer error");
		}
		catch (java.io.IOException expected)
		{
			Assert.assertTrue(expected.getMessage().contains("taker"));
		}
	}

	@Test public void configuredMinimumPersistsInCheckpointAndArchiveAndCopy() throws Exception
	{
		Map<String, List<String>> roster = new LinkedHashMap<>();
		roster.put("host", Collections.singletonList("Holy Empire"));
		roster.put("alice", Collections.singletonList("Holy Chaos"));
		HolyEmpireAttendanceTracker tracker = new HolyEmpireAttendanceTracker();
		tracker.start("123456789012345678", "empire", "", "Event", "host", roster, 1000000, 25);
		tracker.observe(Collections.singleton("Alice"), 1000600);
		Assert.assertEquals(25, HolyEmpireAttendanceArchiveClient.encodeCheckpoint(tracker.report(), 1000600).get("minimum_minutes").getAsInt());
		tracker.updateMinimum(0);
		HolyEmpireAttendanceTracker.Report finished = tracker.finish(1001300);
		JsonObject doc = HolyEmpireAttendanceArchiveClient.encode(finished);
		Assert.assertEquals(0, doc.get("minimum_minutes").getAsInt());
		Assert.assertTrue(HolyEmpireAttendanceReportClient.formatStored(doc, 44).contains("Present: 1 | Below: 0"));
		Assert.assertTrue(HolyEmpireAttendanceReportClient.formatLocal(finished, 44).contains("00:00 Minimum"));
		Assert.assertNull(tracker.updateMinimum(30));
		doc.remove("minimum_minutes");
		Assert.assertTrue(HolyEmpireAttendanceReportClient.formatStored(doc, 44).contains("10:00 Minimum"));
	}

	@Test public void encodesObserverReportedChapterBreakdownAndStableReportId()
	{
		Map<String, List<String>> roster = new LinkedHashMap<>();
		roster.put("host", Collections.singletonList("Holy Empire"));
		roster.put("alice", Arrays.asList("Holy Chaos", "Holy Guard"));
		HolyEmpireAttendanceTracker tracker = new HolyEmpireAttendanceTracker();
		tracker.start("123456789012345678", "empire", "", "Mass event", "host", roster, 1000000);
		tracker.observe(Collections.singleton("Alice"), 1000600);
		tracker.observe(Collections.singleton("Alice"), 1001200);
		HolyEmpireAttendanceTracker.Report report = tracker.finish(1001300);
		JsonObject doc = HolyEmpireAttendanceArchiveClient.encode(report);
		Assert.assertEquals(report.reportId, doc.get("report_id").getAsString());
		Assert.assertEquals("empire", doc.get("scope").getAsString());
		Assert.assertEquals(15, doc.get("range_tiles").getAsInt());
		Assert.assertEquals(1, doc.getAsJsonArray("attendees").size());
		JsonObject entry = doc.getAsJsonArray("attendees").get(0).getAsJsonObject();
		Assert.assertEquals(2, entry.get("ticks").getAsInt());
		Assert.assertEquals("Holy Chaos", entry.get("chapter").getAsString());
		Assert.assertEquals(2, entry.getAsJsonArray("chapters").size());
		Assert.assertEquals(1000L, doc.get("started_at").getAsLong());
	}
}
