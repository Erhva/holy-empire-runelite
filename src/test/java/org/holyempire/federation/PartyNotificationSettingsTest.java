/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.BorderLayout;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JPanel;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.util.Filepath;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PartyNotificationSettingsTest
{
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	@Test
	public void soundImportIsBoundedAndPreservesPreviousSelection() throws Exception
	{
		Filepath root = Filepath.Unchecked.getRooted(folder.getRoot().toPath());
		Filepath selected = root.joinSegment("selected.wav");
		Filepath destination = root.join("plugin-data", "party-notification.wav");
		byte[] sound = { 1, 2, 3, 4 };
		selected.write(sound);
		assertTrue(EmpireHighlightOrderSettings.installPartySound(selected, destination));
		assertArrayEquals(sound, FederationPlugin.readPartySoundBytes(destination));
		selected.write(new byte[0]);
		assertFalse(EmpireHighlightOrderSettings.installPartySound(selected, destination));
		selected.write(new byte[(int)FederationPlugin.MAX_CUSTOM_SOUND_BYTES + 1]);
		assertFalse(EmpireHighlightOrderSettings.installPartySound(selected, destination));
		assertArrayEquals(sound, FederationPlugin.readPartySoundBytes(destination));
		byte[] replacement = { 5, 6, 7 };
		selected.write(replacement);
		assertTrue(EmpireHighlightOrderSettings.installPartySound(selected, destination));
		assertArrayEquals(replacement, FederationPlugin.readPartySoundBytes(destination));
	}

	@Test
	public void bundledImageLoadingUsesTheMemoryDecoder() throws Exception
	{
		assertNotNull(EmpireAssets.readResourceImage(FederationPlugin.class, "/holy-empire-icon.png"));
		assertNull(EmpireAssets.readResourceImage(FederationPlugin.class, "/missing-image-test.png"));
	}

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
		assertTrue(soundFile.hidden());
	}

	@Test
	public void ownedSoundPickerHandlesNullPathAndClearsSavedSelection()
	{
		assertNull(FederationPlugin.readPartySoundBytes(null));
		AtomicReference<String> saved = new AtomicReference<>();
		JPanel picker = EmpireHighlightOrderSettings.soundPicker("custom.wav", null, saved::set);
		assertEquals(EmpireHighlightOrderSettings.SOUND_PICKER_NAME, picker.getName());
		JPanel buttons = (JPanel)((BorderLayout)picker.getLayout()).getLayoutComponent(BorderLayout.SOUTH);
		JButton browse = (JButton)buttons.getComponent(0);
		JButton clear = (JButton)buttons.getComponent(1);
		browse.doClick();
		assertNull(saved.get());
		clear.doClick();
		assertEquals("", saved.get());
	}
}
