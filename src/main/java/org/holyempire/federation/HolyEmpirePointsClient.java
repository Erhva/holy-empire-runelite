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

	static Overview fetchOverview(MemberSession session, String query,
								  OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "overview");
		payload.addProperty("query", query == null ? "" : query.trim());
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.POINTS, session, payload, http));
	}

	static Overview adjustPoints(MemberSession session, String action,
								 String rsn, int amount, String query,
								 OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", action);
		payload.addProperty("rsn", rsn == null ? "" : rsn.trim());
		payload.addProperty("amount", amount);
		payload.addProperty("query", query == null ? "" : query.trim());
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.POINTS, session, payload, http));
	}

	static Overview awardAttendance(MemberSession session, String reportNumber,
									int amount, String query,
									OkHttpClient http) throws IOException
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("action", "award_attendance");
		payload.addProperty("report", reportNumber == null ? "" : reportNumber.trim());
		payload.addProperty("amount", amount);
		payload.addProperty("query", query == null ? "" : query.trim());
		return parse(ChapterAdminRequest.post(ChapterAdminRequest.Kind.POINTS, session, payload, http));
	}

	static Overview parse(JsonObject root) throws IOException
	{
		try
		{
			boolean enabled = root.has("enabled") && root.get("enabled").getAsBoolean();
			String chapter = JsonFields.optionalString(root, "chapter", "");
			int pendingCount = JsonFields.optionalInt(root, "pending_count", 0);
			String message = JsonFields.optionalString(root, "message", "");
			List<MemberEntry> members = new ArrayList<>();
			if (root.has("members") && root.get("members").isJsonArray())
			{
				for (JsonElement el : root.getAsJsonArray("members"))
				{
					JsonObject o = el.getAsJsonObject();
					members.add(new MemberEntry(
						o.get("rsn").getAsString(),
						o.get("points").getAsInt(),
						JsonFields.optionalString(o, "raw_rank", ""),
						JsonFields.optionalString(o, "current_rank", ""),
						JsonFields.optionalString(o, "eligible_rank", ""),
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
						JsonFields.optionalString(o, "title", "Attendance"),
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
