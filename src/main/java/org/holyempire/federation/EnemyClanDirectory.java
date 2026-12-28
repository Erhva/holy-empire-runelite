/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Read-only enemy identification. Group 12431 is NOT added to the Empire
 * roster, global search, minimap indicators, or member verification.
 * Never send player sightings to WOM and never query individual players.
 */
final class EnemyClanDirectory
{
	static final int WOM_GROUP_ID = 12431;
	private static final String URL =
		"https://roster.holyempireosrs.cc/v2/enemies-12431.json";
	private EnemyClanDirectory() {}

	static Set<String> parse(JsonObject document) throws IOException
	{
		long now = System.currentTimeMillis() / 1000L;
		if (document == null || !document.has("schema_version") ||
			document.get("schema_version").getAsInt() != 1 ||
			!document.has("group_id") ||
			document.get("group_id").getAsInt() != WOM_GROUP_ID ||
			!document.has("generated_at") ||
			document.get("generated_at").getAsLong() > now ||
			now - document.get("generated_at").getAsLong() > 3 * 3600L ||
			!document.has("members") || !document.get("members").isJsonArray())
		{
			throw new IOException("Enemy clan directory is unavailable or stale");
		}
		JsonArray memberships = document.getAsJsonArray("members");
		if (memberships.size() > 10000)
		{
			throw new IOException("Enemy clan directory too large");
		}
		Set<String> result = new HashSet<>();
		for (JsonElement item : memberships)
		{
			if (!item.isJsonPrimitive())
			{
				throw new IOException("Invalid enemy clan name");
			}
			String name = item.getAsString();
			if (FederationBanRegistry.validName(name) == null)
			{
				throw new IOException("Invalid enemy clan name");
			}
			result.add(WomDirectoryClient.normalize(name));
		}
		return Collections.unmodifiableSet(result);
	}

	static Set<String> fetch(OkHttpClient http) throws IOException
	{
		Request request = new Request.Builder().url(URL)
			.header("Accept", "application/json")
			.header("User-Agent", "HolyEmpire-EnemyDirectory/1.0").build();
		try (Response response = http.newCall(request).execute())
		{
			if (!response.isSuccessful() || response.body() == null)
			{
				throw new IOException("Enemy directory unavailable");
			}
			if (response.body().contentLength() > 196608)
			{
				throw new IOException("Enemy clan directory too large");
			}
			try (InputStream stream = response.body().byteStream())
			{
				byte[] bytes = stream.readNBytes(196609);
				if (bytes.length > 196608)
				{
					throw new IOException("Enemy clan directory too large");
				}
				return parse(new JsonParser().parse(
					new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject());
			}
			catch (RuntimeException invalid)
			{
				throw new IOException("Invalid enemy directory", invalid);
			}
		}
	}

	static boolean contains(Set<String> members, String name)
	{
		return members != null && name != null &&
			members.contains(WomDirectoryClient.normalize(name));
	}
}
