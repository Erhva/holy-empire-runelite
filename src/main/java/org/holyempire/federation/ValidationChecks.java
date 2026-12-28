/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.io.IOException;

/** Fail closed when a protocol or input validation condition is violated. */
final class ValidationChecks
{
	private ValidationChecks()
	{
	}

	static void rejectIf(boolean invalid, String message) throws IOException
	{
		if (invalid)
		{
			throw new IOException(message);
		}
	}
}
