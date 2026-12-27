/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved. Licensed under the BSD 2-Clause License.
 */
package org.holyempire.federation;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.client.util.Text;

/**
 * Reads a native OSRS clan announcement, never merely a clan channel login.
 * Source: CLAN_MESSAGE text emitted after successful native recruitment.
 * Recruiter attribution remains unverified until a chapter admin approves it.
 */
final class HolyEmpireRecruitmentSignal
{
	private static final Pattern INVITED = Pattern.compile(
		"^(.{1,32}?) has been invited into the clan by (.{1,32}?)\\.?$",
		Pattern.CASE_INSENSITIVE);

	final String recruited;
	final String recruiter;

	HolyEmpireRecruitmentSignal(String recruited, String recruiter)
	{
		this.recruited = recruited;
		this.recruiter = recruiter;
	}

	static HolyEmpireRecruitmentSignal parse(String raw)
	{
		if (raw == null || raw.length() > 512)
		{
			return null;
		}
		String text = Text.removeTags(raw).replace('\u00a0', ' ').trim();
		Matcher result = INVITED.matcher(text);
		if (!result.matches())
		{
			return null;
		}
		String recruited = Text.toJagexName(result.group(1).trim());
		String recruiter = Text.toJagexName(result.group(2).trim());
		if (FederationBanRegistry.validName(recruited) == null ||
			FederationBanRegistry.validName(recruiter) == null ||
			WomDirectoryClient.normalize(recruited).equals(
				WomDirectoryClient.normalize(recruiter)))
		{
			return null;
		}
		return new HolyEmpireRecruitmentSignal(recruited, recruiter);
	}
}
