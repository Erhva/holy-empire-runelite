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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.holyempire.federation.ChapterEventsClient.MemberSession;
import static org.holyempire.federation.ValidationChecks.rejectIf;
import static org.holyempire.federation.JsonFields.requiredLong;
import static org.holyempire.federation.JsonFields.requiredString;
import static com.google.common.base.Strings.nullToEmpty;

/** Public read-only Empire communications + Owner-only publication API. */
final class EmpireCommunicationsClient
{
	static final String KIND = "holy-empire-communications";
	private static final int MAX_BYTES = 64_000;
	private static final String URL_PATH = "/v1/empire-comms/feed";
	private static final String POST_PATH = "/v1/empire-comms/publish";
	private static final String MANAGE_PATH = "/v1/empire-comms/manage";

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

		Notice(long id, String kind, String title, String body, long createdAt, long expiresAt)
		{
			this(id, kind, title, body, createdAt, expiresAt, "", createdAt);
		}

		Notice(long id, String kind, String title, String body, long createdAt, long expiresAt,
			   String discordUrl, long updatedAt)
		{
			this(id, kind, title, body, createdAt, expiresAt, discordUrl, updatedAt, "empire", "");
		}

		Notice(long id, String kind, String title, String body, long createdAt, long expiresAt,
			   String discordUrl, long updatedAt, String scope, String targetChapter)
		{
			this(id, kind, title, body, createdAt, expiresAt, discordUrl, updatedAt, scope,
				 targetChapter, "Discord Member", false);
		}

		Notice(long id, String kind, String title, String body, long createdAt, long expiresAt,
			   String discordUrl, long updatedAt, String scope, String targetChapter,
			   String postedBy, boolean canManage)
		{
			this.postedBy = postedBy;
			this.canManage = canManage;
			this.scope = scope;
			this.targetChapter = targetChapter;
			this.discordUrl = discordUrl;
			this.updatedAt = updatedAt;
			this.id = id;
			this.kind = kind;
			this.title = title;
			this.body = body;
			this.createdAt = createdAt;
			this.expiresAt = expiresAt;
		}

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
				 List<Notice> broadcasts, Notice emergency)
		{
			this(generatedAt, sequence, announcements, broadcasts, emergency,
				 Collections.emptySet());
		}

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

	static Snapshot fetch(OkHttpClient http) throws IOException
	{
		return fetch(http, null, null);
	}

	static Snapshot fetch(OkHttpClient http, MemberSession member,
						  String chapter) throws IOException
	{
		return fetch(http, member, chapter, null);
	}

	static Snapshot fetch(OkHttpClient http, MemberSession member,
						  String chapter, Snapshot prior) throws IOException
	{
		Request.Builder builder =
			new Request.Builder().url(origin() + URL_PATH).header("Accept", "application/json");
		if (member != null && chapter != null && member.valid(chapter))
		{
			builder.header("Authorization", "Bearer " + member.token);
		}
		if (prior != null && prior.etag != null)
		{
			builder.header("If-None-Match", prior.etag);
		}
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
						  String chapter, String kind, String title, String message)
		throws IOException
	{
		return publish(http, owner, chapter, kind, title, message, "", "empire");
	}

	static Notice publish(OkHttpClient http, MemberSession owner,
						  String chapter, String kind, String title, String message,
						  String discordUrl) throws IOException
	{
		return publish(http, owner, chapter, kind, title, message, discordUrl, "empire");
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
		JsonObject payload = new JsonObject();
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
		JsonObject payload = new JsonObject();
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
			java.net.URI value = java.net.URI.create(url);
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
		JsonObject payload = new JsonObject();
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
						String detail = requiredString(doc, "error");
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
				!KIND.equals(requiredString(doc, "kind")), "Unsupported Empire communications feed");
			long generated = requiredLong(doc, "generated_at");
			long sequence = requiredLong(doc, "sequence");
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
			long id = requiredLong(doc, "id");
			String kind = requiredString(doc, "kind");
			String title = requiredString(doc, "title");
			String body = requiredString(doc, "body");
			long created = requiredLong(doc, "created_at");
			long expires =
				doc.get("expires_at").isJsonNull() ? 0 : requiredLong(doc, "expires_at");
			rejectIf(id < 1 || !kind.matches("(broadcast|announcement|emergency)") ||
				!valid(title, 72) || !valid(body, 350) || created < 0 ||
				("emergency".equals(kind) && expires < created), "Invalid communications record");
			String audience = JsonFields.optionalString(doc, "scope", "empire");
			String target = JsonFields.optionalString(doc, "target_chapter", "");
			rejectIf(!audience.matches("empire|chapter_command|all_admins") || target.length() > 80 ||
				target.contains("<") || target.contains(">"), "Invalid broadcast audience");
			String link = JsonFields.optionalString(doc, "discord_url", "");
			long modified = doc.has("updated_at") && !doc.get("updated_at").isJsonNull()
								? requiredLong(doc, "updated_at")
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
		{
			return false;
		}
		for (int i = 0; i < text.length(); i++)
		{
			char c = text.charAt(i);
			if (c < 32 && c != '\n' && c != '\r' && c != '\t' || c == 127)
			{
				return false;
			}
		}
		return true;
	}
}
