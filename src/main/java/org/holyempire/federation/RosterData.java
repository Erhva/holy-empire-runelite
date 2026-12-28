/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.common.io.BaseEncoding;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.zip.GZIPInputStream;
import javax.imageio.ImageIO;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.api.clan.ClanMember;
import net.runelite.api.clan.ClanSettings;
import net.runelite.client.util.Filepath;
import net.runelite.client.util.Text;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.holyempire.federation.ChapterCatalog.Chapter;
import org.holyempire.federation.WomDirectoryClient.ChapterMember;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static java.util.Collections.emptyMap;
import static org.holyempire.federation.ValidationChecks.rejectIf;
import static org.holyempire.federation.WomDirectoryClient.normalize;

// Related package-private implementations share this compilation unit.
// Each type retains its original class name and class-file identity.

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** HTTPS-only manifest + immutable compressed public WOM snapshot client. */
final class CentralRosterClient
{
	static final int MAX_MANIFEST = 16_384;
	static final int MAX_COMPRESSED = 6_000_000;
	static final int MAX_UNCOMPRESSED = 12_000_000;
	static final long MAX_AGE_SEC = 24 * 60 * 60;

	private CentralRosterClient()
	{
	}

	static URL url(String base, String suffix) throws IOException
	{
		URI uri;
		try
		{
			uri = new URI(base);
		}
		catch (URISyntaxException e)
		{
			throw new IOException("Invalid central roster URL", e);
		}
		rejectIf(uri.getRawUserInfo() != null || uri.getRawFragment() != null ||
			uri.getRawQuery() != null || uri.getHost() == null, "Invalid central roster URL");
		String protocol = uri.getScheme();
		rejectIf(!"https".equalsIgnoreCase(protocol), "Central roster requires HTTPS");
		String root = base.replaceAll("/+$", "");
		return new URL(root + suffix);
	}

	private static byte[] read(URL url, int limit, OkHttpClient http) throws IOException
	{
		// Clone RuneLite's injected client to retain its TLS/platform integration,
		// while preventing redirects to another host (including the private API).
		OkHttpClient bounded = BoundedHttp.client(http, 5, 8);
		Request request = new Request.Builder()
							  .url(url)
							  .get()
							  .header("Accept", "application/json, application/gzip")
							  .header("User-Agent", "HolyEmpire-RuneLite/0.5")
							  .build();
		try (Response response = bounded.newCall(request).execute())
		{
			BoundedHttp.requireOk(response, "Holy Empire CDN returned HTTP ", "");
			return BoundedHttp.read(response.body(), limit, "Central roster response too large",
				"Central roster response too large");
		}
	}

	private static String hex(byte[] bytes)
	{
		return BaseEncoding.base16().lowerCase().encode(bytes);
	}

	/**
	 * Absent or malformed warning data cannot invalidate the public roster.
	 * Only checksum-verified, roster-bound digests enable non-officer warnings.
	 */
	static Set<String> readPublicWarnings(String base, JsonObject manifest, String rosterDigest,
										  long rosterTime, OkHttpClient http) throws Exception
	{
		if (!manifest.has("warning_path") || !manifest.has("warning_sha256") ||
			!manifest.has("warning_size"))
			return null;
		String path = manifest.get("warning_path").getAsString();
		String digest = manifest.get("warning_sha256").getAsString();
		int size = manifest.get("warning_size").getAsInt();
		rejectIf(!path.matches("snapshots/[0-9a-f]{64}\\.json\\.gz") ||
			!digest.matches("[0-9a-f]{64}") || !path.equals("snapshots/" + digest + ".json.gz") ||
			size < 20 || size > 512_000, "Invalid nonmember warning metadata");
		byte[] compressed = read(url(base, "/v1/" + path), 512_000, http);
		rejectIf(compressed.length != size ||
			!hex(MessageDigest.getInstance("SHA-256").digest(compressed)).equals(digest), "Nonmember warning feed failed checksum verification");
		byte[] json;
		try (InputStream zipped = new GZIPInputStream(new ByteArrayInputStream(compressed)))
		{
			json = zipped.readNBytes(512_001);
		}
		rejectIf(json.length > 512_000, "Nonmember warning feed too large");
		JsonObject payload =
			JsonFields.parseObject(json);
		rejectIf(payload.get("schema_version").getAsInt() != 1 ||
			!"nonmember-ban-warnings".equals(payload.get("kind").getAsString()) ||
			!rosterDigest.equals(payload.get("roster_sha256").getAsString()) ||
			payload.get("generated_at").getAsLong() != rosterTime, "Nonmember warning data does not match WOM roster");
		JsonArray entries = payload.getAsJsonArray("digests");
		rejectIf(entries == null || entries.size() > 5000, "Invalid warning index");
		Set<String> hashes = new HashSet<>();
		for (JsonElement item : entries)
		{
			String value = item.getAsString();
			rejectIf(!value.matches("[0-9a-f]{64}") || !hashes.add(value), "Invalid or repeated warning entry");
		}
		return hashes;
	}

	static WomDirectoryClient.Snapshot fetch(String base, OkHttpClient http) throws Exception
	{
		try
		{
			return fetchVersion(base, http, 2);
		}
		catch (IOException missingV2)
		{
			// V1 remains available for existing deployments until V2 is published.
			// Never downgrade on malformed V2 data, checksum failures or timeouts.
			if (!"Holy Empire CDN returned HTTP 404".equals(missingV2.getMessage()))
				throw missingV2;
			return fetchVersion(base, http, 1);
		}
	}

	private static JsonObject readManifest(String base, OkHttpClient http, int version)
		throws Exception
	{
		return new JsonParser()
			.parse(
				new String(read(url(base, "/v" + version + "/manifest.json"), MAX_MANIFEST, http),
						   StandardCharsets.UTF_8))
			.getAsJsonObject();
	}

	private static WomDirectoryClient.Snapshot fetchVersion(String base, OkHttpClient http,
															int version) throws Exception
	{
		JsonObject manifest = readManifest(base, http, version);
		rejectIf(manifest.get("schema_version").getAsInt() != version, "Unexpected central roster schema version");
		int count = manifest.get("group_count").getAsInt();
		rejectIf((version == 1 && count != WomDirectoryClient.GROUPS.length) ||
			(version == 2 && (count < 16 || count > ChapterDirectory.MAX_GROUPS)), "Unexpected central roster schema group count");
		long asOf = manifest.get("generated_at").getAsLong();
		long now = System.currentTimeMillis() / 1000;
		rejectIf(asOf > now + 120 || now - asOf < 0 || now - asOf > MAX_AGE_SEC, "Central roster too old or in future");
		String path = manifest.get("path").getAsString();
		String digest = manifest.get("sha256").getAsString();
		rejectIf(!path.matches("snapshots/[0-9a-f]{64}\\.json\\.gz") ||
			!digest.matches("[0-9a-f]{64}") || !path.equals("snapshots/" + digest + ".json.gz"), "Invalid central roster manifest");
		byte[] zipped = read(url(base, "/v" + version + "/" + path), MAX_COMPRESSED, http);
		rejectIf(zipped.length != manifest.get("size").getAsInt() ||
			!hex(MessageDigest.getInstance("SHA-256").digest(zipped)).equals(digest), "Central roster integrity mismatch");
		byte[] unzipped;
		try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(zipped)))
		{
			unzipped = in.readNBytes(MAX_UNCOMPRESSED + 1);
		}
		rejectIf(unzipped.length > MAX_UNCOMPRESSED, "Uncompressed roster too large");
		JsonObject data =
			JsonFields.parseObject(unzipped);
		rejectIf(data.get("schema_version").getAsInt() != version ||
			data.get("generated_at").getAsLong() != asOf ||
			data.get("group_count").getAsInt() != count, "Central roster metadata mismatch");
		ChapterDirectory directory =
			version == 2 ? ChapterDirectory.parse(data.getAsJsonArray("chapters"), count)
						 : ChapterDirectory.legacy();
		JsonArray groups = data.getAsJsonArray("groups");
		rejectIf(groups == null || groups.size() != count || directory.groupCount() != count, "Missing WOM group");
		WomDirectoryClient.RosterGroups roster = WomDirectoryClient.parseGroups(groups, directory);
		Set<String> publicHashes = Collections.emptySet();
		boolean publicStatusAvailable = false;
		try
		{
			JsonObject warningManifest = manifest;
			String warningDigest = digest;
			if (version == 2)
			{
				// Public ban warnings are still bound to the legacy V1 checksum.
				// Keep them available without changing the private ban-list protocol.
				warningManifest = readManifest(base, http, 1);
				rejectIf(warningManifest.get("schema_version").getAsInt() != 1 ||
					warningManifest.get("generated_at").getAsLong() != asOf, "Unmatched legacy warning generation");
				warningDigest = warningManifest.get("sha256").getAsString();
			}
			Set<String> warnings =
				readPublicWarnings(base, warningManifest, warningDigest, asOf, http);
			if (warnings != null)
			{
				publicHashes = warnings;
				publicStatusAvailable = true;
			}
		}
		catch (Exception invalid)
		{
			org.slf4j.LoggerFactory.getLogger(CentralRosterClient.class)
				.warn("Public nonmember warnings unavailable; preserving verified WOM roster");
		}
		return new WomDirectoryClient.Snapshot(roster.members, roster.chapters, asOf * 1000,
											   publicHashes, publicStatusAvailable, directory);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Presentation order and descriptions; WOM GROUPS/CLANS remain indexed by their existing IDs. */
final class ChapterCatalog
{
	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Chapter
	{
		final int groupId;
		final String name;
		final String clanChat;
		final String iconKey;
		final String access;
		final String detail;
		final int order;
		final String iconSha256;

		Chapter(int groupId, String name, String clanChat, String iconKey, String access,
				String detail, int order)
		{
			this(groupId, name, clanChat, iconKey, access, detail, order, null);
		}


		boolean hasWomRoster()
		{
			return groupId > 0;
		}

		String subtitle()
		{
			return detail.isEmpty() ? access : access + " · " + detail;
		}
	}

	static final List<String[]> FALLBACK_ROWS = BundledTables.rows("chapters.tsv", 7);
	static final List<Chapter> DEFAULT_ORDERED = FALLBACK_ROWS.stream()
		.sorted(java.util.Comparator.comparingInt(row -> Integer.parseInt(row[6])))
		.map(row -> new Chapter(Integer.parseInt(row[0]), row[1], row[2], row[3], row[4], row[5], 0))
		.collect(java.util.stream.Collectors.toUnmodifiableList());

	static volatile List<Chapter> ORDERED = DEFAULT_ORDERED;

	static void update(ChapterDirectory directory)
	{
		ORDERED = directory.ordered;
	}

	private ChapterCatalog()
	{
	}

	static Chapter get(String name)
	{
		for (Chapter chapter : ORDERED)
		{
			if (chapter.name.equals(name))
				return chapter;
		}
		return null;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Immutable, checksum-verified chapter definitions received from the fixed Holy Empire origin. */
final class ChapterDirectory
{
	static final int MAX_GROUPS = 64;
	final List<Chapter> ordered;
	private final Map<Integer, Chapter> groupById;

	private ChapterDirectory(List<Chapter> chapters)
	{
		ordered = Collections.unmodifiableList(new ArrayList<>(chapters));
		Map<Integer, Chapter> byId = new LinkedHashMap<>();
		for (Chapter chapter : chapters)
		{
			if (chapter.groupId > 0)
				byId.put(chapter.groupId, chapter);
		}
		groupById = Collections.unmodifiableMap(byId);
	}

	int groupCount()
	{
		return groupById.size();
	}

	Chapter forGroup(int id)
	{
		return groupById.get(id);
	}

	static ChapterDirectory legacy()
	{
		List<Chapter> result = new ArrayList<>();
		int order = 0;
		for (Chapter chapter : ChapterCatalog.DEFAULT_ORDERED)
		{
			result.add(new Chapter(
				chapter.groupId, chapter.name, chapter.clanChat, chapter.iconKey, chapter.access,
				chapter.detail, order++));
		}
		return new ChapterDirectory(result);
	}

	private static String string(JsonObject record, String field, String pattern, int max)
		throws IOException
	{
		JsonElement value = record.get(field);
		rejectIf(value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString(), "Invalid chapter " + field);
		String text = value.getAsString();
		rejectIf(text.length() > max || (pattern != null && !text.matches(pattern)) ||
			text.indexOf('<') >= 0 || text.indexOf('>') >= 0 || text.indexOf('&') >= 0, "Unsafe chapter " + field);
		for (int i = 0; i < text.length(); i++)
			rejectIf(Character.isISOControl(text.charAt(i)), "Invalid chapter " + field);
		return text;
	}

	private static int integer(JsonObject record, String field, int min, int max) throws IOException
	{
		JsonElement element = record.get(field);
		rejectIf(element == null || !element.isJsonPrimitive() || !((JsonPrimitive)element).isNumber(), "Invalid chapter " + field);
		try
		{
			long number = element.getAsLong();
			rejectIf(number < min || number > max ||
				!Long.toString(number).equals(element.getAsString()), "Invalid chapter " + field);
			return (int)number;
		}
		catch (NumberFormatException | UnsupportedOperationException error)
		{
			throw new IOException("Invalid chapter " + field, error);
		}
	}

	static ChapterDirectory parse(JsonArray source, int expectedGroups) throws IOException
	{
		rejectIf(source == null || source.size() < 16 || source.size() > MAX_GROUPS + 8 ||
			expectedGroups < 16 || expectedGroups > MAX_GROUPS, "Invalid chapter directory size");
		List<Chapter> chapters = new ArrayList<>();
		Set<Integer> ids = new HashSet<>();
		Set<String> names = new HashSet<>();
		Set<String> chats = new HashSet<>();
		Set<Integer> orders = new HashSet<>();
		for (JsonElement element : source)
		{
			rejectIf(!element.isJsonObject(), "Invalid chapter directory entry");
			JsonObject row = element.getAsJsonObject();
			JsonElement group = row.get("group_id");
			int id = group == null || group.isJsonNull()
						 ? 0
						 : integer(row, "group_id", 1, Integer.MAX_VALUE);
			int order = integer(row, "order", 0, 255);
			String name = string(row, "name", "[A-Za-z0-9 _-]{1,32}", 32);
			String chat = string(row, "clan_chat", "[A-Za-z0-9 _-]{1,32}", 32);
			String icon = string(row, "icon_key", "[a-z0-9-]{1,32}", 32);
			String access = string(row, "access", null, 64);
			String detail = string(row, "detail", null, 64);
			rejectIf((id > 0 && !ids.add(id)) || !orders.add(order) ||
				!names.add(WomDirectoryClient.normalize(name)) ||
				!chats.add(WomDirectoryClient.normalize(chat)), "Duplicate chapter directory identity");
			String iconSha256 = null;
			JsonElement image = row.get("icon_sha256");
			if (image != null && !image.isJsonNull())
				iconSha256 = string(row, "icon_sha256", "[0-9a-f]{64}", 64);
			chapters.add(new Chapter(id, name, chat, icon, access, detail,
															  order, iconSha256));
		}
		rejectIf(ids.size() != expectedGroups, "Incomplete chapter directory");
		chapters.sort(Comparator.comparingInt(c -> c.order));
		return new ChapterDirectory(chapters);
	}

	JsonArray toJson()
	{
		var output = new JsonArray();
		for (Chapter chapter : ordered)
		{
			var row = new JsonObject();
			if (chapter.groupId > 0)
				row.addProperty("group_id", chapter.groupId);
			else
				row.add("group_id", JsonNull.INSTANCE);
			row.addProperty("name", chapter.name);
			row.addProperty("clan_chat", chapter.clanChat);
			row.addProperty("icon_key", chapter.iconKey);
			if (chapter.iconSha256 != null)
				row.addProperty("icon_sha256", chapter.iconSha256);
			row.addProperty("access", chapter.access);
			row.addProperty("detail", chapter.detail);
			row.addProperty("order", chapter.order);
			output.add(row);
		}
		return output;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Indexed rank lookup avoids a linear roster scan for every global search result. */
final class ChapterRankIndex
{
	private ChapterRankIndex()
	{
	}

	static Map<String, Map<String, ChapterMember>>
	build(Map<String, List<ChapterMember>> chapters)
	{
		Map<String, Map<String, ChapterMember>> indexed = new HashMap<>();
		for (Map.Entry<String, List<ChapterMember>> chapter :
			 chapters.entrySet())
		{
			Map<String, ChapterMember> names = new LinkedHashMap<>();
			for (ChapterMember member : chapter.getValue())
				names.putIfAbsent(WomDirectoryClient.normalize(member.name), member);
			indexed.put(chapter.getKey(), Collections.unmodifiableMap(names));
		}
		return Collections.unmodifiableMap(indexed);
	}

	static ChapterMember
	find(Map<String, Map<String, ChapterMember>> index, String chapter,
		 String name)
	{
		return index.getOrDefault(chapter, Collections.emptyMap())
			.get(WomDirectoryClient.normalize(name));
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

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
		rejectIf(document == null || !document.has("schema_version") ||
			document.get("schema_version").getAsInt() != 1 ||
			!document.has("group_id") ||
			document.get("group_id").getAsInt() != WOM_GROUP_ID ||
			!document.has("generated_at") ||
			document.get("generated_at").getAsLong() > now ||
			now - document.get("generated_at").getAsLong() > 3 * 3600L ||
			!document.has("members") || !document.get("members").isJsonArray(), "Enemy clan directory is unavailable or stale");
		JsonArray memberships = document.getAsJsonArray("members");
		rejectIf(memberships.size() > 10000, "Enemy clan directory too large");
		Set<String> result = new HashSet<>();
		for (JsonElement item : memberships)
		{
			rejectIf(!item.isJsonPrimitive(), "Invalid enemy clan name");
			String name = item.getAsString();
			rejectIf(BanRegistry.validName(name) == null, "Invalid enemy clan name");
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
			rejectIf(!response.isSuccessful() || response.body() == null, "Enemy directory unavailable");
			rejectIf(response.body().contentLength() > 196608, "Enemy clan directory too large");
			try (InputStream stream = response.body().byteStream())
			{
				byte[] bytes = stream.readNBytes(196609);
				rejectIf(bytes.length > 196608, "Enemy clan directory too large");
				return parse(JsonFields.parseObject(bytes));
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

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

final class RosterIndex
{
	private RosterIndex()
	{
	}

	static List<String> search(Map<String, List<String>> roster, String query)
	{
		String normalized = normalize(query);
		List<String> found = new ArrayList<>();
		for (Map.Entry<String, List<String>> e : roster.entrySet())
		{
			if (normalized.isEmpty() ||
				normalize(e.getKey()).contains(normalized))
			{
				found.add(e.getKey());
			}
		}
		found.sort(String.CASE_INSENSITIVE_ORDER);
		return found;
	}

	/**
	 * Expand name-only searches through the attested altOf information carried
	 * by WOM chapter rosters. Never infer ownership from rank, Discord role,
	 * chapter affiliation, or similar names.
	 *
	 * A group contains one main and every alternate pointing to that main.
	 * Conflicting main declarations for the same alternate are ignored.
	 * The main name can be searched even if it isn't currently on a roster,
	 * but only actual WOM-listed characters are returned.
	 */
	static List<String> searchLinked(Map<String, List<String>> roster,
		Map<String, List<ChapterMember>> chapters, String query)
	{
		String normalized = normalize(query);
		if (normalized.isEmpty() || chapters == null || chapters.isEmpty())
			return search(roster, query);

		Map<String, String> altToMain = new HashMap<>();
		Set<String> contradictory = new HashSet<>();
		for (List<ChapterMember> members : chapters.values())
		{
			if (members == null)
				continue;
			for (ChapterMember member : members)
			{
				if (!member.alt || member.altOf.isEmpty())
					continue;
				String alt = normalize(member.name);
				String main = normalize(member.altOf);
				if (alt.isEmpty() || main.isEmpty() || alt.equals(main))
					continue;
				String previous = altToMain.putIfAbsent(alt, main);
				if (previous != null && !previous.equals(main))
					contradictory.add(alt);
			}
		}
		for (String conflict : contradictory)
			altToMain.remove(conflict);
		Map<String, Set<String>> families = new HashMap<>();
		for (Map.Entry<String, String> entry : altToMain.entrySet())
		{
			Set<String> family = families.computeIfAbsent(entry.getValue(),
				ignored -> new LinkedHashSet<>());
			family.add(entry.getKey());
			family.add(entry.getValue());
		}
		Set<String> included = new HashSet<>();
		for (String name : roster.keySet())
		{
			if (normalize(name).contains(normalized))
				included.add(normalize(name));
		}
		for (Set<String> family : families.values())
		{
			if (family.stream().anyMatch(name -> name.contains(normalized)))
				included.addAll(family);
		}
		List<String> found = new ArrayList<>();
		for (String name : roster.keySet())
		{
			if (included.contains(normalize(name)))
				found.add(name);
		}
		found.sort(String.CASE_INSENSITIVE_ORDER);
		return found;
	}

	/** Keep the original WOM rank order and limit results to the selected CC. */
	static List<ChapterMember> searchChapter(
		List<ChapterMember> ranked, String query,
		Map<String, List<String>> roster,
		Map<String, List<ChapterMember>> chapters)
	{
		String needle = normalize(query);
		if (needle.isEmpty())
			return new ArrayList<>(ranked);
		Set<String> related = new HashSet<>();
		for (String name : searchLinked(roster, chapters, query))
			related.add(normalize(name));
		List<ChapterMember> result = new ArrayList<>();
		for (ChapterMember member : ranked)
		{
			if (related.contains(normalize(member.name)) ||
				normalize(member.readableRank()).contains(needle))
				result.add(member);
		}
		return result;
	}

	static List<ChapterMember>
	searchChapter(List<ChapterMember> ranked, String query)
	{
		String needle = normalize(query);
		if (needle.isEmpty())
			return new ArrayList<>(ranked);
		List<ChapterMember> found = new ArrayList<>();
		for (ChapterMember member : ranked)
		{
			if (normalize(member.name).contains(needle) ||
				normalize(member.readableRank()).contains(needle))
			{
				found.add(member);
			}
		}
		// Preserve WOM rank order when searching.
		return found;
	}

	static List<String> inClan(Map<String, List<String>> roster, String clan)
	{
		List<String> found = new ArrayList<>();
		for (Map.Entry<String, List<String>> e : roster.entrySet())
		{
			if (e.getValue().contains(clan))
				found.add(e.getKey());
		}
		found.sort(String.CASE_INSENSITIVE_ORDER);
		return found;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

final class WomDirectoryClient
{
	private static final List<String[]> LEGACY_ROWS = ChapterCatalog.FALLBACK_ROWS.stream()
		.filter(row -> Integer.parseInt(row[0]) > 0).collect(java.util.stream.Collectors.toUnmodifiableList());
	static final int[] GROUPS = LEGACY_ROWS.stream().mapToInt(row -> Integer.parseInt(row[0])).toArray();
	static final String[] CLANS = LEGACY_ROWS.stream().map(row -> row[1]).toArray(String[]::new);
	static final String[] CLAN_CHATS = LEGACY_ROWS.stream().map(row -> row[2]).toArray(String[]::new);
	private static final WomSnapshotCache SHARED_CACHE = new WomSnapshotCache();
	private static volatile Filepath cacheLocation;

	static void usePluginCache(Filepath file)
	{
		cacheLocation = file;
	}

	private static volatile boolean lastResultStale = false;

	static boolean isUsingStaleCache()
	{
		return lastResultStale;
	}

	static final class ChapterMember
	{
		final String name;
		final String rank;
		final boolean alt;
		final String altOf;

		ChapterMember(String name, String rank, boolean alt, String altOf)
		{
			this.name = name;
			this.rank = rank;
			this.alt = alt;
			this.altOf = alt && altOf != null ? altOf.trim() : "";
		}

		String altSubtitle()
		{
			return !alt ? "" : altOf.isEmpty() ? "Alt" : "Alt of " + altOf;
		}

		String readableRank()
		{
			if (rank == null || rank.trim().isEmpty())
				return "Unranked";
			String[] parts = rank.replace('_', ' ').trim().split(" ");
			var result = new StringBuilder();
			for (String part : parts)
			{
				if (part.isEmpty())
					continue;
				if (result.length() > 0)
					result.append(' ');
				if (part.equalsIgnoreCase("tzkal"))
					result.append("TzKal");
				else if (part.equalsIgnoreCase("tztok"))
				{
					result.append("TzTok");
				}
				else
				{
					result.append(Character.toUpperCase(part.charAt(0)))
						.append(part.substring(1).toLowerCase(Locale.ROOT));
				}
			}
			return result.length() == 0 ? "Unranked" : result.toString();
		}
	}

	static final class Snapshot
	{
		final Map<String, List<String>> members;
		final Map<String, List<ChapterMember>> chapters;
		final long sourceTimestampMs;
		final Set<String> publicBanHashes;
		final boolean publicBanStatusAvailable;
		final ChapterDirectory directory;

		Snapshot(Map<String, List<String>> members, Map<String, List<ChapterMember>> chapters,
				 long sourceTimestampMs, Set<String> publicBanHashes,
				 boolean publicBanStatusAvailable, ChapterDirectory directory)
		{
			this.members = members;
			this.chapters = chapters;
			this.sourceTimestampMs = sourceTimestampMs;
			this.publicBanHashes = Collections.unmodifiableSet(new HashSet<>(publicBanHashes));
			this.publicBanStatusAvailable = publicBanStatusAvailable;
			this.directory = directory;
		}

		boolean eligible(String account)
		{
			return members.containsKey(normalize(account));
		}
	}

	static String normalize(String value)
	{
		if (value == null)
			return "";
		String plain = value.replace('\u00a0', ' ');
		// RuneLite converts Jagex separators and strips non-ASCII. Never let
		// that stripping turn an invalid identity into a different account.
		if (plain.matches("[A-Za-z0-9 _-]*"))
			return Text.toJagexName(plain).toLowerCase(Locale.ROOT).replaceAll(" +", " ");
		return plain;

	}

	/** Shared validation and indexing for CDN and on-disk roster generations. */
	static final class RosterGroups
	{
		final Map<String, List<String>> members;
		final Map<String, List<ChapterMember>> chapters;

		private RosterGroups(Map<String, List<String>> members, Map<String, List<ChapterMember>> chapters)
		{
			this.members = Collections.unmodifiableMap(members);
			this.chapters = Collections.unmodifiableMap(chapters);
		}
	}

	static RosterGroups parseGroups(JsonArray groups, ChapterDirectory directory) throws IOException
	{
		int count = directory.groupCount();
		rejectIf(groups == null || groups.size() != count, "Missing WOM group");
		Map<String, Set<String>> combined = new HashMap<>();
		Map<String, List<ChapterMember>> chapters = new LinkedHashMap<>();
		Set<Integer> seen = new HashSet<>();
		for (JsonElement item : groups)
		{
			JsonObject group = item.getAsJsonObject();
			int id = group.get("id").getAsInt();
			ChapterCatalog.Chapter chapter = directory.forGroup(id);
			rejectIf(chapter == null || !seen.add(id) ||
				(group.has("clan") && !chapter.name.equals(group.get("clan").getAsString())),
				"Unexpected WOM group in central roster");
			mergeGroup(group, id, chapter.name, combined, chapters);
		}
		rejectIf(seen.size() != count || chapters.size() != count, "Incomplete WOM chapter directory");
		Map<String, List<String>> members = new HashMap<>();
		combined.forEach((name, clans) -> members.put(name,
			Collections.unmodifiableList(new ArrayList<>(clans))));
		return new RosterGroups(members, chapters);
	}

	static void mergeGroup(JsonObject body, int groupId, String chapterName,
						   Map<String, Set<String>> combined,
						   Map<String, List<ChapterMember>> chapters) throws IOException
	{
		rejectIf(!body.has("id") || body.get("id").getAsInt() != groupId, "WOM group identity mismatch");
		JsonArray list = body.getAsJsonArray("memberships");
		rejectIf(list == null || list.size() > 2000, "Invalid WOM roster");
		List<ChapterMember> chapter = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (JsonElement item : list)
		{
			JsonObject membership = item.getAsJsonObject();
			JsonObject player = membership.getAsJsonObject("player");
			rejectIf(player == null, "Invalid WOM member");
			String name = player.has("displayName") && !player.get("displayName").isJsonNull()
							  ? player.get("displayName").getAsString()
							  : player.get("username").getAsString();
			String key = normalize(name);
			rejectIf(!key.matches("[a-z0-9 ]{1,12}") || !seen.add(key), "Invalid RuneScape name");
			combined.computeIfAbsent(key, k -> new TreeSet<>()).add(chapterName);
			String rank = JsonFields.optionalString(membership, "role", "unranked");
			// Alt membership comes from the signed central roster snapshot,
			// never from a Discord role or a RuneLite client-side claim.
			boolean alt = membership.has("alt") && membership.get("alt").isJsonPrimitive()
				&& membership.getAsJsonPrimitive("alt").isBoolean()
				&& membership.getAsJsonPrimitive("alt").getAsBoolean();
			String altOf = "";
			if (membership.has("altOf") && !membership.get("altOf").isJsonNull())
			{
				rejectIf(!alt || !membership.get("altOf").isJsonPrimitive() ||
					!membership.getAsJsonPrimitive("altOf").isString(), "Invalid alt main account label");
				altOf = membership.get("altOf").getAsString().trim();
				rejectIf(!altOf.matches("[A-Za-z0-9 _-]{1,12}") ||
					normalize(name).equals(normalize(altOf)), "Invalid alt main account name");
			}
			chapter.add(new ChapterMember(name, rank, alt, altOf));
		}
		// Explicit Emperor display precedence, then original owner precedence;
		// retain WOM's relative order for every other member.
		chapter.sort(Comparator.comparingInt(m
											 -> RankDisplay.isEmperor(m.name) ? 0
												: m.rank.equalsIgnoreCase("owner")		? 1
																						: 2));
		chapters.put(chapterName, Collections.unmodifiableList(chapter));
	}

	static Snapshot fetch(OkHttpClient http) throws Exception
	{
		return fetchFromCentral(http, false);
	}

	/** Equipment-triggered refresh bypasses our local TTL, never WOM itself. */
	static Snapshot fetchFreshForVexillum(OkHttpClient http) throws Exception
	{
		return fetchFromCentral(http, true);
	}

	private static Snapshot fetchFromCentral(OkHttpClient http, boolean force) throws Exception
	{
		Filepath cachePath = cacheLocation;
		rejectIf(cachePath == null, "Holy Empire plugin data directory unavailable");
		WomSnapshotCache.Result result =
			SHARED_CACHE.get(System.currentTimeMillis(), cachePath,
							 () -> fetchCentralOnly(RosterEndpoint.baseUrl(), http), force);
		lastResultStale = result.stale;
		return result.snapshot;
	}

	/** Public clients use the CDN only. Never shift CDN outage load onto WOM. */
	static Snapshot fetchCentralOnly(String base, OkHttpClient http) throws Exception
	{
		rejectIf(base == null || base.trim().isEmpty(), "Holy Empire public roster CDN endpoint is not configured");
		return CentralRosterClient.fetch(base, http);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Private local cache of PUBLIC WOM rosters, not an identity-verification mechanism. */
final class WomSnapshotCache
{
	private static final Logger LOG = LoggerFactory.getLogger(WomSnapshotCache.class);

	static final long FRESH_MS = 30L * 60 * 1000;
	static final long MAX_STALE_MS = 24L * 60 * 60 * 1000;
	static final long FAILURE_BACKOFF_MS = 10L * 60 * 1000;
	static final int FILE_LIMIT = 5 * 1024 * 1024;
	interface Fetcher
	{
		WomDirectoryClient.Snapshot load() throws Exception;
	}

	static final class Result
	{
		final WomDirectoryClient.Snapshot snapshot;
		final boolean stale;

		Result(WomDirectoryClient.Snapshot snapshot, boolean stale)
		{
			this.snapshot = snapshot;
			this.stale = stale;
		}
	}

	private WomDirectoryClient.Snapshot cached;
	private long fetchedAt;
	private long retryAt;
	private boolean diskChecked;

	synchronized Result get(long now, Filepath path, Fetcher fetcher) throws Exception
	{
		return get(now, path, fetcher, false);
	}

	synchronized Result get(long now, Filepath path, Fetcher fetcher, boolean force)
		throws Exception
	{
		if (!diskChecked)
		{
			diskChecked = true;
			read(path, now);
		}
		long age = now - fetchedAt;
		if (!force && cached != null && age >= 0 && age < FRESH_MS)
			return new Result(cached, false);
		if (now < retryAt)
		{
			if (cached != null && age >= 0 && age < MAX_STALE_MS)
				return new Result(cached, true);
			throw new IOException("WOM request cooldown active");
		}
		try
		{
			WomDirectoryClient.Snapshot current = fetcher.load();
			rejectIf(current == null || current.members.isEmpty() ||
				current.chapters.size() != current.directory.groupCount(), "Incomplete WOM roster snapshot");
			cached = current;
			fetchedAt = current.sourceTimestampMs > 0 ? current.sourceTimestampMs : now;
			retryAt = 0;
			try
			{
				write(path, current, fetchedAt);
			}
			catch (Exception writeError)
			{
				// Disk-cache failure does not invalidate fresh remote data.
				LOG
					.warn("Could not persist public WOM roster cache", writeError);
			}
			return new Result(current, false);
		}
		catch (Exception failure)
		{
			// All client roster fetches use the fixed public CDN and share
			// the same conservative retry delay. There are no client WOM
			// API requests or WOM-specific rate-limit exceptions.
			long delay = FAILURE_BACKOFF_MS;
			retryAt = now + delay;
			LOG
				.warn("WOM roster refresh failed; retry in at least {} seconds: {}", delay / 1000,
					  failure.toString());
			if (cached != null && age >= 0 && age < MAX_STALE_MS)
				return new Result(cached, true);
			throw failure;
		}
	}

	private void read(Filepath path, long now)
	{
		try
		{
			if (!path.isFile() || path.size() > FILE_LIMIT)
				return;
			byte[] bytes;
			try (FileChannel input =
					 path.openFileChannel(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))
			{
				long size = input.size();
				if (size < 1 || size > FILE_LIMIT)
					return;
				ByteBuffer buffer = ByteBuffer.allocate((int)size);
				while (buffer.hasRemaining())
				{
					if (input.read(buffer) < 0)
						return;
				}
				bytes = buffer.array();
			}
			JsonObject document =
				JsonFields.parseObject(bytes);
			// Schema 2 silently discarded verified alt/altOf fields when
			// persisted. Reject it so old caches cannot lose main-account
			// attribution after restart; refresh from the public CDN only.
			if (document.get("schema").getAsInt() != 3)
				return;
			// Old disk caches cannot supply nonmember ban warnings. Fetch the
			// upgraded manifest once rather than appearing silently clear for hours.
			if (!document.has("publicBanWarningsAvailable"))
				return;
			long timestamp = document.get("fetchedAt").getAsLong();
			if (timestamp > now || now - timestamp > MAX_STALE_MS)
				return;
			JsonArray groups = document.getAsJsonArray("groups");
			if (groups == null)
				return;
			ChapterDirectory directory =
				ChapterDirectory.parse(document.getAsJsonArray("directory"), groups.size());
			WomDirectoryClient.RosterGroups roster = WomDirectoryClient.parseGroups(groups, directory);
			Set<String> publicHashes = new HashSet<>();
			boolean warningAvailable = JsonFields.flag(document, "publicBanWarningsAvailable");
			if (warningAvailable)
			{
				JsonArray digests = document.getAsJsonArray("publicBanDigests");
				if (digests == null || digests.size() > 5000)
					return;
				for (JsonElement item : digests)
				{
					String digest = item.getAsString();
					if (!digest.matches("[0-9a-f]{64}") || !publicHashes.add(digest))
						return;
				}
			}
			cached = new WomDirectoryClient.Snapshot(
				roster.members, roster.chapters,
				timestamp, publicHashes, warningAvailable, directory);
			fetchedAt = timestamp;
		}
		catch (Exception error)
		{
			// Corrupt/incompatible local data is ignored; the live WOM path is authoritative.
			LOG
				.debug("Ignoring unreadable WOM roster cache: {}", error.toString());
		}
	}

	private void write(Filepath path, WomDirectoryClient.Snapshot snapshot, long now)
		throws IOException
	{
		var document = new JsonObject();
		document.addProperty("schema", 3);
		document.add("directory", snapshot.directory.toJson());
		document.addProperty("fetchedAt", now);
		var groups = new JsonArray();
		for (ChapterCatalog.Chapter chapter : snapshot.directory.ordered)
		{
			if (!chapter.hasWomRoster())
				continue;
			List<ChapterMember> roster = snapshot.chapters.get(chapter.name);
			rejectIf(roster == null || roster.isEmpty(), "Missing WOM chapter");
			var group = new JsonObject();
			group.addProperty("id", chapter.groupId);
			var memberships = new JsonArray();
			for (ChapterMember member : roster)
			{
				var item = new JsonObject();
				var player = new JsonObject();
				player.addProperty("displayName", member.name);
				item.add("player", player);
				item.addProperty("role", member.rank);
				if (member.alt)
				{
					item.addProperty("alt", true);
					if (!member.altOf.isEmpty())
						item.addProperty("altOf", member.altOf);
				}
				memberships.add(item);
			}
			group.add("memberships", memberships);
			groups.add(group);
		}
		document.add("groups", groups);
		document.addProperty("publicBanWarningsAvailable", snapshot.publicBanStatusAvailable);
		if (snapshot.publicBanStatusAvailable)
		{
			var digests = new JsonArray();
			for (String hash : new TreeSet<>(snapshot.publicBanHashes))
				digests.add(hash);
			document.add("publicBanDigests", digests);
		}
		byte[] bytes = document.toString().getBytes(StandardCharsets.UTF_8);
		rejectIf(bytes.length > FILE_LIMIT, "WOM cache exceeds size limit");
		path.getParent().createDirectories();
		AtomicPluginFile.write(path.getParent(), path, bytes, "holy-empire-cache-", false);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Cross-checks the actual primary clan settings against a configured WOM chapter.
 * Guest-clan channel membership is not sufficient. No clan roster is uploaded.
 */
final class InGameClanVerifier
{
	private InGameClanVerifier()
	{
	}

	static String recognizedChapter(String name)
	{
		String target = normalize(name);
		if (target.isEmpty())
			return "";
		for (ChapterCatalog.Chapter chapter : ChapterCatalog.ORDERED)
		{
			if (chapter.hasWomRoster() &&
				(target.equals(normalize(chapter.name)) ||
				 target.equals(normalize(chapter.clanChat))))
				return chapter.name;
		}
		return "";
	}

	static String matchingChapter(String clanName, String account, Iterable<String> memberNames)
	{
		String chapter = recognizedChapter(clanName);
		String expected = normalize(account);
		if (chapter.isEmpty() || expected.isEmpty() || memberNames == null)
			return "";
		for (String memberName : memberNames)
		{
			if (expected.equals(normalize(memberName)))
				return chapter;
		}
		return "";
	}

	/** Call on the RuneLite game thread only; unavailable or incomplete data denies access. */
	static String chapterFor(ClanSettings settings, String account)
	{
		if (settings == null)
			return "";
		String expected = normalize(account);
		if (expected.isEmpty())
			return "";
		try
		{
			String chapter = recognizedChapter(settings.getName());
			if (chapter.isEmpty())
				return "";
			// A name index may be unavailable during initial clan loading.
			// Keep the full native member list as an independent fallback.
			try
			{
				ClanMember direct = settings.findMember(account);
				if (direct != null &&
					expected.equals(normalize(direct.getName())))
					return chapter;
			}
			catch (RuntimeException indexUnavailable)
			{
				// Fall back to the actual game member list, not WOM.
			}
			List<ClanMember> members = settings.getMembers();
			if (members == null)
				return "";
			for (ClanMember member : members)
			{
				if (member != null &&
					expected.equals(normalize(member.getName())))
					return chapter;
			}
		}
		catch (RuntimeException unavailable)
		{
			// A clan roster may disappear while the game changes state.
		}
		return "";
	}
}

/**
 * Generation-checked session: WOM roster determines membership; native clan authorizes officer
 * operations.
 */
final class EmpireSession
{
	private String account = "";
	private String nativeChapter = "";
	private long generation;
	private Map<String, List<String>> roster = emptyMap();
	private Map<String, List<ChapterMember>> chapters = emptyMap();
	private Map<String, ChapterMember> rankIndex = emptyMap();
	private Set<String> publicBanHashes = Collections.emptySet();
	private boolean publicBanStatusAvailable;
	private boolean eligible;

	synchronized boolean observe(String name, String chapter)
	{
		String next = normalize(name);
		String nextChapter = next.isEmpty() ? "" : InGameClanVerifier.recognizedChapter(chapter);
		if (next.equals(account) && nextChapter.equals(nativeChapter))
			return false;
		account = next;
		nativeChapter = nextChapter;
		generation++;
		clear();
		return true;
	}

	private void clear()
	{
		eligible = false;
		roster = emptyMap();
		chapters = emptyMap();
		rankIndex = emptyMap();
		publicBanHashes = Collections.emptySet();
		publicBanStatusAvailable = false;
	}

	synchronized String account()
	{
		return account;
	}

	synchronized String nativeChapter()
	{
		return nativeChapter;
	}

	synchronized long generation()
	{
		return generation;
	}

	synchronized boolean publish(String expected, long expectedGeneration,
								 WomDirectoryClient.Snapshot data)
	{
		if (expectedGeneration != generation || !account.equals(expected))
			return false;
		ChapterCatalog.update(data.directory);
		List<String> chaptersForAccount = data.members.get(account);
		eligible = chaptersForAccount != null && !chaptersForAccount.isEmpty();
		roster = eligible ? data.members : emptyMap();
		chapters = eligible ? data.chapters : emptyMap();
		publicBanHashes = eligible ? data.publicBanHashes : Collections.emptySet();
		publicBanStatusAvailable = eligible && data.publicBanStatusAvailable;
		if (eligible)
		{
			Map<String, ChapterMember> index = new HashMap<>();
			for (ChapterCatalog.Chapter chapter : ChapterCatalog.ORDERED)
			{
				for (ChapterMember member :
					 chapters.getOrDefault(chapter.name, Collections.emptyList()))
				{
					index.putIfAbsent(normalize(member.name), member);
				}
			}
			rankIndex = Collections.unmodifiableMap(index);
		}
		else
			rankIndex = emptyMap();
		return true;
	}

	synchronized boolean invalidate(String expected, long expectedGeneration)
	{
		if (expectedGeneration != generation || !account.equals(expected))
			return false;
		clear();
		return true;
	}

	synchronized Map<String, List<ChapterMember>> chaptersFor(String current)
	{
		return eligible && account.equals(normalize(current))
			? chapters
			: emptyMap();
	}

	synchronized ChapterMember rankFor(String name)
	{
		return eligible ? rankIndex.get(normalize(name)) : null;
	}

	synchronized boolean isEligible()
	{
		return eligible;
	}

	synchronized boolean publicBanWarningAvailable(String current)
	{
		return eligible && account.equals(normalize(current)) &&
			publicBanStatusAvailable;
	}

	synchronized boolean publicBanWarningMatch(String current, String name)
	{
		return eligible && account.equals(normalize(current)) &&
			PublicBanWarnings.matches(name, publicBanHashes, roster);
	}

	synchronized Set<String> publicBanHashesFor(String current)
	{
		return eligible && account.equals(normalize(current))
			? publicBanHashes
			: Collections.emptySet();
	}

	/** Captures the account and generation atomically before an asynchronous operation. */
	synchronized BooleanSupplier eligibilityFence()
	{
		String expected = account;
		long expectedGeneration = generation;
		return () -> eligibleFor(expected, expectedGeneration);
	}

	synchronized boolean eligibleFor(String expected, long expectedGeneration)
	{
		return eligible && generation == expectedGeneration && account.equals(expected);
	}

	synchronized Map<String, List<String>> rosterFor(String current)
	{
		return eligible && account.equals(normalize(current))
			? roster
			: emptyMap();
	}
}

/** Read the shared server cache; never call WOM directly from every RuneLite user. */
final class WomAchievementsClient
{
	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Achievement
	{
		final String player, description, chapter;
		final long createdAt;


		@Override public boolean equals(Object value)
		{
			if (!(value instanceof Achievement))
				return false;
			Achievement a = (Achievement)value;
			return player.equals(a.player) && description.equals(a.description) &&
				chapter.equals(a.chapter) && createdAt == a.createdAt;
		}

		@Override public int hashCode()
		{
			return Objects.hash(player, description, chapter, createdAt);
		}
	}

	static final class Snapshot
	{
		final long generatedAt;
		final List<Achievement> entries;

		Snapshot(long generatedAt, List<Achievement> entries)
		{
			this.generatedAt = generatedAt;
			this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
		}
	}


	static Snapshot fetch(OkHttpClient http, Filepath cache) throws IOException
	{
		String origin = ChapterEventsClient.origin();
		rejectIf(!ChapterEventsClient.acceptedChapterOrigin(origin), "Untrusted WOM achievement origin");
		Request request = new Request.Builder()
							  .url(origin + "/v1/empire-comms/achievements")
							  .header("Accept", "application/json")
							  .get()
							  .build();
		OkHttpClient bounded = BoundedHttp.client(http, 5, 8);
		try (Response response = bounded.newCall(request).execute())
		{
			rejectIf(response.code() != 200 || !response.header("Content-Type", "")
											   .toLowerCase(Locale.ROOT)
											   .startsWith("application/json"), "WOM achievements temporarily unavailable");
			ResponseBody body = response.body();
			rejectIf(body == null || body.contentLength() > 64_000, "WOM achievements too large");
			byte[] payload;
			try (InputStream stream = body.byteStream())
			{
				payload = stream.readNBytes(64_001);
			}
			rejectIf(payload.length > 64_000, "WOM achievements too large");
			Snapshot result = parse(payload, Instant.now());
			if (cache != null)
			{
				try
				{
					writeCached(cache, payload);
				}
				catch (Exception ignored)
				{
					// A read-only filesystem must never break fresh news.
				}
			}
			return result;
		}
	}

	/** This feed is PUBLIC news, not an identity/permission cache. */
	static Snapshot readCached(Filepath cache) throws IOException
	{
		if (cache == null || !cache.isFile() || cache.size() < 1 || cache.size() > 64_000)
			return null;
		try (FileChannel input =
				 cache.openFileChannel(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))
		{
			long size = input.size();
			if (size < 1 || size > 64_000)
				return null;
			ByteBuffer bytes = ByteBuffer.allocate((int)size);
			while (bytes.hasRemaining())
			{
				if (input.read(bytes) < 0)
					return null;
			}
			// Time checks and 24-hour filtering are identical to HTTP data.
			return parse(bytes.array(), Instant.now());
		}
	}

	static void writeCached(Filepath cache, byte[] validated) throws IOException
	{
		rejectIf(cache == null || validated == null || validated.length < 1 || validated.length > 64_000, "Invalid WOM achievement cache");
		cache.getParent().createDirectories();
		AtomicPluginFile.write(cache.getParent(), cache, validated, "holy-empire-achievements-", false);
	}

	private static String text(JsonObject doc, String key, int limit, String pattern)
		throws IOException
	{
		JsonElement value = doc.get(key);
		rejectIf(value == null || !value.isJsonPrimitive(), "Invalid WOM achievement text");
		String result = value.getAsString();
		rejectIf(result.isEmpty() || result.length() > limit || !result.matches(pattern), "Invalid WOM achievement text");
		return result;
	}

	static Snapshot parse(byte[] bytes, Instant current) throws IOException
	{
		try
		{
			JsonObject doc =
				JsonFields.parseObject(bytes);
			rejectIf(doc.get("schema_version").getAsInt() != 1 ||
				!"holy-empire-wom-achievements".equals(doc.get("kind").getAsString()) ||
				doc.get("window_hours").getAsInt() != 24, "Unsupported WOM achievements feed");
			long now = current.getEpochSecond();
			long generated = doc.get("generated_at").getAsLong();
			rejectIf(generated > now + 300 || generated < now - 7200, "WOM achievements feed stale");
			JsonArray entries = doc.getAsJsonArray("entries");
			rejectIf(entries == null || entries.size() > 120, "WOM achievements list malformed");
			List<Achievement> output = new ArrayList<>();
			Set<String> dedup = new HashSet<>();
			for (JsonElement element : entries)
			{
				JsonObject row = element.getAsJsonObject();
				String player = text(row, "player", 12, "[A-Za-z0-9 _-]+");
				String description = text(row, "achievement", 110, "[^<>\\p{Cntrl}]+");
				String chapter = text(row, "chapter", 32, "[A-Za-z0-9 _-]+");
				long created = row.get("created_at").getAsLong();
				if (created < now - 86400 || created > now + 300)
					continue;
				String key = player + "|" + description + "|" + created;
				if (dedup.add(key))
					output.add(new Achievement(player, description, chapter, created));
			}
			output.sort((a, b) -> Long.compare(b.createdAt, a.createdAt));
			return new Snapshot(generated, output);
		}
		catch (IOException error)
		{
			throw error;
		}
		catch (RuntimeException error)
		{
			throw new IOException("Malformed WOM achievements feed", error);
		}
	}
}

/**
 * Public chapter art only: immutable SHA-256 URLs at the source-defined Holy Empire
 * origin. No downloaded URL, redirect, or unbounded image can influence requests.
 * File I/O, image decoding and HTTP must run on the background image worker.
 */
final class RemoteChapterImages
{
	static final int MAX_BYTES = 128 * 1024;
	static final int MAX_DIMENSION = 256;
	static final long RETRY_DELAY_MS = 60L * 60 * 1000;
	private static final byte[] PNG_SIGNATURE = {(byte)137, 80, 78, 71, 13, 10, 26, 10};

	private final OkHttpClient http;
	private final Filepath cacheDir;
	private final Map<String, Icon> verified = new ConcurrentHashMap<>();
	private final Map<String, Long> retryAfter = new HashMap<>();
	private volatile Map<String, String> active = Collections.emptyMap();

	RemoteChapterImages(OkHttpClient http, Filepath cacheDir)
	{
		this.http = BoundedHttp.client(http, 5, 8);
		this.cacheDir = cacheDir;
	}

	void useDirectory(ChapterDirectory directory)
	{
		Map<String, String> revisions = new HashMap<>();
		for (ChapterCatalog.Chapter chapter : directory.ordered)
		{
			if (chapter.iconSha256 != null && chapter.iconSha256.matches("[0-9a-f]{64}"))
				revisions.put(chapter.name, chapter.iconSha256);
		}
		active = Collections.unmodifiableMap(revisions);
	}

	Icon iconForHash(String digest)
	{
		return digest == null ? null : verified.get(digest);
	}

	/** One fetch for a given digest, even if several chapters reuse the artwork. */
	boolean loadMissing()
	{
		boolean changed = false;
		Set<String> digests = new HashSet<>(active.values());
		for (String digest : digests)
		{
			if (verified.containsKey(digest))
				continue;
			long now = System.currentTimeMillis();
			if (now < retryAfter.getOrDefault(digest, 0L))
				continue;
			try
			{
				byte[] bytes = loadDisk(digest);
				if (bytes == null)
				{
					bytes = download(digest);
					persist(digest, bytes);
				}
				verified.put(digest, decode(bytes));
				retryAfter.remove(digest);
				changed = true;
			}
			catch (Exception invalid)
			{
				retryAfter.put(digest, now + RETRY_DELAY_MS);
				org.slf4j.LoggerFactory.getLogger(RemoteChapterImages.class)
					.debug("Unable to load verified chapter artwork {}; using bundled icon",
						   digest);
			}
		}
		return changed;
	}

	static boolean isAllowedImageOrigin(URL url)
	{
		if ("https".equalsIgnoreCase(url.getProtocol()) &&
			"roster.holyempireosrs.cc".equalsIgnoreCase(url.getHost()) &&
			(url.getPort() == -1 || url.getPort() == 443))
			return true;
		return false;
	}

	private byte[] download(String digest) throws IOException
	{
		// The URI suffix is built locally using a validated digest, never a URL
		// obtained from a remote chapter record.
		URL url = CentralRosterClient.url(RosterEndpoint.baseUrl(), "/v2/icons/" + digest + ".png");
		rejectIf(!isAllowedImageOrigin(url), "Chapter artwork must stay on the Holy Empire origin");
		Request request = new Request.Builder()
							  .url(url)
							  .get()
							  .header("Accept", "image/png")
							  .header("User-Agent", "HolyEmpire-RuneLite/0.5")
							  .build();
		try (Response response = http.newCall(request).execute())
		{
			rejectIf(response.code() != 200 || response.body() == null, "Chapter artwork unavailable: HTTP " + response.code());
			ResponseBody body = response.body();
			rejectIf(body.contentLength() > MAX_BYTES || body.contentType() == null ||
				!"image/png".equals(body.contentType().toString().split(";")[0]), "Unexpected chapter artwork type or length");
			try (InputStream input = body.byteStream())
			{
				byte[] bytes = input.readNBytes(MAX_BYTES + 1);
				rejectIf(bytes.length > MAX_BYTES || !matchesDigest(bytes, digest), "Chapter artwork failed integrity check");
				decode(bytes); // Validate before persisting any remotely supplied image.
				return bytes;
			}
		}
	}

	private static boolean matchesDigest(byte[] bytes, String digest) throws IOException
	{
		try
		{
			byte[] actual = MessageDigest.getInstance("SHA-256").digest(bytes);
			return BaseEncoding.base16().lowerCase().encode(actual).equals(digest);
		}
		catch (java.security.NoSuchAlgorithmException impossible)
		{
			throw new IOException("SHA-256 unavailable", impossible);
		}
	}

	static Icon decode(byte[] bytes) throws IOException
	{
		rejectIf(bytes.length < 33 || bytes.length > MAX_BYTES ||
			!Arrays.equals(Arrays.copyOf(bytes, PNG_SIGNATURE.length), PNG_SIGNATURE) ||
			bytes[12] != 'I' || bytes[13] != 'H' || bytes[14] != 'D' || bytes[15] != 'R', "Chapter image must be a bounded PNG");
		int width = ByteBuffer.wrap(bytes, 16, 4).getInt();
		int height = ByteBuffer.wrap(bytes, 20, 4).getInt();
		rejectIf(width < 1 || width > MAX_DIMENSION || height < 1 || height > MAX_DIMENSION, "Chapter image dimensions exceed limit");
		BufferedImage png = ImageIO.read(new ByteArrayInputStream(bytes));
		rejectIf(png == null || png.getWidth() != width || png.getHeight() != height, "Unreadable chapter PNG");
		var square = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = square.createGraphics();
		double ratio = Math.min(1.0, Math.min(32.0 / width, 32.0 / height));
		int scaledWidth = Math.max(1, (int)Math.round(width * ratio));
		int scaledHeight = Math.max(1, (int)Math.round(height * ratio));
		graphics.drawImage(png, (32 - scaledWidth) / 2, (32 - scaledHeight) / 2, scaledWidth,
						   scaledHeight, null);
		graphics.dispose();
		return new ImageIcon(square);
	}

	private byte[] loadDisk(String digest) throws IOException
	{
		Filepath path = cacheDir.joinSegment(digest + ".png");
		if (!path.isFile() || path.size() > MAX_BYTES || path.size() < 33)
			return null;
		try
		{
			byte[] bytes;
			try (FileChannel channel =
					 path.openFileChannel(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))
			{
				if (channel.size() > MAX_BYTES || channel.size() < 33)
					return null;
				ByteBuffer buffer = ByteBuffer.allocate((int)channel.size());
				while (buffer.hasRemaining())
				{
					if (channel.read(buffer) < 0)
						return null;
				}
				bytes = buffer.array();
			}
			if (!matchesDigest(bytes, digest))
				return null;
			decode(bytes);
			return bytes;
		}
		catch (IOException invalid)
		{
			return null; // Corrupt local entries cannot bypass remote integrity checks.
		}
	}

	private void persist(String digest, byte[] bytes)
	{
		try
		{
			cacheDir.createDirectories();
			Filepath target = cacheDir.joinSegment(digest + ".png");
			Filepath temporary = cacheDir.createTempFile("holy-empire-icon-", ".tmp");
			try
			{
				temporary.write(bytes, StandardOpenOption.WRITE,
								StandardOpenOption.TRUNCATE_EXISTING);
				try
				{
					temporary.moveTo(target, StandardCopyOption.ATOMIC_MOVE,
									 StandardCopyOption.REPLACE_EXISTING);
				}
				catch (AtomicMoveNotSupportedException notAtomic)
				{
					temporary.moveTo(target, StandardCopyOption.REPLACE_EXISTING);
				}
			}
			finally
			{
				temporary.deleteIfExists();
			}
		}
		catch (IOException notWritable)
		{
			// The display still uses the verified in-memory image if the local
			// disk cache cannot be written. Never crash the RuneLite client.
		}
	}
}
