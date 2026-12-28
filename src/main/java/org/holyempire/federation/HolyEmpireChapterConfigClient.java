/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import okhttp3.OkHttpClient;
import org.holyempire.federation.ChapterEventsClient.MemberSession;

/** Authenticated Key Member chapter configuration client (Points, Recruitment, Attendance). */
final class HolyEmpireChapterConfigClient
{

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

	static Config fetch(MemberSession session, OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "get");
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.CONFIG, session, payload, http));
	}

	static Config savePoints(MemberSession session, boolean optedIn,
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
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.CONFIG, session, payload, http));
	}

	static Config saveRecruitment(MemberSession session, String channelId,
								  OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "save_recruitment");
		payload.addProperty("channel_id", channelId == null ? "" : channelId.trim());
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.CONFIG, session, payload, http));
	}

	static Config saveAttendance(MemberSession session, String channelId,
								 OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "save_attendance");
		payload.addProperty("channel_id", channelId == null ? "" : channelId.trim());
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.CONFIG, session, payload, http));
	}

	static Config parse(JsonObject root) throws IOException
	{
		try
		{
			String chapter = root.has("chapter") ? root.get("chapter").getAsString() : "";
			JsonObject pts = root.has("points") && root.get("points").isJsonObject()
				? root.getAsJsonObject("points") : new JsonObject();
			boolean optedIn = pts.has("opted_in") && pts.get("opted_in").getAsBoolean();
			String defaultRank = JsonFields.optionalString(pts, "default_rank", "");
			String discordJoinRank = JsonFields.optionalString(pts, "discord_join_rank", "");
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
