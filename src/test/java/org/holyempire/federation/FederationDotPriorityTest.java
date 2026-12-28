/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import org.junit.Test;
import static org.junit.Assert.*;

public class FederationDotPriorityTest
{
	@Test public void friendRetainsBuiltinDot()
	{
		assertFalse(DotPriority.allowFederationDot(true, false, false, 0, 0, EmpireHighlightPriority.BELOW_CLAN));
	}

	@Test public void friendsChatRetainsBuiltinDot()
	{
		assertFalse(DotPriority.allowFederationDot(false, true, false, 0, 0, EmpireHighlightPriority.BELOW_CLAN));
	}

	@Test public void clanRetainsBuiltinDot()
	{
		assertFalse(DotPriority.allowFederationDot(false, false, true, 0, 0, EmpireHighlightPriority.BELOW_CLAN));
	}

	@Test public void teamRetainsBuiltinDot()
	{
		assertFalse(DotPriority.allowFederationDot(false, false, false, 42, 42, EmpireHighlightPriority.BELOW_CLAN));
	}

	@Test public void noTeamDoesNotMaskOthers()
	{
		assertTrue(DotPriority.allowFederationDot(false, false, false, 0, 0, EmpireHighlightPriority.BELOW_CLAN));
	}

	@Test public void unrelatedTeamEligible()
	{
		assertTrue(DotPriority.allowFederationDot(false, false, false, 17, 42, EmpireHighlightPriority.BELOW_CLAN));
	}
}
