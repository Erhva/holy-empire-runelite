/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import net.runelite.api.SpriteID;
import net.runelite.api.gameval.VarbitID;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PartyPrayerTest
{
	@Test public void standardPrayerThresholdAndSprites()
	{
		assertEquals(31, PartyPrayer.values().length);
		assertEquals(PartyPrayer.THICK_SKIN, PartyPrayer.values()[0]);
		assertEquals(PartyPrayer.AUGURY, PartyPrayer.values()[30]);
		assertFalse(PartyPrayer.PROTECT_FROM_MELEE.unlocked(42, 99, ignored -> 0));
		assertTrue(PartyPrayer.PROTECT_FROM_MELEE.unlocked(43, 1, ignored -> 0));
		assertEquals(SpriteID.PRAYER_PROTECT_FROM_MELEE, PartyPrayer.PROTECT_FROM_MELEE.sprite(true));
		assertEquals(SpriteID.PRAYER_PROTECT_FROM_MELEE_DISABLED, PartyPrayer.PROTECT_FROM_MELEE.sprite(false));
	}

	@Test public void unlocksRequireCorrectVarbitValueAndLevels()
	{
		assertFalse(PartyPrayer.CHIVALRY.unlocked(60, 64, ignored -> 8));
		assertFalse(PartyPrayer.CHIVALRY.unlocked(59, 65, ignored -> 8));
		assertFalse(PartyPrayer.CHIVALRY.unlocked(60, 65, ignored -> 7));
		assertTrue(PartyPrayer.CHIVALRY.unlocked(60, 65, id -> id == VarbitID.KR_KNIGHTWAVES_STATE ? 9 : 0));
		assertFalse(PartyPrayer.PIETY.unlocked(70, 69, ignored -> 8));
		assertTrue(PartyPrayer.PIETY.unlocked(70, 70, ignored -> 8));
		assertFalse(PartyPrayer.RIGOUR.unlocked(74, 70, ignored -> 0));
		assertTrue(PartyPrayer.RIGOUR.unlocked(74, 70, id -> id == VarbitID.PRAYER_RIGOUR_UNLOCKED ? 1 : 0));
		assertFalse(PartyPrayer.AUGURY.unlocked(77, 70, ignored -> 2));
		assertTrue(PartyPrayer.AUGURY.unlocked(77, 70, ignored -> 1));
		assertTrue(PartyPrayer.PRESERVE.unlocked(55, 1, id -> id == VarbitID.PRAYER_PRESERVE_UNLOCKED ? 1 : 0));
		assertTrue(PartyPrayer.DEADEYE.unlocked(62, 1, id -> id == VarbitID.PRAYER_DEADEYE_UNLOCKED ? 1 : 0));
		assertTrue(PartyPrayer.MYSTIC_VIGOUR.unlocked(63, 1, id -> id == VarbitID.PRAYER_MYSTIC_VIGOUR_UNLOCKED ? 1 : 0));
	}
}
