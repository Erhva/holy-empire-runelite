/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import static org.holyempire.federation.ValidationChecks.rejectIf;

/** Admin-only, explicitly requested reason metadata and Servo-Skull publication. */
final class BanReasonClient
{
	static final String CHANNEL_ID = "1391781923365453945";
	static final String GUILD_ID = "736564064834289774";
	static final Set<String> CATEGORIES = Collections.unmodifiableSet(
		new HashSet<>(Arrays.asList(
			"Begging", "Scamming/Luring", "Botting/RWT", "Harassment", "Other")));

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Result
	{
		final String name;
		final boolean published;
		final String discordUrl;
		final String message;


	}

	private BanReasonClient() {}

	/** Clear an officer-authorized private reason without changing the ban. */
	static Result clear(String chapter, String rsn, int revision, String endpoint,
						String bearer, OkHttpClient http) throws IOException
	{
		rejectIf(!BanUploadClient.acceptedEndpoint(endpoint) ||
			bearer == null || bearer.length() < 24 || bearer.length() > 256 ||
			BanRegistry.officialChapter(chapter) == null ||
			BanRegistry.validName(rsn) == null || revision < 1, "Approved officer access is required to clear a ban reason.");
		JsonObject data = new JsonObject();
		data.addProperty("action", "clear_reason");
		data.addProperty("chapter", chapter);
		data.addProperty("rsn", rsn);
		data.addProperty("revision", revision);
		OkHttpClient bounded = BoundedHttp.client(http, 5, 12);
		Request request = BoundedHttp.authorizedJsonPost(endpoint.replaceAll("/+$", "") + "/v1/ban-sync", bearer,
			BoundedHttp.utf8JsonBody(data.toString().getBytes(StandardCharsets.UTF_8)));
		try (Response response = bounded.newCall(request).execute())
		{
			BoundedHttp.requireOk(response, "Could not clear ban reason (HTTP ", "). Refresh the private ban list and retry.");
			byte[] raw = BoundedHttp.read(response.body(), 4096,
				"Invalid reason-clear acknowledgement.", "Invalid reason-clear acknowledgement.");
			try
			{
				JsonObject doc = JsonFields.parseObject(raw);
				rejectIf(!doc.get("ok").getAsBoolean() ||
					!doc.get("cleared").getAsBoolean() ||
					!chapter.equals(doc.get("chapter").getAsString()) ||
					!WomDirectoryClient.normalize(rsn).equals(
						WomDirectoryClient.normalize(doc.get("rsn").getAsString())), "Reason-clear response mismatch.");
				boolean posted = doc.get("discord_posted").getAsBoolean();
				return new Result(rsn, posted, "",
					"Saved ban reason and category cleared. The ban remains active." +
					(posted ? " Any earlier Servo-Skull post in #ban-list remains unchanged."
						: ""));
			}
			catch (RuntimeException bad)
			{
				throw new IOException("Invalid reason-clear response.", bad);
			}
		}
	}

	static JsonObject payload(String chapter, String rsn, String category,
							  String reason, int revision, boolean publish)
	{
		if (BanRegistry.officialChapter(chapter) == null ||
			BanRegistry.validName(rsn) == null ||
			!CATEGORIES.contains(category) || reason == null || reason.length() > 400 ||
			revision < 1 || reason.chars().anyMatch(c -> (c < 32 && c != '\n' &&
				c != '\t') || c == 127))
		{
			throw new IllegalArgumentException("Invalid ban reason or category.");
		}
		JsonObject body = new JsonObject();
		body.addProperty("action", "annotate");
		body.addProperty("chapter", chapter);
		body.addProperty("rsn", rsn);
		body.addProperty("category", category);
		body.addProperty("reason", reason);
		body.addProperty("revision", revision);
		body.addProperty("publish", publish);
		return body;
	}

	static Result send(String chapter, String rsn, String category, String reason,
					   int revision, boolean publish, String endpoint, String bearer,
					   OkHttpClient http) throws IOException
	{
		rejectIf(!BanUploadClient.acceptedEndpoint(endpoint) ||
			bearer == null || bearer.length() < 24 || bearer.length() > 256, "Approved officer access is required to save a ban reason.");
		byte[] requestBytes = payload(chapter,rsn,category,reason,revision,publish)
			.toString().getBytes(StandardCharsets.UTF_8);
		rejectIf(requestBytes.length > 4096, "Ban reason request exceeds safe limit.");
		OkHttpClient bounded = BoundedHttp.client(http, 5, 12);
		Request request = BoundedHttp.authorizedJsonPost(endpoint.replaceAll("/+$", "") + "/v1/ban-sync", bearer,
			BoundedHttp.utf8JsonBody(requestBytes));
		try (Response response = bounded.newCall(request).execute())
		{
			BoundedHttp.requireOk(response, "Ban reason was not saved (HTTP ", "). Please refresh the ban list and retry.");
			byte[] raw = BoundedHttp.read(response.body(), 4096,
				"Invalid ban reason acknowledgement.", "Ban reason acknowledgement exceeds safe limit.");
			try
			{
				JsonObject doc = JsonFields.parseObject(raw);
				rejectIf(!doc.get("ok").getAsBoolean() || !doc.get("saved").getAsBoolean() ||
					!chapter.equals(doc.get("chapter").getAsString()) ||
					!category.equals(doc.get("category").getAsString()), "Ban reason acknowledgement mismatch.");
				String confirmed = doc.get("rsn").getAsString();
				rejectIf(BanRegistry.validName(confirmed) == null, "Unrecognized banned name in acknowledgement.");
				boolean posted = doc.get("published").getAsBoolean();
				String url = posted ? doc.get("discord_url").getAsString() : "";
				if (posted && !url.matches(
					"https://discord\\.com/channels/" + GUILD_ID + "/" +
					CHANNEL_ID + "/[0-9]{15,22}"))
					throw new IOException("Invalid Servo-Skull message destination.");
				String message = posted
					? "Ban reason saved. Servo-Skull posted to #ban-list."
					: publish
					  ? "Ban reason saved privately. Servo-Skull could not confirm a Discord post."
					  : "Ban reason saved privately. Nothing was posted to Discord.";
				return new Result(confirmed,posted,url,message);
			}
			catch (RuntimeException bad)
			{
				throw new IOException("Invalid ban reason response.",bad);
			}
		}
	}
}
