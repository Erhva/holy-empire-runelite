/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

/** Idempotent, purely advisory world-player menu annotations. */
final class HolyEmpirePlayerWarnings
{
	private HolyEmpirePlayerWarnings() {}

	static String append(String target, boolean banned, boolean enemy)
	{
		if (target == null)
		{
			return null;
		}
		String result = target;
		if (banned && !result.contains("[BAN-LIST WARNING]"))
		{
			result += " <col=ff5555>[BAN-LIST WARNING]</col>";
		}
		if (enemy && !result.contains("[ENEMY CLAN]"))
		{
			result += " <col=ff9f43>[ENEMY CLAN]</col>";
		}
		return result;
	}
}
