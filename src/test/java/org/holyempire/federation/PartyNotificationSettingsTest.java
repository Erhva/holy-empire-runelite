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
