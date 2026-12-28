/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import javax.swing.Icon;
import javax.swing.ImageIcon;

/** Sidebar art: display uses verified memory cache or bundled icons; never HTTP on the EDT. */
final class HolyEmpireAssets
{
	private static final Map<String, Icon> CACHE = new ConcurrentHashMap<>();
	private static final Map<String, BufferedImage> FALLBACK_RANKS = new ConcurrentHashMap<>();
	private static volatile RemoteChapterImages remoteImages;
	private static volatile Map<String, BufferedImage> nativeRankImages = java.util.Collections.emptyMap();
	private static final Icon MISSING =
		new ImageIcon(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB));

	private HolyEmpireAssets()
	{
	}

	private static Icon load(String path)
	{
		return CACHE.computeIfAbsent(path, key -> {
			try (InputStream in = HolyEmpireAssets.class.getResourceAsStream(key))
			{
				if (in == null)
				{
					return MISSING;
				}
				BufferedImage png = ImageIO.read(in);
				if (png == null)
				{
					return MISSING;
				}
				if (key.startsWith("/chapter-icons/"))
				{
					BufferedImage square = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
					Graphics2D graphics = square.createGraphics();
					double ratio =
						Math.min(1.0, Math.min(32.0 / png.getWidth(), 32.0 / png.getHeight()));
					int width = Math.max(1, (int)Math.round(png.getWidth() * ratio));
					int height = Math.max(1, (int)Math.round(png.getHeight() * ratio));
					graphics.drawImage(png, (32 - width) / 2, (32 - height) / 2, width, height,
									   null);
					graphics.dispose();
					png = square;
				}
				return new ImageIcon(png);
			}
			catch (IOException e)
			{
				return MISSING;
			}
		});
	}

	static void useRemoteChapterImages(RemoteChapterImages images)
	{
		remoteImages = images;
	}

	static Icon chapterIcon(String key)
	{
		return chapterIcon(key, null);
	}

	static Icon chapterIcon(String key, String digest)
	{
		RemoteChapterImages images = remoteImages;
		Icon verified = images == null ? null : images.iconForHash(digest);
		if (verified != null)
		{
			return verified;
		}
		Icon fallback = key != null && key.matches("[a-z0-9-]{1,32}")
							? load("/chapter-icons/" + key + ".png")
							: MISSING;
		return fallback == MISSING ? load("/chapter-icons/holy-empire.png") : fallback;
	}

	/** Bundled icon artwork; neither sidebar rendering nor loading needs a network request. */
	static Icon socialIcon(String name)
	{
		if (!"discord".equals(name) && !"clanfinder".equals(name))
		{
			return null;
		}
		Icon source = load("/social-icons/" + name + ".png");
		if (source == MISSING || !(source instanceof ImageIcon))
		{
			return null;
		}
		BufferedImage scaled = new BufferedImage(22, 22, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphic = scaled.createGraphics();
		graphic.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
								 java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		graphic.drawImage(((ImageIcon)source).getImage(), 0, 0, 22, 22, null);
		graphic.dispose();
		return new ImageIcon(scaled);
	}

	/** Draw the small Emperor glyph at its final size, without downsampling. */
	private static final class EmperorBadge
	{
		static final BufferedImage MENU = create(13);
		static final Icon ICON = new ImageIcon(create(18));

		private static BufferedImage create(int size)
		{
			BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			try
			{
				g.setColor(new java.awt.Color(29, 24, 15));
				g.fillRect(0, 0, size, size);
				g.setColor(new java.awt.Color(205, 170, 99));
				g.drawRect(0, 0, size - 1, size - 1);
				int x = size == 13 ? 3 : 4;
				int y = size == 13 ? 2 : 3;
				int width = size - 2 * x;
				int height = size - 2 * y;
				int stroke = size == 13 ? 2 : 3;
				g.setColor(new java.awt.Color(255, 227, 128));
				g.fillRect(x, y, stroke, height);
				g.fillRect(x, y, width, stroke);
				g.fillRect(x, y + (height - stroke) / 2, width - 1, stroke);
				g.fillRect(x, y + height - stroke, width, stroke);
			}
			finally
			{
				g.dispose();
			}
			return image;
		}
	}

	static Icon emperorIcon()
	{
		return EmperorBadge.ICON;
	}

	/** Client-thread snapshot; sidebar readers never call game APIs on the EDT. */
	static boolean useNativeRankImages(Map<String, BufferedImage> images)
	{
		if (nativeRankImages.equals(images))
		{
			return false;
		}
		nativeRankImages = java.util.Collections.unmodifiableMap(new java.util.HashMap<>(images));
		return true;
	}

	static BufferedImage nativeRankImage(String rank)
	{
		return nativeRankImages.get(NativeRankImages.key(rank));
	}

	static BufferedImage fallbackRankImage(String rank, boolean emperor)
	{
		if (emperor)
		{
			return EmperorBadge.MENU;
		}
		String key = "rank:" + NativeRankImages.key(rank);
		return FALLBACK_RANKS.computeIfAbsent(key, ignored -> {
			Icon icon = bundledRankIcon(rank);
			if (!(icon instanceof ImageIcon))
			{
				return null;
			}
			BufferedImage image = new BufferedImage(13, 13, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			try
			{
				g.drawImage(((ImageIcon)icon).getImage(), 0, 0, 13, 13, null);
			}
			finally
			{
				g.dispose();
			}
			return image;
		});
	}

	static Icon rankIcon(String rawRank)
	{
		BufferedImage nativeImage = nativeRankImage(rawRank);
		return nativeImage == null ? bundledRankIcon(rawRank) : new ImageIcon(nativeImage);
	}

	private static Icon bundledRankIcon(String rawRank)
	{
		if (rawRank == null || rawRank.trim().isEmpty())
		{
			return null;
		}
		String slug = rawRank.toLowerCase(Locale.ROOT).trim().replaceAll("[^a-z0-9]+", "-");
		if (slug.isEmpty() || slug.equals("unranked"))
		{
			return null;
		}
		Icon icon = load("/rank-icons/" + slug + ".png");
		return icon == MISSING ? null : icon;
	}
}
