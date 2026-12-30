/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.io.IOException;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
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

	@Test
	public void jsonBodiesPreserveContentTypeAndBytes() throws IOException
	{
		byte[] bytes = "{\"name\":\"Ærhva\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
		assertJsonBody(BoundedHttp.jsonBody(bytes), "application/json", bytes);
		assertJsonBody(BoundedHttp.utf8JsonBody(bytes), "application/json; charset=utf-8", bytes);
	}

	@Test
	public void authenticatedPostsPreserveHeadersAndExactContentTypes() throws IOException
	{
		byte[] bytes = {123, 125};
		Request plain = BoundedHttp.authorizedJsonPost("https://example.com/test", "test-token", BoundedHttp.jsonBody(bytes));
		Request utf8 = BoundedHttp.authorizedJsonPost("https://example.com/test", "test-token", BoundedHttp.utf8JsonBody(bytes));
		for (Request request : new Request[]{plain, utf8})
		{
			assertEquals("POST", request.method());
			assertEquals("Bearer test-token", request.header("Authorization"));
			assertEquals("application/json", request.header("Accept"));
			assertEquals("https://example.com/test", request.url().toString());
		}
		assertJsonBody(plain.body(), "application/json", bytes);
		assertJsonBody(utf8.body(), "application/json; charset=utf-8", bytes);
	}

	@Test
	public void sharedBuilderKeepsRecruitmentCallTimeoutAndRedirectRules()
	{
		OkHttpClient client = BoundedHttp.builder(new OkHttpClient(), 3, 4)
			.callTimeout(6, java.util.concurrent.TimeUnit.SECONDS).build();
		assertFalse(client.followRedirects());
		assertFalse(client.followSslRedirects());
		assertEquals(3000, client.connectTimeoutMillis());
		assertEquals(4000, client.readTimeoutMillis());
		assertEquals(6000, client.callTimeoutMillis());
	}

	@Test
	public void trailingSlashNormalizationMatchesPriorRegex()
	{
		for (String value : new String[]{"", "/", "///", "https://example.com/", "https://example.com/path///", "https://example.com/path", "a//b", "a//\n", "a//\r\n"})
			assertEquals(value.replaceAll("/+$", ""), BoundedHttp.stripTrailingSlashes(value));
	}

	private static void assertJsonBody(RequestBody body, String type, byte[] bytes) throws IOException
	{
		Buffer buffer = new Buffer();
		body.writeTo(buffer);
		assertEquals(type, body.contentType().toString());
		org.junit.Assert.assertArrayEquals(bytes, buffer.readByteArray());
	}

	@Test
	public void statusMustBeExactly200AndRetainsErrorDetail() throws IOException
	{
		Response.Builder response = new Response.Builder()
			.request(new Request.Builder().url("https://example.com/").build())
			.protocol(Protocol.HTTP_1_1).message("test");
		BoundedHttp.requireOk(response.code(200).build(), "HTTP ", ".");
		for (int status : new int[]{201, 302, 403})
		{
			try
			{
				BoundedHttp.requireOk(response.code(status).build(), "HTTP ", ".");
				fail("Expected rejection");
			}
			catch (IOException error)
			{
				assertEquals("HTTP " + status + ".", error.getMessage());
			}
		}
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
