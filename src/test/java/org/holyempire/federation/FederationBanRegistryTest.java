/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.Test;

import static org.junit.Assert.*;

public class FederationBanRegistryTest
{
	private static final Instant TIME = Instant.parse("2026-11-16T16:00:00Z");

	private static BanRegistry.Snapshot sample(String chapter, String... names)
	{
		return BanRegistry.fromVisibleWidget(chapter, Arrays.asList(names), TIME);
	}

	private static void bad(Runnable work)
	{
		try
		{
			work.run();
			fail("Expected rejection");
		}
		catch (IllegalArgumentException expected)
		{
		}
	}

	@Test public void capturesAndMatchesExactNormalizedNamesNotSubstrings()
	{
		BanRegistry store = new BanRegistry();
		BanRegistry.Snapshot one =
			sample("hOly chaos", " Not Needed ", "Other Player", "other player", "",
				   "<col>Widget</col>", "Bad_Player");
		assertEquals("Holy Chaos", one.chapter);
		assertEquals(3, one.names.size());
		store.put(one);
		store.put(sample("Holy Guard", "other player"));
		assertEquals(4, store.total());
		assertEquals(2, store.chapterCount());
		assertEquals(2, store.matches("  OTHER     PLAYER ").size());
		assertEquals(1, store.matches("not needed").size());
		assertTrue(store.matches("other").isEmpty());
		assertTrue(store.matches("not needed 2").isEmpty());
		assertTrue(store.matches("=HYPERLINK").isEmpty());
		assertTrue(store.matches(null).isEmpty());
	}

	@Test public void widgetCaptureRejectsUnknownOrMalformedWithoutOverwriting()
	{
		BanRegistry store = new BanRegistry();
		store.put(sample("Holy Empire", "FirstUser"));
		bad(()
				-> BanRegistry.fromVisibleWidget(
					"Wrong Clan", Collections.singletonList("Banned"), TIME));
		bad(()
				-> BanRegistry.fromVisibleWidget(
					"Holy Empire", Arrays.asList("", "<img=3>", "not a valid rsn 222222222"),
					TIME));
		List<String> excessive = new ArrayList<>();
		for (int i = 0; i < 101; i++)
		{
			excessive.add("rsn" + i);
		}
		bad(() -> BanRegistry.fromVisibleWidget("Holy Empire", excessive, TIME));
		assertEquals(1, store.total());
		assertEquals(1, store.matches("FirstUser").size());
		assertNull(BanRegistry.validName("bad,name"));
		assertNull(BanRegistry.validName("\\nLine"));
	}

	@Test public void explicitEmptyBanCaptureReplacesExistingSnapshot()
	{
		BanRegistry store = new BanRegistry();
		store.put(sample("Holy Empire", "Old Ban"));
		BanRegistry.Snapshot empty = sample("Holy Empire");
		assertEquals(0, empty.names.size());
		store.put(empty);
		assertEquals(0, store.total());
		assertEquals(1, store.chapterCount());
		assertTrue(store.matches("Old Ban").isEmpty());
		assertTrue(BanRegistry
					   .fromVisibleWidget("Holy Empire", Arrays.asList("", "", "  "), TIME)
					   .names.isEmpty());
	}

	@Test public void globalSearchShowsWarningOnlyForExactBanMatches() throws Exception
	{
		FederationPanel[] p = {null};
		SwingUtilities.invokeAndWait(() -> p[0] = new FederationPanel());
		p[0].banRegistry().put(sample("Holy Chaos", "New Recruit"));
		p[0].update(Collections.singletonMap("member", Collections.singletonList("Holy Empire")),
					Collections.emptyMap());
		SwingUtilities.invokeAndWait(() -> {});
		SwingUtilities.invokeAndWait(() -> {
			JTextField search = (JTextField)find(p[0], "holyEmpireGlobalSearch");
			search.setText("New Recruit");
			JTextArea warning = (JTextArea)find(p[0], "holyEmpireRecruitWarning");
			assertNotNull(warning);
			assertTrue(warning.getText().contains("Holy Chaos"));
			search.setText("New");
			assertNull(find(p[0], "holyEmpireRecruitWarning"));
			assertNull(find(p[0], "holyEmpireBanTools"));
		});
	}

	private static java.awt.Component find(java.awt.Container root, String key)
	{
		for (java.awt.Component c : root.getComponents())
		{
			if (key.equals(c.getName()))
			{
				return c;
			}
			if (c instanceof java.awt.Container)
			{
				java.awt.Component nested = find((java.awt.Container)c, key);
				if (nested != null)
				{
					return nested;
				}
			}
		}
		return null;
	}

	@Test public void nameValidatorsPreserveDistinctDisplayAndCanonicalGrammars()
	{
		assertEquals("A_b-c", BanRegistry.validName("  A_b-c  "));
		assertEquals("A B", BanRegistry.validName(" A\u00a0   B "));
		assertNull(BanRegistry.validName("1234567890123"));
		assertNull(BanRegistry.validName("Name\u00e9"));
		assertTrue(ValidationChecks.displayRsn("Ab_c-d"));
		assertFalse(ValidationChecks.rosterRsn("ab_c-d"));
		assertTrue(ValidationChecks.rosterRsn("ab c d"));
		assertTrue(ValidationChecks.bearerLengthValid("a".repeat(24)));
		assertTrue(ValidationChecks.bearerLengthValid("a".repeat(256)));
		assertFalse(ValidationChecks.bearerLengthValid("a".repeat(23)));
		assertFalse(ValidationChecks.bearerLengthValid("a".repeat(257)));
		assertFalse(ValidationChecks.bearerLengthValid(null));
	}

}
