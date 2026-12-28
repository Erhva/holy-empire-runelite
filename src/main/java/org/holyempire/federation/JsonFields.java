/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;

/** Missing and JSON-null optional fields use defaults; malformed values still fail parsing. */
final class JsonFields
{
	private JsonFields()
	{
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
