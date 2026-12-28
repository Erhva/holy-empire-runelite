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
		EmpirePartyClient.Snapshot snapshot = new EmpirePartyClient.Snapshot(
			"12345", "", Arrays.asList(
				new EmpirePartyClient.Person("1", "Harohad", true, true, "Guest", "", 0, 0, java.util.Collections.emptyMap(), ""),
				new EmpirePartyClient.Person("2", "Aerhva", false, false, "Guest", "", 0, 0, java.util.Collections.emptyMap(), "")),
			Collections.singletonList(new EmpirePartyClient.Person("3", "Invited", false, false, "Guest", "", 0, 0, java.util.Collections.emptyMap(), "")),
			Collections.emptyList(), Collections.emptyList(), "sig");
		PartyIndicators roster = PartyIndicators.from("harohad", snapshot, 1000L);
		assertTrue(roster.contains("HAROHAD", "aerhva", 1001L));
		assertFalse(roster.contains("Harohad", "Harohad", 1001L));
		assertFalse(roster.contains("Harohad", "Invited", 1001L));
		assertFalse(roster.contains("Other", "Aerhva", 1001L));
		assertFalse(roster.contains("Harohad", "Aerhva", 31000L));
		assertFalse(PartyIndicators.from("Other", snapshot, 1000L)
			.contains("Other", "Aerhva", 1001L));
	}

	@Test
	public void partyUsesHighestPlayerIndicatorsCategory()
	{
		assertTrue(PartyIndicators.empireWins(true, EmpireHighlightPriority.ABOVE_ALL, 0, true));
		assertFalse(PartyIndicators.empireWins(true, EmpireHighlightPriority.BELOW_PARTY, 0, true));
		assertTrue(PartyIndicators.empireWins(true, EmpireHighlightPriority.BELOW_PARTY, 0, false));
		assertFalse(PartyIndicators.empireWins(false, EmpireHighlightPriority.ABOVE_ALL, 0, true));
	}

}
