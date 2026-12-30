/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.*;

public class FederationPublicBanWarningsTest
{
	private final Map<String, List<String>> roster = new HashMap<>();
	private final Set<String> hashes = new HashSet<>();

	private void prepare()
	{
		roster.put("rostered", Collections.singletonList("Holy Empire"));
		hashes.add(PublicBanWarnings.hash("Unrostered"));
		// A mistakenly published hash must still be hidden for any roster member.
		hashes.add(PublicBanWarnings.hash("Rostered"));
	}

	@Test public void regularMembersWarnOnlyNonRosteredNames()
	{
		prepare();
		assertTrue(PublicBanWarnings.matches(" unROSTERED ", hashes, roster));
		assertFalse(PublicBanWarnings.matches("Rostered", hashes, roster));
		assertFalse(PublicBanWarnings.matches("Unknown", hashes, roster));
		assertFalse(PublicBanWarnings.matches("Invalid#Name", hashes, roster));
		String message = PublicBanWarnings.publicWarningText("Unrostered");
		assertTrue(message.contains("BAN-LIST WARNING"));
		assertFalse("Public notice must not expose chapter provenance",
					message.contains("Holy Chaos"));
	}

	@Test public void nonKeyMemberRecruitPopupUsesExactRequestedWording()
	{
		assertEquals("HOLY EMPIRE BAN-LIST WARNING\n\n"
						 + "Unrostered appears on a chapter ban-list\n\n"
						 + "Consult an admin before recruiting",
					 PublicBanWarnings.recruitPopupWarningText("Unrostered"));
		assertNull(PublicBanWarnings.recruitPopupWarningText("Invalid#Name"));
		assertFalse("Non-key warning cannot disclose specific chapter",
					PublicBanWarnings.recruitPopupWarningText("Unrostered")
						.contains("Holy Chaos"));
	}

	@Test public void keyHolderCanStillReceivePrivateWarningsForRosteredTarget()
	{
		prepare();
		Map<String, BanDirectoryClient.Chapter> chapter = new LinkedHashMap<>();
		chapter.put("Holy Chaos",
					new BanDirectoryClient.Chapter("Holy Chaos", 1795000000, 1));
		BanDirectoryClient.Snapshot bans = new BanDirectoryClient.Snapshot(
			Collections.singletonList(new BanDirectoryClient.Entry(
				"Holy Chaos", "Rostered", "tracked", 1795000000, "", "", "", false)),
			chapter);
		List<String> matches = RecruitmentGuard.matchingChapters(bans, "rostered");
		assertEquals(Collections.singletonList("Holy Chaos"), matches);
		assertTrue(
			PublicBanWarnings.privateVisible(true, true, "Rostered", matches, roster));
		assertFalse(
			PublicBanWarnings.privateVisible(false, false, "Rostered", matches, roster));
	}

	@Test public void womMemberWithoutNativeClanIsGuestUntilClanDetected()
	{
		prepare();
		EmpireSession session = new EmpireSession();
		session.observe("rostered", "");
		long generation = session.generation();
		WomDirectoryClient.Snapshot data = new WomDirectoryClient.Snapshot(
			roster, Collections.emptyMap(), System.currentTimeMillis(), hashes, true, ChapterDirectory.legacy());
		assertTrue(session.publish("rostered", generation, data));
		assertFalse("Stale WOM roster alone must not grant member access", session.isEligible());
		assertEquals("", session.nativeChapter());
		assertFalse(session.publicBanWarningAvailable("rostered"));
		session.observe("rostered", "Holy Empire");
		assertTrue(session.publish("rostered", session.generation(), data));
		assertTrue(session.isEligible());
		assertTrue(session.publicBanWarningAvailable("rostered"));
		assertTrue(session.publicBanWarningMatch("rostered", "Unrostered"));
		assertFalse(session.publicBanWarningMatch("rostered", "Rostered"));
		assertEquals("Unrostered",
					 RecruitmentGuard.recruitmentTarget(
						 "Recruit", null, "<col=ffffff>Unrostered</col> (level-126)"));
		assertTrue(PublicBanWarnings.publicWarningText("Unrostered")
					   .contains("BAN-LIST WARNING"));
		session.observe("outsider", "");
		assertFalse(session.publicBanWarningMatch("outsider", "Unrostered"));
	}

	@Test public void sessionClearsNonMemberWarningsOnAccountSwitch()
	{
		prepare();
		EmpireSession session = new EmpireSession();
		session.observe("Rostered", "Holy Empire");
		long generation = session.generation();
		WomDirectoryClient.Snapshot data = new WomDirectoryClient.Snapshot(
			roster, Collections.emptyMap(), System.currentTimeMillis(), hashes, true, ChapterDirectory.legacy());
		assertTrue(session.publish("rostered", generation, data));
		assertTrue(session.publicBanWarningMatch("Rostered", "Unrostered"));
		assertFalse(session.publicBanWarningMatch("Rostered", "Rostered"));
		session.observe("New Account", "Holy Empire");
		assertFalse(session.publicBanWarningMatch("Rostered", "Unrostered"));
	}
}
