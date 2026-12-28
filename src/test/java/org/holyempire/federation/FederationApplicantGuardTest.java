/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.gameval.InterfaceID;
import org.junit.Test;
import static org.junit.Assert.*;

public class FederationApplicantGuardTest
{
	private static final int ACCEPT = InterfaceID.ClansApplicants.ACCEPT;
	private static final int OTHER = InterfaceID.ClansApplicants.REJECT;

	private BanDirectoryClient.Snapshot directory()
	{
		Map<String, BanDirectoryClient.Chapter> chapters = new LinkedHashMap<>();
		chapters.put("Holy Chaos",
					 new BanDirectoryClient.Chapter("Holy Chaos", 1795000000, 1));
		chapters.put("Holy Empire",
					 new BanDirectoryClient.Chapter("Holy Empire", 1795000001, 2));
		return new BanDirectoryClient.Snapshot(
			Arrays.asList(new BanDirectoryClient.Entry("Holy Chaos", "Harohad",
																 "unresolved", 1795000000, "", "", "", false),
						  new BanDirectoryClient.Entry("Holy Empire", "Banned One",
																 "tracked", 1795000001, "", "", "", false)),
			chapters);
	}

	@Test public void detectsNativeApplicantsAcceptAndNotOtherAcceptButtons()
	{
		assertTrue(ApplicantGuard.isApplicantAcceptance("Accept", ACCEPT, 0));
		assertTrue(ApplicantGuard.isApplicantAcceptance("Select", 0, ACCEPT));
		assertTrue(
			ApplicantGuard.isApplicantAcceptance("<col=fff>Accept</col>", OTHER, 0));
		assertFalse(ApplicantGuard.isApplicantAcceptance("Accept", 0, 0));
		assertFalse(ApplicantGuard.isApplicantAcceptance("Select", OTHER, 0));
		assertFalse(ApplicantGuard.isApplicantAcceptance("Reject", OTHER, 0));
		assertFalse(ApplicantGuard.isApplicantAcceptance("Reject", ACCEPT, 0));
		assertFalse(ApplicantGuard.isApplicantAcceptance("Recruit", 0, 0));
		assertFalse(ApplicantGuard.isApplicantAcceptance(
			"Accept", InterfaceID.ClansApplicants.ACCEPT + 65536, 0));
	}

	@Test public void matchesOnlySelectedDetailsNotUnrelatedApplicants()
	{
		assertEquals("Harohad",
					 ApplicantGuard.matchedBannedApplicant(
						 directory(), Arrays.asList("Applicant: <col=ffee00>Harohad</col>",
													"Combat level: 126")));
		assertEquals("Harohad", ApplicantGuard.matchedBannedApplicant(
									directory(), Collections.singletonList("Harohad (level-126)")));
		assertNull("A non-banned applicant is not falsely accused",
				   ApplicantGuard.matchedBannedApplicant(
					   directory(), Collections.singletonList("Safe User")));
		assertNull("No directory means no private leakage",
				   ApplicantGuard.matchedBannedApplicant(
					   null, Collections.singletonList("Harohad")));
		assertNull("Do not match a different person's name embedded in a sentence",
				   ApplicantGuard.matchedBannedApplicant(
					   directory(), Collections.singletonList("A player named Harohad applied")));
		assertNull("Ambiguous selected details must not pick the wrong applicant",
				   ApplicantGuard.matchedBannedApplicant(
					   directory(), Arrays.asList("Harohad", "Banned One")));
	}

	@Test public void clearKnownBannedAndUnknownStatusAreDistinguished()
	{
		BanDirectoryClient.Snapshot approved = directory();
		assertEquals(ApplicantGuard.Status.BANNED,
					 ApplicantGuard.status(
						 approved, Collections.singletonList("Applicant: Harohad")));
		assertEquals(ApplicantGuard.Status.CLEAR,
					 ApplicantGuard.status(
						 approved, Arrays.asList("Applicant: Safe Player", "Combat level: 100")));
		assertEquals(ApplicantGuard.Status.UNVERIFIED,
					 ApplicantGuard.status(
						 approved, Collections.singletonList("Applicant name unavailable")));
		assertEquals(
			ApplicantGuard.Status.UNVERIFIED,
			ApplicantGuard.status(null, Collections.singletonList("Applicant: Harohad")));
		assertEquals(
			ApplicantGuard.Status.UNVERIFIED,
			ApplicantGuard.status(approved, Arrays.asList("Harohad", "Safe Player")));
	}

	@Test public void onlyConfirmedBanCancelsApplicantsAccept()
	{
		assertTrue(
			ApplicantGuard.shouldCancelAccept(ApplicantGuard.Status.BANNED));
		assertFalse(
			"A verified nonmatch must not cause a popup or cancellation",
			ApplicantGuard.shouldCancelAccept(ApplicantGuard.Status.CLEAR));
		assertFalse("An unresolved name must not interrupt ordinary applicants",
					ApplicantGuard.shouldCancelAccept(
						ApplicantGuard.Status.UNVERIFIED));
	}

	@Test public void emptyApplicantsScreenDoesNotWarnOrBlock()
	{
		BanDirectoryClient.Snapshot approved = directory();
		List<String> emptyScreen = Arrays.asList("Choose an applicant", "---", "Skill total: ---",
												 "Invite applications", "Back", "Refresh", "...");
		assertNull(ApplicantGuard.selectedApplicantName(emptyScreen));
		assertFalse(ApplicantGuard.hasSelectedIdentityEvidence(emptyScreen));
		assertTrue(ApplicantGuard.hasSelectedIdentityEvidence(
			Arrays.asList("Harohad", "99", "Skill total: 1820")));
		assertNull(ApplicantGuard.matchedBannedApplicant(approved, emptyScreen));
		assertFalse(ApplicantGuard.shouldCancelAccept(
			ApplicantGuard.status(approved, emptyScreen)));
		assertFalse(ApplicantGuard.shouldCancelAccept(ApplicantGuard.status(
			approved, Collections.singletonList("Applicant: Safe Person"))));
		assertTrue(ApplicantGuard.shouldCancelAccept(ApplicantGuard.status(
			approved, Collections.singletonList("Applicant: Harohad"))));
	}

	@Test public void selectedNameDetectionPrefersExplicitNameNotOtherFields()
	{
		assertEquals("Harohad",
					 ApplicantGuard.selectedApplicantName(Arrays.asList(
						 "Applicant: Harohad", "Combat level: 126", "Total level: 1850")));
		assertEquals("Harohad", ApplicantGuard.selectedApplicantName(
									Arrays.asList("Harohad", "Combat level: 126")));
		assertEquals("Harohad", ApplicantGuard.selectedApplicantName(Arrays.asList(
									"Harohad", "99", "84", "72", "---", "Skill total: 2050")));
		assertEquals("123", ApplicantGuard.selectedApplicantName(
								Arrays.asList("Applicant: 123", "99", "82")));
		assertNull(ApplicantGuard.selectedApplicantName(
			Arrays.asList("99", "84", "72", "---", "Skill total: 2050")));
		assertNull(
			ApplicantGuard.selectedApplicantName(Arrays.asList("Harohad", "Banned One")));
		assertNull(ApplicantGuard.selectedApplicantName(
			Arrays.asList("Applicant: Harohad", "Applicant: Banned One")));
		assertNull(
			ApplicantGuard.selectedApplicantName(Collections.singletonList("Accept")));
	}

	@Test public void warnsWithoutLeakingPrivateNamesWhenSelectedNameUnknown()
	{
		String generic = ApplicantGuard.unverifiedWarning();
		assertTrue(generic.contains("not been verified"));
		assertTrue(generic.contains("Owner or Deputy Owner"));
		assertFalse(generic.contains("Harohad"));
		String matched = ApplicantGuard.bannedWarning(
			"Harohad", Collections.singletonList("Holy Chaos"));
		assertTrue(matched.contains("Harohad"));
		assertTrue(matched.contains("Holy Chaos"));
		assertTrue(matched.contains("Applicants -> Accept"));
	}
}
