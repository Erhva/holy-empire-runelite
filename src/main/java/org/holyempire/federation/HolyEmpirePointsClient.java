/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import okhttp3.OkHttpClient;
import org.holyempire.federation.ChapterEventsClient.MemberSession;
import static org.holyempire.federation.JsonFields.optionalString;
import static com.google.common.base.Strings.isNullOrEmpty;
import static com.google.common.base.Strings.nullToEmpty;

/** Authenticated chapter admin Points client (synchronized with Discord /points). */
final class HolyEmpirePointsClient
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
			this.members = members == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(members));
			this.reports = reports == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(reports));
			this.message = nullToEmpty(message);
		}
	}

	private HolyEmpirePointsClient()
	{
	}

	static Overview fetchOverview(MemberSession session, String query,
								  OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "overview");
		payload.addProperty("query", nullToEmpty(query).trim());
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.POINTS, session, payload, http));
	}

	static Overview adjustPoints(MemberSession session, String action,
								 String rsn, int amount, String query,
								 OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", action);
		payload.addProperty("rsn", nullToEmpty(rsn).trim());
		payload.addProperty("amount", amount);
		payload.addProperty("query", nullToEmpty(query).trim());
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.POINTS, session, payload, http));
	}

	static Overview awardAttendance(MemberSession session, String reportNumber,
									int amount, String query,
									OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "award_attendance");
		payload.addProperty("report", nullToEmpty(reportNumber).trim());
		payload.addProperty("amount", amount);
		payload.addProperty("query", nullToEmpty(query).trim());
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.POINTS, session, payload, http));
	}

	static Overview parse(JsonObject root) throws IOException
	{
		try
		{
			boolean enabled = JsonFields.flag(root, "enabled");
			String chapter = optionalString(root, "chapter", "");
			int pendingCount = JsonFields.optionalInt(root, "pending_count", 0);
			String message = optionalString(root, "message", "");
			List<MemberEntry> members = new ArrayList<>();
			if (root.has("members") && root.get("members").isJsonArray())
			{
				for (JsonElement el : root.getAsJsonArray("members"))
				{
					JsonObject o = el.getAsJsonObject();
					members.add(new MemberEntry(
						o.get("rsn").getAsString(),
						o.get("points").getAsInt(),
						optionalString(o, "raw_rank", ""),
						optionalString(o, "current_rank", ""),
						optionalString(o, "eligible_rank", ""),
						JsonFields.flag(o, "promote")));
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
						optionalString(o, "title", "Attendance"),
						o.has("attendees") ? o.get("attendees").getAsInt() : 0,
						JsonFields.flag(o, "awarded")));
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
