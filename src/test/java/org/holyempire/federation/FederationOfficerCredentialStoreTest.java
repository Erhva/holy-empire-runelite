/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.util.Filepath;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class FederationOfficerCredentialStoreTest
{
	@Rule public TemporaryFolder tmp = new TemporaryFolder();
	private static final String SAMPLE =
		"Example_officer_token_abcdefghijklmnopqrstuvwxyz0123456789";

	@Test public void localKeysAreAccountScopedAndPrivate() throws Exception
	{
		Path root = tmp.getRoot().toPath().resolve("officers");
		FederationOfficerCredentialStore store =
			new FederationOfficerCredentialStore(Filepath.Unchecked.getRooted(root));
		store.save("Erhva", SAMPLE.toCharArray());
		assertEquals(SAMPLE, store.read("ERHVA"));
		assertEquals("", store.read("AnotherUser"));
		assertTrue(Files.isDirectory(root));
		try (java.util.stream.Stream<Path> paths = Files.list(root))
		{
			Path key = paths.findFirst().orElseThrow();
			assertFalse(key.getFileName().toString().contains("Erhva"));
			assertEquals(
				EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
				Files.getPosixFilePermissions(key));
		}
		store.clear("Erhva");
		assertEquals("", store.read("Erhva"));
	}

	@Test public void rotatedRememberedTokenIsNeverOverwrittenByStaleRefresh()
		throws Exception
	{
		Path root = tmp.getRoot().toPath().resolve("discord-remembered");
		FederationOfficerCredentialStore store =
			new FederationOfficerCredentialStore(Filepath.Unchecked.getRooted(root));
		String first = "A".repeat(64);
		String rotated = "B".repeat(64);
		String newerOAuth = "C".repeat(64);
		store.save("Erhva", first.toCharArray());
		assertTrue(store.replaceIfUnchanged("Erhva", first, rotated.toCharArray()));
		assertEquals(rotated, store.read("ERHVA"));
		store.save("Erhva", newerOAuth.toCharArray());
		assertFalse(store.replaceIfUnchanged("Erhva", first, rotated.toCharArray()));
		assertEquals(newerOAuth, store.read("Erhva"));
		// The originally bound character key is still safe to update while
		// another RuneScape character is active on the same client profile.
		assertTrue(store.replaceIfUnchanged("Erhva", newerOAuth, first.toCharArray()));
		assertEquals(first, store.read("Erhva"));
	}

	@Test public void invalidTokensCannotBeSaved() throws Exception
	{
		Path dir = tmp.getRoot().toPath().resolve("officer-private");
		FederationOfficerCredentialStore store =
			new FederationOfficerCredentialStore(Filepath.Unchecked.getRooted(dir));
		try
		{
			store.save("Erhva", "short".toCharArray());
			fail("Short credentials must not be accepted");
		}
		catch (java.io.IOException expected)
		{
		}
		try
		{
			store.save("Erhva", (SAMPLE + "!").toCharArray());
			fail("Invalid bearer characters must be rejected");
		}
		catch (java.io.IOException expected)
		{
		}
		assertFalse(Files.exists(dir));
	}

	@Test public void symlinkCredentialIsRejected() throws Exception
	{
		Path dir = tmp.getRoot().toPath().resolve("officer-private");
		FederationOfficerCredentialStore store =
			new FederationOfficerCredentialStore(Filepath.Unchecked.getRooted(dir));
		store.save("Erhva", SAMPLE.toCharArray());
		try (java.util.stream.Stream<Path> entries = Files.list(dir))
		{
			Path key = entries.findFirst().orElseThrow();
			Files.delete(key);
			Path redirect = tmp.newFile("other-file.txt").toPath();
			Files.writeString(redirect, SAMPLE);
			Files.createSymbolicLink(key, redirect);
			assertEquals("", store.read("Erhva"));
			store.clear("Erhva");
			assertEquals(SAMPLE, Files.readString(redirect));
		}
	}

	@Test public void legacyDirectoryMigrationIsDeclared()
	{
		PluginDescriptor desc = FederationPlugin.class.getAnnotation(PluginDescriptor.class);
		assertEquals("holy-empire", desc.internalName());
		assertEquals("holy-empire-officers", desc.legacyDataDirectory());
	}
}
