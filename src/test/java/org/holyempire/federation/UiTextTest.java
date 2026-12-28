/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class UiTextTest
{
	@Test public void panelCopyMatchesThePreExtractionWording() throws Exception
	{
		try (InputStreamReader reader = new InputStreamReader(
			getClass().getResourceAsStream("/ui-copy-baseline.json"), StandardCharsets.UTF_8))
		{
			JsonObject expected = new JsonParser().parse(reader).getAsJsonObject();
			assertTrue(expected.size() > 20);
			for (Map.Entry<String, JsonElement> entry : expected.entrySet())
			{
				assertEquals(entry.getKey(), entry.getValue().getAsString(), UiText.uiText(entry.getKey()));
			}
		}
	}
}
