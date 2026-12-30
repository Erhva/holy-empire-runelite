/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Test;

import static org.junit.Assert.*;

public class WomDirectoryClientTest
{
	private static void add(int group, String name, String rank, Map<String, Set<String>> roster)
		throws IOException
	{
		String role = rank == null ? "null" : "\"" + rank + "\"";
		String body = "{\"id\":" + group + ",\"memberships\":[{\"player\":{\"displayName\":\"" +
					  name + "\"},\"role\":" + role + "}]}";
		int index = group == 4586 ? 0 : 1;
		WomDirectoryClient.mergeGroup(new JsonParser().parse(body).getAsJsonObject(), WomDirectoryClient.GROUPS[index], WomDirectoryClient.CLANS[index],
									  roster, new java.util.HashMap<>());
	}

	@Test public void bronzeRosterMemberQualifies() throws Exception
	{
		Map<String, Set<String>> roster = new HashMap<>();
		add(4586, "Bronze User", "bronze", roster);
		assertTrue(roster.containsKey("bronze user"));
		assertTrue(roster.containsKey("bronze user"));
	}

	@Test public void memberInMultipleGroupsHasBothLabels() throws Exception
	{
		Map<String, Set<String>> roster = new HashMap<>();
		add(4586, "Test User", "bronze", roster);
		add(26050, "Test User", "chaos", roster);
		assertTrue(roster.containsKey("test user"));
		assertEquals(new TreeSet<>(Arrays.asList("Holy Empire", "Holy Chaos")),
					 roster.get("test user"));
	}

	@Test public void missingRankStillCountsAsMember() throws Exception
	{
		Map<String, Set<String>> roster = new HashMap<>();
		add(4586, "Test User", null, roster);
		assertTrue(roster.containsKey("test user"));
	}

	@Test(expected = IOException.class) public void mismatchedGroupRejected() throws Exception
	{
		WomDirectoryClient.mergeGroup(
			new JsonParser().parse("{\"id\":26050,\"memberships\":[]}").getAsJsonObject(), WomDirectoryClient.GROUPS[0], WomDirectoryClient.CLANS[0],
			new HashMap<>(), new java.util.HashMap<>());
	}

	@Test public void normalizesRuneScapeNonbreakingSpaces()
	{
		assertEquals("test user", WomDirectoryClient.normalize(" Test\u00a0User "));
	}
	@Test public void normalizesRuneScapeUnderscores()
	{
		assertEquals("my sp00n", WomDirectoryClient.normalize("MY_SP00N"));
		assertEquals("my sp00n", WomDirectoryClient.normalize(" my__sp00n "));
		assertEquals("mysp00n", WomDirectoryClient.normalize("mysp00n"));
	}
	@Test public void jagexSeparatorsAndDistinctIdentities() throws Exception
	{
		assertEquals("my sp00n", WomDirectoryClient.normalize("MY-SP00N"));
		assertEquals("my sp00n", WomDirectoryClient.normalize("MY\u00a0SP00N"));
		assertNotEquals("my sp00n", WomDirectoryClient.normalize("my spOOn"));
		assertNotEquals("my sp00n", WomDirectoryClient.normalize("mysp00n"));
		assertNotEquals("my sp00n", WomDirectoryClient.normalize("my sp00n\u200b"));
		assertNotEquals("alpha", WomDirectoryClient.normalize("alph\u00e9a"));
		Map<String, Set<String>> roster = new HashMap<>();
		add(4586, "My-Sp00n", "bronze", roster);
		assertTrue(roster.containsKey("my sp00n"));
	}

	@Test(expected = IOException.class) public void duplicateCanonicalNamesRejected() throws Exception
	{
		String json = "{\"id\":4586,\"memberships\":["
			+ "{\"player\":{\"displayName\":\"My-Sp00n\"}},"
			+ "{\"player\":{\"displayName\":\"My_Sp00n\"}}]}";
		WomDirectoryClient.mergeGroup(new JsonParser().parse(json).getAsJsonObject(), WomDirectoryClient.GROUPS[0], WomDirectoryClient.CLANS[0],
			new HashMap<>(), new java.util.HashMap<>());
	}

	@Test public void normalizerMatchesLegacyBehavior()
	{
		assertEquals("", WomDirectoryClient.normalize(null));
		char[] alphabet = {'A', 'Z', 'a', 'q', '0', '9', ' ', '_', '-', '\u00a0',
			'\u200b', '\u00e9', '\u0130', '\t', '\n', '!', '\u0000', '\ud83d'};
		for (char a : alphabet)
			for (char b : alphabet)
				for (char c : alphabet)
					assertLegacyNormalization(new String(new char[]{a, b, c}));
		for (int c = 0; c < 128; c++)
			assertLegacyNormalization(" A_- " + (char)c + "\u00a0b- 9 ");
		assertLegacyNormalization("  MY__SP00N--- ");
		assertLegacyNormalization("__--\u00a0");
	}

	private static void assertLegacyNormalization(String source)
	{
		String plain = source.replace('\u00a0', ' ');
		String expected = plain.matches("[A-Za-z0-9 _-]*")
			? net.runelite.client.util.Text.toJagexName(plain).toLowerCase(java.util.Locale.ROOT).replaceAll(" +", " ")
			: plain;
		assertEquals(expected, WomDirectoryClient.normalize(source));
	}

	@org.junit.Test
	public void longerNamesMatchLegacyNormalization()
	{
		java.util.Random random = new java.util.Random(20261229L);
		String alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 _-\u00a0";
		for (int i = 0; i < 2000; i++)
		{
			StringBuilder name = new StringBuilder();
			int length = random.nextInt(41);
			for (int j = 0; j < length; j++)
				name.append(alphabet.charAt(random.nextInt(alphabet.length())));
			if (i % 5 == 0)
				name.insert(random.nextInt(name.length() + 1), '\u00e9');
			assertLegacyNormalization(name.toString());
		}
		String canonical = "alpha player";
		org.junit.Assert.assertSame(canonical, WomDirectoryClient.normalize(canonical));
	}

}
