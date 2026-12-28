/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/** Packaged UI copy, independent of the user's locale and external services. */
final class UiText
{
	private static final Properties COPY = load();

	private UiText() {}

	private static Properties load()
	{
		try (InputStream source = UiText.class.getResourceAsStream("/ui-text.properties"))
		{
			if (source == null) throw new IOException("Missing UI text catalog");
			Properties result = new Properties();
			result.load(new InputStreamReader(source, StandardCharsets.UTF_8));
			return result;
		}
		catch (IOException error)
		{
			throw new ExceptionInInitializerError(error);
		}
	}

	static String uiText(String key)
	{
		String value = COPY.getProperty(key);
		if (value == null) throw new IllegalArgumentException("Missing UI text: " + key);
		return value;
	}
}
