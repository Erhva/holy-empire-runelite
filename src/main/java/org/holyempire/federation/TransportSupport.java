/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.common.io.BaseEncoding;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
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
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import net.runelite.client.util.Filepath;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.holyempire.federation.ChapterEventsClient.OAuthAttempt;

import static com.google.common.base.Strings.isNullOrEmpty;
import static org.holyempire.federation.ValidationChecks.rejectIf;

// Related package-private implementations share this compilation unit.
// Each type retains its original class name and class-file identity.

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Atomic replacement within RuneLite's plugin storage; callers validate content and paths. */
final class AtomicPluginFile
{
	private AtomicPluginFile()
	{
	}

	/** Null for a file that is outside the size bounds or truncated during reading. */
	static byte[] readBounded(Filepath path, int min, int max) throws IOException
	{
		try (FileChannel input = path.openFileChannel(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))
		{
			long length = input.size();
			if (length < min || length > max)
				return null;
			ByteBuffer bytes = ByteBuffer.allocate((int)length);
			while (bytes.hasRemaining())
				if (input.read(bytes) < 0)
					return null;
			return bytes.array();
		}
	}

	static void write(Filepath directory, Filepath target, byte[] bytes, String prefix, boolean durable)
		throws IOException
	{
		Filepath temporary = directory.createTempFile(prefix, ".tmp");
		try
		{
			if (durable)
			{
				// Preserve the owner-only mode of the temporary file and flush critical data.
				try (FileChannel channel = temporary.openFileChannel(
					StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING))
				{
					ByteBuffer buffer = ByteBuffer.wrap(bytes);
					while (buffer.hasRemaining())
						channel.write(buffer);
					channel.force(true);
				}
			}
			else
				temporary.write(bytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
			try
			{
				temporary.moveTo(target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			}
			catch (AtomicMoveNotSupportedException unsupported)
			{
				temporary.moveTo(target, StandardCopyOption.REPLACE_EXISTING);
			}
		}
		finally
		{
			temporary.deleteIfExists();
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Shared transport safeguards. Endpoints, authentication and response limits remain caller-owned. */
final class BoundedHttp
{
	private static final MediaType JSON = MediaType.parse("application/json");
	private static final MediaType UTF8_JSON = MediaType.parse("application/json; charset=utf-8");
	private static final Pattern TRAILING_SLASHES = Pattern.compile("/+$");

	private BoundedHttp()
	{
	}

	static OkHttpClient client(OkHttpClient http, int connectSeconds, int readSeconds)
	{
		return builder(http, connectSeconds, readSeconds).build();
	}

	static OkHttpClient.Builder builder(OkHttpClient http, int connectSeconds, int readSeconds)
	{
		return http.newBuilder()
			.followRedirects(false)
			.followSslRedirects(false)
			.connectTimeout(connectSeconds, TimeUnit.SECONDS)
			.readTimeout(readSeconds, TimeUnit.SECONDS);
	}

	static String stripTrailingSlashes(String origin)
	{
		return TRAILING_SLASHES.matcher(origin).replaceAll("");
	}

	/** All callers retain their endpoint validation, timeouts and response ownership. */
	static Response execute(OkHttpClient http, int connectSeconds, int readSeconds, Request request)
		throws IOException
	{
		return client(http, connectSeconds, readSeconds).newCall(request).execute();
	}

	/** The caller must validate its trusted endpoint and bearer before building the request. */
	static Request authorizedJsonPost(String url, String bearer, RequestBody body)
	{
		return new Request.Builder().url(url)
			.header("Authorization", "Bearer " + bearer)
			.header("Accept", "application/json")
			.post(body).build();
	}

	static RequestBody jsonBody(byte[] bytes)
	{
		return RequestBody.create(JSON, bytes);
	}

	static RequestBody utf8JsonBody(byte[] bytes)
	{
		return RequestBody.create(UTF8_JSON, bytes);
	}

	static void requireOk(Response response, String prefix, String suffix) throws IOException
	{
		if (response.code() != 200)
			throw new IOException(prefix + response.code() + suffix);
	}

	static byte[] read(ResponseBody body, int limit, String error) throws IOException
	{
		return read(body, limit, error, error);
	}

	static byte[] read(ResponseBody body, int limit, String missing, String oversized) throws IOException
	{
		if (body == null || body.contentLength() > limit)
			throw new IOException(missing);
		byte[] raw = readPrefix(body, limit);
		if (raw.length > limit)
			throw new IOException(oversized);
		return raw;
	}

	/** Read at most one extra byte so callers can detect an exceeded limit. */
	static byte[] readPrefix(ResponseBody body, int limit) throws IOException
	{
		try (InputStream stream = body.byteStream())
		{
			return stream.readNBytes(limit + 1);
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Read only packaged data tables, never user-provided or downloaded definitions. */
final class BundledTables
{
	private BundledTables() {}

	static List<String[]> rows(String resource, int columns)
	{
		List<String[]> rows = new ArrayList<>();
		try (InputStream stream = BundledTables.class.getResourceAsStream("/" + resource))
		{
			if (stream == null) throw new IOException("Missing bundled table: " + resource);
			var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
			String line;
			while ((line = reader.readLine()) != null)
			{
				if (line.startsWith("#") || line.isEmpty()) continue;
				String[] row = line.split("\\t", -1);
				if (row.length != columns) throw new IOException("Invalid bundled table: " + resource);
				rows.add(row);
			}
			if (rows.isEmpty()) throw new IOException("Empty bundled table: " + resource);
			return Collections.unmodifiableList(rows);
		}
		catch (IOException error)
		{
			throw new ExceptionInInitializerError(error);
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Missing and JSON-null optional fields use defaults; malformed values still fail parsing. */
final class JsonFields
{
	private JsonFields()
	{
	}

	/** Serialize the same compact JSON to UTF-8 for bounded request bodies. */
	static byte[] utf8(JsonElement document)
	{
		return document.toString().getBytes(StandardCharsets.UTF_8);
	}

	/** Default only absent fields. Explicit nulls and malformed fields stay invalid. */
	static String stringIfAbsent(JsonObject object, String key)
	{
		return object.has(key) ? requiredString(object, key) : "";
	}

	static int intIfAbsent(JsonObject object, String key, int fallback)
	{
		return object.has(key) ? requiredInt(object, key) : fallback;
	}

	static JsonObject objectIfAbsent(JsonObject object, String key)
	{
		return object.has(key) ? object.getAsJsonObject(key) : new JsonObject();
	}

	static JsonArray arrayIfAbsent(JsonObject object, String key)
	{
		return object.has(key) ? object.getAsJsonArray(key) : new JsonArray();
	}

	/** An absent list is empty; explicit null or malformed entries still fail. */
	static Set<String> stringSetIfAbsent(JsonObject object, String key)
	{
		Set<String> result = new HashSet<>();
		for (JsonElement value : arrayIfAbsent(object, key))
			result.add(value.getAsString());
		return result;
	}

	/** Create an independent request payload without changing action validation. */
	static JsonObject actionPayload(String action)
	{
		var payload = new JsonObject();
		payload.addProperty("action", action);
		return payload;
	}

	/** Tolerant display collections only; required protocol fields use strict accessors. */
	static JsonArray arrayOrEmpty(JsonObject object, String key)
	{
		JsonElement value = object.get(key);
		return value != null && value.isJsonArray() ? value.getAsJsonArray() : new JsonArray();
	}

	static JsonObject objectOrEmpty(JsonObject object, String key)
	{
		JsonElement value = object.get(key);
		return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
	}

	static Map<String, Integer> intMap(JsonObject object, String key)
	{
		Map<String, Integer> result = new LinkedHashMap<>();
		objectOrEmpty(object, key).entrySet().forEach(entry ->
			result.put(entry.getKey(), entry.getValue().getAsInt()));
		return result;
	}

	static String optionalString(JsonObject object, String key)
	{
		return optionalString(object, key, "");
	}

	static Integer nullableInt(JsonObject object, String key)
	{
		JsonElement value = object.get(key);
		return value == null || value.isJsonNull() ? null : value.getAsInt();
	}

	static int optionalInt(JsonObject object, String key, int fallback)
	{
		JsonElement value = object.get(key);
		return value == null || value.isJsonNull() ? fallback : value.getAsInt();
	}

	static long optionalLong(JsonObject object, String key, long fallback)
	{
		JsonElement value = object.get(key);
		return value == null || value.isJsonNull() ? fallback : value.getAsLong();
	}

	static String optionalString(JsonObject object, String key, String fallback)
	{
		JsonElement value = object.get(key);
		return value == null || value.isJsonNull() ? fallback : value.getAsString();
	}
	/** Absent flags are false; a present null or malformed flag remains an error. */
	static boolean flag(JsonObject object, String key)
	{
		return object.has(key) && object.get(key).getAsBoolean();
	}

	/** Parse the same UTF-8 JSON object format used by the service clients. */
	static JsonObject parseObject(byte[] bytes)
	{
		return parseObject(new String(bytes, StandardCharsets.UTF_8));
	}

	static JsonObject parseObjectChecked(byte[] bytes, String error) throws IOException
	{
		try
		{
			return parseObject(bytes);
		}
		catch (RuntimeException malformed)
		{
			throw new IOException(error, malformed);
		}
	}

	static JsonObject parseObject(String text)
	{
		return new JsonParser().parse(text).getAsJsonObject();
	}

	/** Required values retain Gson's existing missing/null/malformed failure behavior. */
	static String requiredString(JsonObject object, String key)
	{
		return object.get(key).getAsString();
	}

	static int requiredInt(JsonObject object, String key)
	{
		return object.get(key).getAsInt();
	}

	static long requiredLong(JsonObject object, String key)
	{
		return object.get(key).getAsLong();
	}

	static boolean requiredBoolean(JsonObject object, String key)
	{
		return object.get(key).getAsBoolean();
	}

}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Fail closed when a protocol or input validation condition is violated. */
final class ValidationChecks
{
	private static final Pattern CANONICAL_UUID = Pattern.compile("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");
	private static final Pattern HEX_32 = Pattern.compile("[0-9a-f]{32}");
	private static final Pattern HEX_64 = Pattern.compile("[0-9a-f]{64}");
	private static final Pattern OPAQUE_TOKEN = Pattern.compile("[A-Za-z0-9_-]{32,128}");
	private static final Pattern SCHEDULED_EVENT_ID = Pattern.compile("(?:[0-9]{15,22}|[0-9a-f]{32})");
	private static final Pattern MANUAL_ATTENDANCE_ID = Pattern.compile("manual:[0-9a-f-]{36}");
	private static final Pattern NORMALIZED_RSN = Pattern.compile("[a-z0-9 _-]{1,12}");
	private static final Pattern ROSTER_RSN = Pattern.compile("[a-z0-9 ]{1,12}");
	private static final Pattern DISPLAY_RSN = Pattern.compile("[A-Za-z0-9 _-]{1,12}");

	static boolean canonicalUuid(String value)
	{
		return value != null && CANONICAL_UUID.matcher(value).matches();
	}

	static boolean scheduledEventId(String value)
	{
		return SCHEDULED_EVENT_ID.matcher(value).matches();
	}

	static boolean manualAttendanceId(String value)
	{
		return MANUAL_ATTENDANCE_ID.matcher(value).matches();
	}

	static boolean attendanceId(String value)
	{
		return scheduledEventId(value) || manualAttendanceId(value);
	}

	static boolean normalizedRsn(String value)
	{
		return NORMALIZED_RSN.matcher(value).matches();
	}

	static boolean rosterRsn(String value)
	{
		return ROSTER_RSN.matcher(value).matches();
	}

	static boolean displayRsn(String value)
	{
		return DISPLAY_RSN.matcher(value).matches();
	}

	static boolean bearerLengthValid(String token)
	{
		return token != null && token.length() >= 24 && token.length() <= 256;
	}

	static boolean hex32(String value)
	{
		return HEX_32.matcher(value).matches();
	}

	static boolean hex64(String value)
	{
		return HEX_64.matcher(value).matches();
	}

	static boolean opaqueToken(String value)
	{
		return OPAQUE_TOKEN.matcher(value).matches();
	}

	static boolean sha256Matches(byte[] bytes, String digest) throws IOException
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

	private ValidationChecks()
	{
	}

	static void rejectIf(boolean invalid, String message) throws IOException
	{
		if (invalid)
			throw new IOException(message);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Production roster origin is fixed in audited Java source. */
final class RosterEndpoint
{
	private static final String ROSTER_ORIGIN = "https://roster.holyempireosrs.cc";

	private RosterEndpoint()
	{
	}

	static String baseUrl()
	{
		return ROSTER_ORIGIN;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Local-only, per-game-account officer credentials, using RuneLite's bounded
 * plugin data API. Tokens are never placed in the RuneLite syncable config.
 */
final class OfficerCredentialStore
{
	private final Filepath root;

	OfficerCredentialStore(Filepath directory)
	{
		root = directory;
	}

	private static String keyFor(String account) throws IOException
	{
		String normalized = WomDirectoryClient.normalize(account);
		rejectIf(isNullOrEmpty(normalized) || normalized.length() > 32, "Verified officer account required");
		try
		{
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(
				normalized.getBytes(StandardCharsets.UTF_8));
			return BaseEncoding.base16().lowerCase().encode(digest) + ".key";
		}
		catch (java.security.NoSuchAlgorithmException ex)
		{
			throw new IOException("Secure credential hashing unavailable", ex);
		}
	}

	private Filepath pathFor(String account) throws IOException
	{
		return root.joinSegment(keyFor(account));
	}

	private static boolean valid(char[] token)
	{
		if (token == null || token.length < 24 || token.length > 256)
			return false;
		for (char c : token)
		{
			if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') ||
				  c == '_' || c == '-'))
				return false;
		}
		return true;
	}

	synchronized void save(String account, char[] credential) throws IOException
	{
		rejectIf(!valid(credential), "Invalid credential format or length");
		Filepath target = pathFor(account);
		root.createDirectories();
		byte[] raw = new String(credential).getBytes(StandardCharsets.UTF_8);
		try
		{
			AtomicPluginFile.write(root, target, raw, ".officer-", true);
		}
		finally
		{
			Arrays.fill(raw, (byte)0);
		}
	}

	/**
	 * An OAuth completion and a background silent refresh may overlap. A late
	 * refresh must not overwrite a newer, valid OAuth credential. Save the
	 * rotated value under the ORIGINAL account even if the player switches
	 * characters while the server is processing the refresh.
	 */
	synchronized boolean replaceIfUnchanged(String account, String expected,
		char[] replacement) throws IOException
	{
		if (!valid(expected == null ? null : expected.toCharArray()) ||
			!valid(replacement) || !expected.equals(read(account)))
			return false;
		save(account, replacement);
		return true;
	}

	synchronized String read(String account)
	{
		try
		{
			Filepath path = pathFor(account);
			if (!path.isFile() || path.size() < 24 || path.size() > 256)
				return "";
			byte[] bytes = AtomicPluginFile.readBounded(path, 24, 256);
			if (bytes == null)
				return "";
			String token = new String(bytes, StandardCharsets.UTF_8);
			return valid(token.toCharArray()) ? token : "";
		}
		catch (IOException | RuntimeException ignored)
		{
			return "";
		}
	}

	synchronized void clear(String account) throws IOException
	{
		pathFor(account).deleteIfExists();
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Owner-only, account-specific local OAuth ticket recovery; never sync tickets. */
final class DiscordPendingStore
{
	private final OfficerCredentialStore privateData;

	DiscordPendingStore(OfficerCredentialStore store)
	{
		privateData = store;
	}

	synchronized void save(String rsn, String chapter, OAuthAttempt ticket)
		throws IOException
	{
		rejectIf(chapter == null || chapter.length() > 64 ||
			chapter.indexOf('\n') != -1 || chapter.indexOf('\r') != -1, "Invalid pending chapter");
		String text = ticket.id + "\n" + ticket.claim + "\n" + chapter + "\n" +
			ticket.expiresAt;
		byte[] raw = text.getBytes(StandardCharsets.UTF_8);
		try
		{
			String value = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
			rejectIf(value.length() > 256, "Pending ticket exceeds private storage limit");
			privateData.save(rsn, value.toCharArray());
		}
		finally
		{
			Arrays.fill(raw, (byte)0);
		}
	}

	synchronized OAuthAttempt read(String rsn, String chapter)
	{
		try
		{
			String encoded = privateData.read(rsn);
			if (encoded.isEmpty())
				return null;
			byte[] raw = Base64.getUrlDecoder().decode(encoded);
			if (raw.length > 192)
				return null;
			String[] lines = new String(raw, StandardCharsets.UTF_8).split("\n", -1);
			Arrays.fill(raw, (byte)0);
			if (lines.length != 4 || !chapter.equals(lines[2]) ||
				!ValidationChecks.hex32(lines[0]) ||
				!ValidationChecks.opaqueToken(lines[1]))
				return null;
			long expires = Long.parseLong(lines[3]);
			long now = Instant.now().getEpochSecond();
			if (expires <= now || expires > now + 3L * 86400L + 60L)
				return null;
			return new OAuthAttempt(
				lines[0], lines[1], "", expires);
		}
		catch (RuntimeException error)
		{
			return null;
		}
	}

	synchronized void clear(String rsn)
	{
		try
		{
			privateData.clear(rsn);
		}
		catch (IOException ignored)
		{
		}
	}
}
