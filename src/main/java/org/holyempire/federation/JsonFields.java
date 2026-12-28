/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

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

}
