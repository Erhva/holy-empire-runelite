/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Instant;
import java.util.EnumSet;
import net.runelite.client.util.Filepath;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class FederationDiscordPendingStoreTest
{
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void pendingTicketSurvivesRestartButIsAccountAndChapterScoped()
        throws Exception
    {
        Path root=tmp.getRoot().toPath().resolve("pending-oauth");
        FederationDiscordPendingStore store=new FederationDiscordPendingStore(
            new FederationOfficerCredentialStore(Filepath.Unchecked.getRooted(root)));
        ChapterEventsClient.OAuthAttempt ticket=new ChapterEventsClient.OAuthAttempt(
            "0123456789abcdef0123456789abcdef",
            "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFGH",
            "https://discord.com/oauth2/authorize",
            Instant.now().getEpochSecond()+2L*86400L);
        store.save("Example RSN","Holy Chaos",ticket);
        FederationDiscordPendingStore reopened=new FederationDiscordPendingStore(
            new FederationOfficerCredentialStore(Filepath.Unchecked.getRooted(root)));
        ChapterEventsClient.OAuthAttempt loaded=reopened.read("Example RSN","Holy Chaos");
        assertNotNull(loaded);
        assertEquals(ticket.id,loaded.id);
        assertEquals(ticket.claim,loaded.claim);
        assertEquals(ticket.expiresAt,loaded.expiresAt);
        assertEquals("",loaded.browserUrl);
        assertNull(reopened.read("Other RSN","Holy Chaos"));
        assertNull(reopened.read("Example RSN","Holy Guard"));
        try (java.util.stream.Stream<Path> files=Files.list(root))
        {
            Path path=files.findFirst().orElseThrow();
            assertEquals(EnumSet.of(PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE),Files.getPosixFilePermissions(path));
            assertFalse(Files.readString(path).contains(ticket.claim));
        }
        reopened.clear("Example RSN");
        assertNull(store.read("Example RSN","Holy Chaos"));
    }

    @Test public void expiredOrExcessivelyLongTicketsNeverResume() throws Exception
    {
        FederationDiscordPendingStore store=new FederationDiscordPendingStore(
            new FederationOfficerCredentialStore(Filepath.Unchecked.getRooted(
                tmp.getRoot().toPath().resolve("pending-extra"))));
        ChapterEventsClient.OAuthAttempt expired=new ChapterEventsClient.OAuthAttempt(
            "0123456789abcdef0123456789abcdef",
            "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFGH", "unused",
            Instant.now().getEpochSecond()-1);
        store.save("Example RSN","Holy Chaos",expired);
        assertNull(store.read("Example RSN","Holy Chaos"));
        ChapterEventsClient.OAuthAttempt tooLong=new ChapterEventsClient.OAuthAttempt(
            expired.id,expired.claim,"unused",
            Instant.now().getEpochSecond()+6L*86400L);
        store.save("Example RSN","Holy Chaos",tooLong);
        assertNull(store.read("Example RSN","Holy Chaos"));
    }
}
