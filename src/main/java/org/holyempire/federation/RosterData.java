/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.api.clan.ClanMember;
import net.runelite.api.clan.ClanSettings;
import net.runelite.client.util.Filepath;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.holyempire.federation.ChapterCatalog.Chapter;
import org.holyempire.federation.WomDirectoryClient.ChapterMember;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static java.util.Collections.emptyMap;
import static java.util.Collections.emptySet;
import static java.util.Collections.unmodifiableMap;
import static org.holyempire.federation.JsonFields.requiredInt;
import static org.holyempire.federation.JsonFields.requiredLong;
import static org.holyempire.federation.JsonFields.requiredString;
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
		String root = BoundedHttp.stripTrailingSlashes(base);
		return new URL(root + suffix);
	}

	private static byte[] read(URL url, int limit, OkHttpClient http) throws IOException
	{
		// Clone RuneLite's injected client to retain its TLS/platform integration,
		// while preventing redirects to another host (including the private API).
		Request request = new Request.Builder()
							  .url(url)
							  .get()
							  .header("Accept", "application/json, application/gzip")
							  .header("User-Agent", "HolyEmpire-RuneLite/0.5")
							  .build();
		try (Response response = BoundedHttp.execute(http, 5, 8, request))
		{
			BoundedHttp.requireOk(response, "Holy Empire CDN returned HTTP ", "");
			return BoundedHttp.read(response.body(), limit,
				"Central roster response too large");
		}
	}

	private static boolean validSnapshotPath(String path, String digest)
	{
		return ValidationChecks.hex64(digest) && path.equals("snapshots/" + digest + ".json.gz");
	}

	private static JsonObject readVerifiedSnapshot(URL url, String digest, int size,
		int compressedLimit, int expandedLimit, String checksumError, String sizeError,
		OkHttpClient http) throws IOException
	{
		byte[] compressed = read(url, compressedLimit, http);
		rejectIf(compressed.length != size || !ValidationChecks.sha256Matches(compressed, digest), checksumError);
		try (InputStream zipped = new GZIPInputStream(new ByteArrayInputStream(compressed)))
		{
			byte[] json = zipped.readNBytes(expandedLimit + 1);
			rejectIf(json.length > expandedLimit, sizeError);
			return JsonFields.parseObject(json);
		}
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
		String path = requiredString(manifest, "warning_path");
		String digest = requiredString(manifest, "warning_sha256");
		int size = requiredInt(manifest, "warning_size");
		rejectIf(!validSnapshotPath(path, digest) || size < 20 || size > 512_000, "Invalid nonmember warning metadata");
		JsonObject payload = readVerifiedSnapshot(url(base, "/v1/" + path), digest, size,
			512_000, 512_000, "Nonmember warning feed failed checksum verification",
			"Nonmember warning feed too large", http);
		rejectIf(requiredInt(payload, "schema_version") != 1 ||
			!"nonmember-ban-warnings".equals(requiredString(payload, "kind")) ||
			!rosterDigest.equals(requiredString(payload, "roster_sha256")) ||
			requiredLong(payload, "generated_at") != rosterTime, "Nonmember warning data does not match WOM roster");
		return parseWarningDigests(payload.getAsJsonArray("digests"));
	}

	static Set<String> parseWarningDigests(JsonArray entries) throws IOException
	{
		rejectIf(entries == null || entries.size() > 5000, "Invalid warning index");
		Set<String> hashes = new HashSet<>();
		for (JsonElement item : entries)
		{
			String value = item.getAsString();
			rejectIf(!ValidationChecks.hex64(value) || !hashes.add(value), "Invalid or repeated warning entry");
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
		return JsonFields.parseObject(read(url(base, "/v" + version + "/manifest.json"), MAX_MANIFEST, http));
	}

	private static WomDirectoryClient.Snapshot fetchVersion(String base, OkHttpClient http,
															int version) throws Exception
	{
		JsonObject manifest = readManifest(base, http, version);
		rejectIf(requiredInt(manifest, "schema_version") != version, "Unexpected central roster schema version");
		int count = requiredInt(manifest, "group_count");
		rejectIf((version == 1 && count != WomDirectoryClient.GROUPS.length) ||
			(version == 2 && (count < 16 || count > ChapterDirectory.MAX_GROUPS)), "Unexpected central roster schema group count");
		long asOf = requiredLong(manifest, "generated_at");
		long now = System.currentTimeMillis() / 1000;
		rejectIf(asOf > now + 120 || now - asOf < 0 || now - asOf > MAX_AGE_SEC, "Central roster too old or in future");
		String path = requiredString(manifest, "path");
		String digest = requiredString(manifest, "sha256");
		rejectIf(!validSnapshotPath(path, digest), "Invalid central roster manifest");
		JsonObject data = readVerifiedSnapshot(url(base, "/v" + version + "/" + path), digest,
			requiredInt(manifest, "size"), MAX_COMPRESSED, MAX_UNCOMPRESSED,
			"Central roster integrity mismatch", "Uncompressed roster too large", http);
		rejectIf(requiredInt(data, "schema_version") != version ||
			requiredLong(data, "generated_at") != asOf ||
			requiredInt(data, "group_count") != count, "Central roster metadata mismatch");
		ChapterDirectory directory =
			version == 2 ? ChapterDirectory.parse(data.getAsJsonArray("chapters"), count)
						 : ChapterDirectory.legacy();
		JsonArray groups = data.getAsJsonArray("groups");
		rejectIf(groups == null || groups.size() != count || directory.groupCount() != count, "Missing WOM group");
		WomDirectoryClient.RosterGroups roster = WomDirectoryClient.parseGroups(groups, directory);
		Set<String> publicHashes = emptySet();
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
				rejectIf(requiredInt(warningManifest, "schema_version") != 1 ||
					requiredLong(warningManifest, "generated_at") != asOf, "Unmatched legacy warning generation");
				warningDigest = requiredString(warningManifest, "sha256");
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
			LoggerFactory.getLogger(CentralRosterClient.class)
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
		.sorted(Comparator.comparingInt(row -> Integer.parseInt(row[6])))
		.map(row -> new Chapter(Integer.parseInt(row[0]), row[1], row[2], row[3], row[4], row[5], 0))
		.collect(Collectors.toUnmodifiableList());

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
		groupById = unmodifiableMap(byId);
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
				!names.add(normalize(name)) ||
				!chats.add(normalize(chat)), "Duplicate chapter directory identity");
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
				names.putIfAbsent(member.nameKey, member);
			indexed.put(chapter.getKey(), unmodifiableMap(names));
		}
		return unmodifiableMap(indexed);
	}

	static ChapterMember
	find(Map<String, Map<String, ChapterMember>> index, String chapter,
		 String name)
	{
		return index.getOrDefault(chapter, emptyMap())
			.get(normalize(name));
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
			requiredInt(document, "schema_version") != 1 ||
			!document.has("group_id") ||
			requiredInt(document, "group_id") != WOM_GROUP_ID ||
			!document.has("generated_at") ||
			requiredLong(document, "generated_at") > now ||
			now - requiredLong(document, "generated_at") > 3 * 3600L ||
			!document.has("members") || !document.get("members").isJsonArray(), "Enemy clan directory is unavailable or stale");
		JsonArray memberships = document.getAsJsonArray("members");
		rejectIf(memberships.size() > 10000, "Enemy clan directory too large");
		Set<String> result = new HashSet<>();
		for (JsonElement item : memberships)
		{
			rejectIf(!item.isJsonPrimitive(), "Invalid enemy clan name");
			String name = item.getAsString();
			rejectIf(BanRegistry.validName(name) == null, "Invalid enemy clan name");
			result.add(normalize(name));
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
			try
			{
				byte[] bytes = BoundedHttp.read(response.body(), 196608, "Enemy clan directory too large");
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
			members.contains(normalize(name));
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

	/**
	 * Index only server-attested altOf declarations. Conflicting links are
	 * ignored; rank, Discord role and similar names are not ownership proof.
	 * The panel rebuilds this immutable index only on roster replacement.
	 */
	static Map<String, String> altLinks(Map<String, List<ChapterMember>> chapters)
	{
		if (chapters == null || chapters.isEmpty())
			return emptyMap();
		Map<String, String> links = new HashMap<>();
		Set<String> contradictory = new HashSet<>();
		for (List<ChapterMember> members : chapters.values())
		{
			if (members == null)
				continue;
			for (ChapterMember member : members)
			{
				if (!member.alt || member.altOf.isEmpty())
					continue;
				String alt = member.nameKey;
				String main = normalize(member.altOf);
				if (alt.isEmpty() || main.isEmpty() || alt.equals(main))
					continue;
				String previous = links.putIfAbsent(alt, main);
				if (previous != null && !previous.equals(main))
					contradictory.add(alt);
			}
		}
		contradictory.forEach(links::remove);
		return unmodifiableMap(links);
	}

	/** Identify only direct matching families; no transitive ownership inference. */
	private static Set<String> relatedMains(Map<String, String> links, String needle)
	{
		Set<String> mains = new HashSet<>();
		links.forEach((alt, main) -> {
			if (alt.contains(needle) || main.contains(needle))
				mains.add(main);
		});
		return mains;
	}

	private static boolean matchesKey(String key, String needle, Map<String, String> links, Set<String> mains)
	{
		return key.contains(needle) || mains.contains(key) || mains.contains(links.get(key));
	}

	private static void visitMatches(Map<String, List<String>> roster,
		Map<String, String> links, String needle, BiConsumer<String, String> match)
	{
		Set<String> mains = needle.isEmpty() ? emptySet() : relatedMains(links, needle);
		for (String name : roster.keySet())
		{
			String key = normalize(name);
			if (matchesKey(key, needle, links, mains))
				match.accept(name, key);
		}
	}

	static List<String> searchIndexed(Map<String, List<String>> roster,
		Map<String, String> links, String query)
	{
		String needle = normalize(query);
		List<String> result = new ArrayList<>();
		if (needle.isEmpty())
			result.addAll(roster.keySet());
		else
			visitMatches(roster, links, needle, (name, key) -> result.add(name));
		result.sort(String.CASE_INSENSITIVE_ORDER);
		return result;
	}

	/** Chapter and ledger filters need membership, not sorted display results. */
	static Set<String> matchingKeys(Map<String, List<String>> roster,
		Map<String, String> links, String needle)
	{
		Set<String> result = new HashSet<>();
		visitMatches(roster, links, needle, (name, key) -> result.add(key));
		return result;
	}

	/** Search normalized chapter/ledger rows without traversing unrelated roster members. */
	static Predicate<String> memberMatcher(Map<String, List<String>> roster,
		Map<String, String> links, String needle)
	{
		Set<String> mains = relatedMains(links, needle);
		var fallback = com.google.common.base.Suppliers.memoize(() -> matchingKeys(roster, links, needle));
		return key -> matchesKey(key, needle, links, mains)
			&& (roster.containsKey(key) || fallback.get().contains(key));
	}

	/** Keep the existing WOM rank order and only match names from listed members. */
	static List<ChapterMember> searchChapterIndexed(List<ChapterMember> ranked, String query,
		Map<String, List<String>> roster, Map<String, String> links)
	{
		String needle = normalize(query);
		if (needle.isEmpty())
			return new ArrayList<>(ranked);
		var matches = memberMatcher(roster, links, needle);
		List<ChapterMember> result = new ArrayList<>();
		for (ChapterMember member : ranked)
			if (matches.test(member.nameKey) || member.rankKey.contains(needle))
				result.add(member);
		return result;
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
		.filter(row -> Integer.parseInt(row[0]) > 0).collect(Collectors.toUnmodifiableList());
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
		private final String displayRank;
		final String nameKey, rankKey;

		ChapterMember(String name, String rank, boolean alt, String altOf)
		{
			this.name = name;
			this.rank = rank;
			this.alt = alt;
			this.altOf = alt && altOf != null ? altOf.trim() : "";
			displayRank = formatRank(rank);
			nameKey = normalize(name);
			rankKey = normalize(displayRank);
		}

		String altSubtitle()
		{
			return !alt ? "" : altOf.isEmpty() ? "Alt" : "Alt of " + altOf;
		}

		String readableRank()
		{
			return displayRank;
		}

		private static String formatRank(String rank)
		{
			if (rank == null)
				return "Unranked";
			var result = new StringJoiner(" ");
			for (String part : rank.replace('_', ' ').trim().split(" "))
				if (!part.isEmpty())
					result.add(part.equalsIgnoreCase("tzkal") ? "TzKal"
						: part.equalsIgnoreCase("tztok") ? "TzTok"
						: Character.toUpperCase(part.charAt(0)) + part.substring(1).toLowerCase(Locale.ROOT));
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
		// Canonical names need no new string; invalid names retain their original spelling.
		StringBuilder result = null;
		boolean space = true;
		for (int i = 0; i < plain.length(); i++)
		{
			char original = plain.charAt(i);
			char c = original;
			if (c >= 'A' && c <= 'Z')
				c = (char)(c + ('a' - 'A'));
			else if (c == '_' || c == '-')
				c = ' ';
			else if (!(c == ' ' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9'))
				return plain;
			boolean skip = c == ' ' && (space || i == plain.length() - 1);
			if (result == null && (skip || c != original))
				result = new StringBuilder(plain.length()).append(plain, 0, i);
			if (result != null && !skip)
				result.append(c);
			space = c == ' ';
		}
		return result == null ? plain : result.toString().trim();
	}

	/** Shared validation and indexing for CDN and on-disk roster generations. */
	static final class RosterGroups
	{
		final Map<String, List<String>> members;
		final Map<String, List<ChapterMember>> chapters;

		private RosterGroups(Map<String, List<String>> members, Map<String, List<ChapterMember>> chapters)
		{
			this.members = unmodifiableMap(members);
			this.chapters = unmodifiableMap(chapters);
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
			int id = requiredInt(group, "id");
			ChapterCatalog.Chapter chapter = directory.forGroup(id);
			rejectIf(chapter == null || !seen.add(id) ||
				(group.has("clan") && !chapter.name.equals(requiredString(group, "clan"))),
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
		rejectIf(!body.has("id") || requiredInt(body, "id") != groupId, "WOM group identity mismatch");
		JsonArray list = body.getAsJsonArray("memberships");
		rejectIf(list == null || list.size() > 2000, "Invalid WOM roster");
		List<ChapterMember> chapter = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (JsonElement item : list)
		{
			JsonObject membership = item.getAsJsonObject();
			JsonObject player = membership.getAsJsonObject("player");
			rejectIf(player == null, "Invalid WOM member");
			JsonElement display = player.get("displayName");
			String name = display == null || display.isJsonNull()
				? requiredString(player, "username") : display.getAsString();
			String key = normalize(name);
			rejectIf(!ValidationChecks.rosterRsn(key) || !seen.add(key), "Invalid RuneScape name");
			combined.computeIfAbsent(key, k -> new TreeSet<>()).add(chapterName);
			String rank = JsonFields.optionalString(membership, "role", "unranked");
			// Alt membership comes from the signed central roster snapshot,
			// never from a Discord role or a RuneLite client-side claim.
			JsonElement marker = membership.get("alt");
			boolean alt = marker != null && marker.isJsonPrimitive() &&
				marker.getAsJsonPrimitive().isBoolean() && marker.getAsBoolean();
			String altOf = "";
			JsonElement main = membership.get("altOf");
			if (main != null && !main.isJsonNull())
			{
				rejectIf(!alt || !main.isJsonPrimitive() ||
					!main.getAsJsonPrimitive().isString(), "Invalid alt main account label");
				altOf = main.getAsString().trim();
				rejectIf(!ValidationChecks.displayRsn(altOf) ||
					key.equals(normalize(altOf)), "Invalid alt main account name");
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
		return fetchFromCentral(http, false, "");
	}

	static Snapshot fetchForNativeMember(OkHttpClient http, String nativeMember) throws Exception
	{
		return fetchFromCentral(http, false, nativeMember);
	}

	/** Equipment-triggered refresh bypasses our local TTL, never WOM itself. */
	static Snapshot fetchFreshForVexillum(OkHttpClient http) throws Exception
	{
		return fetchFromCentral(http, true, "");
	}

	private static Snapshot fetchFromCentral(OkHttpClient http, boolean force, String nativeMember) throws Exception
	{
		Filepath cachePath = cacheLocation;
		rejectIf(cachePath == null, "Holy Empire plugin data directory unavailable");
		WomSnapshotCache.Result result =
			SHARED_CACHE.get(System.currentTimeMillis(), cachePath,
							 () -> fetchCentralOnly(RosterEndpoint.baseUrl(), http), force, nativeMember);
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
	static final long MISSING_MEMBER_REFRESH_MS = 2L * 60 * 1000;
	static final long MAX_STALE_MS = 24L * 60 * 60 * 1000;
	static final long FAILURE_BACKOFF_MS = 10L * 60 * 1000;
	static final int FILE_LIMIT = 5 * 1024 * 1024;
	interface Fetcher
	{
		WomDirectoryClient.Snapshot load() throws Exception;
	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Result
	{
		final WomDirectoryClient.Snapshot snapshot;
		final boolean stale;

	}

	private WomDirectoryClient.Snapshot cached;
	private long fetchedAt;
	private long retryAt;
	private long lastFetchAttemptAt = -1;
	private boolean diskChecked;

	synchronized Result get(long now, Filepath path, Fetcher fetcher) throws Exception
	{
		return get(now, path, fetcher, false);
	}

	synchronized Result get(long now, Filepath path, Fetcher fetcher, boolean force)
		throws Exception
	{
		return get(now, path, fetcher, force, "");
	}

	/** Only a locally confirmed in-game clan member may bypass a fresh cache
	 * that does not include their own account. All network attempts are paced. */
	synchronized Result get(long now, Filepath path, Fetcher fetcher, boolean force, String nativeMember)
		throws Exception
	{
		if (!diskChecked)
		{
			diskChecked = true;
			read(path, now);
		}
		long age = now - fetchedAt;
		boolean missingNativeMember = nativeMember != null && !nativeMember.isEmpty() &&
			cached != null && !cached.eligible(nativeMember) &&
			(lastFetchAttemptAt < 0 || now - lastFetchAttemptAt >= MISSING_MEMBER_REFRESH_MS);
		if (!force && !missingNativeMember && cached != null && age >= 0 && age < FRESH_MS)
			return new Result(cached, false);
		if (now < retryAt)
		{
			if (cached != null && age >= 0 && age < MAX_STALE_MS)
				return new Result(cached, true);
			throw new IOException("WOM request cooldown active");
		}
		lastFetchAttemptAt = now;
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
			byte[] bytes = AtomicPluginFile.readBounded(path, 1, FILE_LIMIT);
			if (bytes == null)
				return;
			JsonObject document = JsonFields.parseObject(bytes);
			// Schema 2 silently discarded verified alt/altOf fields when
			// persisted. Reject it so old caches cannot lose main-account
			// attribution after restart; refresh from the public CDN only.
			if (requiredInt(document, "schema") != 3)
				return;
			// Old disk caches cannot supply nonmember ban warnings. Fetch the
			// upgraded manifest once rather than appearing silently clear for hours.
			if (!document.has("publicBanWarningsAvailable"))
				return;
			long timestamp = requiredLong(document, "fetchedAt");
			if (timestamp > now || now - timestamp > MAX_STALE_MS)
				return;
			JsonArray groups = document.getAsJsonArray("groups");
			if (groups == null)
				return;
			ChapterDirectory directory =
				ChapterDirectory.parse(document.getAsJsonArray("directory"), groups.size());
			WomDirectoryClient.RosterGroups roster = WomDirectoryClient.parseGroups(groups, directory);
			boolean warningAvailable = JsonFields.flag(document, "publicBanWarningsAvailable");
			Set<String> publicHashes = warningAvailable
				? CentralRosterClient.parseWarningDigests(document.getAsJsonArray("publicBanDigests"))
				: emptySet();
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
		byte[] bytes = JsonFields.utf8(document);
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
 * Generation-checked session: current native chapter and WOM roster establish membership;
 * officer operations require additional authorization.
 */
final class EmpireSession
{
	private String account = "";
	private String nativeChapter = "";
	private long generation;
	private Map<String, List<String>> roster = emptyMap();
	private Map<String, List<ChapterMember>> chapters = emptyMap();
	private Map<String, ChapterMember> rankIndex = emptyMap();
	private Set<String> publicBanHashes = emptySet();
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
		publicBanHashes = emptySet();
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
		eligible = !nativeChapter.isEmpty() && chaptersForAccount != null && !chaptersForAccount.isEmpty();
		roster = eligible ? data.members : emptyMap();
		chapters = eligible ? data.chapters : emptyMap();
		publicBanHashes = eligible ? data.publicBanHashes : emptySet();
		publicBanStatusAvailable = eligible && data.publicBanStatusAvailable;
		if (eligible)
		{
			Map<String, ChapterMember> index = new HashMap<>();
			for (ChapterCatalog.Chapter chapter : ChapterCatalog.ORDERED)
			{
				for (ChapterMember member :
					 chapters.getOrDefault(chapter.name, Collections.emptyList()))
				{
					index.putIfAbsent(member.nameKey, member);
				}
			}
			rankIndex = unmodifiableMap(index);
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
			: emptySet();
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
		String origin = ChapterEventsClient.requireOrigin("Untrusted WOM achievement origin");
		Request request = new Request.Builder()
							  .url(origin + "/v1/empire-comms/achievements")
							  .header("Accept", "application/json")
							  .get()
							  .build();
		try (Response response = BoundedHttp.execute(http, 5, 8, request))
		{
			rejectIf(response.code() != 200 || !response.header("Content-Type", "")
											   .toLowerCase(Locale.ROOT)
											   .startsWith("application/json"), "WOM achievements temporarily unavailable");
			byte[] payload = BoundedHttp.read(response.body(), 64_000, "WOM achievements too large");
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
		byte[] bytes = AtomicPluginFile.readBounded(cache, 1, 64_000);
		// Time checks and 24-hour filtering are identical to HTTP data.
		return bytes == null ? null : parse(bytes, Instant.now());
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
			rejectIf(requiredInt(doc, "schema_version") != 1 ||
				!"holy-empire-wom-achievements".equals(requiredString(doc, "kind")) ||
				requiredInt(doc, "window_hours") != 24, "Unsupported WOM achievements feed");
			long now = current.getEpochSecond();
			long generated = requiredLong(doc, "generated_at");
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
				long created = requiredLong(row, "created_at");
				if (created < now - 86400 || created > now + 300)
					continue;
				String key = player + "|" + description + "|" + created;
				if (dedup.add(key))
					output.add(new Achievement(player, description, chapter, created));
			}
			output.sort((a, b) -> Long.compare(b.createdAt, a.createdAt));
			return new Snapshot(generated, output);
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
	private volatile Set<String> active = emptySet();

	RemoteChapterImages(OkHttpClient http, Filepath cacheDir)
	{
		this.http = BoundedHttp.client(http, 5, 8);
		this.cacheDir = cacheDir;
	}

	void useDirectory(ChapterDirectory directory)
	{
		Set<String> revisions = new HashSet<>();
		for (ChapterCatalog.Chapter chapter : directory.ordered)
		{
			if (chapter.iconSha256 != null && ValidationChecks.hex64(chapter.iconSha256))
				revisions.add(chapter.iconSha256);
		}
		active = Collections.unmodifiableSet(revisions);
	}

	Icon iconForHash(String digest)
	{
		return digest == null ? null : verified.get(digest);
	}

	/** One fetch for a given digest, even if several chapters reuse the artwork. */
	boolean loadMissing()
	{
		boolean changed = false;
		for (String digest : active)
		{
			if (verified.containsKey(digest))
				continue;
			long now = System.currentTimeMillis();
			if (now < retryAfter.getOrDefault(digest, 0L))
				continue;
			try
			{
				Icon icon = loadDisk(digest);
				verified.put(digest, icon == null ? download(digest) : icon);
				retryAfter.remove(digest);
				changed = true;
			}
			catch (Exception invalid)
			{
				retryAfter.put(digest, now + RETRY_DELAY_MS);
				LoggerFactory.getLogger(RemoteChapterImages.class)
					.debug("Unable to load verified chapter artwork {}; using bundled icon",
						   digest);
			}
		}
		return changed;
	}

	static boolean isAllowedImageOrigin(URL url)
	{
		return "https".equalsIgnoreCase(url.getProtocol()) &&
			"roster.holyempireosrs.cc".equalsIgnoreCase(url.getHost()) &&
			(url.getPort() == -1 || url.getPort() == 443);
	}

	private Icon download(String digest) throws IOException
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
		byte[] bytes;
		try (Response response = http.newCall(request).execute())
		{
			rejectIf(response.code() != 200 || response.body() == null, "Chapter artwork unavailable: HTTP " + response.code());
			ResponseBody body = response.body();
			rejectIf(body.contentLength() > MAX_BYTES || body.contentType() == null ||
				!"image/png".equals(body.contentType().toString().split(";")[0]), "Unexpected chapter artwork type or length");
			bytes = BoundedHttp.readPrefix(body, MAX_BYTES);
			rejectIf(bytes.length > MAX_BYTES || !ValidationChecks.sha256Matches(bytes, digest), "Chapter artwork failed integrity check");
		}
		Icon icon = decode(bytes);
		persist(digest, bytes);
		return icon;
	}

	static Icon decode(byte[] bytes) throws IOException
	{
		rejectIf(bytes.length < 33 || bytes.length > MAX_BYTES ||
			!Arrays.equals(bytes, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length) ||
			bytes[12] != 'I' || bytes[13] != 'H' || bytes[14] != 'D' || bytes[15] != 'R', "Chapter image must be a bounded PNG");
		var header = ByteBuffer.wrap(bytes);
		int width = header.getInt(16);
		int height = header.getInt(20);
		rejectIf(width < 1 || width > MAX_DIMENSION || height < 1 || height > MAX_DIMENSION, "Chapter image dimensions exceed limit");
		BufferedImage png = EmpireAssets.readBoundedImage(bytes, MAX_DIMENSION, MAX_DIMENSION * MAX_DIMENSION);
		rejectIf(png == null || png.getWidth() != width || png.getHeight() != height, "Unreadable chapter PNG");
		return new ImageIcon(EmpireAssets.chapterSquare(png));
	}

	private Icon loadDisk(String digest) throws IOException
	{
		Filepath path = cacheDir.joinSegment(digest + ".png");
		if (!path.isFile() || path.size() > MAX_BYTES || path.size() < 33)
			return null;
		try
		{
			byte[] bytes = AtomicPluginFile.readBounded(path, 33, MAX_BYTES);
			if (bytes == null || !ValidationChecks.sha256Matches(bytes, digest))
				return null;
			return decode(bytes);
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
			AtomicPluginFile.write(cacheDir, target, bytes, "holy-empire-icon-", false);
		}
		catch (IOException notWritable)
		{
			// The display still uses the verified in-memory image if the local
			// disk cache cannot be written. Never crash the RuneLite client.
		}
	}
}
