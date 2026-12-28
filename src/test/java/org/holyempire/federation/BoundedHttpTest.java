/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.io.IOException;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.ResponseBody;
import okio.Buffer;
import okio.BufferedSource;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

public class BoundedHttpTest
{
	@Test
	public void bothRedirectTypesDisabledAndTimeoutsPreserved()
	{
		OkHttpClient client = BoundedHttp.client(new OkHttpClient(), 3, 12);
		assertFalse(client.followRedirects());
		assertFalse(client.followSslRedirects());
		assertEquals(3000, client.connectTimeoutMillis());
		assertEquals(12000, client.readTimeoutMillis());
	}

	@Test
	public void bothContentLengthAndActualLengthAreBounded() throws IOException
	{
		assertEquals(8, BoundedHttp.read(ResponseBody.create(null, new byte[8]), 8, "missing", "large").length);
		assertReadRejected(null, "missing");
		assertReadRejected(ResponseBody.create(null, new byte[9]), "missing");
		ResponseBody chunked = new ResponseBody()
		{
			private final Buffer data = new Buffer().write(new byte[9]);

			@Override public MediaType contentType()
			{
				return null;
			}

			@Override public long contentLength()
			{
				return -1;
			}

			@Override public BufferedSource source()
			{
				return data;
			}
		};
		assertReadRejected(chunked, "large");
	}

	private static void assertReadRejected(ResponseBody body, String message) throws IOException
	{
		try
		{
			BoundedHttp.read(body, 8, "missing", "large");
			fail("Expected response rejection");
		}
		catch (IOException error)
		{
			assertEquals(message, error.getMessage());
		}
	}
}
