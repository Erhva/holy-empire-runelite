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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Formatter;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.client.util.Filepath;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.holyempire.federation.AttendanceTracker.Report;
import org.holyempire.federation.ChapterEventsClient.MemberSession;

import static java.util.Collections.emptyList;
import static java.util.Collections.emptyMap;
import static java.util.Collections.unmodifiableList;
import static org.holyempire.federation.ChapterEventsClient.requireOrigin;
import static org.holyempire.federation.JsonFields.requiredBoolean;
import static org.holyempire.federation.JsonFields.requiredInt;
import static org.holyempire.federation.JsonFields.requiredLong;
import static org.holyempire.federation.JsonFields.requiredString;
import static org.holyempire.federation.JsonFields.stringIfAbsent;
import static org.holyempire.federation.ValidationChecks.attendanceId;
import static org.holyempire.federation.ValidationChecks.canonicalUuid;
import static org.holyempire.federation.ValidationChecks.manualAttendanceId;
import static org.holyempire.federation.ValidationChecks.normalizedRsn;
import static org.holyempire.federation.ValidationChecks.rejectIf;
import static org.holyempire.federation.ValidationChecks.scheduledEventId;
import static org.holyempire.federation.WomDirectoryClient.normalize;

// Related package-private implementations share this compilation unit.
// Each type retains its original class name and class-file identity.

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Explicit, officer-authenticated, private attendance uploads. No public CDN writes. */
final class AttendanceArchiveClient
{
	static final String PATH = "/v1/attendance/archive";
	static final int MAX_REQUEST = 400000;

	private AttendanceArchiveClient()
	{
	}

	static JsonObject encode(Report report)
	{
		if (report == null || report.running)
			throw new IllegalArgumentException("Finish attendance before uploading it");
		return encodeAt(report, report.endedAt);
	}

	static JsonObject encodeCheckpoint(Report report, long capturedAt)
	{
		if (report == null || capturedAt < report.startedAt)
			throw new IllegalArgumentException("Invalid attendance checkpoint");
		long ended = report.running ? capturedAt : report.endedAt;
		return encodeAt(report, ended);
	}

	private static JsonObject encodeAt(Report report, long endedAt)
	{
		var result = new JsonObject();
		result.addProperty("schema_version", 2);
		result.addProperty("report_id", report.reportId);
		result.addProperty("event_id", report.eventId);
		result.addProperty("scope", report.scope);
		result.addProperty("event_chapter", report.chapter);
		result.addProperty("title", report.title);
		result.addProperty("host", report.host);
		result.addProperty("started_at", report.startedAt / 1000);
		result.addProperty("ended_at", endedAt / 1000);
		result.addProperty("range_tiles", AttendanceTracker.RADIUS_TILES);
		result.addProperty("minimum_minutes", report.minimumMinutes);
		var entries = new JsonArray(report.entries.size());
		for (AttendanceTracker.Entry row : report.entries)
		{
			var data = new JsonObject();
			data.addProperty("rsn", row.name);
			data.addProperty("chapter", row.chapter);
			var memberships = new JsonArray(row.chapters.size());
			for (String chapter : row.chapters)
				memberships.add(chapter);
			data.add("chapters", memberships);
			data.addProperty("ticks", row.ticks);
			data.addProperty("first_seen", row.firstSeen / 1000);
			data.addProperty("last_seen", row.lastSeen / 1000);
			var spans = new JsonArray(row.spans.size());
			for (long[] range : row.spans)
			{
				var span = new JsonArray(2);
				span.add(range[0]);
				span.add(range[1]);
				spans.add(span);
			}
			data.add("spans", spans);
			entries.add(data);
		}
		result.add("attendees", entries);
		return result;
	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Confirmation
	{
		final String uuid;
		final int number;

	}

	static String save(Report report,
					   MemberSession session, OkHttpClient http)
		throws IOException
	{
		return saveWithNumber(report, session, http).uuid;
	}

	static Confirmation saveWithNumber(Report report,
									   MemberSession session, OkHttpClient http)
		throws IOException
	{
		return saveEncodedWithNumber(encode(report), session, http);
	}

	static Confirmation saveEncodedWithNumber(JsonObject body,
											  MemberSession session,
											  OkHttpClient http) throws IOException
	{
		rejectIf(body == null || !MemberSession.current(session), "Verified Discord officer required to archive attendance");
		final String expectedId;
		try
		{
			expectedId = requiredString(body, "report_id");
			if (!canonicalUuid(expectedId))
				throw new IllegalArgumentException("UUID required");
		}
		catch (RuntimeException error)
		{
			throw new IOException("Invalid local attendance report identifier", error);
		}
		String origin = requireOrigin("A trusted Holy Empire attendance server is required");
		byte[] bytes = JsonFields.utf8(body);
		rejectIf(bytes.length > MAX_REQUEST, "Attendance report exceeds server limit");
		Request request =
			BoundedHttp.authorizedJsonPost(origin + PATH, session.token,
			BoundedHttp.utf8JsonBody(bytes));
		try (Response response = BoundedHttp.execute(http, 5, 10, request))
		{
			BoundedHttp.requireOk(response, "Attendance archive returned HTTP ", "");
			byte[] raw = BoundedHttp.read(response.body(), 4096,
				"Attendance archive response unavailable", "Invalid attendance archive response");
			try
			{
				JsonObject reply = JsonFields.parseObject(raw);
				rejectIf(!requiredBoolean(reply, "saved") ||
					!expectedId.equals(requiredString(reply, "report_id")), "Attendance archive confirmation did not match");
				int number = requiredInt(reply, "number");
				rejectIf(number < 1, "Invalid short attendance report number");
				return new Confirmation(expectedId, number);
			}
			catch (RuntimeException error)
			{
				throw new IOException("Invalid attendance archive response", error);
			}
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Client-side event attendance view. The saved report is a read-only baseline;
 * the active tracker uploads only NEW game ticks. Never re-upload prior spans.
 */
final class AttendanceCumulative
{
	private AttendanceCumulative() {}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Member
	{
		final String name;
		final String chapter;
		final long ticks;
		final long lastSeenSeconds;

		long seconds()
		{
			return AttendanceTracker.seconds(ticks);
		}

		boolean meets(int minutes)
		{
			return AttendanceTracker.meetsMinimum(ticks, minutes);
		}
	}

	static final class Previous
	{
		final String eventId;
		final int number;
		final int sourceSessions;
		final Map<String, Member> members;

		Previous(String eventId, int number, int sourceSessions,
			Map<String, Member> members)
		{
			this.eventId=eventId;
			this.number=number;
			this.sourceSessions=sourceSessions;
			this.members=Collections.unmodifiableMap(members);
		}
	}

	static Previous fromServer(JsonObject report, int number)
	{
		if (report == null || !report.has("event_id") || number <= 0)
			throw new IllegalArgumentException("Invalid stored event report");
		String event=requiredString(report, "event_id");
		JsonArray entries=report.getAsJsonArray("attendees");
		if (entries == null || entries.size() > 2000)
			throw new IllegalArgumentException("Invalid event member list");
		Map<String, Member> seen=new LinkedHashMap<>();
		for (JsonElement entry : entries)
		{
			JsonObject row=entry.getAsJsonObject();
			String name=normalize(requiredString(row, "rsn"));
			String chapter=requiredString(row, "chapter");
			long ticks=requiredLong(row, "ticks");
			long lastSeen=requiredLong(row, "last_seen");
			if (!normalizedRsn(name) ||
				chapter.length() > 64 || chapter.isEmpty() ||
				ticks < 1 || ticks > AttendanceTracker.MAX_TICKS || lastSeen <= 0 ||
				seen.putIfAbsent(name,new Member(name,chapter,ticks,lastSeen)) != null)
				throw new IllegalArgumentException("Invalid stored attendance member");
		}
		int sessions=JsonFields.intIfAbsent(report, "source_sessions", 1);
		if (sessions < 1)
			throw new IllegalArgumentException("Invalid source session count");
		return new Previous(event,number,sessions,seen);
	}

	static List<Member> forDisplay(Previous previous, AttendanceTracker.Report local)
	{
		if (local == null)
			return emptyList();
		Map<String, Member> totals=new LinkedHashMap<>();
		if (previous != null && previous.eventId.equals(local.eventId) &&
			!"manual".equals(local.scope))
			totals.putAll(previous.members);
		for (AttendanceTracker.Entry current : local.entries)
		{
			Member prior=totals.get(current.name);
			long ticks=current.ticks;
			if (prior != null)
			{
				// The consolidated v1 baseline has totals but no exact
				// game-tick spans. Sum only disjoint sequential sessions;
				// otherwise conservatively avoid double-counting. The
				// server performs exact interval union on archive.
				if (current.firstSeen / 1000L > prior.lastSeenSeconds)
					ticks=Math.min(AttendanceTracker.MAX_TICKS, prior.ticks + current.ticks);
				else
					ticks=Math.max(prior.ticks,current.ticks);
			}
			totals.put(current.name,new Member(current.name,current.chapter,ticks,
				Math.max(prior == null ? 0 : prior.lastSeenSeconds,
					current.lastSeen / 1000L)));
		}
		List<Member> sorted=new ArrayList<>(totals.values());
		sorted.sort(Comparator.comparing((Member row) -> row.chapter,
				String.CASE_INSENSITIVE_ORDER)
			.thenComparing(row -> row.name,String.CASE_INSENSITIVE_ORDER));
		return sorted;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Private aggregate status, never exposes other observers' identities. */
final class AttendanceEventStatusClient
{
	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class State
	{
		final String status;
		final int activeCount;
		final long scheduledEnd;
		final long endedAt;
		final String scope;
		final String chapter;
		final String title;
		final String location;
		final String url;
		final long startsAt;

		boolean trackerActive()
		{
			return activeCount > 0;
		}
	}

	private AttendanceEventStatusClient()
	{
	}

	static Map<String, State> fetch(List<String> ids, MemberSession member,
									OkHttpClient client) throws IOException
	{
		rejectIf(!MemberSession.current(member), "Verified Discord session required");
		String origin = requireOrigin("Trusted Holy Empire event service required");
		rejectIf(ids == null || ids.size() > 80, "Invalid event status request");
		var events = new JsonArray(ids.size());
		Set<String> requested = new HashSet<>();
		for (String id : ids)
		{
			if (id == null || !scheduledEventId(id))
				throw new IOException("Invalid event ID");
			events.add(id);
			requested.add(id);
		}
		var request = new JsonObject();
		request.add("events", events);
		Request post =
			BoundedHttp.authorizedJsonPost(origin + "/v1/attendance/states", member.token,
			BoundedHttp.jsonBody(JsonFields.utf8(request)));
		try (Response response = BoundedHttp.execute(client, 5, 10, post))
		{
			BoundedHttp.requireOk(response, "Event status HTTP ", "");
			byte[] raw = BoundedHttp.read(response.body(), 16000,
				"Invalid attendance status response", "Attendance status too large");
			try
			{
				JsonObject root = JsonFields.parseObject(raw);
				JsonObject result = root.getAsJsonObject("events");
				rejectIf(result == null || result.entrySet().size() > 80, "Invalid event status map");
				Map<String, State> map = new LinkedHashMap<>();
				for (Map.Entry<String, JsonElement> item : result.entrySet())
				{
					String id = item.getKey();
					if (!scheduledEventId(id) || !requested.contains(id))
						throw new IOException("Unexpected event status");
					JsonObject event = item.getValue().getAsJsonObject();
					String status = requiredString(event, "status");
					int count = requiredInt(event, "active_count");
					long scheduled = requiredLong(event, "scheduled_end_at");
					long ended = requiredLong(event, "ended_at");
					rejectIf(!("ongoing".equals(status) || "ended".equals(status) ||
						  "pending".equals(status) || "idle".equals(status)) ||
						count < 0 || count > 2000 || scheduled < 0 || ended < 0, "Invalid event state");
					String scope = stringIfAbsent(event, "scope");
					String chapter = stringIfAbsent(event, "chapter");
					String title = stringIfAbsent(event, "name");
					String location =
						stringIfAbsent(event, "location");
					String url = stringIfAbsent(event, "url");
					long starts = event.has("starts_at") ? requiredLong(event, "starts_at") : 0L;
					rejectIf(title.length() > 100 || chapter.length() > 80 || location.length() > 120 ||
						url.length() > 220 || starts < 0 ||
						!(scope.isEmpty() || "chapter".equals(scope) || "empire".equals(scope)), "Invalid event metadata");
					map.put(id, new State(status, count, scheduled, ended, scope, chapter, title,
										  location, url, starts));
				}
				return map;
			}
			catch (RuntimeException error)
			{
				throw new IOException("Malformed attendance status", error);
			}
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Private on-disk outbox, scoped to this RuneLite plugin's local data folder.
 * Keeps incomplete attendance through client crashes and retries it when the
 * verified Discord identity reconnects. No bearer tokens are stored here.
 *
 * Every checkpoint is an uploadable immutable report snapshot. A snapshot
 * written during active tracking represents observation up to checkpointAt,
 * not extra time after the client crashed.
 */
final class AttendanceRecoveryStore
{
	static final int VERSION = 1;
	private static final int MAX_BYTES = AttendanceArchiveClient.MAX_REQUEST + 2048;
	private static final String PREFIX = "report-";
	private static final String SUFFIX = ".json";
	private final Filepath directory;

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Pending
	{
		final String reportId;
		final String host;
		final JsonObject payload;
		final boolean wasRunning;
		final long checkpointAt;

	}

	AttendanceRecoveryStore(Filepath pluginDirectory) throws IOException
	{
		// Production-only rooted Filepath supplied by RuneLite's plugin data
		// directory. No unrestricted filesystem root is ever constructed.
		directory = pluginDirectory.joinSegment("attendance-recovery");
		directory.createDirectories();
	}

	private static JsonObject readDocument(Filepath file) throws IOException
	{
		byte[] bytes = AtomicPluginFile.readBounded(file, 1, MAX_BYTES);
		rejectIf(bytes == null, "Invalid or truncated attendance journal");
		return JsonFields.parseObject(bytes);
	}

	private Filepath file(String id) throws IOException
	{
		rejectIf(!canonicalUuid(id), "Invalid attendance journal ID");
		return directory.joinSegment(PREFIX + id + SUFFIX);
	}

	synchronized void checkpoint(AttendanceTracker.Report report, long capturedAt)
		throws IOException
	{
		rejectIf(report == null || capturedAt < report.startedAt || capturedAt <= 0, "Invalid attendance checkpoint");
		Filepath target = file(report.reportId);
		if (target.isFile() && target.size() <= MAX_BYTES)
		{
			try
			{
				JsonObject old = readDocument(target);
				if (requiredInt(old, "version") == VERSION &&
					report.reportId.equals(
						requiredString(old.getAsJsonObject("payload"), "report_id")))
				{
					boolean priorFinished = !requiredBoolean(old, "was_running");
					long previous = requiredLong(old, "checkpoint_at");
					if ((priorFinished && report.running) ||
						(previous > capturedAt && (report.running || priorFinished)))
						return;
				}
			}
			catch (RuntimeException | IOException invalid)
			{
				// A malformed prior checkpoint may be replaced by valid
				// evidence from this same live report only.
			}
		}
		JsonObject data = AttendanceArchiveClient.encodeCheckpoint(report, capturedAt);
		var envelope = new JsonObject();
		envelope.addProperty("version", VERSION);
		envelope.addProperty("checkpoint_at", capturedAt);
		envelope.addProperty("was_running", report.running);
		envelope.add("payload", data);
		byte[] bytes = JsonFields.utf8(envelope);
		rejectIf(bytes.length > MAX_BYTES, "Attendance journal exceeds the archive limit");
		AtomicPluginFile.write(directory, target, bytes, ".attendance-", true);
	}

	synchronized List<Pending> pendingFor(String account) throws IOException
	{
		String normalized = normalize(account);
		List<Pending> output = new ArrayList<>();
		try (Stream<Filepath> entries = directory.walk(1))
		{
			for (Filepath item : (Iterable<Filepath>)entries::iterator)
			{
				if (!item.isFile() || item.size() > MAX_BYTES)
					continue;
				try
				{
					String filename = item.getFileName();
					if (!filename.startsWith(PREFIX) || !filename.endsWith(SUFFIX))
						continue;
					String id = filename.substring(PREFIX.length(), filename.length() - SUFFIX.length());
					if (!canonicalUuid(id))
						continue;
					JsonObject envelope = readDocument(item);
					if (requiredInt(envelope, "version") != VERSION)
						continue;
					JsonObject payload = envelope.getAsJsonObject("payload");
					if (payload == null || !id.equals(requiredString(payload, "report_id")) ||
						!normalized.equals(
							normalize(requiredString(payload, "host"))) ||
						requiredInt(payload, "schema_version") != 2)
						continue;
					output.add(new Pending(id, normalized, payload,
										   requiredBoolean(envelope, "was_running"),
										   requiredLong(envelope, "checkpoint_at")));
				}
				catch (RuntimeException | IOException ignored)
				{
					// Corrupt records remain on disk for manual recovery.
				}
			}
		}
		output.sort(Comparator.comparingLong(a -> a.checkpointAt));
		return output;
	}

	synchronized void acknowledge(String reportId) throws IOException
	{
		file(reportId).deleteIfExists();
	}

	Filepath directory()
	{
		return directory;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Pure reminder scheduling; never sends game actions or network requests. */
final class AttendanceReminderPolicy
{
	static final long HALF_HOUR = 30L * 60_000L;

	private AttendanceReminderPolicy()
	{
	}

	static long nextManualSlot(long startedAt, long now, long lastDelivered)
	{
		if (startedAt <= 0 || now < startedAt + HALF_HOUR)
			return 0;
		long slot = (now - startedAt) / HALF_HOUR;
		return slot > lastDelivered ? slot : 0;
	}

	static boolean eventReminderDue(long scheduledEnd, long now, boolean delivered)
	{
		return scheduledEnd > 0 && !delivered && now >= scheduledEnd + HALF_HOUR;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Private, verified report history; no public R2 or roster endpoint. */
final class AttendanceReportClient
{
	private AttendanceReportClient()
	{
	}

	static final String PATH = "/v1/attendance/report";
	static final int MAX_BYTES = 400000;

	static final class Saved
	{
		final int number;
		final String text;
		final AttendanceCumulative.Previous previous;

		Saved(int number, String text, JsonObject report)
		{
			this.number = number;
			this.text = text;
			this.previous = AttendanceCumulative.fromServer(report, number);
		}
	}

	static Saved fetch(String eventId, MemberSession member, OkHttpClient http)
		throws IOException
	{
		rejectIf(!MemberSession.current(member), "Discord authorization is refreshing. Try again shortly.");
		if (eventId == null ||
			!attendanceId(eventId))
			throw new IOException("Invalid attendance event reference");
		String origin = requireOrigin("Trusted attendance archive required");
		var body = new JsonObject();
		body.addProperty("event_id", eventId);
		Request request =
			BoundedHttp.authorizedJsonPost(origin + PATH, member.token,
			BoundedHttp.jsonBody(JsonFields.utf8(body)));
		try (Response response = BoundedHttp.execute(http, 5, 12, request))
		{
			byte[] raw = BoundedHttp.read(response.body(), MAX_BYTES,
				"Attendance report unavailable", "Attendance report too large");
			try
			{
				JsonObject doc = JsonFields.parseObject(raw);
				if (response.code() != 200)
				{
					String error = doc.has("error") ? requiredString(doc, "error")
													: "Archive HTTP " + response.code();
					throw new IOException(error.length() > 160 ? error.substring(0, 160) : error);
				}
				int number = requiredInt(doc, "number");
				rejectIf(number < 1, "Invalid report number");
				JsonObject report = doc.getAsJsonObject("report");
				rejectIf(report == null || !eventId.equals(requiredString(report, "event_id")), "Attendance event did not match");
				return new Saved(number, formatStored(report, number), report);
			}
			catch (RuntimeException error)
			{
				throw new IOException("Invalid private attendance report", error);
			}
		}
	}

	static Map<String, Integer> fetchIndex(MemberSession member,
													 OkHttpClient http) throws IOException
	{
		try
		{
			Map<String, Integer> result = new LinkedHashMap<>();
			for (JsonElement item : requestIndex(member, http, "{}"))
			{
				JsonObject entry = item.getAsJsonObject();
				String id = requiredString(entry, "event_id");
				int num = requiredInt(entry, "number");
				if (!scheduledEventId(id) || num < 1 ||
					result.putIfAbsent(id, num) != null)
					throw new IOException("Invalid attendance history number");
			}
			return result;
		}
		catch (RuntimeException error)
		{
			throw new IOException("Invalid attendance index", error);
		}
	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class ManualEntry
	{
		final String eventId, title, host;
		final int number;
		final long endedAt;

	}

	static String manualHistoryRequest(String account) throws IOException
	{
		String rsn = normalize(account);
		if (!normalizedRsn(rsn))
			throw new IOException("RuneScape account required for manual attendance history");
		var body = new JsonObject();
		body.addProperty("scope", "manual");
		body.addProperty("rsn", rsn);
		return body.toString();
	}

	static List<ManualEntry> fetchManualHistory(MemberSession member,
		OkHttpClient http, String account) throws IOException
	{
		return parseManualHistory(requestIndex(member, http, manualHistoryRequest(account)));
	}

	static List<ManualEntry> parseManualHistory(JsonArray items) throws IOException
	{
		List<ManualEntry> result = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		try
		{
			rejectIf(items == null || items.size() > 100, "Invalid manual attendance history");
			for (JsonElement item : items)
			{
				JsonObject entry = item.getAsJsonObject();
				String id = requiredString(entry, "event_id");
				String title = requiredString(entry, "title");
				String host = requiredString(entry, "host");
				int num = requiredInt(entry, "number");
				long ended = requiredLong(entry, "ended_at");
				if (!manualAttendanceId(id) || num < 1 || ended <= 0 ||
					ended > 253402300799L || title.length() > 100 || host.length() > 80 ||
					!seen.add(id))
					throw new IOException("Invalid manual attendance history");
				result.add(new ManualEntry(id, title, host, num, ended));
			}
		}
		catch (RuntimeException error)
		{
			throw new IOException("Invalid manual attendance history", error);
		}
		return result;
	}

	private static JsonArray requestIndex(MemberSession member,
		OkHttpClient http, String requestJson) throws IOException
	{
		rejectIf(!MemberSession.current(member), "Discord verification is refreshing");
		String origin = requireOrigin("Trusted attendance history required");
		Request request = BoundedHttp.authorizedJsonPost(origin + "/v1/attendance/index", member.token,
			BoundedHttp.jsonBody(requestJson.getBytes(StandardCharsets.UTF_8)));
		try (Response response = BoundedHttp.execute(http, 5, 10, request))
		{
			byte[] raw = BoundedHttp.read(response.body(), 128000,
				"Attendance index unavailable", "Attendance index too large");
			try
			{
				JsonObject doc = JsonFields.parseObject(raw);
				BoundedHttp.requireOk(response, "Attendance index HTTP ", "");
				JsonArray items = doc.getAsJsonArray("reports");
				rejectIf(items == null || items.size() > 100, "Invalid attendance index");
				return items;
			}
			catch (RuntimeException error)
			{
				throw new IOException("Invalid private attendance index", error);
			}
		}
	}

	private static final int DEFAULT_MINIMUM_MINUTES = 10;
	private static final int NAME_COLUMN_WIDTH = 14;
	private static final Comparator<AttendanceLine> BY_NAME = Comparator.comparing(row -> row.name, String.CASE_INSENSITIVE_ORDER);
	private static final String SECTION_RULE = "================================";
	private static final String CHAPTER_RULE = "------------------------------";

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	private static final class AttendanceLine
	{
		final String name;
		final String chapter;
		final long ticks;

	}

	private static void appendSection(Formatter text, List<AttendanceLine> rows,
		int minimumMinutes, String title)
	{
		text.format("%s (%02d:00 Minimum)\n%s\n", title, minimumMinutes, SECTION_RULE);
		Map<String, List<AttendanceLine>> groups =
			new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (AttendanceLine row : rows)
			groups.computeIfAbsent(row.chapter, key -> new ArrayList<>()).add(row);
		for (Map.Entry<String, List<AttendanceLine>> group : groups.entrySet())
		{
			List<AttendanceLine> members = group.getValue();
			members.sort(BY_NAME);
			text.format("\n%s (%d)\n%s\n%-" + NAME_COLUMN_WIDTH + "s| Time\n",
				group.getKey(), members.size(), CHAPTER_RULE, "Name");
			for (AttendanceLine row : members)
			{
				long seconds = AttendanceTracker.seconds(row.ticks);
				text.format("%-" + NAME_COLUMN_WIDTH + "s| %02d:%02d\n",
					row.name, seconds / 60, seconds % 60);
			}
		}
	}

	/** Source names for a combined event report; never infer them from attendees. */
	private static String reportTakers(JsonObject report) throws IOException
	{
		String host = requiredString(report, "host");
		if (!"combined".equals(host))
			return host;
		JsonArray takers = report.getAsJsonArray("hosts");
		// Older consolidated reports contain no contributor list.
		if (takers == null)
			return host;
		rejectIf(takers.size() < 1 || takers.size() > 100, "Invalid consolidated attendance takers");
		StringJoiner names = new StringJoiner(" | ");
		Set<String> seen = new HashSet<>();
		for (JsonElement taker : takers)
		{
			String name = taker.getAsString();
			String normalized = normalize(name);
			if (!ValidationChecks.displayRsn(name) ||
				!normalizedRsn(normalized) ||
				!seen.add(normalized))
				throw new IOException("Invalid consolidated attendance taker");
			names.add(name);
		}
		return names.toString();
	}

	private static String formatReport(String title, String host,
		List<AttendanceLine> rows, int minimumMinutes)
	{
		if (minimumMinutes < 0 || minimumMinutes > 120)
			throw new IllegalArgumentException("Attendance minimum must be 0-120 minutes");
		List<AttendanceLine> present = new ArrayList<>(), below = new ArrayList<>();
		for (AttendanceLine row : rows)
			(AttendanceTracker.meetsMinimum(row.ticks, minimumMinutes) ? present : below).add(row);
		try (Formatter text = new Formatter(Locale.ROOT))
		{
			text.format("%s\nTaken by: %s\nTotal: %d | Present: %d | Below: %d\n\n",
				title, host, rows.size(), present.size(), below.size());
			appendSection(text, present, minimumMinutes, "PRESENT MEMBERS");
			text.format("\n");
			appendSection(text, below, minimumMinutes, "BELOW MINIMUM");
			return text.toString();
		}
	}

	static String formatStored(JsonObject report, int number) throws IOException
	{
		try
		{
			String title = requiredString(report, "title");
			requiredString(report, "host");
			JsonArray attendees = report.getAsJsonArray("attendees");
			rejectIf(attendees == null || attendees.size() > 2000 || title.length() > 100, "Invalid attendance report");
			List<AttendanceLine> rows = new ArrayList<>(attendees.size());
			for (JsonElement element : attendees)
			{
				JsonObject row = element.getAsJsonObject();
				String chapter = requiredString(row, "chapter");
				String name = requiredString(row, "rsn");
				long ticks = requiredLong(row, "ticks");
				if (!normalizedRsn(name) || chapter.length() > 80 ||
					ticks < 0 || ticks > AttendanceTracker.MAX_TICKS)
					throw new IOException("Invalid attendance entry");
				rows.add(new AttendanceLine(name, chapter, ticks));
			}
			// Legacy archives did not retain a minimum. New reports do.
			int minutes = DEFAULT_MINIMUM_MINUTES;
			if (report.has("minimum_minutes"))
			{
				JsonElement value = report.get("minimum_minutes");
				rejectIf(!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber(), "Invalid attendance minimum");
				minutes = value.getAsBigDecimal().intValueExact();
				rejectIf(minutes < 0 || minutes > 120, "Invalid attendance minimum");
			}
			return formatReport(title, reportTakers(report), rows, minutes);
		}
		catch (RuntimeException problem)
		{
			throw new IOException("Malformed private report", problem);
		}
	}

	static String formatLocal(AttendanceTracker.Report report, int number)
	{
		return report == null ? "" : formatLocal(report, number, report.minimumMinutes);
	}

	static String formatLocal(AttendanceTracker.Report report, int number,
		int minimumMinutes)
	{
		if (report == null)
			return "";
		List<AttendanceLine> rows = new ArrayList<>(report.entries.size());
		for (AttendanceTracker.Entry entry : report.entries)
			rows.add(new AttendanceLine(entry.name, entry.chapter, entry.ticks));
		return formatReport(report.title, report.host, rows, minimumMinutes);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Server-owned event attendance lease. No game input, no public CDN or local claims. */
final class AttendanceSessionClient
{
	static final String PATH = "/v1/attendance/session";

	private AttendanceSessionClient()
	{
	}

	static final class Rejected extends IOException
	{
		final int code;

		Rejected(int code, String message)
		{
			super(message);
			this.code = code;
		}
	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Result
	{
		final String status;
		final String observer;
		final boolean ownSession;

	}

	static Result send(String action, String eventId, String scope, String chapter,
					   MemberSession member, OkHttpClient http)
		throws IOException
	{
		if (!MemberSession.current(member))
			throw new Rejected(403, "Discord verification is being refreshed. "
										+ "Try again after the automatic session update.");
		if (!("start".equals(action) || "check".equals(action) || "heartbeat".equals(action) ||
			  "finish".equals(action)) ||
			!("chapter".equals(scope) || "empire".equals(scope)) || chapter == null ||
			chapter.length() > 80 || eventId == null ||
			!scheduledEventId(eventId))
			throw new IOException("Invalid event attendance session request");
		String origin = requireOrigin("Trusted Holy Empire event service required");
		var payload = JsonFields.actionPayload(action);
		payload.addProperty("event_id", eventId);
		payload.addProperty("scope", scope);
		payload.addProperty("chapter", chapter);
		byte[] bytes = JsonFields.utf8(payload);
		Request request = BoundedHttp.authorizedJsonPost(origin + PATH, member.token,
			BoundedHttp.jsonBody(bytes));
		try (Response response = BoundedHttp.execute(http, 5, 10, request))
		{
			byte[] raw = BoundedHttp.read(response.body(), 4096,
				"Invalid event attendance response", "Event attendance response too large");
			try
			{
				JsonObject result = JsonFields.parseObject(raw);
				if (response.code() != 200)
				{
					String explanation =
						result.has("error")
							? requiredString(result, "error")
							: "Event attendance service returned HTTP " + response.code();
					if (explanation.length() > 240)
						explanation = explanation.substring(0, 240);
					throw new Rejected(response.code(), explanation);
				}
				String status = requiredString(result, "status");
				String observer =
					stringIfAbsent(result, "observer");
				boolean own = JsonFields.flag(result, "own_session");
				rejectIf(!("started".equals(status) || "active".equals(status) ||
					  "finished".equals(status) || "idle".equals(status)) ||
					observer.length() > 64, "Invalid attendance server confirmation");
				return new Result(status, observer, own);
			}
			catch (RuntimeException error)
			{
				throw new IOException("Invalid event attendance server response", error);
			}
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Local, manually controlled proximity evidence. One nearby game tick gives
 * 600 ms credit, never wall-clock time when the host is offline or hopping.
 * Only names in the downloaded, verified WOM directory can earn attendance.
 */
final class AttendanceTracker
{
	static final int RADIUS_TILES = 15;
	static final long GAME_TICK_MILLIS = 600L;
	private static final int MAX_ATTENDEES = 2000;
	private static final int MAX_ROSTER_MEMBERS = 12000;
	static final long MAX_TICKS = 144000L; // 24 hours
	private final Map<String, Row> attendees = new LinkedHashMap<>();
	private List<Row> orderedRows = emptyList();
	private Map<String, List<String>> membership = emptyMap();
	private String host = "";
	private String title = "";
	private String eventId = "";
	private String reportId = "";
	private String scope = "";
	private String chapter = "";
	private long startedAt;
	private long endedAt;
	private long observedTicks;
	private int minimumMinutes = 10;
	private boolean running;
	private boolean paused;

	static long seconds(long ticks)
	{
		return ticks * GAME_TICK_MILLIS / 1000L;
	}

	static boolean meetsMinimum(long ticks, int minutes)
	{
		return ticks >= (long) minutes * (60_000L / GAME_TICK_MILLIS);
	}

	static final class Entry
	{
		final String name;
		final String chapter;
		final List<String> chapters;
		final List<long[]> spans;
		final long ticks;
		final long firstSeen;
		final long lastSeen;

		Entry(Row row)
		{
			name = row.name;
			chapter = row.chapter;
			chapters = row.chapters;
			List<long[]> samples = new ArrayList<>(row.spans.size());
			for (long[] range : row.spans)
				samples.add(range.clone());
			spans = unmodifiableList(samples);
			ticks = row.ticks;
			firstSeen = row.firstSeen;
			lastSeen = row.lastSeen;
		}

		long seconds()
		{
			return AttendanceTracker.seconds(ticks);
		}
	}

	static final class Report
	{
		final String eventId;
		final String reportId;
		final String scope;
		final String chapter;
		final String title;
		final String host;
		final long startedAt;
		final long endedAt;
		final boolean running;
		final boolean paused;
		final int minimumMinutes;
		final List<Entry> entries;

		Report(AttendanceTracker session)
		{
			eventId = session.eventId;
			reportId = session.reportId;
			scope = session.scope;
			chapter = session.chapter;
			title = session.title;
			host = session.host;
			startedAt = session.startedAt;
			endedAt = session.running ? 0 : session.endedAt;
			running = session.running;
			paused = session.running && session.paused;
			minimumMinutes = session.minimumMinutes;
			List<Entry> sorted = new ArrayList<>(session.attendees.size());
			for (Row row : session.orderedRows())
				sorted.add(new Entry(row));
			entries = unmodifiableList(sorted);
		}

		int members()
		{
			return entries.size();
		}
	}

	private static final class Row
	{
		final String name;
		final String chapter;
		final List<String> chapters;
		long ticks;
		final List<long[]> spans = new ArrayList<>();
		final long firstSeen;
		long lastSeen;

		Row(String name, List<String> all, long firstSeen)
		{
			this.name = name;
			chapters = all;
			chapter = all.get(0);
			this.firstSeen = firstSeen;
		}
	}

	private List<Row> orderedRows()
	{
		if (orderedRows.size() != attendees.size())
		{
			orderedRows = new ArrayList<>(attendees.values());
			orderedRows.sort(Comparator.comparing((Row row) -> row.chapter)
				.thenComparing(row -> row.name, String.CASE_INSENSITIVE_ORDER));
		}
		return orderedRows;
	}

	synchronized boolean active()
	{
		return running;
	}

	synchronized boolean paused()
	{
		return running && paused;
	}

	synchronized void pause()
	{
		if (!running || paused)
			throw new IllegalStateException("Attendance is not currently recording");
		paused = true;
	}

	synchronized void resume()
	{
		if (!running || !paused)
			throw new IllegalStateException("Attendance is not paused");
		paused = false;
	}

	synchronized boolean hasReport()
	{
		return !eventId.isEmpty();
	}

	synchronized void start(String eventId, String scope, String chapter, String title, String host,
							Map<String, List<String>> verifiedRoster, long now)
	{
		start(eventId, scope, chapter, title, host, verifiedRoster, now, 10);
	}

	synchronized void start(String eventId, String scope, String chapter, String title, String host,
		Map<String, List<String>> verifiedRoster, long now, int minimum)
	{
		if (minimum < 0 || minimum > 120)
			throw new IllegalArgumentException("Attendance minimum must be 0–120 minutes");
		if (running)
			throw new IllegalStateException("An attendance session is already running");
		String account = normalize(host);
		if (account.isEmpty() || verifiedRoster == null || !verifiedRoster.containsKey(account) ||
			!("manual".equals(scope) || "empire".equals(scope) || "chapter".equals(scope)) ||
			eventId == null ||
			!attendanceId(eventId) ||
			title == null || title.trim().isEmpty() || title.length() > 100 ||
			(chapter == null || chapter.length() > 48) || now <= 0)
		{
			throw new IllegalArgumentException(
				"A verified attendance host and valid event are required");
		}
		Map<String, List<String>> verified = new LinkedHashMap<>();
		for (Map.Entry<String, List<String>> member : verifiedRoster.entrySet())
		{
			String name = normalize(member.getKey());
			List<String> all = member.getValue();
			if (!normalizedRsn(name) || all == null || all.isEmpty())
				continue;
			// Freeze the chapter order once; attendee rows can share these private snapshots.
			if (all.size() == 1)
			{
				String only = all.get(0);
				if (!"".equals(only))
					verified.put(name, Collections.singletonList(only));
				continue;
			}
			Set<String> chapters = new LinkedHashSet<>(all);
			chapters.remove("");
			if (!chapters.isEmpty())
				verified.put(name, unmodifiableList(new ArrayList<>(chapters)));
		}
		if (verified.size() > MAX_ROSTER_MEMBERS || !verified.containsKey(account))
			throw new IllegalArgumentException("Complete verified WOM roster unavailable");
		this.eventId = eventId;
		this.reportId = UUID.randomUUID().toString();
		this.scope = scope;
		this.chapter = chapter;
		this.title = title.trim();
		this.host = account;
		this.startedAt = now;
		this.minimumMinutes = minimum;
		this.endedAt = 0;
		this.observedTicks = 0;
		this.attendees.clear();
		this.orderedRows = emptyList();
		this.membership = verified;
		this.running = true;
		this.paused = false;
	}

	/** Called once per actual logged-in RuneLite GameTick, with visible nearby players. */
	synchronized void observe(Set<String> nearbyNames, long now)
	{
		if (!running || paused || nearbyNames == null || observedTicks >= MAX_TICKS)
			return;
		observedTicks++;
		long bucket = Math.round((double)now / GAME_TICK_MILLIS);
		for (String raw : nearbyNames)
		{
			String name = normalize(raw);
			Row row = attendees.get(name);
			if (row == null)
			{
				List<String> chapters = membership.get(name);
				if (chapters == null || attendees.size() >= MAX_ATTENDEES)
					continue;
				row = new Row(name, chapters, now);
				attendees.put(name, row);
			}
			// One normalized member can only count each wall-clock bucket once.
			// Consecutive buckets share a span; overlapping observers can merge them.
			long[] last = row.spans.isEmpty() ? null : row.spans.get(row.spans.size() - 1);
			if (last != null && bucket <= last[1])
				continue;
			if (last != null && bucket == last[1] + 1)
				last[1] = bucket;
			else
				row.spans.add(new long[] {bucket, bucket});
			row.ticks++;
			row.lastSeen = now;
		}
	}

	synchronized Report updateMinimum(int minimum)
	{
		if (minimum < 0 || minimum > 120)
			throw new IllegalArgumentException("Attendance minimum must be 0–120 minutes");
		if (!running) return null;
		minimumMinutes = minimum;
		return new Report(this);
	}

	synchronized Report finish(long now)
	{
		if (!running)
			throw new IllegalStateException("No attendance session is running");
		endedAt = Math.max(now, startedAt);
		running = false;
		paused = false;
		membership = emptyMap();
		return new Report(this);
	}

	synchronized Report report()
	{
		return hasReport() ? new Report(this) : null;
	}

	synchronized void clear()
	{
		if (running)
			throw new IllegalStateException("Stop attendance before discarding the report");
		eventId = "";
		reportId = "";
		paused = false;
		attendees.clear();
		orderedRows = emptyList();
		membership = emptyMap();
	}
}
