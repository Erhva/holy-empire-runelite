/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import org.junit.Test;
import static org.junit.Assert.*;

public class DiscordVerificationRetryTest
{
	private static final long NOW = 1_850_000_000L;
	private static final String URL =
		"https://discord.com/oauth2/authorize?client_id=1&state=existing";

	private FederationPlugin.DiscordOAuthWindow pending(String url, long expires)
	{
		ChapterEventsClient.OAuthAttempt ticket =
			new ChapterEventsClient.OAuthAttempt("test-id", "private-claim", url, expires);
		return new FederationPlugin.DiscordOAuthWindow(
			"Harohad", "", 27L, false, ticket);
	}

	@Test public void closingTheBrowserAllowsReopeningSamePendingRequest()
	{
		FederationPlugin.DiscordOAuthWindow active = pending(URL, NOW + 600);
		assertTrue(active.mayReopen("Harohad", "", 27L, false, NOW));
		assertEquals(URL, active.request.browserUrl);
	}

	@Test public void completedOAuthStateCannotBeReopenedWhileAwaitingApproval()
	{
		FederationPlugin.DiscordOAuthWindow active = pending(URL, NOW + 600);
		active.completedStatus = "onboarding";
		assertFalse(active.mayReopen("Harohad", "", 27L, false, NOW));
		active.completedStatus = "awaiting-approval";
		assertFalse(active.mayReopen("Harohad", "", 27L, false, NOW));
	}

	@Test public void restartedClientReplacesUrlLessOrExpiredTickets()
	{
		assertFalse(pending("", NOW + 600).mayReopen("Harohad", "", 27L, false, NOW));
		assertFalse(pending(URL, NOW - 1).mayReopen("Harohad", "", 27L, false, NOW));
		assertFalse(pending(URL, NOW + 5).mayReopen("Harohad", "", 27L, false, NOW));
	}

	@Test public void anotherCharacterRoleOrLoginGenerationCannotReuseTicket()
	{
		FederationPlugin.DiscordOAuthWindow active = pending(URL, NOW + 600);
		assertFalse(active.mayReopen("OtherRSN", "", 27L, false, NOW));
		assertFalse(active.mayReopen("Harohad", "Holy Empire", 27L, false, NOW));
		assertFalse(active.mayReopen("Harohad", "", 28L, false, NOW));
		assertFalse(active.mayReopen("Harohad", "", 27L, true, NOW));
	}
}
