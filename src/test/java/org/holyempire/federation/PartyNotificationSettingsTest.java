/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.BorderLayout;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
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
	public void replacesSoundConfigRowWithFilepathPickerAndHandlesNullPath()
	{
		assertNull(FederationPlugin.readPartySoundBytes(null));

		JPanel row = new JPanel(new BorderLayout());
		row.add(new JLabel("Party notification sound file"), BorderLayout.CENTER);
		row.add(new JTextField(), BorderLayout.SOUTH);
		AtomicReference<String> saved = new AtomicReference<>();

		assertTrue(EmpireHighlightOrderSettings.replaceSoundFilePlaceholder(row, "", null, saved::set));
		assertEquals(
			EmpireHighlightOrderSettings.SOUND_PICKER_NAME,
			((BorderLayout) row.getLayout()).getLayoutComponent(BorderLayout.SOUTH).getName());
	}
}
