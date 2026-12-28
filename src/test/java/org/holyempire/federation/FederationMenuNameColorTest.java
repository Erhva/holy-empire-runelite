/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.Color;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class FederationMenuNameColorTest
{
	private static final Color EMPIRE = new Color(0x4488ff);
	private static final Color PARTY = new Color(0x66cc33);

	@Test
	public void colorRespectsAllPlayerIndicatorsPrioritySlots()
	{
		for (EmpireHighlightPriority priority : EmpireHighlightPriority.values())
		{
			for (int category = 0; category <= 6; category++)
			{
				Color result = FederationMenuNameColor.winner(true, priority, category, false, EMPIRE, PARTY);
				assertEquals(priority.mayHighlightCategory(category) ? EMPIRE : null, result);
			}
		}
		assertNull(FederationMenuNameColor.winner(false, EmpireHighlightPriority.ABOVE_ALL, 0, false, EMPIRE, PARTY));
		assertEquals(PARTY, FederationMenuNameColor.winner(true, EmpireHighlightPriority.BELOW_PARTY, 5, true, EMPIRE, PARTY));
		assertEquals(EMPIRE, FederationMenuNameColor.winner(true, EmpireHighlightPriority.ABOVE_ALL, 5, true, EMPIRE, PARTY));
		assertNull(FederationMenuNameColor.winner(true, EmpireHighlightPriority.BELOW_PARTY, 6, true, EMPIRE, PARTY));
	}

	@Test
	public void replacesNameColorOnlyAndKeepsRankLevelAndWarnings()
	{
		String before = "<img=15><col=00ff00>Harohad<col=ff0000> (level-126) <col=ff5555>[BAN-LIST WARNING]</col> <col=112233>[Holy Chaos]</col>";
		String expected = "<img=15><col=4488ff>Harohad</col><col=ff0000> (level-126) <col=ff5555>[BAN-LIST WARNING]</col> <col=112233>[Holy Chaos]</col>";
		assertEquals(expected, FederationMenuNameColor.apply(before, "Harohad", EMPIRE));
		assertEquals(expected, FederationMenuNameColor.apply(expected, "Harohad", EMPIRE));
	}

	@Test
	public void protectsActionPrefixAndPreservesWrappedIcon()
	{
		String before = "<col=ff9040>Fire Strike</col> -> <col=ffffff><img=22>Harohad (level-126)";
		assertEquals("<col=ff9040>Fire Strike</col> -> <img=22><col=4488ff>Harohad</col> (level-126)",
			FederationMenuNameColor.apply(before, "Harohad", EMPIRE));
	}

	@Test
	public void rejectsUnmatchedNamesAndLeavesOtherDecorationsUnchanged()
	{
		String unknown = "<col=00ff00>Harohad2 <col=123456>[Holy Chaos]</col>";
		assertEquals(unknown, FederationMenuNameColor.apply(unknown, "Harohad", EMPIRE));
		assertEquals(unknown, FederationMenuNameColor.apply(unknown, "Harohad2", null));
		assertEquals("<col=4488ff>House\u00a0Needed</col>",
			FederationMenuNameColor.apply("<col=ffffff>House\u00a0Needed", "House Needed", EMPIRE));
	}
}

