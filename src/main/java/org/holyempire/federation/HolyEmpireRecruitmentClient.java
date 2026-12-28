/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved. Licensed under the BSD 2-Clause License.
 */
package org.holyempire.federation;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Reports a native clan recruitment announcement to the chapter service.
 * Member-scoped Discord session is needed so arbitrary public HTTP requests
 * cannot create pending recruiter claims. The bot independently verifies WOM
 * membership and requires a signed admin action before awarding anything.
 */
final class HolyEmpireRecruitmentClient
{
	private static final String ENDPOINT =
		"https://bans.holyempireosrs.cc/v1/chapter-events/read";
	private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

	private HolyEmpireRecruitmentClient() {}

	static boolean observe(String chapter, HolyEmpireRecruitmentSignal signal,
						   ChapterEventsClient.MemberSession session,
						   OkHttpClient http) throws IOException
	{
		if (session == null || !session.valid(chapter) || signal == null ||
			InGameClanVerifier.recognizedChapter(chapter).isEmpty())
		{
			return false;
		}
		JsonObject report = new JsonObject();
		report.addProperty("recruited", signal.recruited);
		report.addProperty("recruiter", signal.recruiter);
		JsonObject body = new JsonObject();
		body.add("recruitment_report", report);
		// Chapter is deliberately omitted: only the verified bearer session
		// defines the actual chapter. Never send a Discord bot/webhook token.
		byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
		if (bytes.length > 320)
		{
			return false;
		}
		OkHttpClient bounded = http.newBuilder().followRedirects(false)
			.followSslRedirects(false).connectTimeout(3, TimeUnit.SECONDS)
			.readTimeout(4, TimeUnit.SECONDS)
			.callTimeout(6, TimeUnit.SECONDS).build();
		Request request = new Request.Builder().url(ENDPOINT)
			.header("Authorization", "Bearer " + session.token)
			.header("Accept", "application/json")
			.post(RequestBody.create(JSON, bytes))
			.build();
		try (Response response = bounded.newCall(request).execute())
		{
			return response.code() == 200 || response.code() == 202;
		}
	}
}
