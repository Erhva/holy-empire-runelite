/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import static org.holyempire.federation.ValidationChecks.rejectIf;
import static org.holyempire.federation.JsonFields.requiredInt;
import static org.holyempire.federation.JsonFields.requiredLong;
import static org.holyempire.federation.JsonFields.requiredString;
import static com.google.common.base.Strings.isNullOrEmpty;

/** Private, chapter-scoped event API. Never mixes officer and member tokens. */
final class ChapterEventsClient
{
	static final String BASE = FederationBanUploadClient.OFFICIAL_ENDPOINT;
	private static final int MAX_RESPONSE = 128_000;
	private static final String MIME = "application/json; charset=utf-8";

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
		return FederationBanUploadClient.acceptedEndpoint(url);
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
			this(token, chapter, expiresAt, false, false);
		}


		MemberSession(String token, String chapter, long expiresAt, boolean discordAdmin,
					  boolean empireOwner)
		{
			this(token, chapter, expiresAt, discordAdmin, empireOwner, "");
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
		OkHttpClient bounded = http.newBuilder()
								   .followRedirects(false)
								   .followSslRedirects(false)
								   .connectTimeout(5, TimeUnit.SECONDS)
								   // Personal Empire interest may query several cold Discord
								   // subscriber lists. Other API reads retain the short limit.
								   .readTimeout("read".equals(path) && data.has("event_ids")
									? 30 : 8, TimeUnit.SECONDS)
								   .build();
		Request.Builder req = new Request.Builder()
								  .url(base.replaceAll("/+$", "") + "/v1/chapter-events/" + path)
								  .header("Accept", "application/json")
								  .post(RequestBody.create(MediaType.parse(MIME), bytes));
		if ("read".equals(path) || "rsvp".equals(path) || "empire-interest".equals(path))
		{
			req.header("Authorization", "Bearer " + bearer);
		}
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
							  .post(RequestBody.create(MediaType.parse(MIME), bytes))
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

	static OAuthAttempt beginOAuth(OkHttpClient http) throws IOException
	{
		return beginOAuth(null, http);
	}

	static OAuthAttempt beginOAuth(String nativeChapter, OkHttpClient http) throws IOException
	{
		return beginOAuth(nativeChapter, null, false, http);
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
			FederationBanRegistry.validName(rsn) == null, "Invalid RuneScape account for Discord onboarding");
		JsonObject request = new JsonObject();
		// Server treats this as a client hint; the authenticated Discord identity
		// and the WOM snapshot still control permanent membership.
		String detected = InGameClanVerifier.recognizedChapter(nativeChapter);
		if (nativeCcDetected && !isNullOrEmpty(detected))
		{
			request.addProperty("chapter", detected);
		}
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
			long expires = requiredLong(result, "expires_at");
			URI url = URI.create(link);
			if (!id.matches("[0-9a-f]{32}") || !claim.matches("[A-Za-z0-9_-]{32,128}") ||
				!"https".equals(url.getScheme()) || !"discord.com".equals(url.getHost()) ||
				!"/oauth2/authorize".equals(url.getPath()) || url.getRawQuery() == null ||
				url.getRawQuery().length() > 2048 || url.getFragment() != null ||
				url.getUserInfo() != null || url.getPort() != -1 ||
				expires <= Instant.now().getEpochSecond() ||
				expires > Instant.now().getEpochSecond() + 3L * 86400L + 60L)
			{
				throw new IOException("Invalid Discord verification start response");
			}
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
		JsonObject body = new JsonObject();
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
			{
				return new OAuthResult(status, null);
			}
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
			long expires = requiredLong(info, "expires_at");
			boolean isAdmin = JsonFields.flag(info, "admin");
			boolean isOwner = JsonFields.flag(info, "owner");
			// The authenticated production role map can gain chapters before
			// RuneLite's local default chapter list is refreshed.
			if (!chapter.matches("[A-Za-z0-9][A-Za-z0-9 -]{0,79}") ||
				(!nativeChapter.isEmpty() && !nativeChapter.equals(chapter)) ||
				!token.matches("[A-Za-z0-9_-]{32,128}") ||
				expires <= Instant.now().getEpochSecond() ||
				expires > Instant.now().getEpochSecond() + 3700)
			{
				throw new IOException("Discord role does not match your chapter");
			}
			String remembered =
				JsonFields.optionalString(info, "remember_token", "");
			long rememberUntil =
				JsonFields.optionalLong(info, "remember_expires_at", 0);
			if (!remembered.isEmpty() &&
				(!remembered.matches("[A-Za-z0-9_-]{32,128}") ||
				 rememberUntil <= Instant.now().getEpochSecond() ||
				 rememberUntil > Instant.now().getEpochSecond() + 181L * 86400))
			{
				throw new IOException("Invalid remembered Discord credential");
			}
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
		JsonObject input = new JsonObject();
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
		JsonObject data = new JsonObject();
		data.addProperty("code", code);
		data.addProperty("chapter", nativeChapter);
		JsonObject result = post("redeem", data, null, origin(), http);
		try
		{
			String chapter = requiredString(result, "chapter");
			String token = requiredString(result, "token");
			long expires = requiredLong(result, "expires_at");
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
		JsonArray ids = new JsonArray();
		Set<String> requested = new HashSet<>();
		for (DiscordEventsClient.Event event : events)
		{
			if ("empire".equals(event.scope) && event.id.matches("[0-9]{15,22}") &&
				requested.size() < 24 && requested.add(event.id))
				ids.add(event.id);
		}
		if (ids.size() == 0) return Collections.emptySet();
		JsonObject form = new JsonObject();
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
		if (member == null || !member.valid(chapter) || eventId == null ||
			!eventId.matches("[0-9a-f]{32}") || response == null ||
			!response.matches("(going|maybe|declined|clear)"))
		{
			throw new IOException("Verified Discord chapter connection required to RSVP");
		}
		JsonObject form = new JsonObject();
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
		JsonObject request = new JsonObject();
		request.addProperty("rsn", rsn);
		JsonObject doc = post("roster-read", request, null, origin(), http);
		try
		{
			rejectIf(requiredInt(doc, "schema_version") != 1 ||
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
				JsonObject nativeDoc = new JsonObject();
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
			rejectIf(requiredInt(doc, "schema_version") != 1 ||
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
				if (!id.matches("[0-9a-f]{32}") || !ids.add(id) || !"chapter".equals(scope) ||
					!chapter.equals(source) || !("scheduled".equals(status)) || name.isEmpty() ||
					name.length() > 100 || description.length() > 1200 || location.length() > 120 ||
					!end.isAfter(start))
				{
					throw new IOException("Invalid chapter event record");
				}
				// Only a confirmed Discord bot message gets a clickable
				// chapter-post link. This URL cannot be supplied by a client.
				String discordPost = event.has("url") ? requiredString(event, "url") : "";
				String targetGuild = "736564064834289774";
				if (!discordPost.isEmpty() &&
					!discordPost.matches("https://discord[.]com/channels/" + targetGuild +
										 "/[0-9]{15,22}/[0-9]{15,22}"))
				{
					throw new IOException("Invalid chapter announcement link");
				}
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
						going = requiredInt(rsvp, "going");
					if (rsvp.has("maybe"))
						maybe = requiredInt(rsvp, "maybe");
					if (rsvp.has("declined"))
						declined = requiredInt(rsvp, "declined");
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
