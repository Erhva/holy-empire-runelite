/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HolyEmpirePartyIndicatorsTest
{
	@Test
	public void accountBoundPartyExpiresAndExcludesInvitesAndSelf()
	{
		HolyEmpirePartyClient.Snapshot snapshot = new HolyEmpirePartyClient.Snapshot(
			"12345", "", Arrays.asList(
				new HolyEmpirePartyClient.Person("1", "Harohad", true, true, "Guest", "", 0, 0, java.util.Collections.emptyMap(), ""),
				new HolyEmpirePartyClient.Person("2", "Aerhva", false, false, "Guest", "", 0, 0, java.util.Collections.emptyMap(), "")),
			Collections.singletonList(new HolyEmpirePartyClient.Person("3", "Invited", false, false, "Guest", "", 0, 0, java.util.Collections.emptyMap(), "")),
			Collections.emptyList(), Collections.emptyList(), "sig");
		HolyEmpirePartyIndicators roster = HolyEmpirePartyIndicators.from("harohad", snapshot, 1000L);
		assertTrue(roster.contains("HAROHAD", "aerhva", 1001L));
		assertFalse(roster.contains("Harohad", "Harohad", 1001L));
		assertFalse(roster.contains("Harohad", "Invited", 1001L));
		assertFalse(roster.contains("Other", "Aerhva", 1001L));
		assertFalse(roster.contains("Harohad", "Aerhva", 31000L));
		assertFalse(HolyEmpirePartyIndicators.from("Other", snapshot, 1000L)
			.contains("Other", "Aerhva", 1001L));
	}

	@Test
	public void partyUsesHighestPlayerIndicatorsCategory()
	{
		assertTrue(HolyEmpirePartyIndicators.empireWins(true, EmpireHighlightPriority.ABOVE_ALL, 0, true));
		assertFalse(HolyEmpirePartyIndicators.empireWins(true, EmpireHighlightPriority.BELOW_PARTY, 0, true));
		assertTrue(HolyEmpirePartyIndicators.empireWins(true, EmpireHighlightPriority.BELOW_PARTY, 0, false));
		assertFalse(HolyEmpirePartyIndicators.empireWins(false, EmpireHighlightPriority.ABOVE_ALL, 0, true));
	}

}
