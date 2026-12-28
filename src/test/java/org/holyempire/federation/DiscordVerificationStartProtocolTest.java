/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import org.junit.Test;
import static org.junit.Assert.*;

public class DiscordVerificationStartProtocolTest
{
	@Test public void startSendsUntrustedNativeClanHintAndRuneScapeName() throws Exception
	{
		assertEquals("Harohad", ChapterEventsClient.discordConnectStartRequest(
			"Holy Empire", "Harohad", true).get("rsn").getAsString());
		assertEquals("Holy Empire", ChapterEventsClient.discordConnectStartRequest(
			"Holy Empire", "Harohad", true).get("chapter").getAsString());
		assertEquals("Holy Soul", ChapterEventsClient.discordConnectStartRequest(
			"Holy Soul", "Harohad", true).get("chapter").getAsString());
		assertFalse(ChapterEventsClient.discordConnectStartRequest(
			"Holy Soul", "Harohad", false).has("chapter"));
		assertEquals("Harohad", ChapterEventsClient.discordConnectStartRequest(
			"", "Harohad", false).get("rsn").getAsString());
		assertEquals("{}", ChapterEventsClient.discordConnectStartRequest(
			null, null, false).toString());
	}

	@Test public void noBlockingOnboardingDialogDuringOrAfterAuthorization()
	{
		assertTrue(FederationPanel.isDiscordOnboardingNotice(
			"Complete Discord server onboarding and choose your chapter."));
		assertTrue(FederationPanel.isDiscordOnboardingNotice(
			"Discord is connected. Finish server onboarding and select your chapter. No new authorization is needed."));
		assertTrue(FederationPanel.isDiscordOnboardingNotice(
			"Discord already connected. Finish Discord chapter selection or await officer approval."));
		assertFalse(FederationPanel.shouldPopupDiscordVerificationError(
			true, false, true, false,
			"Complete Discord server onboarding and choose your chapter."));
		assertFalse(FederationPanel.shouldPopupDiscordVerificationError(
			true, false, true, true, "Discord authorization failed."));
		assertTrue(FederationPanel.shouldPopupDiscordVerificationError(
			true, false, true, false, "Discord authorization failed."));
		assertTrue(FederationPanel.shouldPopupDiscordVerificationError(
			false, true, true, false, "Discord authorization failed."));
		assertFalse(FederationPanel.shouldPopupDiscordVerificationError(
			false, true, false, false, "Discord authorization failed."));
	}

	@Test public void failedOnboardingShowsAnErrorButNeverForStaleAccounts()
	{
		assertTrue(FederationPanel.shouldShowDiscordVerificationError(false, true, true));
		assertTrue(FederationPanel.shouldShowDiscordVerificationError(true, false, true));
		assertFalse(FederationPanel.shouldShowDiscordVerificationError(false, false, true));
		assertFalse(FederationPanel.shouldShowDiscordVerificationError(false, true, false));
	}
}
