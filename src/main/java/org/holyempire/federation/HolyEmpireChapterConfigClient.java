/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonArray;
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

/** Authenticated Key Member chapter configuration client (Points, Recruitment, Attendance). */
final class HolyEmpireChapterConfigClient
{
	private static final String ENDPOINT = ChapterEventsClient.BASE + "/v1/chapter-events/read";
	private static final int MAX_RESPONSE = 64 * 1024;
	private static final MediaType JSON = MediaType.parse("application/json");

	static final class RankThreshold
	{
		final String rank;
		final int minimumPoints;

		RankThreshold(String rank, int minimumPoints)
		{
			this.rank = rank == null ? "" : rank.trim();
			this.minimumPoints = Math.max(0, minimumPoints);
		}
	}

	static final class Config
	{
		final String chapter;
		final boolean pointsOptedIn;
		final String defaultRank;
		final String discordJoinRank;
		final List<RankThreshold> progression;
		final String recruitmentChannelId;
		final String attendanceChannelId;

		Config(String chapter, boolean pointsOptedIn, String defaultRank, String discordJoinRank,
			   List<RankThreshold> progression, String recruitmentChannelId, String attendanceChannelId)
		{
			this.chapter = chapter == null ? "" : chapter;
			this.pointsOptedIn = pointsOptedIn;
			this.defaultRank = defaultRank == null ? "" : defaultRank;
			this.discordJoinRank = discordJoinRank == null ? "" : discordJoinRank;
			this.progression = progression == null
				? Collections.emptyList()
				: Collections.unmodifiableList(new ArrayList<>(progression));
			this.recruitmentChannelId = recruitmentChannelId == null ? "" : recruitmentChannelId;
			this.attendanceChannelId = attendanceChannelId == null ? "" : attendanceChannelId;
		}
	}

	private HolyEmpireChapterConfigClient()
	{
	}

	static Config fetch(ChapterEventsClient.MemberSession session, OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "get");
		return parse(post(session, payload, http));
	}

	static Config savePoints(ChapterEventsClient.MemberSession session, boolean optedIn,
							 String defaultRank, String discordJoinRank,
							 List<RankThreshold> progression, OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "save_points");
		payload.addProperty("opted_in", optedIn);
		payload.addProperty("default_rank", defaultRank == null ? "" : defaultRank.trim());
		payload.addProperty("discord_join_rank", discordJoinRank == null ? "" : discordJoinRank.trim());
		JsonArray rows = new JsonArray();
		if (progression != null)
		{
			for (RankThreshold rt : progression)
			{
				if (rt == null || rt.rank.isEmpty())
				{
					continue;
				}
				JsonObject item = new JsonObject();
				item.addProperty("rank", rt.rank);
				item.addProperty("minimum_points", rt.minimumPoints);
				rows.add(item);
			}
		}
		payload.add("progression", rows);
		return parse(post(session, payload, http));
	}

	static Config saveRecruitment(ChapterEventsClient.MemberSession session, String channelId,
								  OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "save_recruitment");
		payload.addProperty("channel_id", channelId == null ? "" : channelId.trim());
		return parse(post(session, payload, http));
	}

	static Config saveAttendance(ChapterEventsClient.MemberSession session, String channelId,
								 OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "save_attendance");
		payload.addProperty("channel_id", channelId == null ? "" : channelId.trim());
		return parse(post(session, payload, http));
	}

	private static JsonObject post(ChapterEventsClient.MemberSession session, JsonObject inner,
								   OkHttpClient http) throws IOException
	{
		if (session == null || session.token == null || session.token.isEmpty())
		{
			throw new IOException("Verify Discord as a Key Member first.");
		}
		JsonObject envelope = new JsonObject();
		envelope.add("chapter_config_request", inner);
		byte[] bodyBytes = envelope.toString().getBytes(StandardCharsets.UTF_8);
		if (bodyBytes.length > 4096)
		{
			throw new IOException("Chapter configuration payload too large.");
		}
		OkHttpClient client = http.newBuilder()
			.connectTimeout(8, TimeUnit.SECONDS)
			.readTimeout(12, TimeUnit.SECONDS)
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
				throw new IOException("Chapter configuration response too large.");
			}
			out.write(buf, 0, n);
		}
		return out.toByteArray();
	}

	static Config parse(JsonObject root) throws IOException
	{
		try
		{
			String chapter = root.has("chapter") ? root.get("chapter").getAsString() : "";
			JsonObject pts = root.has("points") && root.get("points").isJsonObject()
				? root.getAsJsonObject("points") : new JsonObject();
			boolean optedIn = pts.has("opted_in") && pts.get("opted_in").getAsBoolean();
			String defaultRank = pts.has("default_rank") && !pts.get("default_rank").isJsonNull()
				? pts.get("default_rank").getAsString() : "";
			String discordJoinRank = pts.has("discord_join_rank") && !pts.get("discord_join_rank").isJsonNull()
				? pts.get("discord_join_rank").getAsString() : "";
			List<RankThreshold> progression = new ArrayList<>();
			if (pts.has("progression") && pts.get("progression").isJsonArray())
			{
				for (JsonElement el : pts.getAsJsonArray("progression"))
				{
					JsonObject row = el.getAsJsonObject();
					progression.add(new RankThreshold(
						row.get("rank").getAsString(),
						row.get("minimum_points").getAsInt()));
				}
			}
			String recChan = "";
			if (root.has("recruitment") && root.get("recruitment").isJsonObject())
			{
				JsonObject rec = root.getAsJsonObject("recruitment");
				if (rec.has("channel_id") && !rec.get("channel_id").isJsonNull())
				{
					recChan = rec.get("channel_id").getAsString();
				}
			}
			String attChan = "";
			if (root.has("attendance") && root.get("attendance").isJsonObject())
			{
				JsonObject att = root.getAsJsonObject("attendance");
				if (att.has("channel_id") && !att.get("channel_id").isJsonNull())
				{
					attChan = att.get("channel_id").getAsString();
				}
			}
			return new Config(chapter, optedIn, defaultRank, discordJoinRank, progression, recChan, attChan);
		}
		catch (RuntimeException e)
		{
			throw new IOException("Invalid chapter configuration response", e);
		}
	}
}
