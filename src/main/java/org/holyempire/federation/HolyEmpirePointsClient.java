/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Authenticated chapter admin Points client (synchronized with Discord /points). */
final class HolyEmpirePointsClient
{
	private static final String ENDPOINT = ChapterEventsClient.BASE + "/v1/chapter-events/read";
	private static final int MAX_RESPONSE = 512 * 1024;
	private static final MediaType JSON = MediaType.parse("application/json");

	static final class MemberEntry
	{
		final String rsn;
		final int points;
		final String rawRank;
		final String currentRank;
		final String eligibleRank;
		final boolean promote;

		MemberEntry(String rsn, int points, String rawRank, String currentRank, String eligibleRank, boolean promote)
		{
			this.rsn = rsn == null ? "" : rsn;
			this.points = Math.max(0, points);
			this.currentRank = currentRank == null ? "" : currentRank;
			this.rawRank = (rawRank != null && !rawRank.isEmpty())
				? rawRank
				: this.currentRank.toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
			this.eligibleRank = eligibleRank == null ? "" : eligibleRank;
			this.promote = promote;
		}
	}

	static final class ReportEntry
	{
		final String number;
		final String title;
		final int attendees;
		final boolean awarded;

		ReportEntry(String number, String title, int attendees, boolean awarded)
		{
			this.number = number == null ? "" : number;
			this.title = title == null ? "" : title;
			this.attendees = Math.max(0, attendees);
			this.awarded = awarded;
		}
	}

	static final class Overview
	{
		final boolean enabled;
		final String chapter;
		final int pendingCount;
		final List<MemberEntry> members;
		final List<ReportEntry> reports;
		final String message;

		Overview(boolean enabled, String chapter, int pendingCount,
				 List<MemberEntry> members, List<ReportEntry> reports, String message)
		{
			this.enabled = enabled;
			this.chapter = chapter == null ? "" : chapter;
			this.pendingCount = Math.max(0, pendingCount);
			this.members = members == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(members));
			this.reports = reports == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(reports));
			this.message = message == null ? "" : message;
		}
	}

	private HolyEmpirePointsClient()
	{
	}

	static Overview fetchOverview(ChapterEventsClient.MemberSession session, String query,
								  OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "overview");
		payload.addProperty("query", query == null ? "" : query.trim());
		return parse(post(session, payload, http));
	}

	static Overview adjustPoints(ChapterEventsClient.MemberSession session, String action,
								 String rsn, int amount, String query,
								 OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", action);
		payload.addProperty("rsn", rsn == null ? "" : rsn.trim());
		payload.addProperty("amount", amount);
		payload.addProperty("query", query == null ? "" : query.trim());
		return parse(post(session, payload, http));
	}

	static Overview awardAttendance(ChapterEventsClient.MemberSession session, String reportNumber,
									int amount, String query,
									OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "award_attendance");
		payload.addProperty("report", reportNumber == null ? "" : reportNumber.trim());
		payload.addProperty("amount", amount);
		payload.addProperty("query", query == null ? "" : query.trim());
		return parse(post(session, payload, http));
	}

	private static JsonObject post(ChapterEventsClient.MemberSession session, JsonObject inner,
								   OkHttpClient http) throws IOException
	{
		if (session == null || session.token == null || session.token.isEmpty())
		{
			throw new IOException("Verify Discord as a chapter admin first.");
		}
		JsonObject envelope = new JsonObject();
		envelope.add("points_request", inner);
		byte[] bodyBytes = envelope.toString().getBytes(StandardCharsets.UTF_8);
		OkHttpClient client = http.newBuilder()
			.connectTimeout(8, TimeUnit.SECONDS)
			.readTimeout(15, TimeUnit.SECONDS)
			.followRedirects(false)
			.build();
		Request request = new Request.Builder()
			.url(ENDPOINT)
			.header("Authorization", "Bearer " + session.token)
			.header("Accept", "application/json")
			.post(RequestBody.create(JSON, bodyBytes))
			.build();
		try (Response response = client.newCall(request).execute())
		{
			ResponseBody body = response.body();
			byte[] raw = body == null ? new byte[0] : readBounded(body.byteStream(), MAX_RESPONSE);
			String text = new String(raw, StandardCharsets.UTF_8);
			if (!response.isSuccessful())
			{
				String detail = "HTTP " + response.code();
				try
				{
					JsonObject err = new JsonParser().parse(text).getAsJsonObject();
					if (err.has("error") && !err.get("error").isJsonNull())
					{
						detail = err.get("error").getAsString();
					}
				}
				catch (RuntimeException ignored) {}
				throw new IOException(detail);
			}
			return new JsonParser().parse(text).getAsJsonObject();
		}
	}

	private static byte[] readBounded(InputStream in, int maxBytes) throws IOException
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buf = new byte[4096];
		int n;
		while ((n = in.read(buf)) >= 0)
		{
			if (out.size() + n > maxBytes)
			{
				throw new IOException("Chapter points response too large.");
			}
			out.write(buf, 0, n);
		}
		return out.toByteArray();
	}

	static Overview parse(JsonObject root) throws IOException
	{
		try
		{
			boolean enabled = root.has("enabled") && root.get("enabled").getAsBoolean();
			String chapter = root.has("chapter") && !root.get("chapter").isJsonNull()
				? root.get("chapter").getAsString() : "";
			int pendingCount = root.has("pending_count") && !root.get("pending_count").isJsonNull()
				? root.get("pending_count").getAsInt() : 0;
			String message = root.has("message") && !root.get("message").isJsonNull()
				? root.get("message").getAsString() : "";
			List<MemberEntry> members = new ArrayList<>();
			if (root.has("members") && root.get("members").isJsonArray())
			{
				for (JsonElement el : root.getAsJsonArray("members"))
				{
					JsonObject o = el.getAsJsonObject();
					members.add(new MemberEntry(
						o.get("rsn").getAsString(),
						o.get("points").getAsInt(),
						o.has("raw_rank") && !o.get("raw_rank").isJsonNull() ? o.get("raw_rank").getAsString() : "",
						o.has("current_rank") && !o.get("current_rank").isJsonNull() ? o.get("current_rank").getAsString() : "",
						o.has("eligible_rank") && !o.get("eligible_rank").isJsonNull() ? o.get("eligible_rank").getAsString() : "",
						o.has("promote") && o.get("promote").getAsBoolean()));
				}
			}
			List<ReportEntry> reports = new ArrayList<>();
			if (root.has("reports") && root.get("reports").isJsonArray())
			{
				for (JsonElement el : root.getAsJsonArray("reports"))
				{
					JsonObject o = el.getAsJsonObject();
					reports.add(new ReportEntry(
						o.get("number").getAsString(),
						o.has("title") && !o.get("title").isJsonNull() ? o.get("title").getAsString() : "Attendance",
						o.has("attendees") ? o.get("attendees").getAsInt() : 0,
						o.has("awarded") && o.get("awarded").getAsBoolean()));
				}
			}
			return new Overview(enabled, chapter, pendingCount, members, reports, message);
		}
		catch (RuntimeException e)
		{
			throw new IOException("Invalid chapter points response", e);
		}
	}
}
