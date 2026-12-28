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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import static org.holyempire.federation.ValidationChecks.rejectIf;

/**
 * Read-only combined private ban view. Retrieved only with a verified officer's
 * bearer token. The response is NEVER written to disk or RuneLite settings.
 */
final class BanDirectoryClient
{
	static final int MAX_RESPONSE = 600_000;
	static final int MAX_ENTRIES = 5000;
	static final long CACHE_MILLIS = 5 * 60 * 1000L;

	private BanDirectoryClient()
	{
	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Entry
	{
		final String chapter;
		final String name;
		final String identityStatus;
		final long capturedAt;
		final String category;
		final String reason;
		final String reasonOperator;
		final boolean discordPosted;


	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Chapter
	{
		final String name;
		final long capturedAt;
		final int revision;


	}

	static final class Snapshot
	{
		final List<Entry> entries;
		final Map<String, Chapter> chapters;

		Snapshot(List<Entry> entries, Map<String, Chapter> chapters)
		{
			this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
			this.chapters = Collections.unmodifiableMap(new LinkedHashMap<>(chapters));
		}
	}

	static Snapshot fetch(String chapter, String base, String bearer, OkHttpClient client)
		throws Exception
	{
		String approvedChapter = BanRegistry.officialChapter(chapter);
		if (approvedChapter == null)
		{
			throw new IllegalArgumentException("Unknown chapter.");
		}
		if (!BanUploadClient.acceptedEndpoint(base))
		{
			throw new IllegalArgumentException("Official HTTPS ban endpoint required.");
		}
		if (bearer == null || bearer.length() < 24 || bearer.length() > 256)
		{
			throw new IllegalArgumentException("Officer credential is missing.");
		}
		JsonObject requestJson = new JsonObject();
		requestJson.addProperty("chapter", approvedChapter);
		requestJson.addProperty("mode", "list");
		OkHttpClient bounded = BoundedHttp.client(client, 5, 8);
		Request request =
			BoundedHttp.authorizedJsonPost(base.replaceAll("/+$", "") + "/v1/ban-check", bearer,
			BoundedHttp.utf8JsonBody(requestJson.toString().getBytes(StandardCharsets.UTF_8)));
		try (Response response = bounded.newCall(request).execute())
		{
			BoundedHttp.requireOk(response, "Private ban directory returned HTTP ", ".");
			byte[] bytes = BoundedHttp.read(response.body(), MAX_RESPONSE,
				"Private ban directory response too large.", "Private ban directory response too large.");
			try
			{
				JsonObject document = JsonFields.parseObject(bytes);
				rejectIf(document.get("schema_version").getAsInt() != 1 ||
					!"ban-list".equals(document.get("kind").getAsString()), "Unexpected private ban directory schema.");
				JsonArray rawEntries = document.getAsJsonArray("entries");
				JsonArray rawChapters = document.getAsJsonArray("snapshots");
				rejectIf(rawEntries == null || rawEntries.size() > MAX_ENTRIES || rawChapters == null ||
					rawChapters.size() > ChapterCatalog.ORDERED.size(), "Private ban directory exceeds safe limits.");
				Map<String, Chapter> chapters = new LinkedHashMap<>();
				for (JsonElement element : rawChapters)
				{
					JsonObject row = element.getAsJsonObject();
					String chapterName = row.get("chapter").getAsString();
					long when = row.get("captured_at").getAsLong();
					int revision = row.get("revision").getAsInt();
					rejectIf(BanRegistry.officialChapter(chapterName) == null || when <= 0 ||
						revision < 1 || chapters.containsKey(chapterName), "Invalid chapter snapshot metadata.");
					chapters.put(chapterName, new Chapter(chapterName, when, revision));
				}
				List<Entry> entries = new ArrayList<>();
				for (JsonElement element : rawEntries)
				{
					JsonObject row = element.getAsJsonObject();
					String from = row.get("chapter").getAsString();
					String name = row.get("current_name").getAsString();
					String identity = row.get("identity_status").getAsString();
					long when = row.get("captured_at").getAsLong();
					rejectIf(!chapters.containsKey(from) ||
						BanRegistry.validName(name) == null ||
						!(identity.equals("tracked") || identity.equals("unresolved")) ||
						when != chapters.get(from).capturedAt, "Invalid private ban directory entry.");
					String category = JsonFields.optionalString(row, "category", "");
					String reason = JsonFields.optionalString(row, "reason", "");
					String operator = JsonFields.optionalString(row, "reason_operator", "");
					boolean published = JsonFields.flag(row, "discord_posted");
					rejectIf((!category.isEmpty() && !BanReasonClient.CATEGORIES.contains(category)) ||
						reason.length() > 400 || operator.length() > 32, "Invalid private ban reason metadata.");
					entries.add(new Entry(from, name, identity, when,
						category, reason, operator, published));
				}
				return new Snapshot(entries, chapters);
			}
			catch (IOException failure)
			{
				throw failure;
			}
			catch (RuntimeException failure)
			{
				throw new IOException("Invalid private ban directory response.", failure);
			}
		}
	}
}
