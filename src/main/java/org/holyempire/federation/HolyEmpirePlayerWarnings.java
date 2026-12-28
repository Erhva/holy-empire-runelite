/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.Color;

/** Idempotent, purely advisory world-player menu annotations. */
final class HolyEmpirePlayerWarnings
{
	static final Color DEFAULT_ENEMY_COLOR = new Color(0xff9f43);

	private HolyEmpirePlayerWarnings()
	{
	}

	static String append(String target, boolean banned, boolean enemy)
	{
		return append(target, banned, enemy, DEFAULT_ENEMY_COLOR);
	}

	static String append(String target, boolean banned, boolean enemy, Color enemyColor)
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
			Color color = enemyColor == null ? DEFAULT_ENEMY_COLOR : enemyColor;
			String hex = String.format("%06x", color.getRGB() & 0xffffff);
			result += " <col=" + hex + ">[ENEMY CLAN]</col>";
		}
		return result;
	}
}
