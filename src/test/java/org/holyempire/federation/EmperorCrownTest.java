/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.Color;
import java.awt.image.BufferedImage;
import javax.swing.Icon;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class EmperorCrownTest
{
	@Test
	public void approvedCrownHasNativeSizesAndReadableMenuLetter()
	{
		Icon sidebar = HolyEmpireAssets.emperorIcon();
		assertNotNull(sidebar);
		assertEquals(18, sidebar.getIconWidth());
		assertEquals(18, sidebar.getIconHeight());
		BufferedImage menu = HolyEmpireAssets.fallbackRankImage("", true);
		assertNotNull(menu);
		assertEquals(13, menu.getWidth());
		assertEquals(13, menu.getHeight());
		// Transparent corner and opaque central prong distinguish the crown from a square badge.
		assertEquals(0, menu.getRGB(0, 0) >>> 24);
		assertEquals(255, menu.getRGB(6, 0) >>> 24);
		for (int y : new int[] {6, 8, 10})
		{
			Color stroke = new Color(menu.getRGB(7, y), true);
			assertEquals(255, stroke.getAlpha());
			assertTrue(stroke.getRed() < 32 && stroke.getGreen() < 32 && stroke.getBlue() < 32);
		}
		for (int y : new int[] {7, 9})
		{
			Color gap = new Color(menu.getRGB(7, y), true);
			assertEquals(255, gap.getAlpha());
			assertTrue(gap.getRed() > 200 && gap.getGreen() > 150 && gap.getBlue() < 64);
		}
	}
}
