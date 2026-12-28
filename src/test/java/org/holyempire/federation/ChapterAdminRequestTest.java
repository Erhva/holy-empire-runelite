/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonObject;
import java.io.IOException;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ChapterAdminRequestTest
{
	private final ChapterEventsClient.MemberSession session =
		new ChapterEventsClient.MemberSession("test-token", "Holy Chaos", Long.MAX_VALUE);

	private static OkHttpClient reply(int status, String text, ChapterAdminRequest.Kind kind)
	{
		return new OkHttpClient.Builder().addInterceptor(chain -> {
			assertEquals(ChapterEventsClient.BASE + "/v1/chapter-events/read", chain.request().url().toString());
			assertEquals("Bearer test-token", chain.request().header("Authorization"));
			assertEquals("application/json", chain.request().header("Accept"));
			assertEquals(kind.timeoutSeconds * 1000, chain.readTimeoutMillis());
			Buffer body = new Buffer();
			chain.request().body().writeTo(body);
			assertTrue(body.readUtf8().startsWith("{\"" + kind.envelopeKey + "\":"));
			return new Response.Builder()
				.request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("Test")
				.body(ResponseBody.create(MediaType.parse("application/json"), text)).build();
		}).build();
	}

	@Test
	public void bothRequestTypesKeepTheirTransportPolicy() throws IOException
	{
		for (ChapterAdminRequest.Kind kind : ChapterAdminRequest.Kind.values())
		{
			assertTrue(ChapterAdminRequest.post(kind, session, new JsonObject(),
				reply(200, "{\"ok\":true}", kind)).get("ok").getAsBoolean());
		}
	}

	@Test
	public void reportsServerErrorAndRejectsRedirectStatus() throws IOException
	{
		ChapterAdminRequest.Kind kind = ChapterAdminRequest.Kind.POINTS;
		try
		{
			ChapterAdminRequest.post(kind, session, new JsonObject(), reply(403, "{\"error\":\"Denied\"}", kind));
			fail("Expected failure");
		}
		catch (IOException error)
		{
			assertEquals("Denied", error.getMessage());
		}
		try
		{
			ChapterAdminRequest.post(kind, session, new JsonObject(), reply(302, "{}", kind));
			fail("Expected non-success status");
		}
		catch (IOException error)
		{
			assertEquals("HTTP 302", error.getMessage());
		}
	}

	@Test
	public void enforcesDistinctResponseLimits() throws IOException
	{
		for (ChapterAdminRequest.Kind kind : ChapterAdminRequest.Kind.values())
		{
			try
			{
				ChapterAdminRequest.post(kind, session, new JsonObject(),
					reply(200, "x".repeat(kind.responseLimit + 1), kind));
				fail("Expected response limit");
			}
			catch (IOException error)
			{
				assertEquals(kind.label + " response too large.", error.getMessage());
			}
		}
	}

	@Test
	public void rejectsMissingTokenAndOversizedConfigBeforeRequest() throws IOException
	{
		OkHttpClient never = new OkHttpClient.Builder().addInterceptor(chain -> {
			throw new AssertionError("Unexpected network request");
		}).build();
		try
		{
			ChapterAdminRequest.post(ChapterAdminRequest.Kind.POINTS, null, new JsonObject(), never);
			fail("Expected authentication failure");
		}
		catch (IOException error)
		{
			assertEquals("Verify Discord as a chapter admin first.", error.getMessage());
		}
		JsonObject large = new JsonObject();
		large.addProperty("data", "x".repeat(4096));
		try
		{
			ChapterAdminRequest.post(ChapterAdminRequest.Kind.CONFIG, session, large, never);
			fail("Expected payload limit");
		}
		catch (IOException error)
		{
			assertEquals("Chapter configuration payload too large.", error.getMessage());
		}
	}
}
