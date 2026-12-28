/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.ResponseBody;
import okhttp3.Request;
import okhttp3.RequestBody;

/** Shared transport safeguards. Endpoints, authentication and response limits remain caller-owned. */
final class BoundedHttp
{
	private BoundedHttp()
	{
	}

	static OkHttpClient client(OkHttpClient http, int connectSeconds, int readSeconds)
	{
		return http.newBuilder()
			.followRedirects(false)
			.followSslRedirects(false)
			.connectTimeout(connectSeconds, TimeUnit.SECONDS)
			.readTimeout(readSeconds, TimeUnit.SECONDS)
			.build();
	}

	/** The caller must validate its trusted endpoint and bearer before building the request. */
	static Request authorizedJsonPost(String url, String bearer, RequestBody body)
	{
		return new Request.Builder().url(url)
			.header("Authorization", "Bearer " + bearer)
			.header("Accept", "application/json")
			.post(body).build();
	}

	static byte[] read(ResponseBody body, int limit, String missing, String oversized) throws IOException
	{
		if (body == null || body.contentLength() > limit)
		{
			throw new IOException(missing);
		}
		byte[] raw;
		try (InputStream stream = body.byteStream())
		{
			raw = stream.readNBytes(limit + 1);
		}
		if (raw.length > limit)
		{
			throw new IOException(oversized);
		}
		return raw;
	}
}
