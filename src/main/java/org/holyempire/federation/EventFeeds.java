/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Color;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.swing.ImageIcon;
import javax.swing.SwingUtilities;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.Notification;
import net.runelite.client.util.Text;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.holyempire.federation.ChapterEventsClient.MemberSession;
import org.holyempire.federation.EmpireCommunicationsClient.Notice;

import static com.google.common.base.Strings.isNullOrEmpty;
import static com.google.common.base.Strings.nullToEmpty;
import static java.util.Collections.emptyList;
import static org.holyempire.federation.JsonFields.requiredString;
import static org.holyempire.federation.ValidationChecks.rejectIf;

// Related package-private implementations share this compilation unit.
// Each type retains its original class name and class-file identity.

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Private, chapter-scoped event API. Never mixes officer and member tokens. */
final class ChapterEventsClient
{
	static final String BASE = BanUploadClient.OFFICIAL_ENDPOINT;
	private static final int MAX_RESPONSE = 128_000;

	private ChapterEventsClient()
	{
	}

	/** Chapter-event requests always use the fixed production origin. */
	static String origin()
	{
		return BASE;
	}

	static String connectUrl()
	{
		return origin() + "/v1/chapter-events/connect";
	}

	static boolean acceptedChapterOrigin(String url)
	{
		return BanUploadClient.acceptedEndpoint(url);
	}

	static final class MemberSession
	{
		final String token;
		final String chapter;
		final long expiresAt;
		final boolean discordAdmin;
		final boolean empireOwner;
		final String discordRole;

		MemberSession(String token, String chapter, long expiresAt)
		{
			this(token, chapter, expiresAt, false, false, "");
		}

		MemberSession(String token, String chapter, long expiresAt, boolean discordAdmin,
					  boolean empireOwner, String discordRole)
		{
			this.discordRole = discordRole;
			this.token = token;
			this.chapter = chapter;
			this.expiresAt = expiresAt;
			this.discordAdmin = discordAdmin;
			this.empireOwner = empireOwner;
		}

		boolean valid(String chapter)
		{
			return token != null && token.length() >= 32 && this.chapter.equals(chapter) &&
				Instant.now().getEpochSecond() + 30 < expiresAt;
		}
	}

	private static JsonObject post(String path, JsonObject data, String bearer, String base,
								   OkHttpClient http) throws IOException
	{
		rejectIf(!acceptedChapterOrigin(base), "Trusted chapter events HTTPS origin required");
		rejectIf(!path.matches("(redeem|read|roster-read|rsvp|empire-interest)"), "Unknown chapter event action");
		rejectIf(("read".equals(path) || "rsvp".equals(path) || "empire-interest".equals(path)) &&
			(bearer == null || bearer.length() < 24 || bearer.length() > 256), "Verified chapter credential required");
		byte[] bytes = data.toString().getBytes(StandardCharsets.UTF_8);
		rejectIf(bytes.length > 4096, "Chapter event request exceeds limit");
		// Personal Empire interest can require several cold Discord subscriber-list reads.
		OkHttpClient bounded = BoundedHttp.client(http, 5, "read".equals(path) && data.has("event_ids") ? 30 : 8);
		Request.Builder req = new Request.Builder()
								  .url(base.replaceAll("/+$", "") + "/v1/chapter-events/" + path)
								  .header("Accept", "application/json")
								  .post(BoundedHttp.utf8JsonBody(bytes));
		if ("read".equals(path) || "rsvp".equals(path) || "empire-interest".equals(path))
			req.header("Authorization", "Bearer " + bearer);
		try (Response response = bounded.newCall(req.build()).execute())
		{
			BoundedHttp.requireOk(response, "Chapter events server returned HTTP ", "");
			byte[] raw = BoundedHttp.read(response.body(), MAX_RESPONSE,
				"Chapter events response too large", "Chapter events response too large");
			try
			{
				return JsonFields.parseObject(raw);
			}
			catch (RuntimeException ex)
			{
				throw new IOException("Invalid chapter events response", ex);
			}
		}
	}

	static final class OAuthAttempt
	{
		final String id;
		final String claim;
		final String browserUrl;
		final long expiresAt;

		OAuthAttempt(String id, String claim, String browserUrl, long expiresAt)
		{
			this.id = id;
			this.claim = claim;
			this.browserUrl = browserUrl;
			this.expiresAt = expiresAt;
		}
	}

	static final class OAuthResult
	{
		final String status;
		final MemberSession member;
		final String remembered;
		final long rememberUntil;

		OAuthResult(String status, MemberSession member)
		{
			this(status, member, "", 0);
		}

		OAuthResult(String status, MemberSession member, String remembered, long until)
		{
			this.status = status;
			this.member = member;
			this.remembered = remembered;
			this.rememberUntil = until;
		}
	}

	private static JsonObject connectPost(String operation, JsonObject data, OkHttpClient http)
		throws IOException
	{
		rejectIf(!operation.matches("(start|claim|resume)") || !acceptedChapterOrigin(origin()), "Trusted Holy Empire Discord origin required");
		byte[] bytes = data.toString().getBytes(StandardCharsets.UTF_8);
		rejectIf(bytes.length > 500, "Invalid Discord verification request");
		OkHttpClient bounded = BoundedHttp.client(http, 5, 8);
		Request request = new Request.Builder()
							  .url(origin() + "/v1/discord-connect/" + operation)
							  .header("Accept", "application/json")
							  .post(BoundedHttp.utf8JsonBody(bytes))
							  .build();
		try (Response response = bounded.newCall(request).execute())
		{
			BoundedHttp.requireOk(response, "One-click Discord verification unavailable (HTTP ", "). Reconnect in Discord if your role changed.");
			byte[] raw = BoundedHttp.read(response.body(), 4096,
				"Invalid Discord verification response", "Discord verification response too large");
			try
			{
				return JsonFields.parseObject(raw);
			}
			catch (RuntimeException ex)
			{
				throw new IOException("Invalid Discord verification reply", ex);
			}
		}
	}

	/**
	 * Production Discord-connect/start accepts an UNTRUSTED RSN hint for
	 * an officer's review. Discord roles alone establish access; an RSN hint
	 * must never be treated as evidence of character ownership.
	 */
	static JsonObject discordConnectStartRequest(String nativeChapter, String rsn,
		boolean nativeCcDetected) throws IOException
	{
		rejectIf(!isNullOrEmpty(rsn) &&
			BanRegistry.validName(rsn) == null, "Invalid RuneScape account for Discord onboarding");
		var request = new JsonObject();
		// Server treats this as a client hint; the authenticated Discord identity
		// and the WOM snapshot still control permanent membership.
		String detected = InGameClanVerifier.recognizedChapter(nativeChapter);
		if (nativeCcDetected && !isNullOrEmpty(detected))
			request.addProperty("chapter", detected);
		if (!isNullOrEmpty(rsn))
		{
			// Review hint only: an applicant could claim any RSN.
			request.addProperty("rsn", rsn);
		}
		return request;
	}

	/** RSN and clan-channel status are untrusted; do not submit as server identity. */
	static OAuthAttempt beginOAuth(String nativeChapter, String rsn,
		boolean nativeCcDetected, OkHttpClient http) throws IOException
	{
		JsonObject result = connectPost("start",
				discordConnectStartRequest(nativeChapter, rsn, nativeCcDetected), http);
		try
		{
			String id = requiredString(result, "id");
			String claim = requiredString(result, "claim");
			String link = requiredString(result, "url");
			long expires = result.get("expires_at").getAsLong();
			URI url = URI.create(link);
			rejectIf(!id.matches("[0-9a-f]{32}") || !claim.matches("[A-Za-z0-9_-]{32,128}") ||
				!"https".equals(url.getScheme()) || !"discord.com".equals(url.getHost()) ||
				!"/oauth2/authorize".equals(url.getPath()) || url.getRawQuery() == null ||
				url.getRawQuery().length() > 2048 || url.getFragment() != null ||
				url.getUserInfo() != null || url.getPort() != -1 ||
				expires <= Instant.now().getEpochSecond() ||
				expires > Instant.now().getEpochSecond() + 3L * 86400L + 60L, "Invalid Discord verification start response");
			return new OAuthAttempt(id, claim, link, expires);
		}
		catch (RuntimeException ex)
		{
			throw new IOException("Invalid Discord verification start response", ex);
		}
	}

	static OAuthResult pollOAuth(OAuthAttempt attempt, String nativeChapter, OkHttpClient http)
		throws IOException
	{
		rejectIf(attempt == null || nativeChapter == null ||
			Instant.now().getEpochSecond() > attempt.expiresAt, "Discord verification timed out");
		var body = new JsonObject();
		body.addProperty("id", attempt.id);
		body.addProperty("claim", attempt.claim);
		JsonObject result = connectPost("claim", body, http);
		try
		{
			String status = requiredString(result, "status");
			if ("pending".equals(status) || "expired".equals(status) || "denied".equals(status) ||
				"screening".equals(status) || "awaiting-ownership".equals(status) ||
				"awaiting-approval".equals(status) || "join-instructions".equals(status) ||
				"onboarding".equals(status) || "cancelled".equals(status))
				return new OAuthResult(status, null);
			rejectIf(!"verified".equals(status), "Unknown Discord verification status");
			return verifiedOAuthResult(result, nativeChapter);
		}
		catch (IOException ex)
		{
			throw ex;
		}
		catch (RuntimeException ex)
		{
			throw new IOException("Invalid Discord verification session", ex);
		}
	}

	private static OAuthResult verifiedOAuthResult(JsonObject result, String nativeChapter)
		throws IOException
	{
		try
		{
			JsonObject info = result.getAsJsonObject("session");
			String chapter = requiredString(info, "chapter");
			String token = requiredString(info, "token");
			long expires = info.get("expires_at").getAsLong();
			boolean isAdmin = JsonFields.flag(info, "admin");
			boolean isOwner = JsonFields.flag(info, "owner");
			// The authenticated production role map can gain chapters before
			// RuneLite's local default chapter list is refreshed.
			rejectIf(!chapter.matches("[A-Za-z0-9][A-Za-z0-9 -]{0,79}") ||
				(!nativeChapter.isEmpty() && !nativeChapter.equals(chapter)) ||
				!token.matches("[A-Za-z0-9_-]{32,128}") ||
				expires <= Instant.now().getEpochSecond() ||
				expires > Instant.now().getEpochSecond() + 3700, "Discord role does not match your chapter");
			String remembered =
				JsonFields.optionalString(info, "remember_token", "");
			long rememberUntil =
				JsonFields.optionalLong(info, "remember_expires_at", 0);
			rejectIf(!remembered.isEmpty() &&
				(!remembered.matches("[A-Za-z0-9_-]{32,128}") ||
				 rememberUntil <= Instant.now().getEpochSecond() ||
				 rememberUntil > Instant.now().getEpochSecond() + 181L * 86400), "Invalid remembered Discord credential");
			String role = JsonFields.optionalString(info, "role", "");
			rejectIf(role.length() > 64 || role.contains("<") || role.contains(">") ||
				role.contains("\n") || role.contains("\r"), "Invalid Discord role label");
			return new OAuthResult(
				"verified", new MemberSession(token, chapter, expires, isAdmin, isOwner, role),
				remembered, rememberUntil);
		}
		catch (IOException ex)
		{
			throw ex;
		}
		catch (RuntimeException ex)
		{
			throw new IOException("Invalid Discord verification session", ex);
		}
	}

	static OAuthResult resume(String remembered, String nativeChapter, OkHttpClient http)
		throws IOException
	{
		if (remembered == null || !remembered.matches("[A-Za-z0-9_-]{32,128}") ||
			nativeChapter == null)
			throw new IOException("Invalid remembered Discord session");
		var input = new JsonObject();
		input.addProperty("remember_token", remembered);
		JsonObject result = connectPost("resume", input, http);
		rejectIf(!result.has("status") || !"verified".equals(requiredString(result, "status")), "Discord session cannot be restored");
		// The server validates the exact originally approved Discord chapter
		// against live Discord roles on every resume. A RuneScape character may
		// legitimately be in another chapter on the same multi-chapter account.
		// Do not reject a rotated remember token merely because the native CC
		// differs from the chapter that was previously authorized.
		return verifiedRememberedResult(result);
	}

	static OAuthResult verifiedRememberedResult(JsonObject result) throws IOException
	{
		return verifiedOAuthResult(result, "");
	}

	static MemberSession redeem(String code, String nativeChapter, OkHttpClient http)
		throws IOException
	{
		var data = new JsonObject();
		data.addProperty("code", code);
		data.addProperty("chapter", nativeChapter);
		JsonObject result = post("redeem", data, null, origin(), http);
		try
		{
			String chapter = requiredString(result, "chapter");
			String token = requiredString(result, "token");
			long expires = result.get("expires_at").getAsLong();
			rejectIf(!nativeChapter.equals(chapter) || token.length() < 32 || token.length() > 256 ||
				expires <= Instant.now().getEpochSecond() ||
				expires > Instant.now().getEpochSecond() + 3700, "Chapter event session was not scoped correctly");
			return new MemberSession(token, chapter, expires);
		}
		catch (RuntimeException ex)
		{
			throw new IOException("Invalid chapter event session", ex);
		}
	}

	static List<DiscordEventsClient.Event> read(String chapter, MemberSession member,
												OkHttpClient http) throws IOException
	{
		rejectIf(member == null || !member.valid(chapter), "Connect Discord for verified chapter events first");
		return parseChapter(post("read", new JsonObject(), member.token, origin(), http), chapter);
	}

	/** Query only the requesting Discord-verified member's Empire event interest. */
	static Set<String> empireInterest(List<DiscordEventsClient.Event> events,
		MemberSession member, OkHttpClient http) throws IOException
	{
		if (member == null || !member.valid(member.chapter))
			return Collections.emptySet();
		var ids = new JsonArray();
		Set<String> requested = new HashSet<>();
		for (DiscordEventsClient.Event event : events)
		{
			if ("empire".equals(event.scope) && event.id.matches("[0-9]{15,22}") &&
				requested.size() < 24 && requested.add(event.id))
				ids.add(event.id);
		}
		if (ids.size() == 0) return Collections.emptySet();
		var form = new JsonObject();
		form.add("event_ids", ids);
		JsonObject doc = post("read", form, member.token, origin(), http);
		try
		{
			JsonArray returned = doc.getAsJsonArray("interested_event_ids");
			rejectIf(returned == null || returned.size() > ids.size(), "Invalid Empire event interest response");
			Set<String> matches = new HashSet<>();
			for (JsonElement row : returned)
			{
				String id = row.getAsString();
				rejectIf(!requested.contains(id) || !matches.add(id), "Unexpected Empire event interest result");
			}
			return Collections.unmodifiableSet(matches);
		}
		catch (RuntimeException error)
		{
			throw new IOException("Invalid Empire event interest response", error);
		}
	}

	static void rsvp(String eventId, String response, String chapter, MemberSession member,
					 OkHttpClient http) throws IOException
	{
		rejectIf(member == null || !member.valid(chapter) || eventId == null ||
			!eventId.matches("[0-9a-f]{32}") || response == null ||
			!response.matches("(going|maybe|declined|clear)"), "Verified Discord chapter connection required to RSVP");
		var form = new JsonObject();
		form.addProperty("event_id", eventId);
		form.addProperty("response", response);
		JsonObject result = post("rsvp", form, member.token, origin(), http);
		try
		{
			rejectIf(!eventId.equals(requiredString(result, "event_id")) ||
				result.getAsJsonObject("rsvp") == null, "RSVP confirmation mismatch");
		}
		catch (RuntimeException error)
		{
			throw new IOException("Invalid RSVP response", error);
		}
	}

	/**
	 * Already-rostered players read Empire/chapter events with no additional
	 * Discord code. This is a non-confidential, username-scoped convenience
	 * feed: an RSN alone is not proof of account ownership.
	 */

	static List<DiscordEventsClient.Event> readRoster(String account, OkHttpClient http)
		throws IOException
	{
		String rsn = WomDirectoryClient.normalize(account);
		rejectIf(rsn.isEmpty() || rsn.length() > 12, "An eligible RuneScape account is required");
		var request = new JsonObject();
		request.addProperty("rsn", rsn);
		JsonObject doc = post("roster-read", request, null, origin(), http);
		try
		{
			rejectIf(doc.get("schema_version").getAsInt() != 1 ||
				!"holy-empire-roster-events".equals(requiredString(doc, "kind")), "Unexpected roster event document");
			JsonArray chapters = doc.getAsJsonArray("chapters");
			JsonArray events = doc.getAsJsonArray("events");
			rejectIf(chapters == null || chapters.size() < 1 || chapters.size() > 25 || events == null ||
				events.size() > 80, "Roster event response too large");
			Set<String> permitted = new HashSet<>();
			for (JsonElement value : chapters)
			{
				String chapter = value.getAsString();
				rejectIf(chapter.isEmpty() || chapter.length() > 32 || !permitted.add(chapter), "Invalid roster chapter set");
			}
			Map<String, JsonArray> separated = new LinkedHashMap<>();
			for (JsonElement element : events)
			{
				JsonObject entry = element.getAsJsonObject();
				String chapter = requiredString(entry, "chapter");
				rejectIf(!permitted.contains(chapter), "Event not authorized for a synced chapter");
				separated.computeIfAbsent(chapter, ignored -> new JsonArray()).add(entry);
			}
			List<DiscordEventsClient.Event> combined = new ArrayList<>();
			for (Map.Entry<String, JsonArray> group : separated.entrySet())
			{
				var nativeDoc = new JsonObject();
				nativeDoc.addProperty("schema_version", 1);
				nativeDoc.addProperty("kind", "holy-empire-chapter-events");
				nativeDoc.addProperty("chapter", group.getKey());
				nativeDoc.add("events", group.getValue());
				combined.addAll(parseChapter(nativeDoc, group.getKey()));
			}
			combined.sort(Comparator.comparing((DiscordEventsClient.Event e) -> e.start)
							  .thenComparing(e -> e.id));
			return Collections.unmodifiableList(combined);
		}
		catch (IOException error)
		{
			throw error;
		}
		catch (RuntimeException error)
		{
			throw new IOException("Invalid synced-roster event response", error);
		}
	}

	static List<DiscordEventsClient.Event> parseChapter(JsonObject doc, String chapter)
		throws IOException
	{
		try
		{
			rejectIf(doc.get("schema_version").getAsInt() != 1 ||
				!"holy-empire-chapter-events".equals(requiredString(doc, "kind")) ||
				!chapter.equals(requiredString(doc, "chapter")), "Chapter events response does not match your chapter");
			JsonArray entries = doc.getAsJsonArray("events");
			rejectIf(entries == null || entries.size() > 80, "Chapter events list exceeds limit");
			List<DiscordEventsClient.Event> events = new ArrayList<>();
			Set<String> ids = new HashSet<>();
			for (JsonElement item : entries)
			{
				JsonObject event = item.getAsJsonObject();
				String id = requiredString(event, "id");
				String scope = requiredString(event, "scope");
				String source = requiredString(event, "chapter");
				String name = requiredString(event, "name");
				String description = requiredString(event, "description");
				String location = requiredString(event, "location");
				String status = requiredString(event, "status");
				Instant start = Instant.parse(requiredString(event, "start_time"));
				Instant end = Instant.parse(requiredString(event, "end_time"));
				rejectIf(!id.matches("[0-9a-f]{32}") || !ids.add(id) || !"chapter".equals(scope) ||
					!chapter.equals(source) || !("scheduled".equals(status)) || name.isEmpty() ||
					name.length() > 100 || description.length() > 1200 || location.length() > 120 ||
					!end.isAfter(start), "Invalid chapter event record");
				// Only a confirmed Discord bot message gets a clickable
				// chapter-post link. This URL cannot be supplied by a client.
				String discordPost = event.has("url") ? requiredString(event, "url") : "";
				String targetGuild = "736564064834289774";
				rejectIf(!discordPost.isEmpty() &&
					!discordPost.matches("https://discord[.]com/channels/" + targetGuild +
										 "/[0-9]{15,22}/[0-9]{15,22}"), "Invalid chapter announcement link");
				String imageUrl =
					event.has("image_url") ? requiredString(event, "image_url") : "";
				if (!imageUrl.isEmpty())
				{
					try
					{
						URI image = URI.create(imageUrl);
						String imagePath = image.getRawPath();
						rejectIf(!"https".equals(image.getScheme()) ||
							!"cdn.discordapp.com".equals(image.getHost()) ||
							image.getPort() != -1 || image.getUserInfo() != null ||
							image.getFragment() != null || imagePath == null ||
							!(imagePath.startsWith("/attachments/") ||
							  imagePath.startsWith("/ephemeral-attachments/")) ||
							imageUrl.length() > 2048, "Invalid Discord event image link");
					}
					catch (IllegalArgumentException error)
					{
						throw new IOException("Invalid event image", error);
					}
				}
				int going = 0, maybe = 0, declined = 0;
				String yours = "";
				if (event.has("rsvp") && event.get("rsvp").isJsonObject())
				{
					JsonObject rsvp = event.getAsJsonObject("rsvp");
					if (rsvp.has("going"))
						going = rsvp.get("going").getAsInt();
					if (rsvp.has("maybe"))
						maybe = rsvp.get("maybe").getAsInt();
					if (rsvp.has("declined"))
						declined = rsvp.get("declined").getAsInt();
					if (rsvp.has("yours"))
						yours = requiredString(rsvp, "yours");
				}
				rejectIf(going < 0 || maybe < 0 || declined < 0 || going > 100000 || maybe > 100000 ||
					declined > 100000 || !yours.matches("(going|maybe|declined|)"), "Invalid chapter RSVP data");
				events.add(new DiscordEventsClient.Event("chapter", chapter, id, name, description,
														 status, location, start, end, discordPost,
														 imageUrl, going, maybe, declined, yours));
			}
			return Collections.unmodifiableList(events);
		}
		catch (IOException error)
		{
			throw error;
		}
		catch (RuntimeException error)
		{
			throw new IOException("Invalid chapter event document", error);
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
 * Fetches an identity-free public snapshot from our roster host, NEVER from
 * Discord directly. Discord OAuth/bot credentials stay in the backend.
 * The request contains no RSN, account, membership or player state.
 */
final class DiscordEventsClient
{
	static final String URL = "https://roster.holyempireosrs.cc/v2/events.json";
	static final int MAX_BYTES = 262144;
	static final long MAX_AGE_SECONDS = 86400;

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Event
	{
		final String scope;
		final String chapter;
		final String id;
		final String name;
		final String description;
		final String status;
		final String location;
		final Instant start;
		final Instant end;
		final String url;
		final String imageUrl;
		final int rsvpGoing;
		final int rsvpMaybe;
		final int rsvpDeclined;
		final String myRsvp;
		final int interestedCount;

		Event(String scope, String chapter, String id, String name, String description,
			  String status, String location, Instant start, Instant end, String url,
			  String imageUrl, int going, int maybe, int declined, String yours)
		{
			this(scope, chapter, id, name, description, status, location, start, end, url, imageUrl,
				 going, maybe, declined, yours, "chapter".equals(scope) ? going + maybe : -1);
		}


		Event withPersonalRsvp(String yours)
		{
			return new Event(scope, chapter, id, name, description, status, location, start,
				end, url, imageUrl, rsvpGoing, rsvpMaybe, rsvpDeclined, yours, interestedCount);
		}
	}

	/** Apply only the authenticated user's interest to a private view. */
	static Snapshot withPersonalEmpireInterest(Snapshot snapshot, Set<String> interested)
	{
		List<Event> decorated = new ArrayList<>();
		for (Event e : snapshot.events)
		{
			if ("empire".equals(e.scope))
				decorated.add(e.withPersonalRsvp(interested.contains(e.id) ? "going" : ""));
			else decorated.add(e);
		}
		return new Snapshot(snapshot.generatedAt, decorated);
	}

	/**
	 * A transient authenticated lookup failure must not turn a confirmed
	 * Interested RSVP into "not interested". Carry only confirmed positive
	 * statuses for matching Empire event IDs, not a new RSVP or public count.
	 * A successful authenticated lookup always replaces this stale view.
	 */
	static Snapshot retainConfirmedEmpireInterest(Snapshot fresh, Snapshot previous)
	{
		if (previous == null)
			return fresh;
		Set<String> confirmed = new HashSet<>();
		for (Event event : previous.events)
		{
			if ("empire".equals(event.scope) && "going".equals(event.myRsvp))
				confirmed.add(event.id);
		}
		if (confirmed.isEmpty())
			return fresh;
		List<Event> decorated = new ArrayList<>();
		for (Event event : fresh.events)
		{
			if ("empire".equals(event.scope) && confirmed.contains(event.id))
				decorated.add(event.withPersonalRsvp("going"));
			else decorated.add(event);
		}
		return new Snapshot(fresh.generatedAt, decorated);
	}

	static final class Snapshot
	{
		final long generatedAt;
		final List<Event> events;

		Snapshot(long generatedAt, List<Event> events)
		{
			this.generatedAt = generatedAt;
			this.events = Collections.unmodifiableList(new ArrayList<>(events));
		}
	}

	private DiscordEventsClient()
	{
	}

	static Snapshot fetch(OkHttpClient http) throws IOException
	{
		OkHttpClient bounded = BoundedHttp.client(http, 5, 8);
		Request.Builder builder = new Request.Builder()
									  .url(URL)
									  .get()
									  .header("Accept", "application/json")
									  .header("User-Agent", "HolyEmpire-RuneLite-Events/1.0");
		Request request = builder.build();
		try (Response response = bounded.newCall(request).execute())
		{
			BoundedHttp.requireOk(response, "Events server returned HTTP ", "");
			String type = response.header("Content-Type", "");
			rejectIf(!type.toLowerCase(java.util.Locale.ROOT).startsWith("application/json"), "Events response was not JSON");
			byte[] payload = BoundedHttp.read(response.body(), MAX_BYTES,
				"Events feed exceeds limit", "Events feed exceeds limit");
			return parse(new String(payload, java.nio.charset.StandardCharsets.UTF_8),
						 Instant.now(), null);
		}
	}

	static Snapshot parse(String json, Instant now) throws IOException
	{
		return parse(json, now, null);
	}

	static Snapshot parse(String json, Instant now, String expectedGuild) throws IOException
	{
		rejectIf(json == null || json.length() > MAX_BYTES, "Events document too large");
		try
		{
			JsonObject doc = JsonFields.parseObject(json);
			rejectIf(doc.get("schema_version").getAsInt() != 1 ||
				!"holy-empire-discord-events".equals(requiredString(doc, "kind")), "Unsupported Discord events feed");
			String guild = requiredString(doc, "guild_id");
			rejectIf(!snowflake(guild) || (expectedGuild != null && !expectedGuild.equals(guild)), "Discord events from unexpected server");
			long generatedAt = doc.get("generated_at").getAsLong();
			rejectIf(generatedAt > now.getEpochSecond() + 300 ||
				generatedAt < now.getEpochSecond() - MAX_AGE_SECONDS, "Discord events feed is stale");
			JsonArray rawEvents = doc.getAsJsonArray("events");
			rejectIf(rawEvents == null || rawEvents.size() > 160, "Invalid Discord events count");
			List<Event> events = new ArrayList<>();
			Set<String> ids = new HashSet<>();
			for (JsonElement value : rawEvents)
			{
				JsonObject item = value.getAsJsonObject();
				String id = requiredString(item, "id");
				String name = text(item, "name", 100);
				String description = text(item, "description", 1200);
				String location = text(item, "location", 120);
				String status = requiredString(item, "status");
				String link = requiredString(item, "url");
				rejectIf(!snowflake(id) || !ids.add(id) || name.isEmpty() ||
					(!"scheduled".equals(status) && !"live".equals(status) &&
					 !"completed".equals(status)) ||
					!("https://discord.com/events/" + guild + "/" + id).equals(link), "Invalid Discord event record");
				Instant start = Instant.parse(requiredString(item, "start_time"));
				Instant end = item.get("end_time").isJsonNull()
								  ? null
								  : Instant.parse(requiredString(item, "end_time"));
				rejectIf(start.isAfter(now.plusSeconds(366L * 86400)) ||
					start.isBefore(now.minusSeconds(366L * 86400)) ||
					(end != null && end.isBefore(now.minusSeconds(366L * 86400))), "Invalid Discord event date");
				String cover = "";
				if (item.has("image_url"))
				{
					rejectIf(!item.get("image_url").isJsonPrimitive() ||
						!item.get("image_url").getAsJsonPrimitive().isString(), "Invalid Empire scheduled-event image");
					cover = requiredString(item, "image_url");
					rejectIf(!EventImageLoader.approvedPublicUrl(cover, id), "Unexpected Empire event cover image");
				}
				int interested = -1;
				if (item.has("interested"))
				{
					JsonElement count = item.get("interested");
					rejectIf(!count.isJsonPrimitive() || !count.getAsJsonPrimitive().isNumber(), "Invalid Empire event interested count");
					interested = count.getAsInt();
					rejectIf(interested < 0 || interested > 10000000, "Invalid Empire event interested count");
				}
				events.add(new Event("empire", "", id, name, description, status, location, start,
									 end, link, cover, 0, 0, 0, "", interested));
			}
			return new Snapshot(generatedAt, events);
		}
		catch (IOException error)
		{
			throw error;
		}
		catch (RuntimeException error)
		{
			throw new IOException("Invalid Discord events feed", error);
		}
	}

	private static boolean snowflake(String id)
	{
		return id != null && id.matches("[0-9]{5,22}");
	}

	private static String text(JsonObject obj, String key, int limit) throws IOException
	{
		String value = obj.get(key).getAsString();
		rejectIf(value.length() > limit, "Invalid Discord event text length");
		return value;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Public read-only Empire communications + Owner-only publication API. */
final class EmpireCommunicationsClient
{
	static final String KIND = "holy-empire-communications";
	private static final int MAX_BYTES = 64_000;
	private static final String URL_PATH = "/v1/empire-comms/feed";
	private static final String POST_PATH = "/v1/empire-comms/publish";
	private static final String MANAGE_PATH = "/v1/empire-comms/manage";

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Notice
	{
		final long id;
		final String kind;
		final String title;
		final String body;
		final long createdAt;
		final long expiresAt;
		final String discordUrl;
		final long updatedAt;
		final String scope;
		final String targetChapter;
		final String postedBy;
		final boolean canManage;


		String fullMessage()
		{
			String audience = "all_admins".equals(scope)		  ? "[All Admins] "
							  : "chapter_command".equals(scope) ? "[Chapter Command] "
																  : "";
			return audience + title + ": " + body;
		}
	}

	static final class Snapshot
	{
		final long generatedAt;
		final long sequence;
		final List<Notice> announcements;
		final List<Notice> broadcasts;
		final Notice emergency;
		final Set<String> capabilities;
		final String etag;


		Snapshot(long generatedAt, long sequence, List<Notice> announcements,
				 List<Notice> broadcasts, Notice emergency, Set<String> capabilities)
		{
			this.generatedAt = generatedAt;
			this.sequence = sequence;
			this.announcements = Collections.unmodifiableList(new ArrayList<>(announcements));
			this.broadcasts = Collections.unmodifiableList(new ArrayList<>(broadcasts));
			this.emergency = emergency;
			this.capabilities = Collections.unmodifiableSet(new HashSet<>(capabilities));
			this.etag = null;
		}

		Snapshot withEtag(String value)
		{
			return new Snapshot(this, value);
		}

		private Snapshot(Snapshot original, String value)
		{
			this.generatedAt = original.generatedAt;
			this.sequence = original.sequence;
			this.announcements = original.announcements;
			this.broadcasts = original.broadcasts;
			this.emergency = original.emergency;
			this.capabilities = original.capabilities;
			this.etag = value;
		}
	}

	private EmpireCommunicationsClient()
	{
	}

	private static String origin() throws IOException
	{
		String origin = ChapterEventsClient.origin();
		rejectIf(!ChapterEventsClient.acceptedChapterOrigin(origin), "Untrusted communications origin");
		return origin;
	}

	private static OkHttpClient bounded(OkHttpClient http)
	{
		return BoundedHttp.client(http, 5, 8);
	}

	static Snapshot fetch(OkHttpClient http, MemberSession member,
						  String chapter, Snapshot prior) throws IOException
	{
		Request.Builder builder =
			new Request.Builder().url(origin() + URL_PATH).header("Accept", "application/json");
		if (member != null && chapter != null && member.valid(chapter))
			builder.header("Authorization", "Bearer " + member.token);
		if (prior != null && prior.etag != null)
			builder.header("If-None-Match", prior.etag);
		try (Response response = bounded(http).newCall(builder.get().build()).execute())
		{
			String tag = response.header("ETag", "");
			if (response.code() == 304)
			{
				rejectIf(prior == null || prior.etag == null || !prior.etag.equals(tag), "Unsolicited communications not-modified response");
				return prior;
			}
			if (!tag.matches("\"[0-9a-f]{64}\""))
			{
				// Older deployments do not support conditional fetches.
				tag = null;
			}
			return parse(read(response), Instant.now()).withEtag(tag);
		}
	}

	static Notice publish(OkHttpClient http, MemberSession owner,
						  String chapter, String kind, String title, String message,
						  String discordUrl, String audience) throws IOException
	{
		rejectIf(!"empire".equals(audience) &&
			!("broadcast".equals(kind) &&
			  ("chapter_command".equals(audience) || "all_admins".equals(audience))), "Invalid broadcast audience");
		// Server is authoritative for publishing, including future policy
		// grants and revocations. A valid Discord bearer is still mandatory.
		rejectIf(owner == null || !owner.valid(chapter), "Verified Discord session required");
		rejectIf(!kind.matches("(broadcast|announcement|emergency)") || title == null ||
			title.trim().isEmpty() || title.length() > 72 || message == null ||
			message.trim().isEmpty() ||
			message.length() > ("emergency".equals(kind)	 ? 220
								: "broadcast".equals(kind) ? 220
															 : 350), "Invalid communication text");
		var payload = new JsonObject();
		payload.addProperty("kind", kind);
		payload.addProperty("title", title.trim());
		payload.addProperty("body", message.trim());
		if ("broadcast".equals(kind))
			payload.addProperty("scope", audience);
		if (discordUrl != null && !discordUrl.trim().isEmpty())
		{
			rejectIf(!"announcement".equals(kind) || !isDiscordPostUrl(discordUrl.trim()), "Only direct Discord message links are allowed");
			payload.addProperty("discord_url", discordUrl.trim());
		}
		byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
		rejectIf(bytes.length > 1400, "Communication too long");
		Request request =
			BoundedHttp.authorizedJsonPost(origin() + POST_PATH, owner.token,
				BoundedHttp.utf8JsonBody(bytes));
		try (Response response = bounded(http).newCall(request).execute())
		{
			JsonObject result = parseObject(read(response));
			return notice(result.getAsJsonObject("published"));
		}
	}

	static void emergencyAction(OkHttpClient http, MemberSession owner,
								String chapter, String action) throws IOException
	{
		rejectIf(owner == null || !owner.valid(chapter) ||
			!("end".equals(action) || "cancel".equals(action)), "Verified High Lord or Emperor role required");
		var payload = new JsonObject();
		payload.addProperty("action", action);
		Request request =
			BoundedHttp.authorizedJsonPost(origin() + "/v1/empire-comms/emergency", owner.token,
			BoundedHttp.utf8JsonBody(payload.toString().getBytes(StandardCharsets.UTF_8)));
		try (Response response = bounded(http).newCall(request).execute())
		{
			JsonObject result = parseObject(read(response));
			rejectIf(!result.has("result") || !result.get("result").isJsonObject(), "Invalid emergency response");
		}
	}

	static boolean isDiscordPostUrl(String url)
	{
		if (url == null || url.length() > 220)
			return false;
		try
		{
			URI value = URI.create(url);
			return "https".equals(value.getScheme()) && "discord.com".equals(value.getHost()) &&
				value.getPort() == -1 && value.getRawQuery() == null &&
				value.getRawFragment() == null && value.getUserInfo() == null &&
				value.getRawPath() != null &&
				value.getRawPath().matches("/channels/[0-9]{15,22}/[0-9]{15,22}/[0-9]{15,22}");
		}
		catch (RuntimeException error)
		{
			return false;
		}
	}

	static void manage(OkHttpClient http, MemberSession owner, String chapter,
					   String action, long id, String title, String body, String discordUrl)
		throws IOException
	{
		rejectIf(owner == null || !owner.valid(chapter) || id < 1 ||
			!("edit".equals(action) || "remove".equals(action)), "Verified Owner authorization required");
		var payload = new JsonObject();
		payload.addProperty("action", action);
		payload.addProperty("id", id);
		if ("edit".equals(action))
		{
			rejectIf(title == null || title.trim().isEmpty() || title.length() > 72 || body == null ||
				body.trim().isEmpty() || body.length() > 350 ||
				(discordUrl != null && !discordUrl.trim().isEmpty() &&
				 !isDiscordPostUrl(discordUrl.trim())), "Invalid announcement changes");
			payload.addProperty("title", title.trim());
			payload.addProperty("body", body.trim());
			payload.addProperty("discord_url", nullToEmpty(discordUrl).trim());
		}
		byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
		rejectIf(bytes.length > 1400, "Announcement changes too large");
		Request request =
			BoundedHttp.authorizedJsonPost(origin() + MANAGE_PATH, owner.token,
			BoundedHttp.utf8JsonBody(bytes));
		try (Response response = bounded(http).newCall(request).execute())
		{
			JsonObject result = parseObject(read(response));
			rejectIf(!result.has("result") || !result.get("result").isJsonObject(), "Invalid announcement management reply");
		}
	}

	private static byte[] read(Response response) throws IOException
	{
		if (response.code() != 200)
		{
			String reason = "Request rejected";
			ResponseBody failure = response.body();
			if (failure != null && failure.contentLength() <= 2048)
			{
				try
				{
					JsonObject doc = parseObject(failure.bytes());
					if (doc.has("error") && doc.get("error").isJsonPrimitive())
					{
						String detail = doc.get("error").getAsString();
						if (detail.length() <= 180 && detail.matches("[A-Za-z0-9 ,.;:!?'()/-]+"))
							reason = detail;
					}
				}
				catch (Exception ignored)
				{
				}
			}
			throw new IOException("HTTP " + response.code() + ": " + reason);
		}
		rejectIf(!response.header("Content-Type", "")
				 .toLowerCase(Locale.ROOT)
				 .startsWith("application/json"), "Invalid communications content type");
		byte[] result = BoundedHttp.read(response.body(), MAX_BYTES,
			"Communications payload too large", "Communications payload too large");
		return result;
	}

	private static JsonObject parseObject(byte[] bytes) throws IOException
	{
		try
		{
			return JsonFields.parseObject(bytes);
		}
		catch (RuntimeException error)
		{
			throw new IOException("Invalid Empire communications JSON", error);
		}
	}

	static Snapshot parse(byte[] bytes, Instant now) throws IOException
	{
		JsonObject doc = parseObject(bytes);
		try
		{
			rejectIf(doc.get("schema_version").getAsInt() != 1 ||
				!KIND.equals(doc.get("kind").getAsString()), "Unsupported Empire communications feed");
			long generated = doc.get("generated_at").getAsLong();
			long sequence = doc.get("sequence").getAsLong();
			rejectIf(sequence < 0 || sequence > Long.MAX_VALUE - 100 ||
				generated > now.getEpochSecond() + 300 || generated < now.getEpochSecond() - 300, "Empire communications are stale");
			List<Notice> announcements =
				list(doc.getAsJsonArray("announcements"), "announcement", 60);
			List<Notice> broadcasts = list(doc.getAsJsonArray("broadcasts"), "broadcast", 30);
			Notice emergency =
				doc.get("emergency").isJsonNull() ? null : notice(doc.getAsJsonObject("emergency"));
			if (emergency != null && (!"emergency".equals(emergency.kind) ||
									  emergency.expiresAt <= now.getEpochSecond()))
			{
				emergency = null;
			}
			Set<String> capabilities = new HashSet<>();
			if (doc.has("capabilities"))
			{
				rejectIf(!doc.get("capabilities").isJsonArray(), "Invalid admin capabilities");
				JsonArray entries = doc.getAsJsonArray("capabilities");
				rejectIf(entries.size() > 32, "Too many admin capabilities");
				for (JsonElement element : entries)
				{
					rejectIf(!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString(), "Invalid admin capability");
					String capability = element.getAsString();
					if (capability.length() > 45 || !capability.matches("[a-z]+(\\.[a-z]+){1,2}") ||
						!capabilities.add(capability))
						throw new IOException("Invalid or repeated admin capability");
				}
			}
			return new Snapshot(generated, sequence, announcements, broadcasts, emergency,
								capabilities);
		}
		catch (IOException error)
		{
			throw error;
		}
		catch (RuntimeException error)
		{
			throw new IOException("Invalid Empire communications feed", error);
		}
	}

	private static List<Notice> list(JsonArray values, String type, int max) throws IOException
	{
		rejectIf(values == null || values.size() > max, "Invalid communications list");
		List<Notice> out = new ArrayList<>();
		Set<Long> ids = new HashSet<>();
		for (JsonElement element : values)
		{
			Notice n = notice(element.getAsJsonObject());
			rejectIf(!ids.add(n.id) || !(n.kind.equals(type) ||
									("broadcast".equals(type) && "emergency".equals(n.kind))), "Invalid communications entry");
			out.add(n);
		}
		return out;
	}

	private static Notice notice(JsonObject doc) throws IOException
	{
		try
		{
			long id = doc.get("id").getAsLong();
			String kind = doc.get("kind").getAsString();
			String title = doc.get("title").getAsString();
			String body = doc.get("body").getAsString();
			long created = doc.get("created_at").getAsLong();
			long expires =
				doc.get("expires_at").isJsonNull() ? 0 : doc.get("expires_at").getAsLong();
			rejectIf(id < 1 || !kind.matches("(broadcast|announcement|emergency)") ||
				!valid(title, 72) || !valid(body, 350) || created < 0 ||
				("emergency".equals(kind) && expires < created), "Invalid communications record");
			String audience = JsonFields.optionalString(doc, "scope", "empire");
			String target = JsonFields.optionalString(doc, "target_chapter", "");
			rejectIf(!audience.matches("empire|chapter_command|all_admins") || target.length() > 80 ||
				target.contains("<") || target.contains(">"), "Invalid broadcast audience");
			String link = JsonFields.optionalString(doc, "discord_url", "");
			long modified = doc.has("updated_at") && !doc.get("updated_at").isJsonNull()
								? doc.get("updated_at").getAsLong()
								: created;
			rejectIf(!link.isEmpty() && (!"announcement".equals(kind) || !isDiscordPostUrl(link)), "Invalid Discord post URL");
			rejectIf(modified < created, "Invalid update timestamp");
			String postedBy = JsonFields.optionalString(doc, "posted_by", "Discord Member");
			rejectIf(postedBy.isEmpty() || postedBy.length() > 64 ||
				postedBy.chars().anyMatch(c -> c < 32 || c == 127), "Invalid Discord poster name");
			boolean canManage = doc.has("can_manage") && !doc.get("can_manage").isJsonNull() &&
								doc.get("can_manage").getAsBoolean();
			return new Notice(id, kind, title, body, created, expires, link, modified, audience,
							  target, postedBy, canManage);
		}
		catch (IOException error)
		{
			throw error;
		}
		catch (RuntimeException error)
		{
			throw new IOException("Malformed communications record", error);
		}
	}

	private static boolean valid(String text, int max)
	{
		if (text == null || text.trim().isEmpty() || text.length() > max)
			return false;
		for (int i = 0; i < text.length(); i++)
		{
			char c = text.charAt(i);
			if (c < 32 && c != '\n' && c != '\r' && c != '\t' || c == 127)
				return false;
		}
		return true;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Deliver at most once per client session, never replay stale broadcasts. */
final class EmpireCommunicationsInbox
{
	private long highestReceivedId;
	private long emergencyShownAtLogin = -1;
	private boolean emergencyReplayPending;

	synchronized void onLogin()
	{
		// Replays only the currently active emergency, not historical broadcasts.
		emergencyReplayPending = true;
		emergencyShownAtLogin = -1;
	}

	synchronized List<Notice>
	newMessages(EmpireCommunicationsClient.Snapshot feed, Instant now)
	{
		if (feed == null || now == null)
			return Collections.emptyList();
		List<Notice> result = new ArrayList<>();
		long highest = highestReceivedId;
		List<Notice> ordered = new ArrayList<>(feed.broadcasts);
		ordered.sort(Comparator.comparingLong(n -> n.id));
		for (Notice note : ordered)
		{
			highest = Math.max(highest, note.id);
			if (note.id <= highestReceivedId || note.createdAt < now.getEpochSecond() - 150 ||
				note.createdAt > now.getEpochSecond() + 120)
				continue;
			result.add(note);
		}
		highestReceivedId = highest;
		Notice emergency = feed.emergency;
		if (emergencyReplayPending && emergency != null &&
			emergency.expiresAt > now.getEpochSecond() && emergency.id != emergencyShownAtLogin &&
			result.stream().noneMatch(n -> n.id == emergency.id))
		{
			result.add(emergency);
			emergencyShownAtLogin = emergency.id;
		}
		else if (emergencyReplayPending && emergency != null &&
				 result.stream().anyMatch(n -> n.id == emergency.id))
		{
			emergencyShownAtLogin = emergency.id;
		}
		emergencyReplayPending = false;
		return result;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Owner-approved text rendered only as a local game chatbox notification. */
final class EmpireCommunicationsChatMessages
{
	static final Color DEFAULT_BROADCAST = new Color(80, 170, 255);
	static final Color DEFAULT_EMERGENCY = new Color(216, 48, 48);

	private EmpireCommunicationsChatMessages()
	{
	}

	static Color colorFor(EmpireCommunicationsClient.Notice notice, Color broadcast,
						  Color emergency)
	{
		boolean urgent = "emergency".equals(notice.kind);
		Color selected = urgent ? emergency : broadcast;
		return selected != null ? selected : urgent ? DEFAULT_EMERGENCY : DEFAULT_BROADCAST;
	}

	static QueuedMessage build(EmpireCommunicationsClient.Notice notice, Color broadcast,
							   Color emergency)
	{
		String message =
			("emergency".equals(notice.kind) ? "[HOLY EMPIRE EMERGENCY] " : "[HOLY EMPIRE] ") +
			notice.fullMessage();
		return EmpireChatText.coloredGameMessage(
			message, colorFor(notice, broadcast, emergency));
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Default chat-only event notifications, independent of focus or tray settings. */
final class EmpireEventChatMessages
{
	private static final Color REMINDER_GREEN = new Color(0x007a30);
	private static final Color START_GREEN = new Color(0x00cc00);

	private EmpireEventChatMessages()
	{
	}

	static QueuedMessage build(EmpireEventReminders.Alert alert)
	{
		return EmpireChatText.coloredGameMessage(
			alert.text, alert.starting ? START_GREEN : REMINDER_GREEN);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Exactly one initial calendar fetch for each roster-confirmed RuneScape
 * session. The game tick and the periodic WOM sync may both observe the
 * same character, but only a new session generation starts another fetch.
 */
final class EmpireEventLoginRefreshGate
{
	private String account = "";
	private long generation = Long.MIN_VALUE;
	private int interestFailures;

	synchronized boolean claim(String currentAccount, long currentGeneration, boolean eligible)
	{
		if (!eligible || isNullOrEmpty(currentAccount))
			return false;
		if (currentGeneration == generation && currentAccount.equals(account))
			return false;
		account = currentAccount;
		generation = currentGeneration;
		interestFailures = 0;
		return true;
	}

	/** Returns a bounded retry delay in seconds, or -1 after three failures. */
	synchronized int interestFailed(String currentAccount, long currentGeneration)
	{
		if (!sameSession(currentAccount, currentGeneration) || interestFailures >= 3)
			return -1;
		interestFailures++;
		return interestFailures == 1 ? 15 : interestFailures == 2 ? 30 : 60;
	}

	synchronized boolean retryPending(String currentAccount, long currentGeneration,
									  int failedAttempt)
	{
		return sameSession(currentAccount, currentGeneration) &&
			interestFailures == failedAttempt && failedAttempt > 0;
	}

	synchronized int failureCount(String currentAccount, long currentGeneration)
	{
		return sameSession(currentAccount, currentGeneration) ? interestFailures : 0;
	}

	synchronized void interestSucceeded(String currentAccount, long currentGeneration)
	{
		if (sameSession(currentAccount, currentGeneration))
			interestFailures = 0;
	}

	private boolean sameSession(String currentAccount, long currentGeneration)
	{
		return generation == currentGeneration && account.equals(currentAccount);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Scoped, timezone-independent reminder engine. Calendar reads happen on
 * the existing background worker; only events authorized for the active
 * roster account are stored. A reminder is delivered once per event, start
 * time and lead time even if both sources are refreshed repeatedly.
 */
final class EmpireEventReminders
{
	static final long DELIVERY_GRACE_SECONDS = 6L * 60;
	static final int MAX_MINUTES = 7 * 24 * 60;

	static final class Slot
	{
		final int minutes;
		final Notification notification;

		Slot(int minutes, Notification notification)
		{
			this.minutes = minutes;
			this.notification = notification;
		}
	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Alert
	{
		final String text;
		final Notification notification;
		final boolean starting;


	}

	private String activeAccount = "";
	private List<DiscordEventsClient.Event> publicEvents = emptyList();
	private List<DiscordEventsClient.Event> chapterEvents = emptyList();
	// Keys only; do not retain event titles or roster records after logout.
	private final Map<String, Instant> sent = new HashMap<>();

	synchronized void publish(String account, boolean publicFeed,
							  List<DiscordEventsClient.Event> events)
	{
		if (isNullOrEmpty(account) || events == null)
			return;
		if (!account.equals(activeAccount))
		{
			clearFeeds();
			activeAccount = account;
		}
		List<DiscordEventsClient.Event> snapshot =
			Collections.unmodifiableList(new ArrayList<>(events));
		if (publicFeed)
			publicEvents = snapshot;
		else
			chapterEvents = snapshot;
	}

	synchronized void clearFeed(boolean publicFeed)
	{
		if (publicFeed)
			publicEvents = emptyList();
		else
			chapterEvents = emptyList();
	}

	synchronized void clearFeeds()
	{
		publicEvents = emptyList();
		chapterEvents = emptyList();
		activeAccount = "";
	}

	synchronized List<Alert> due(String account, Instant now, Slot... settings)
	{
		return due(account, now, Notification.ON, settings);
	}

	synchronized List<Alert> due(String account, Instant now, Notification startingNotification,
								 Slot... settings)
	{
		if (isNullOrEmpty(account) || !account.equals(activeAccount) || now == null ||
			settings == null)
			return emptyList();
		sent.entrySet().removeIf(e -> !e.getValue().isAfter(now.minus(Duration.ofDays(1))));
		List<Alert> alerts = new ArrayList<>();
		Set<String> seenThisCheck = new HashSet<>();
		for (DiscordEventsClient.Event event : combined())
		{
			if (event == null || event.start == null || isNullOrEmpty(event.id) ||
				(!"scheduled".equals(event.status) && !"live".equals(event.status)) ||
				(!"empire".equals(event.scope) && !"chapter".equals(event.scope)))
				continue;
			long until = Duration.between(now, event.start).getSeconds();
			String eventKey = account + "|" + event.scope + "|" + event.chapter + "|" + event.id +
							  "|" + event.start;
			if (until <= 0)
			{
				// The Discord feed can transition to 'live' near its start.
				// A six-minute grace accommodates the five-minute feed poll,
				// without notifying users about long-finished events.
				if (until >= -DELIVERY_GRACE_SECONDS && startingNotification != null &&
					startingNotification.isEnabled())
				{
					String key = eventKey + "|START";
					if (seenThisCheck.add(key) && !sent.containsKey(key))
					{
						sent.put(key, event.start);
						alerts.add(new Alert(startingMessage(event), startingNotification, true));
					}
				}
				continue;
			}
			// A live event should not produce an upcoming reminder.
			if (!"scheduled".equals(event.status))
				continue;
			for (Slot setting : settings)
			{
				if (setting == null || setting.notification == null ||
					!setting.notification.isEnabled() || setting.minutes < 1 ||
					setting.minutes > MAX_MINUTES)
					continue;
				long lead = setting.minutes * 60L;
				if (until > lead || until < lead - DELIVERY_GRACE_SECONDS)
					continue;
				String key = eventKey + "|" + setting.minutes;
				if (!seenThisCheck.add(key) || sent.containsKey(key))
					continue;
				sent.put(key, event.start);
				alerts.add(new Alert(message(event, setting.minutes), setting.notification, false));
			}
		}
		if (sent.size() > 1500)
			sent.entrySet().removeIf(e -> !e.getValue().isAfter(now));
		return alerts;
	}

	private List<DiscordEventsClient.Event> combined()
	{
		List<DiscordEventsClient.Event> result =
			new ArrayList<>(publicEvents.size() + chapterEvents.size());
		result.addAll(publicEvents);
		result.addAll(chapterEvents);
		return result;
	}

	static String leadLabel(int minutes)
	{
		if (minutes % 60 == 0)
		{
			int hours = minutes / 60;
			return hours + (hours == 1 ? " hour" : " hours");
		}
		if (minutes < 60)
			return minutes + (minutes == 1 ? " minute" : " minutes");
		return (minutes / 60) + "h " + (minutes % 60) + "m";
	}

	private static String eventLabel(DiscordEventsClient.Event event)
	{
		String title = Text.removeTags(nullToEmpty(event.name))
						   .replaceAll("[\\r\\n]+", " ")
						   .trim();
		String origin =
			"chapter".equals(event.scope) ? "Holy Empire (" + event.chapter + ")" : "Holy Empire";
		return origin + ": " + title;
	}

	static String message(DiscordEventsClient.Event event, int minutes)
	{
		return eventLabel(event) + " starts in about " + leadLabel(minutes) + ".";
	}

	static String startingMessage(DiscordEventsClient.Event event)
	{
		return eventLabel(event) + " is starting now!";
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Server-authorized history is split by time, never by untrusted event title. */
final class EventHistory
{
	private EventHistory()
	{
	}

	static Instant finishedAt(DiscordEventsClient.Event e)
	{
		if (e == null || e.start == null)
			return null;
		// Single-day Discord events may not specify an end. Treat such an
		// event as past only after its start-day window has elapsed.
		return e.end == null ? e.start.plus(Duration.ofDays(1)) : e.end;
	}

	static boolean isHistorical(DiscordEventsClient.Event e, Instant now, int days)
	{
		Instant finished = finishedAt(e);
		if (finished == null || now == null || days < 1)
			return false;
		int bounded = Math.min(365, days);
		return !finished.isAfter(now) && finished.isAfter(now.minus(Duration.ofDays(bounded)));
	}

	static List<DiscordEventsClient.Event> past(List<DiscordEventsClient.Event> events, Instant now,
												int days)
	{
		List<DiscordEventsClient.Event> result = new ArrayList<>();
		for (DiscordEventsClient.Event e : events)
		{
			if (isHistorical(e, now, days))
				result.add(e);
		}
		result.sort(Comparator.comparing((DiscordEventsClient.Event e) -> e.start)
						.reversed()
						.thenComparing(e -> e.id));
		return result;
	}

	static List<DiscordEventsClient.Event> current(List<DiscordEventsClient.Event> events,
												   Instant now)
	{
		List<DiscordEventsClient.Event> result = new ArrayList<>();
		for (DiscordEventsClient.Event e : events)
		{
			Instant finished = finishedAt(e);
			if (finished != null && finished.isAfter(now))
				result.add(e);
		}
		result.sort(Comparator.comparing((DiscordEventsClient.Event e) -> e.start)
						.thenComparing(e -> e.id));
		return result;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * First-party image previews only. The event record can never select the
 * network destination. Private images require the current Discord session;
 * only the isolated test client can use its separate preview credential.
 */
final class EventImageLoader
{
	// The Discord editor accepts images up to 5 MiB; decoding remains
	// limited separately by MAX_PIXELS.
	private static final int MAX_BYTES = 5 * 1024 * 1024;
	private static final int MAX_PIXELS = 4_000_000;
	private static final int CACHE_LIMIT = 12;
	private static final String PUBLIC_ORIGIN = "https://roster.holyempireosrs.cc";
	private final OkHttpClient http;
	private final Supplier<MemberSession> currentMember;
	private final ThreadPoolExecutor workers;

	private static final class CachedImage
	{
		final ImageIcon icon;
		final long expiresAt;

		CachedImage(ImageIcon icon, long expiresAt)
		{
			this.icon = icon;
			this.expiresAt = expiresAt;
		}
	}

	private final Map<String, CachedImage> cache =
		new LinkedHashMap<String, CachedImage>(16, .75f, true) {
			@Override protected boolean removeEldestEntry(Map.Entry<String, CachedImage> entry)
			{
				return size() > CACHE_LIMIT;
			}
		};
	private final Map<String, List<Consumer<ImageIcon>>> pending = new HashMap<>();

	EventImageLoader(OkHttpClient http, Supplier<MemberSession> currentMember)
	{
		this.http = BoundedHttp.client(http, 5, 8);
		this.currentMember = currentMember;
		this.workers = new ThreadPoolExecutor(
			2, 2, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(24), task -> {
				var thread = new Thread(task, "holy-empire-event-image");
				thread.setDaemon(true);
				return thread;
			}, new ThreadPoolExecutor.AbortPolicy());
	}

	static boolean approvedPublicUrl(String url, String eventId)
	{
		if (url == null || eventId == null || !eventId.matches("[0-9]{5,22}"))
			return false;
		String suffix = "/v2/event-images/" + eventId + "/(?:a_)?[0-9a-f]{32}[.]png";
		return url.matches(java.util.regex.Pattern.quote(PUBLIC_ORIGIN) + suffix);
	}

	private static String cacheKey(String url, String bearer)
	{
		if (bearer == null)
			return url;
		try
		{
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(
				bearer.getBytes(StandardCharsets.US_ASCII));
			return url + ":" + Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
		}
		catch (NoSuchAlgorithmException failure)
		{
			throw new IllegalStateException("SHA-256 unavailable", failure);
		}
	}

	private static final class ImageSource
	{
		final String url;
		final String bearer;
		final String cacheKey;

		ImageSource(String url, String bearer, String cacheKey)
		{
			this.url = url;
			this.bearer = bearer;
			this.cacheKey = cacheKey;
		}
	}

	private ImageSource source(DiscordEventsClient.Event event) throws IOException
	{
		if ("empire".equals(event.scope))
		{
			rejectIf(!approvedPublicUrl(event.imageUrl, event.id), "Public image must be on Holy Empire R2");
			return new ImageSource(event.imageUrl, null, cacheKey(event.imageUrl, null));
		}
		rejectIf(!"chapter".equals(event.scope) || !event.id.matches("[0-9a-f]{32}") ||
			event.imageUrl.isEmpty(), "Invalid chapter image reference");
		String origin = ChapterEventsClient.origin();
		rejectIf(!ChapterEventsClient.acceptedChapterOrigin(origin), "Untrusted chapter image origin");
		MemberSession member = currentMember.get();
		String bearer;
		if (member != null && member.valid(event.chapter))
			bearer = member.token;
		else
		{
			throw new IOException("Discord membership required to load chapter image");
		}
		// The server independently checks event ID, chapter, and bearer.
		String url = origin + "/v1/chapter-events/image/" + event.id;
		return new ImageSource(url, bearer, cacheKey(url, bearer));
	}

	void load(DiscordEventsClient.Event event, Consumer<ImageIcon> completion)
	{
		ImageSource source;
		try
		{
			source = source(event);
		}
		catch (IOException failure)
		{
			SwingUtilities.invokeLater(() -> completion.accept(null));
			return;
		}
		CachedImage existing;
		synchronized (cache)
		{
			existing = cache.get(source.cacheKey);
			if (existing != null && System.nanoTime() >= existing.expiresAt)
			{
				cache.remove(source.cacheKey);
				existing = null;
			}
		}
		if (existing != null)
		{
			ImageIcon cached = existing.icon;
			SwingUtilities.invokeLater(() -> completion.accept(cached));
			return;
		}
		synchronized (pending)
		{
			if (pending.containsKey(source.cacheKey))
			{
				pending.get(source.cacheKey).add(completion);
				return;
			}
			pending.put(source.cacheKey, new ArrayList<>());
			pending.get(source.cacheKey).add(completion);
		}
		try
		{
			workers.execute(() -> {
				ImageIcon image;
				try
				{
					image = fetch(source);
				}
				catch (IOException | RuntimeException failure)
				{
					image = null;
				}
				// Private images must not remain cached indefinitely across
				// chapter moves or privilege changes. Unavailable images get
				// a short negative cache to avoid repeated Discord requests.
				long seconds = image == null ? 15 : source.bearer != null ? 30 : 900;
				synchronized (cache)
				{
					cache.put(source.cacheKey,
							  new CachedImage(image, System.nanoTime() +
														 TimeUnit.SECONDS.toNanos(seconds)));
				}
				List<Consumer<ImageIcon>> listeners;
				synchronized (pending)
				{
					listeners = pending.remove(source.cacheKey);
				}
				if (listeners != null)
				{
					ImageIcon result = image;
					SwingUtilities.invokeLater(() -> {
						for (Consumer<ImageIcon> listener : listeners)
							listener.accept(result);
					});
				}
			});
		}
		catch (RejectedExecutionException rejected)
		{
			List<Consumer<ImageIcon>> listeners;
			synchronized (pending)
			{
				listeners = pending.remove(source.cacheKey);
			}
			if (listeners != null)
			{
				SwingUtilities.invokeLater(() -> {
					for (Consumer<ImageIcon> listener : listeners)
						listener.accept(null);
				});
			}
		}
	}

	private ImageIcon fetch(ImageSource source) throws IOException
	{
		Request.Builder request = new Request.Builder()
									  .url(source.url)
									  .get()
									  .header("Accept", "image/png,image/jpeg,image/gif");
		if (source.bearer != null)
			request.header("Authorization", "Bearer " + source.bearer);
		try (Response response = http.newCall(request.build()).execute())
		{
			if (response.code() != 200 || response.body() == null)
				return null;
			ResponseBody body = response.body();
			if (body.contentLength() > MAX_BYTES || body.contentType() == null ||
				!body.contentType().toString().matches("(?i)image/(png|jpeg|gif)(;.*)?"))
			{
				return null;
			}
			byte[] raw;
			try (InputStream input = body.byteStream())
			{
				raw = input.readNBytes(MAX_BYTES + 1);
			}
			if (raw.length > MAX_BYTES)
				return null;
			// Use memory only; ImageIO's default factory can allocate
			// temporary files and should not perform RuneLite plugin disk IO.
			try (ImageInputStream in =
					 new MemoryCacheImageInputStream(new ByteArrayInputStream(raw)))
			{
				if (in == null)
					return null;
				java.util.Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
				if (!readers.hasNext())
					return null;
				ImageReader reader = readers.next();
				try
				{
					reader.setInput(in, true, true);
					int width = reader.getWidth(0);
					int height = reader.getHeight(0);
					if (width < 1 || height < 1 || (long)width * height > MAX_PIXELS)
						return null;
					BufferedImage image = reader.read(0);
					if (image == null)
						return null;
					double scale = Math.min(1.0, Math.min(580.0 / width, 500.0 / height));
					Image thumbnail = image.getScaledInstance(
						Math.max(1, (int)Math.round(width * scale)),
						Math.max(1, (int)Math.round(height * scale)), Image.SCALE_SMOOTH);
					return new ImageIcon(thumbnail);
				}
				finally
				{
					reader.dispose();
				}
			}
		}
	}

	void close()
	{
		workers.shutdownNow();
		synchronized (cache)
		{
			cache.clear();
		}
		synchronized (pending)
		{
			pending.clear();
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

final class EventTimeDisplay
{
	private EventTimeDisplay()
	{
	}

	static String label(Instant start, Instant end, Instant now, ZoneId zone)
	{
		if (start == null)
			return "Date unavailable";
		final ZoneId localZone = zone != null ? zone : ZoneId.systemDefault();
		final Instant checkedNow = now != null ? now : Instant.now();
		// Empire-wide events can omit an end timestamp. Treat those as
		// one-calendar-day events in the viewer's zone, including DST changes.
		final Instant ending = end != null && end.isAfter(start)
								   ? end
								   : start.atZone(localZone).plusDays(1).toInstant();
		if (!checkedNow.isBefore(start) && checkedNow.isBefore(ending))
			return "HAPPENING NOW";
		if (checkedNow.isBefore(start))
		{
			long seconds = Duration.between(checkedNow, start).getSeconds();
			if (seconds > 0 && seconds <= 4 * 3600)
			{
				long minutes = Math.max(1, (seconds + 59) / 60);
				long hours = minutes / 60;
				long remainder = minutes % 60;
				return "Starts in " + (hours > 0 ? hours + "h " : "") + remainder + "m";
			}
		}
		return DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a z", Locale.getDefault())
			.withZone(localZone)
			.format(start);
	}
}
