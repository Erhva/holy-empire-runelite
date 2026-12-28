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
}
