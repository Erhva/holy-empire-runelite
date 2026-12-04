/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Arrays;

/** Owner-only, account-specific local OAuth ticket recovery; never sync tickets. */
final class FederationDiscordPendingStore
{
    private final FederationOfficerCredentialStore privateData;

    FederationDiscordPendingStore(FederationOfficerCredentialStore store)
    {
        privateData = store;
    }

    synchronized void save(String rsn, String chapter, ChapterEventsClient.OAuthAttempt ticket)
        throws IOException
    {
        if (chapter == null || chapter.length() > 64 ||
            chapter.indexOf('\n') != -1 || chapter.indexOf('\r') != -1)
            throw new IOException("Invalid pending chapter");
        String text = ticket.id + "\n" + ticket.claim + "\n" + chapter + "\n" +
            ticket.expiresAt;
        byte[] raw = text.getBytes(StandardCharsets.UTF_8);
        try
        {
            String value = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
            if (value.length() > 256)
                throw new IOException("Pending ticket exceeds private storage limit");
            privateData.save(rsn, value.toCharArray());
        }
        finally
        {
            Arrays.fill(raw, (byte)0);
        }
    }

    synchronized ChapterEventsClient.OAuthAttempt read(String rsn, String chapter)
    {
        try
        {
            String encoded = privateData.read(rsn);
            if (encoded.isEmpty())
                return null;
            byte[] raw = Base64.getUrlDecoder().decode(encoded);
            if (raw.length > 192)
                return null;
            String[] lines = new String(raw, StandardCharsets.UTF_8).split("\n", -1);
            Arrays.fill(raw, (byte)0);
            if (lines.length != 4 || !chapter.equals(lines[2]) ||
                !lines[0].matches("[a-f0-9]{32}") ||
                !lines[1].matches("[A-Za-z0-9_-]{32,128}"))
                return null;
            long expires = Long.parseLong(lines[3]);
            long now = Instant.now().getEpochSecond();
            if (expires <= now || expires > now + 3L * 86400L + 60L)
                return null;
            return new ChapterEventsClient.OAuthAttempt(
                lines[0], lines[1], "", expires);
        }
        catch (RuntimeException error)
        {
            return null;
        }
    }

    synchronized void clear(String rsn)
    {
        try
        {
            privateData.clear(rsn);
        }
        catch (IOException ignored)
        {
        }
    }
}
