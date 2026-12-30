/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import net.runelite.client.config.ConfigItem;
import org.junit.Test;

import static org.junit.Assert.*;

public class EmpireHighlightOrderSettingsTest
{
	private static Component named(Component root, String name)
	{
		if (name.equals(root.getName()))
		{
			return root;
		}
		if (root instanceof Container)
		{
			for (Component child : ((Container)root).getComponents())
			{
				Component found = named(child, name);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}

	@Test public void usesNativePriorityConfigAndPreservesSavedKey() throws Exception
	{
		ConfigItem priority = FederationConfig.class.getMethod("empireHighlightPriority")
			.getAnnotation(ConfigItem.class);
		assertFalse(priority.hidden());
		assertEquals("empireHighlightPriority", priority.keyName());
		assertEquals(EmpireHighlightPriority.BELOW_CLAN, new FederationConfig() {}.empireHighlightPriority());
	}

	@Test public void ownedEditorSavesPriorityChangesAndShowsSevenRows()
	{
		List<EmpireHighlightPriority> saved = new ArrayList<>();
		JPanel editor = EmpireHighlightOrderDialog.editor(EmpireHighlightPriority.BELOW_CLAN, saved::add, false);
		assertEquals("1.  Party", ((JLabel)named(editor, "holyEmpirePriorityLabel:0")).getText());
		assertEquals("6.  Holy Empire", ((JLabel)named(editor, "holyEmpirePriorityLabel:5")).getText());
		assertEquals("7.  Others", ((JLabel)named(editor, "holyEmpirePriorityLabel:6")).getText());
		((JButton)named(editor, "holyEmpirePriorityMoveUp")).doClick();
		assertEquals(EmpireHighlightPriority.BELOW_TEAM, saved.get(0));
		assertEquals("5.  Holy Empire", ((JLabel)named(editor, "holyEmpirePriorityLabel:4")).getText());
		assertEquals("6.  Clan", ((JLabel)named(editor, "holyEmpirePriorityLabel:5")).getText());
		((JButton)named(editor, "holyEmpirePriorityMoveDown")).doClick();
		assertEquals(EmpireHighlightPriority.BELOW_CLAN, saved.get(1));
	}
}
