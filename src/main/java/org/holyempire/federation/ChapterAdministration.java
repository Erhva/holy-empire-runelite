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

import static com.google.common.base.Strings.isNullOrEmpty;
import static com.google.common.base.Strings.nullToEmpty;
import static org.holyempire.federation.JsonFields.optionalString;
import static org.holyempire.federation.JsonFields.requiredInt;
import static org.holyempire.federation.JsonFields.requiredString;

/** Authenticated Key Member chapter configuration client (Points, Recruitment, Attendance). */
final class ChapterConfigClient
{

	static final class RankThreshold
	{
		final String rank;
		final int minimumPoints;

		RankThreshold(String rank, int minimumPoints)
		{
			this.rank = nullToEmpty(rank).trim();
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
			this.chapter = nullToEmpty(chapter);
			this.pointsOptedIn = pointsOptedIn;
			this.defaultRank = nullToEmpty(defaultRank);
			this.discordJoinRank = nullToEmpty(discordJoinRank);
			this.progression = snapshot(progression);
			this.recruitmentChannelId = nullToEmpty(recruitmentChannelId);
			this.attendanceChannelId = nullToEmpty(attendanceChannelId);
		}
	}

	private ChapterConfigClient()
	{
	}

	static <T> List<T> snapshot(List<T> rows)
	{
		return rows == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(rows));
	}

	static Config fetch(MemberSession session, OkHttpClient http) throws IOException
	{
		var payload = JsonFields.actionPayload("get");
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.CONFIG, session, payload, http));
	}

	static Config savePoints(MemberSession session, boolean optedIn,
							 String defaultRank, String discordJoinRank,
							 List<RankThreshold> progression, OkHttpClient http) throws IOException
	{
		var payload = JsonFields.actionPayload("save_points");
		payload.addProperty("opted_in", optedIn);
		payload.addProperty("default_rank", nullToEmpty(defaultRank).trim());
		payload.addProperty("discord_join_rank", nullToEmpty(discordJoinRank).trim());
		var rows = new JsonArray();
		if (progression != null)
		{
			for (RankThreshold rt : progression)
			{
				if (rt == null || rt.rank.isEmpty())
					continue;
				var item = new JsonObject();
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
		return saveChannel(session, "save_recruitment", channelId, http);
	}

	static Config saveAttendance(MemberSession session, String channelId,
								 OkHttpClient http) throws IOException
	{
		return saveChannel(session, "save_attendance", channelId, http);
	}

	private static Config saveChannel(MemberSession session, String action, String channelId,
		OkHttpClient http) throws IOException
	{
		var payload = JsonFields.actionPayload(action);
		payload.addProperty("channel_id", nullToEmpty(channelId).trim());
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.CONFIG, session, payload, http));
	}

	static Config parse(JsonObject root) throws IOException
	{
		try
		{
			String chapter = JsonFields.stringIfAbsent(root, "chapter");
			JsonObject pts = JsonFields.objectOrEmpty(root, "points");
			boolean optedIn = JsonFields.flag(pts, "opted_in");
			String defaultRank = optionalString(pts, "default_rank");
			String discordJoinRank = optionalString(pts, "discord_join_rank");
			List<RankThreshold> progression = new ArrayList<>();
			for (JsonElement el : JsonFields.arrayOrEmpty(pts, "progression"))
			{
				JsonObject row = el.getAsJsonObject();
				progression.add(new RankThreshold(
					requiredString(row, "rank"),
					requiredInt(row, "minimum_points")));
			}
			String recChan = optionalString(JsonFields.objectOrEmpty(root, "recruitment"), "channel_id");
			String attChan = optionalString(JsonFields.objectOrEmpty(root, "attendance"), "channel_id");
			return new Config(chapter, optedIn, defaultRank, discordJoinRank, progression, recChan, attChan);
		}
		catch (RuntimeException e)
		{
			throw new IOException("Invalid chapter configuration response", e);
		}
	}
}

/** Authenticated chapter admin Points client (synchronized with Discord /points). */
final class PointsClient
{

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
			this.rsn = nullToEmpty(rsn);
			this.points = Math.max(0, points);
			this.currentRank = nullToEmpty(currentRank);
			this.rawRank = (!isNullOrEmpty(rawRank))
				? rawRank
				: this.currentRank.toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
			this.eligibleRank = nullToEmpty(eligibleRank);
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
			this.number = nullToEmpty(number);
			this.title = nullToEmpty(title);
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
			this.chapter = nullToEmpty(chapter);
			this.pendingCount = Math.max(0, pendingCount);
			this.members = ChapterConfigClient.snapshot(members);
			this.reports = ChapterConfigClient.snapshot(reports);
			this.message = nullToEmpty(message);
		}
	}

	private PointsClient()
	{
	}

	static Overview fetchOverview(MemberSession session, String query,
								  OkHttpClient http) throws IOException
	{
		var payload = JsonFields.actionPayload("overview");
		return request(session, payload, query, http);
	}

	static Overview adjustPoints(MemberSession session, String action,
								 String rsn, int amount, String query,
								 OkHttpClient http) throws IOException
	{
		var payload = JsonFields.actionPayload(action);
		payload.addProperty("rsn", nullToEmpty(rsn).trim());
		payload.addProperty("amount", amount);
		return request(session, payload, query, http);
	}

	static Overview awardAttendance(MemberSession session, String reportNumber,
									int amount, String query,
									OkHttpClient http) throws IOException
	{
		var payload = JsonFields.actionPayload("award_attendance");
		payload.addProperty("report", nullToEmpty(reportNumber).trim());
		payload.addProperty("amount", amount);
		return request(session, payload, query, http);
	}

	private static Overview request(MemberSession session, JsonObject payload, String query,
		OkHttpClient http) throws IOException
	{
		payload.addProperty("query", nullToEmpty(query).trim());
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.POINTS, session, payload, http));
	}

	static Overview parse(JsonObject root) throws IOException
	{
		try
		{
			boolean enabled = JsonFields.flag(root, "enabled");
			String chapter = optionalString(root, "chapter");
			int pendingCount = JsonFields.optionalInt(root, "pending_count", 0);
			String message = optionalString(root, "message");
			List<MemberEntry> members = new ArrayList<>();
			for (JsonElement el : JsonFields.arrayOrEmpty(root, "members"))
			{
				JsonObject o = el.getAsJsonObject();
				members.add(new MemberEntry(
					requiredString(o, "rsn"),
					requiredInt(o, "points"),
					optionalString(o, "raw_rank"),
					optionalString(o, "current_rank"),
					optionalString(o, "eligible_rank"),
					JsonFields.flag(o, "promote")));
			}
			List<ReportEntry> reports = new ArrayList<>();
			for (JsonElement el : JsonFields.arrayOrEmpty(root, "reports"))
			{
				JsonObject o = el.getAsJsonObject();
				reports.add(new ReportEntry(
					requiredString(o, "number"),
					optionalString(o, "title", "Attendance"),
					JsonFields.intIfAbsent(o, "attendees", 0),
					JsonFields.flag(o, "awarded")));
			}
			return new Overview(enabled, chapter, pendingCount, members, reports, message);
		}
		catch (RuntimeException e)
		{
			throw new IOException("Invalid chapter points response", e);
		}
	}
}
