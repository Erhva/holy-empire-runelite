/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Fixed-origin, bounded transport for authenticated chapter configuration and points. */
final class ChapterAdminRequest
{
	enum Kind
	{
		POINTS("points_request", "Chapter points", "chapter admin", 15, 512 * 1024, Integer.MAX_VALUE),
		CONFIG("chapter_config_request", "Chapter configuration", "Key Member", 12, 64 * 1024, 4096);

		final String envelopeKey;
		final String label;
		final String role;
		final int timeoutSeconds;
		final int responseLimit;
		final int payloadLimit;

		Kind(String envelopeKey, String label, String role, int timeoutSeconds, int responseLimit, int payloadLimit)
		{
			this.envelopeKey = envelopeKey;
			this.label = label;
			this.role = role;
			this.timeoutSeconds = timeoutSeconds;
			this.responseLimit = responseLimit;
			this.payloadLimit = payloadLimit;
		}
	}

	private ChapterAdminRequest()
	{
	}

	static JsonObject post(Kind kind, ChapterEventsClient.MemberSession session, JsonObject inner,
		OkHttpClient http) throws IOException
	{
		if (session == null || session.token == null || session.token.isEmpty())
		{
			throw new IOException("Verify Discord as a " + kind.role + " first.");
		}
		JsonObject envelope = new JsonObject();
		envelope.add(kind.envelopeKey, inner);
		byte[] payload = envelope.toString().getBytes(StandardCharsets.UTF_8);
		if (payload.length > kind.payloadLimit)
		{
			throw new IOException(kind.label + " payload too large.");
		}
		OkHttpClient client = BoundedHttp.client(http, 8, kind.timeoutSeconds);
		Request request = BoundedHttp.authorizedJsonPost(ChapterEventsClient.BASE + "/v1/chapter-events/read", session.token,
			RequestBody.create(MediaType.parse("application/json"), payload));
		try (Response response = client.newCall(request).execute())
		{
			ResponseBody body = response.body();
			byte[] raw = body == null ? new byte[0] : body.byteStream().readNBytes(kind.responseLimit + 1);
			if (raw.length > kind.responseLimit)
			{
				throw new IOException(kind.label + " response too large.");
			}
			String text = new String(raw, StandardCharsets.UTF_8);
			if (!response.isSuccessful())
			{
				String detail = "HTTP " + response.code();
				try
				{
					JsonObject error = new JsonParser().parse(text).getAsJsonObject();
					if (error.has("error") && !error.get("error").isJsonNull())
					{
						detail = error.get("error").getAsString();
					}
				}
				catch (RuntimeException ignored) {}
				throw new IOException(detail);
			}
			return new JsonParser().parse(text).getAsJsonObject();
		}
	}
}
