/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class FederationBanResyncReminderTest
{
	private static BanRegistry.Snapshot snapshot(String chapter, String... names)
	{
		return new BanRegistry.Snapshot(chapter, "2026-11-25T00:00:00Z",
			"LIVE_WIDGET", List.of(names));
	}

	@Test public void onlyExplicitModerationMenuActionsPromptSync()
	{
		assertTrue(BanResyncReminder.isModerationAction("Ban"));
		assertTrue(BanResyncReminder.isModerationAction("<col=ff0000>Expel</col>"));
		assertTrue(BanResyncReminder.isModerationAction("Kick from clan"));
		assertTrue(BanResyncReminder.isModerationAction("Ban player"));
		assertTrue(BanResyncReminder.isModerationAction("Remove member"));
		assertFalse(BanResyncReminder.isModerationAction("Ban list"));
		assertFalse(BanResyncReminder.isModerationAction("Unban"));
		assertFalse(BanResyncReminder.isModerationAction("Walk here"));
		assertFalse(BanResyncReminder.isModerationAction("Leave clan"));
		assertFalse(BanResyncReminder.isModerationAction(null));
		int banWidget = (BanWidgetCapture.BANS_GROUP << 16) | 6;
		assertTrue(BanResyncReminder.isNativeBanEditAction("Add",banWidget));
		assertTrue(BanResyncReminder.isNativeBanEditAction("Remove",banWidget));
		assertTrue(BanResyncReminder.isNativeBanEditAction("Unban",banWidget));
		assertFalse(BanResyncReminder.isNativeBanEditAction("Sync Ban List",banWidget));
		assertFalse(BanResyncReminder.isNativeBanEditAction("Add",673 << 16));
	}

	@Test public void onlyConfirmedClanModerationMessagesNotify()
	{
		assertTrue(BanResyncReminder.confirmedClanModeration(
			"<col=ffffff>Example has been banned from the clan.</col>"));
		assertTrue(BanResyncReminder.confirmedClanModeration(
			"Example was expelled from your clan."));
		assertTrue(BanResyncReminder.confirmedClanModeration(
			"Example removed from the clan ban list."));
		assertTrue(BanResyncReminder.confirmedClanModeration(
			"Example added to the clan ban list."));
		assertFalse(BanResyncReminder.confirmedClanModeration(
			"Example has left the clan."));
		assertFalse(BanResyncReminder.confirmedClanModeration(
			"Example was recruited into the clan."));
		assertFalse(BanResyncReminder.confirmedClanModeration(null));
	}

	@Test public void stableNewBanNotifiesOnlyOnce()
	{
		BanResyncReminder watch = new BanResyncReminder();
		var empty = snapshot("Holy Chaos");
		var first = snapshot("Holy Chaos", "MY_SP00N");
		assertFalse(watch.observe(empty));
		assertFalse(watch.observe(empty));
		assertFalse(watch.observe(first));
		assertTrue(watch.observe(first));
		assertFalse(watch.observe(first));
		assertFalse(watch.observe(first));
	}

	@Test public void canonicalVariantsAndUnbansDoNotNotify()
	{
		BanResyncReminder watch = new BanResyncReminder();
		assertFalse(watch.observe(snapshot("Holy Empire", "MY_SP00N")));
		assertFalse(watch.observe(snapshot("Holy Empire", "MY_SP00N")));
		assertFalse(watch.observe(snapshot("Holy Empire", "my sp00n")));
		assertFalse(watch.observe(snapshot("Holy Empire", "my sp00n")));
		assertFalse(watch.observe(snapshot("Holy Empire")));
		assertFalse(watch.observe(snapshot("Holy Empire")));
	}

	@Test public void successfulSyncBaselineDetectsNewBanAndUnban()
	{
		BanResyncReminder watch = new BanResyncReminder();
		var synced = snapshot("Holy Guard","Player A","Player B","Player C");
		watch.synced(synced);
		var removal = snapshot("Holy Guard","Player A","Player C");
		assertFalse(watch.observe(removal));
		assertTrue("Unbanning must remind the officer to sync",watch.observe(removal));
		assertFalse(watch.observe(removal));
		watch.synced(removal);
		assertFalse("Confirming sync clears the outstanding change",watch.observe(removal));
		var added = snapshot("Holy Guard","Player A","Player C","Player D");
		assertFalse(watch.observe(added));
		assertTrue("New bans still remind the officer",watch.observe(added));
	}

	@Test public void lastBanUnbannedRequiresFourConsistentEmptyReads()
	{
		BanResyncReminder watch = new BanResyncReminder();
		watch.synced(snapshot("Holy Guard","Player A"));
		assertFalse(watch.observe(snapshot("Holy Guard")));
		assertFalse(watch.observe(snapshot("Holy Guard")));
		assertFalse(watch.observe(snapshot("Holy Guard")));
		assertTrue("Confirmed zero bans is also a meaningful change",
			watch.observe(snapshot("Holy Guard")));
	}

	@Test public void chapterChangeAndResetEstablishFreshBaseline()
	{
		BanResyncReminder watch = new BanResyncReminder();
		assertFalse(watch.observe(snapshot("Holy Empire")));
		assertFalse(watch.observe(snapshot("Holy Empire")));
		assertFalse(watch.observe(snapshot("Holy Chaos", "one")));
		assertFalse(watch.observe(snapshot("Holy Chaos", "one")));
		watch.reset();
		assertFalse(watch.observe(snapshot("Holy Chaos", "one", "two")));
		assertFalse(watch.observe(snapshot("Holy Chaos", "one", "two")));
	}

	@Test public void emptyWidgetRefillDoesNotProduceFalseNewBan()
	{
		BanResyncReminder watch = new BanResyncReminder();
		var before = snapshot("Sacred Blade", "one");
		var empty = snapshot("Sacred Blade");
		assertFalse(watch.observe(before));
		assertFalse(watch.observe(before));
		assertFalse(watch.observe(empty));
		assertFalse(watch.observe(empty));
		assertFalse(watch.observe(before));
		assertFalse(watch.observe(before));
	}

	@Test public void compiledModerationPatternMatchesPreviousRulesAtBoundaries()
	{
		String[] fragments = {
			"was banned from the clan", "has been unbanned from your clan",
			"you have kicked a member", "you have expelled\nfrom the clan",
			"added to clan list", "removed from\nban list",
			"clan list unbanned", "ban list has been removed",
			"was banned from the clanmate", "not a moderation message", "was kicked from clan",
			"unbanned outside the clan", "you have banned somebody"
		};
		for (String before : new String[] {"", "a", "!", "Player ", "\n", "é"})
			for (String text : fragments)
				for (String after : new String[] {"", "x", ".", "\n", " another member", "9"})
				{
					String message = before + text + after;
					String legacy = message.toLowerCase(java.util.Locale.ROOT).trim();
					boolean expected = legacy.matches("(?s).*\\b(?:has been|was)\\s+(?:banned|unbanned|kicked|expelled)\\s+from\\s+(?:the |your )?clan\\b.*")
						|| legacy.matches("(?s).*\\byou have\\s+(?:banned|unbanned|kicked|expelled)\\b.*\\b(?:clan|member)\\b.*")
						|| legacy.matches("(?s).*\\b(?:added|removed)\\b.*\\b(?:clan|ban)\\s+list\\b.*")
						|| legacy.matches("(?s).*\\b(?:clan|ban)\\s+list\\b.*\\b(?:added|removed|unbanned)\\b.*");
					assertEquals(message, expected, BanResyncReminder.confirmedClanModeration(message));
				}
	}
}
