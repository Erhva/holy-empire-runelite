/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.io.File;
import java.nio.file.Files;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PartyNotificationSettingsTest
{
    @Test
    public void exposesPartyNotificationSettingsWithExpectedDefaults() throws Exception
    {
        ConfigSection section = FederationConfig.class.getField("partySettingsSection")
            .getAnnotation(ConfigSection.class);
        assertNotNull(section);
        assertEquals("Party", section.name());

        FederationConfig defaults = new FederationConfig() {};
        assertTrue(defaults.showPartyMessageInfobox());
        assertTrue(defaults.partyMessageSound());
        assertEquals("", defaults.partyMessageSoundFile());

        ConfigItem infobox = FederationConfig.class.getMethod("showPartyMessageInfobox")
            .getAnnotation(ConfigItem.class);
        ConfigItem sound = FederationConfig.class.getMethod("partyMessageSound")
            .getAnnotation(ConfigItem.class);
        ConfigItem soundFile = FederationConfig.class.getMethod("partyMessageSoundFile")
            .getAnnotation(ConfigItem.class);
        assertEquals("partySettingsSection", infobox.section());
        assertEquals("partySettingsSection", sound.section());
        assertEquals("partySettingsSection", soundFile.section());
    }

    @Test
    public void resolvesValidCustomSoundFileAndRejectsInvalidPaths() throws Exception
    {
        assertNull(FederationPlugin.resolvePartySoundFile(null));
        assertNull(FederationPlugin.resolvePartySoundFile(""));
        assertNull(FederationPlugin.resolvePartySoundFile("   "));
        assertNull(FederationPlugin.resolvePartySoundFile("/nonexistent/holy-empire-missing.wav"));

        File tempDir = Files.createTempDirectory("he-sound-test").toFile();
        try
        {
            assertNull(FederationPlugin.resolvePartySoundFile(tempDir.getAbsolutePath()));
            File empty = new File(tempDir, "empty.wav");
            assertTrue(empty.createNewFile());
            assertNull(FederationPlugin.resolvePartySoundFile(empty.getAbsolutePath()));

            File valid = new File(tempDir, "chime.wav");
            Files.write(valid.toPath(), new byte[] {1, 2, 3, 4});
            assertEquals(valid.getAbsolutePath(),
                FederationPlugin.resolvePartySoundFile(valid.getAbsolutePath()).getAbsolutePath());
            assertEquals(valid.getAbsolutePath(),
                FederationPlugin.resolvePartySoundFile((char) 34 + valid.getAbsolutePath() + (char) 34).getAbsolutePath());
        }
        finally
        {
            for (File f : tempDir.listFiles())
            {
                f.delete();
            }
            tempDir.delete();
        }
    }
}
