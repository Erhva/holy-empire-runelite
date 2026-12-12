package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import java.io.IOException;
import org.junit.Assert;
import org.junit.Test;

public class HolyEmpireManualAttendanceHistoryTest
{
	private static JsonArray entries(String eventId)
	{
		return new JsonParser().parse("[{\"event_id\":\"" + eventId +
			"\",\"title\":\"Soul Vs Cadia\",\"host\":\"toddybear\",\"number\":22,\"ended_at\":1796515513}]")
			.getAsJsonArray();
	}

	@Test public void manualHistoryRequestIsAccountScoped() throws IOException
	{
		com.google.gson.JsonObject data = new JsonParser().parse(
			HolyEmpireAttendanceReportClient.manualHistoryRequest("Harohad")).getAsJsonObject();
		Assert.assertEquals("manual", data.get("scope").getAsString());
		Assert.assertEquals("harohad", data.get("rsn").getAsString());
		Assert.assertEquals(2, data.entrySet().size());
	}

	@Test(expected=IOException.class)
	public void rejectsManualHistoryWithoutActiveAccount() throws IOException
	{
		HolyEmpireAttendanceReportClient.manualHistoryRequest("");
	}

	@Test public void acceptsManualReportMetadata() throws IOException
	{
		HolyEmpireAttendanceReportClient.ManualEntry entry =
			HolyEmpireAttendanceReportClient.parseManualHistory(
				entries("manual:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")).get(0);
		Assert.assertEquals(22, entry.number);
		Assert.assertEquals("Soul Vs Cadia", entry.title);
		Assert.assertEquals("toddybear", entry.host);
		Assert.assertEquals(1796515513L, entry.endedAt);
	}

	@Test(expected=IOException.class) public void rejectsScheduledEvents() throws IOException
	{
		HolyEmpireAttendanceReportClient.parseManualHistory(entries("1573933979667538011"));
	}

	@Test(expected=IOException.class) public void rejectsDuplicateEvents() throws IOException
	{
		JsonArray items = entries("manual:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
		items.add(items.get(0));
		HolyEmpireAttendanceReportClient.parseManualHistory(items);
	}
}
