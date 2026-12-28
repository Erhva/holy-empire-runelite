/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import javax.swing.ImageIcon;
import net.runelite.api.EnumComposition;
import net.runelite.api.clan.ClanTitle;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class NativeRankImagesTest
{
	private static EnumComposition rankEnum(int[] ids, Map<Integer, String> values)
	{
		return (EnumComposition)Proxy.newProxyInstance(EnumComposition.class.getClassLoader(),
			new Class<?>[] {EnumComposition.class}, (instance, method, args) -> {
				switch (method.getName())
				{
					case "getKeys": return ids;
					case "getStringValue": return values.getOrDefault((Integer)args[0], "null");
					default: throw new AssertionError(method.getName());
				}
			});
	}

	@Test public void usesRealClientTitlesAndSpriteDimensionsWithoutScaling()
	{
		BufferedImage captain = new BufferedImage(17, 9, BufferedImage.TYPE_INT_ARGB);
		BufferedImage deputy = new BufferedImage(13, 12, BufferedImage.TYPE_INT_ARGB);
		BufferedImage special = new BufferedImage(15, 13, BufferedImage.TYPE_INT_ARGB);
		EnumComposition names = rankEnum(new int[] {11, 22}, Map.of(11, "Captain", 22, "Tz-Kal"));
		EnumComposition graphics = rankEnum(new int[] {11, 22, -2}, Collections.emptyMap());
		NativeRankImages.Snapshot result = NativeRankImages.read(names, graphics,
			Arrays.asList(new ClanTitle(-2, "Deputy Owner"), new ClanTitle(999, "Unknown")),
			title -> title.getId() == 11 ? captain : title.getId() == 22 ? special : deputy);
		assertTrue(result.complete);
		assertEquals(3, result.images.size());
		assertSame(captain, result.images.get(NativeRankImages.key("captain")));
		assertSame(deputy, result.images.get(NativeRankImages.key("deputy_owner")));
		assertSame(special, result.images.get(NativeRankImages.key("tzkal")));
		assertNull(result.images.get("unknown"));
		try
		{
			assertTrue(HolyEmpireAssets.useNativeRankImages(result.images));
			assertFalse(HolyEmpireAssets.useNativeRankImages(result.images));
			assertSame(captain, ((ImageIcon)HolyEmpireAssets.rankIcon("CAPTAIN")).getImage());
			assertEquals(17, HolyEmpireAssets.rankIcon("captain").getIconWidth());
			assertSame(deputy, HolyEmpireAssets.nativeRankImage("Deputy Owner"));
			assertNotNull(HolyEmpireAssets.rankIcon("administrator")); // bundled fallback
			assertNotNull(HolyEmpireAssets.emperorIcon());
			assertNull(HolyEmpireAssets.rankIcon("unknown"));
		}
		finally
		{
			HolyEmpireAssets.useNativeRankImages(Collections.emptyMap());
		}
	}

	@Test public void retriesUnloadedSpritesAndUsesAvailableImagesImmediately()
	{
		BufferedImage available = new BufferedImage(13, 13, BufferedImage.TYPE_INT_ARGB);
		EnumComposition names = rankEnum(new int[] {1, 2, 3}, Map.of(1, "Owner", 2, "Bronze", 3, "Guest"));
		NativeRankImages.Snapshot result = NativeRankImages.read(names, names, Collections.emptyList(), title -> {
			if (title.getId() == 1)
			{
				return available;
			}
			if (title.getId() == 2)
			{
				return null;
			}
			throw new IllegalStateException("Sprite not loaded");
		});
		assertFalse(result.complete);
		assertSame(available, result.images.get("owner"));
		assertNull(result.images.get("bronze"));
		assertNull(result.images.get("guest"));
	}
}
