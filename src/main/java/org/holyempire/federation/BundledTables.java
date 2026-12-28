/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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
			BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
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
