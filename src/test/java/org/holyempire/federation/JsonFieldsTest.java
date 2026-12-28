/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class JsonFieldsTest
{
	@Test
	public void requiredFieldsAndUtf8RoundTrip()
	{
		JsonObject json = JsonFields.parseObject("{\"name\":\"Ærhva\",\"count\":7,\"time\":3000000000,\"ok\":true}".getBytes(StandardCharsets.UTF_8));
		assertEquals("Ærhva", JsonFields.requiredString(json, "name"));
		assertEquals(7, JsonFields.requiredInt(json, "count"));
		assertEquals(3000000000L, JsonFields.requiredLong(json, "time"));
		assertTrue(JsonFields.requiredBoolean(json, "ok"));
	}

	@Test
	public void missingAndNullValuesRemainDistinctFromOptionalDefaults()
	{
		JsonObject json = JsonFields.parseObject("{\"nullValue\":null}");
		assertEquals(9, JsonFields.optionalInt(json, "missing", 9));
		assertEquals(9, JsonFields.optionalInt(json, "nullValue", 9));
		assertThrows(NullPointerException.class, () -> JsonFields.requiredInt(json, "missing"));
		assertThrows(UnsupportedOperationException.class, () -> JsonFields.requiredString(json, "nullValue"));
		assertFalse(JsonFields.flag(json, "missing"));
		assertThrows(RuntimeException.class, () -> JsonFields.parseObject("[]"));
	}
}
