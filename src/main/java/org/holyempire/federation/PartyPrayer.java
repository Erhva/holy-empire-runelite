/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.util.function.IntUnaryOperator;
import net.runelite.api.SpriteID;
import net.runelite.api.gameval.VarbitID;

/** The party prayer display order, sprites and unlock requirements share one definition. */
enum PartyPrayer
{
	THICK_SKIN(1, SpriteID.PRAYER_THICK_SKIN, SpriteID.PRAYER_THICK_SKIN_DISABLED),
	BURST_OF_STRENGTH(4, SpriteID.PRAYER_BURST_OF_STRENGTH, SpriteID.PRAYER_BURST_OF_STRENGTH_DISABLED),
	CLARITY_OF_THOUGHT(7, SpriteID.PRAYER_CLARITY_OF_THOUGHT, SpriteID.PRAYER_CLARITY_OF_THOUGHT_DISABLED),
	SHARP_EYE(8, SpriteID.PRAYER_SHARP_EYE, SpriteID.PRAYER_SHARP_EYE_DISABLED),
	MYSTIC_WILL(9, SpriteID.PRAYER_MYSTIC_WILL, SpriteID.PRAYER_MYSTIC_WILL_DISABLED),
	ROCK_SKIN(10, SpriteID.PRAYER_ROCK_SKIN, SpriteID.PRAYER_ROCK_SKIN_DISABLED),
	SUPERHUMAN_STRENGTH(13, SpriteID.PRAYER_SUPERHUMAN_STRENGTH, SpriteID.PRAYER_SUPERHUMAN_STRENGTH_DISABLED),
	IMPROVED_REFLEXES(16, SpriteID.PRAYER_IMPROVED_REFLEXES, SpriteID.PRAYER_IMPROVED_REFLEXES_DISABLED),
	RAPID_RESTORE(19, SpriteID.PRAYER_RAPID_RESTORE, SpriteID.PRAYER_RAPID_RESTORE_DISABLED),
	RAPID_HEAL(22, SpriteID.PRAYER_RAPID_HEAL, SpriteID.PRAYER_RAPID_HEAL_DISABLED),
	PROTECT_ITEM(25, SpriteID.PRAYER_PROTECT_ITEM, SpriteID.PRAYER_PROTECT_ITEM_DISABLED),
	HAWK_EYE(26, SpriteID.PRAYER_HAWK_EYE, SpriteID.PRAYER_HAWK_EYE_DISABLED),
	MYSTIC_LORE(27, SpriteID.PRAYER_MYSTIC_LORE, SpriteID.PRAYER_MYSTIC_LORE_DISABLED),
	STEEL_SKIN(28, SpriteID.PRAYER_STEEL_SKIN, SpriteID.PRAYER_STEEL_SKIN_DISABLED),
	ULTIMATE_STRENGTH(31, SpriteID.PRAYER_ULTIMATE_STRENGTH, SpriteID.PRAYER_ULTIMATE_STRENGTH_DISABLED),
	INCREDIBLE_REFLEXES(34, SpriteID.PRAYER_INCREDIBLE_REFLEXES, SpriteID.PRAYER_INCREDIBLE_REFLEXES_DISABLED),
	PROTECT_FROM_MAGIC(37, SpriteID.PRAYER_PROTECT_FROM_MAGIC, SpriteID.PRAYER_PROTECT_FROM_MAGIC_DISABLED),
	PROTECT_FROM_MISSILES(40, SpriteID.PRAYER_PROTECT_FROM_MISSILES, SpriteID.PRAYER_PROTECT_FROM_MISSILES_DISABLED),
	PROTECT_FROM_MELEE(43, SpriteID.PRAYER_PROTECT_FROM_MELEE, SpriteID.PRAYER_PROTECT_FROM_MELEE_DISABLED),
	EAGLE_EYE(44, SpriteID.PRAYER_EAGLE_EYE, SpriteID.PRAYER_EAGLE_EYE_DISABLED),
	MYSTIC_MIGHT(45, SpriteID.PRAYER_MYSTIC_MIGHT, SpriteID.PRAYER_MYSTIC_MIGHT_DISABLED),
	RETRIBUTION(46, SpriteID.PRAYER_RETRIBUTION, SpriteID.PRAYER_RETRIBUTION_DISABLED),
	REDEMPTION(49, SpriteID.PRAYER_REDEMPTION, SpriteID.PRAYER_REDEMPTION_DISABLED),
	SMITE(52, SpriteID.PRAYER_SMITE, SpriteID.PRAYER_SMITE_DISABLED),
	PRESERVE(55, SpriteID.PRAYER_PRESERVE, SpriteID.PRAYER_PRESERVE_DISABLED, 0, VarbitID.PRAYER_PRESERVE_UNLOCKED, 1),
	CHIVALRY(60, SpriteID.PRAYER_CHIVALRY, SpriteID.PRAYER_CHIVALRY_DISABLED, 65, VarbitID.KR_KNIGHTWAVES_STATE, 8),
	DEADEYE(62, SpriteID.PRAYER_DEADEYE, SpriteID.PRAYER_DEADEYE_DISABLED, 0, VarbitID.PRAYER_DEADEYE_UNLOCKED, 1),
	MYSTIC_VIGOUR(63, SpriteID.PRAYER_MYSTIC_VIGOUR, SpriteID.PRAYER_MYSTIC_VIGOUR_DISABLED, 0, VarbitID.PRAYER_MYSTIC_VIGOUR_UNLOCKED, 1),
	PIETY(70, SpriteID.PRAYER_PIETY, SpriteID.PRAYER_PIETY_DISABLED, 70, VarbitID.KR_KNIGHTWAVES_STATE, 8),
	RIGOUR(74, SpriteID.PRAYER_RIGOUR, SpriteID.PRAYER_RIGOUR_DISABLED, 70, VarbitID.PRAYER_RIGOUR_UNLOCKED, 1),
	AUGURY(77, SpriteID.PRAYER_AUGURY, SpriteID.PRAYER_AUGURY_DISABLED, 70, VarbitID.PRAYER_AUGURY_UNLOCKED, 1);

	final int level;
	private final int normalSprite;
	private final int disabledSprite;
	private final int defence;
	private final int varbit;
	private final int unlockValue;

	PartyPrayer(int level, int normalSprite, int disabledSprite)
	{
		this(level, normalSprite, disabledSprite, 0, -1, 0);
	}

	PartyPrayer(int level, int normalSprite, int disabledSprite, int defence, int varbit, int unlockValue)
	{
		this.level = level;
		this.normalSprite = normalSprite;
		this.disabledSprite = disabledSprite;
		this.defence = defence;
		this.varbit = varbit;
		this.unlockValue = unlockValue;
	}

	int sprite(boolean usable)
	{
		return usable ? normalSprite : disabledSprite;
	}

	boolean unlocked(int prayer, int defenceLevel, IntUnaryOperator varbitValue)
	{
		if (prayer < level || (defence > 0 && defenceLevel < defence))
		{
			return false;
		}
		if (varbit < 0)
		{
			return true;
		}
		int value = varbitValue.applyAsInt(varbit);
		return unlockValue == 8 ? value >= 8 : value == unlockValue;
	}
}
