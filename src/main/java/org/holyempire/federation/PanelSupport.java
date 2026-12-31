/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.Border;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.Filepath;

import static com.google.common.base.Strings.isNullOrEmpty;
import static java.lang.Math.max;
import static java.lang.System.nanoTime;
import static javax.swing.BorderFactory.createCompoundBorder;
import static javax.swing.BorderFactory.createEmptyBorder;

// Related package-private implementations share this compilation unit.
// Each type retains its original class name and class-file identity.

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Sidebar art: display uses verified memory cache or bundled icons; never HTTP on the EDT. */
final class EmpireAssets
{
	private static final Map<String, Icon> CACHE = new ConcurrentHashMap<>();
	private static final Map<String, BufferedImage> FALLBACK_RANKS = new ConcurrentHashMap<>();
	private static volatile RemoteChapterImages remoteImages;
	private static volatile Map<String, BufferedImage> nativeRankImages = Collections.emptyMap();
	private static final Icon MISSING =
		new ImageIcon(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB));

	private EmpireAssets()
	{
	}

	private static Icon load(String path)
	{
		return CACHE.computeIfAbsent(path, key -> {
			try
			{
				BufferedImage png = readResourceImage(EmpireAssets.class, key);
				if (png == null)
					return MISSING;
				if (key.startsWith("/chapter-icons/"))
					png = chapterSquare(png);
				else if (key.startsWith("/social-icons/"))
					png = resize(png, 22, true);
				return new ImageIcon(png);
			}
			catch (IOException e)
			{
				return MISSING;
			}
		});
	}

	private static BufferedImage resize(Image source, int size, boolean smooth)
	{
		var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		try
		{
			if (smooth)
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(source, 0, 0, size, size, null);
			return image;
		}
		finally
		{
			g.dispose();
		}
	}

	static BufferedImage chapterSquare(BufferedImage png)
	{
		var square = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = square.createGraphics();
		try
		{
			double scale = Math.min(1.0, Math.min(32.0 / png.getWidth(), 32.0 / png.getHeight()));
			int width = max(1, (int)Math.round(png.getWidth() * scale));
			int height = max(1, (int)Math.round(png.getHeight() * scale));
			graphics.drawImage(png, (32 - width) / 2, (32 - height) / 2, width, height, null);
			return square;
		}
		finally
		{
			graphics.dispose();
		}
	}

	/** Decode bundled images without ImageIO's optional temporary-file cache. */
	static BufferedImage readResourceImage(Class<?> owner, String path) throws IOException
	{
		try (InputStream in = owner.getResourceAsStream(path))
		{
			return in == null ? null : readImage(in, Integer.MAX_VALUE, Integer.MAX_VALUE);
		}
	}

	/** Untrusted images are decoded only in memory after checking dimensions. */
	static BufferedImage readBoundedImage(byte[] bytes, int maxDimension, int maxPixels) throws IOException
	{
		return readImage(new ByteArrayInputStream(bytes), maxDimension, maxPixels);
	}

	private static BufferedImage readImage(InputStream source, int maxDimension, int maxPixels) throws IOException
	{
		try (var input = new MemoryCacheImageInputStream(source))
		{
			var readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext())
				return null;
			var reader = readers.next();
			try
			{
				reader.setInput(input, true, true);
				int width = reader.getWidth(0);
				int height = reader.getHeight(0);
				if (width < 1 || height < 1 || width > maxDimension || height > maxDimension ||
					(long)width * height > maxPixels)
					return null;
				BufferedImage image = reader.read(0);
				return image != null && image.getWidth() == width && image.getHeight() == height ? image : null;
			}
			finally
			{
				reader.dispose();
			}
		}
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
			return verified;
		Icon fallback = key != null && key.matches("[a-z0-9-]{1,32}")
							? load("/chapter-icons/" + key + ".png")
							: MISSING;
		return fallback == MISSING ? load("/chapter-icons/holy-empire.png") : fallback;
	}

	private static Icon iconOrNull(String path)
	{
		Icon icon = load(path);
		return icon == MISSING ? null : icon;
	}

	/** Bundled icon artwork; neither sidebar rendering nor loading needs a network request. */
	static Icon socialIcon(String name)
	{
		return "discord".equals(name) || "clanfinder".equals(name)
			? iconOrNull("/social-icons/" + name + ".png") : null;
	}

	/** Both LFG-specific assets retain their bundled dimensions. */
	static Icon activityIcon(String name)
	{
		return "guest-party".equals(name) || "volcanic-mine".equals(name)
			? iconOrNull("/activity-icons/" + name + ".png") : null;
	}

	static Icon watchBell(boolean watching)
	{
		return load(watching ? "/activity-icons/bell-watch.png" : "/activity-icons/bell-silent.png");
	}

	/** Fixed 32-pixel notification artwork, decoded once with the other bundled icons. */
	static BufferedImage partyNoticeIcon(boolean invitation)
	{
		return (BufferedImage) ((ImageIcon) load(invitation ? "/party-icons/invite.png" : "/party-icons/chat.png")).getImage();
	}

	/** The approved crown has separate native-resolution sprites, not a scaled letter badge. */
	static Icon emperorIcon()
	{
		return iconOrNull("/rank-icons/emperor-not-needed.png");
	}

	/** Client-thread snapshot; sidebar readers never call game APIs on the EDT. */
	static boolean useNativeRankImages(Map<String, BufferedImage> images)
	{
		if (nativeRankImages.equals(images))
			return false;
		nativeRankImages = Collections.unmodifiableMap(new java.util.HashMap<>(images));
		return true;
	}

	static BufferedImage nativeRankImage(String rank)
	{
		return nativeRankImages.get(NativeRankImages.key(rank));
	}

	static BufferedImage fallbackRankImage(String rank, boolean emperor)
	{
		String key = emperor ? "emperor" : "rank:" + NativeRankImages.key(rank);
		return FALLBACK_RANKS.computeIfAbsent(key, ignored -> {
			Icon icon = emperor ? load("/rank-icons/emperor-not-needed-menu.png") : bundledRankIcon(rank);
			if (!(icon instanceof ImageIcon) || icon == MISSING)
				return null;
			if (emperor)
				return (BufferedImage)((ImageIcon)icon).getImage();
			return resize(((ImageIcon)icon).getImage(), 13, false);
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
			return null;
		String slug = rawRank.toLowerCase(Locale.ROOT).trim().replaceAll("[^a-z0-9]+", "-");
		if (slug.isEmpty() || slug.equals("unranked"))
			return null;
		return iconOrNull("/rank-icons/" + slug + ".png");
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Keep plugin dialogs modal to RuneLite, but center on its actual monitor. */
final class EmpireDialogs
{
	private EmpireDialogs()
	{
	}

	/** Pure layout helper; handles monitors with negative virtual screen coordinates. */
	static Point center(Rectangle display, Insets insets, Dimension size)
	{
		int left = display.x + insets.left;
		int top = display.y + insets.top;
		int width = max(1, display.width - insets.left - insets.right);
		int height = max(1, display.height - insets.top - insets.bottom);
		return new Point(left + max(0, (width - size.width) / 2),
						 top + max(0, (height - size.height) / 2));
	}

	private static Point location(Component parent, Dimension size)
	{
		GraphicsConfiguration config = parent == null ? null : parent.getGraphicsConfiguration();
		if (config == null)
		{
			Window owner =
				parent == null ? null : SwingUtilities.getWindowAncestor(parent);
			if (owner != null)
				config = owner.getGraphicsConfiguration();
		}
		if (config == null)
		{
			config = GraphicsEnvironment.getLocalGraphicsEnvironment()
						 .getDefaultScreenDevice()
						 .getDefaultConfiguration();
		}
		Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(config);
		return center(config.getBounds(), insets, size);
	}

	/** Center the actual dialog on the monitor containing the RuneLite window. */
	static void centerWindow(Component parent, Window window)
	{
		window.setLocation(location(parent, window.getSize()));
	}

	private static int show(Component parent, Object message, String title, int optionType,
							int messageType, Icon icon, Object[] options, Object initialValue)
	{
		JOptionPane pane =
			new JOptionPane(message, messageType, optionType, icon, options, initialValue);
		JDialog dialog = pane.createDialog(parent, title);
		try
		{
			centerWindow(parent, dialog);
			dialog.setVisible(true);
			Object result = pane.getValue();
			if (result == null || JOptionPane.UNINITIALIZED_VALUE.equals(result))
				return JOptionPane.CLOSED_OPTION;
			if (options == null)
				return result instanceof Integer ? (Integer)result : JOptionPane.CLOSED_OPTION;
			for (int i = 0; i < options.length; i++)
			{
				if (options[i].equals(result))
					return i;
			}
			return JOptionPane.CLOSED_OPTION;
		}
		finally
		{
			dialog.dispose();
		}
	}

	static void showMessageDialog(Component parent, Object message, String title, int messageType)
	{
		show(parent, message, title, JOptionPane.DEFAULT_OPTION, messageType, null, null, null);
	}

	static int showConfirmDialog(Component parent, Object message, String title, int optionType)
	{
		return showConfirmDialog(parent, message, title, optionType, JOptionPane.QUESTION_MESSAGE);
	}

	static int showConfirmDialog(Component parent, Object message, String title, int optionType,
								 int messageType)
	{
		return show(parent, message, title, optionType, messageType, null, null, null);
	}

	static int showOptionDialog(Component parent, Object message, String title, int optionType,
								int messageType, Icon icon, Object[] options, Object initialValue)
	{
		return show(parent, message, title, optionType, messageType, icon, options, initialValue);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Color sampled from the background of the supplied Federation insignia. */
final class EmpirePalette
{
	static final Color DEFAULT_DOT_COLOR = new Color(152, 200, 248);

	private EmpirePalette()
	{
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Restrained imperial-gothic Swing palette. Player-indicator colors are separate. */
final class EmpireTheme
{
	static final Color BLUE = new Color(152, 200, 248);
	static final Color GOLD = new Color(205, 170, 99);
	static final Color GOLD_EDGE = new Color(133, 111, 69);
	static final Color SILVER = new Color(210, 216, 223);
	static final Color SILVER_EDGE = new Color(118, 130, 146);
	static final Color STEEL = new Color(29, 35, 44);
	static final Color PANEL = new Color(37, 44, 55);
	static final Color HOVER = new Color(53, 68, 86);
	static final Color SELECTED = new Color(44, 69, 91);
	/** Shared size for the main Holy Empire banner and chapter-card names. */
	static final float CHAPTER_NAME_FONT_SIZE_PT = 16f;
	static final float BANNER_TITLE_FONT_SIZE_PT = 18f;
	static final float BANNER_SUBTITLE_FONT_SIZE_PT = 12f;
	static final Color TEXT = new Color(235, 237, 236);
	static final Color MUTED = new Color(175, 189, 203);
	static final Color CRIMSON = new Color(173, 69, 76);
	static final Color CRIMSON_EDGE = new Color(120, 60, 65);
	static final Color RSVP_GOING_EDGE = new Color(59, 167, 98);
	static final Color RSVP_DECLINED_EDGE = new Color(200, 76, 86);
	static final Color LFG_LISTED = new Color(31, 92, 52);
	static final Color LFG_LISTED_HOVER = new Color(43, 114, 65);
	static final Color LFG_WATCH_EDGE = new Color(234, 70, 70);

	private static final Border NORMAL_BORDER = paddedBorder(GOLD_EDGE, 6, 8);
	private static final Border RESTRICTED_BORDER = paddedBorder(CRIMSON_EDGE, 6, 8);
	private static final Border HOVER_BORDER = paddedBorder(GOLD, 6, 8);
	private static final Border LINK_BORDER = paddedBorder(GOLD_EDGE, 3, 3);
	private static final Border LINK_HOVER_BORDER = paddedBorder(GOLD, 3, 3);
	private static final Map<Color, Border> ACCENT_BORDERS = Map.of(
		RSVP_GOING_EDGE, paddedBorder(RSVP_GOING_EDGE, 2, 6, 8),
		RSVP_DECLINED_EDGE, paddedBorder(RSVP_DECLINED_EDGE, 2, 6, 8),
		LFG_WATCH_EDGE, paddedBorder(LFG_WATCH_EDGE, 2, 6, 8));

	private static final MouseAdapter BUTTON_HOVER = new MouseAdapter()
	{
		private void hover(MouseEvent event, boolean active)
		{
			AbstractButton button = (AbstractButton)event.getSource();
			button.putClientProperty("holyEmpireHover", active);
			if (button.getClientProperty("holyEmpireLinkURL") != null)
			{
				button.setBackground(active ? HOVER : STEEL);
				button.setBorder(active ? LINK_HOVER_BORDER : LINK_BORDER);
			}
			else
			{
				button.setBorder(buttonBorder(active, "restricted".equals(button.getClientProperty("holyEmpireThemeRole")),
					(Color)button.getClientProperty("holyEmpireAccentEdge")));
			}
			button.repaint();
		}

		@Override public void mouseEntered(MouseEvent event)
		{
			hover(event, true);
		}

		@Override public void mouseExited(MouseEvent event)
		{
			hover(event, false);
		}
	};

	private EmpireTheme()
	{
	}

	static void styleSearch(JTextField field)
	{
		field.setBackground(new Color(25, 32, 40));
		field.setForeground(TEXT);
		field.setCaretColor(BLUE);
		field.setSelectionColor(SELECTED);
		field.setSelectedTextColor(TEXT);
		field.setBorder(paddedBorder(GOLD_EDGE, 4, 7));
	}

	/** A low-height framed ceremonial title, shared by all header screens. */
	static JPanel banner(JLabel title, String subtitle, boolean restricted)
	{
		var panel = new JPanel();
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setOpaque(true);
		panel.setBackground(STEEL);
		panel.setBorder(createCompoundBorder(
			BorderFactory.createMatteBorder(1, 1, 2, 1, restricted ? CRIMSON_EDGE : GOLD_EDGE),
			createEmptyBorder(6, 4, 6, 4)));
		title.setForeground(RankDisplay.GOLD);
		title.setFont(title.getFont().deriveFont(Font.BOLD, BANNER_TITLE_FONT_SIZE_PT));
		title.setHorizontalAlignment(SwingConstants.CENTER);
		title.setAlignmentX(Component.CENTER_ALIGNMENT);
		title.setMaximumSize(new Dimension(Integer.MAX_VALUE, title.getPreferredSize().height));
		panel.add(title);
		var motto = new JLabel(subtitle, SwingConstants.CENTER);
		motto.setName(restricted ? "holyEmpireRestrictedSubtitle" : "holyEmpireImperialMotto");
		motto.setFont(motto.getFont().deriveFont(Font.BOLD, BANNER_SUBTITLE_FONT_SIZE_PT));
		motto.setForeground(restricted ? new Color(222, 153, 150) : BLUE);
		motto.setAlignmentX(Component.CENTER_ALIGNMENT);
		motto.setMaximumSize(new Dimension(Integer.MAX_VALUE, motto.getPreferredSize().height));
		panel.add(motto);
		return panel;
	}

	static void styleRow(JPanel row, boolean emperor, boolean restricted)
	{
		row.setOpaque(true);
		row.setBackground(emperor ? new Color(57, 51, 38) : PANEL);
		row.setBorder(createCompoundBorder(
			BorderFactory.createMatteBorder(0, emperor ? 3 : 2, 1, 0,
											emperor		 ? GOLD
											: restricted ? CRIMSON_EDGE
														 : GOLD_EDGE),
			createEmptyBorder(5, 7, 5, 6)));
		row.putClientProperty("holyEmpireThemeRole", emperor	  ? "emperor"
													 : restricted ? "restrictedRow"
																  : "rosterRow");
	}

	static void styleSection(JLabel label)
	{
		label.setForeground(GOLD);
		label.setFont(label.getFont().deriveFont(Font.BOLD));
	}

	static JButton button(String text, boolean restricted)
	{
		JButton button = new JButton(text) {
			@Override protected void paintComponent(Graphics graphics)
			{
				paintSurface(graphics, this, restricted);
				super.paintComponent(graphics);
			}
		};
		configure(button, restricted);
		return button;
	}

	/** Listing and activity-notification states are independent. */
	static JButton lfgActivityButton(String text, boolean listed, boolean watching)
	{
		JButton button = button(text, false);
		button.putClientProperty("holyEmpireLfgListed", listed);
		accentBorder(button, watching ? LFG_WATCH_EDGE : listed ? RSVP_GOING_EDGE : null);
		return button;
	}

	static JToggleButton tab(String text, boolean restricted)
	{
		JToggleButton button = new JToggleButton(text) {
			@Override protected void paintComponent(Graphics graphics)
			{
				paintSurface(graphics, this, restricted);
				super.paintComponent(graphics);
			}
		};
		configure(button, restricted);
		return button;
	}

	private static void paintSurface(Graphics graphics, AbstractButton button, boolean restricted)
	{
		Graphics2D g = (Graphics2D)graphics.create();
		try
		{
			boolean hover = button.getModel().isRollover() ||
							Boolean.TRUE.equals(button.getClientProperty("holyEmpireHover"));
			Color fill = button.isSelected() ? SELECTED : hover ? HOVER : PANEL;
			boolean listed = Boolean.TRUE.equals(button.getClientProperty("holyEmpireLfgListed"));
			if (listed)
				fill = hover ? LFG_LISTED_HOVER : LFG_LISTED;
			if (!button.isEnabled())
				fill = STEEL;
			g.setColor(fill);
			g.fillRect(0, 0, button.getWidth(), button.getHeight());
			Color accent = (Color)button.getClientProperty("holyEmpireAccentEdge");
			g.setColor(LFG_WATCH_EDGE.equals(accent) ? LFG_WATCH_EDGE : listed ? RSVP_GOING_EDGE
				: restricted ? CRIMSON : button.isSelected() ? BLUE : GOLD_EDGE);
			g.fillRect(0, 0, 3, button.getHeight());
			if (button.isSelected())
			{
				g.setColor(BLUE);
				g.fillRect(3, button.getHeight() - 2, max(0, button.getWidth() - 3), 2);
			}
		}
		finally
		{
			g.dispose();
		}
	}

	static void accentBorder(AbstractButton button, Color accent)
	{
		button.putClientProperty("holyEmpireAccentEdge", accent);
		button.setBorder(buttonBorder(
			Boolean.TRUE.equals(button.getClientProperty("holyEmpireHover")), false, accent));
		button.repaint();
	}

	static Border paddedBorder(Color color, int vertical, int horizontal)
	{
		return paddedBorder(color, 1, vertical, horizontal);
	}

	static Border paddedBorder(Color color, int weight, int vertical, int horizontal)
	{
		return paddedBorder(color, weight, vertical, horizontal, vertical, horizontal);
	}

	static Border paddedBorder(Color color, int top, int left, int bottom, int right)
	{
		return paddedBorder(color, 1, top, left, bottom, right);
	}

	static Border paddedBorder(Color color, int weight, int top, int left, int bottom, int right)
	{
		return createCompoundBorder(BorderFactory.createLineBorder(color, weight),
			createEmptyBorder(top, left, bottom, right));
	}

	private static Border buttonBorder(boolean hover, boolean restricted, Color accent)
	{
		if (accent == null)
			return hover ? HOVER_BORDER : restricted ? RESTRICTED_BORDER : NORMAL_BORDER;
		Border cached = ACCENT_BORDERS.get(accent);
		return cached == null ? paddedBorder(accent, 2, 6, 8) : cached;
	}

	private static void configureInteraction(AbstractButton button)
	{
		button.setContentAreaFilled(false);
		button.setOpaque(false);
		button.setFocusPainted(false);
		button.setRolloverEnabled(true);
		button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		button.putClientProperty("holyEmpireHover", Boolean.FALSE);
		button.addMouseListener(BUTTON_HOVER);
	}

	private static void configure(AbstractButton button, boolean restricted)
	{
		button.setForeground(TEXT);
		button.setFont(button.getFont().deriveFont(Font.BOLD));
		button.putClientProperty("holyEmpireThemeRole", restricted ? "restricted" : "imperial");
		button.setBorder(buttonBorder(false, restricted, null));
		configureInteraction(button);
	}

	static void configureSocialLink(AbstractButton button)
	{
		button.setFocusable(false);
		button.setBorder(LINK_BORDER);
		configureInteraction(button);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Vector-drawn arrow icons avoid missing glyphs in RuneLite's custom font. */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class MoveArrow implements Icon
{
	private static final int SIZE = 14;
	private final boolean up;

	static JButton button(boolean up)
	{
		var button = new JButton();
		button.setIcon(new MoveArrow(up));
		button.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		button.setForeground(ColorScheme.TEXT_COLOR);
		button.setBorder(BorderFactory.createLineBorder(ColorScheme.BORDER_COLOR));
		button.setOpaque(true);
		button.setFocusPainted(false);
		button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		button.setHorizontalAlignment(SwingConstants.CENTER);
		button.setVerticalAlignment(SwingConstants.CENTER);
		button.setIconTextGap(0);
		button.setFocusable(false);
		return button;
	}

	@Override public int getIconWidth()
	{
		return SIZE;
	}

	@Override public int getIconHeight()
	{
		return SIZE;
	}

	@Override public void paintIcon(Component component, Graphics graphics, int x, int y)
	{
		Graphics2D g = (Graphics2D)graphics.create();
		try
		{
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setStroke(new BasicStroke(2.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(component.isEnabled() ? ColorScheme.TEXT_COLOR
											 : ColorScheme.CONTROL_COLOR.darker());
			int cx = x + SIZE / 2;
			if (up)
			{
				g.drawLine(cx, y + 3, cx, y + 11);
				g.drawLine(cx, y + 3, x + 3, y + 7);
				g.drawLine(cx, y + 3, x + 11, y + 7);
			}
			else
			{
				g.drawLine(cx, y + 3, cx, y + 11);
				g.drawLine(x + 3, y + 7, cx, y + 11);
				g.drawLine(x + 11, y + 7, cx, y + 11);
			}
		}
		finally
		{
			g.dispose();
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * External text must never be interpreted as Swing HTML.
 */
final class SwingTextSafety
{
	private SwingTextSafety()
	{
	}

	static JLabel plainLabel(String text)
	{
		var label = new JLabel();
		label.putClientProperty("html.disable", Boolean.TRUE);
		label.setText(text);
		return label;
	}

	/**
	 * Boxed, narrow Swing HTML tooltips for every Holy Empire control.
	 * Escape source text before rendering; never interpret Discord-supplied markup.
	 */
	static String boxedTooltip(String source)
	{
		if (isNullOrEmpty(source)) return null;
		String value = source;
		if (value.startsWith("<html>") && value.endsWith("</html>"))
		{
			value = value.substring(6, value.length() - 7)
				.replaceAll("(?i)<br\\s*/?>", "\\n")
				.replaceAll("<[^>]+>", "")
				.replace("&lt;", "<").replace("&gt;", ">")
				.replace("&quot;", String.valueOf((char)34)).replace("&#39;", String.valueOf((char)39))
				.replace("&amp;", "&");
		}
		return boxedPlainTooltip(value);
	}

	/** Escape author-supplied text literally, even if it resembles HTML. */
	static String boxedPlainTooltip(String value)
	{
		if (isNullOrEmpty(value)) return null;
		var body = new StringBuilder();
		String limited = value.length() > 1100 ? value.substring(0, 1100) + "…" : value;
		for (String line : limited.split("\\R", -1))
		{
			String remaining = line;
			while (remaining.length() > 43)
			{
				int cut = remaining.lastIndexOf(' ', 43);
				if (cut < 18) cut = 43;
				body.append(escapeHtml(remaining.substring(0, cut).stripTrailing())).append("<br>");
				remaining = remaining.substring(cut).stripLeading();
			}
			body.append(escapeHtml(remaining)).append("<br>");
		}
		return "<html><table width='280' border='1' cellspacing='0' cellpadding='6'>" +
			"<tr><td>" + body + "</td></tr></table></html>";
	}

	static String escapeHtml(String text)
	{
		if (text == null)
			return "";
		return text.replace("&", "&amp;")
			.replace("<", "&lt;")
			.replace(">", "&gt;")
			.replace(String.valueOf((char)34), "&quot;")
			.replace("'", "&#39;");
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Packaged UI copy, independent of the user's locale and external services. */
final class UiText
{
	private static final Properties COPY = load();

	private UiText() {}

	private static Properties load()
	{
		try (InputStream source = UiText.class.getResourceAsStream("/ui-text.properties"))
		{
			if (source == null) throw new IOException("Missing UI text catalog");
			var result = new Properties();
			result.load(new InputStreamReader(source, StandardCharsets.UTF_8));
			return result;
		}
		catch (IOException error)
		{
			throw new ExceptionInInitializerError(error);
		}
	}

	static String uiText(String key)
	{
		String value = COPY.getProperty(key);
		if (value == null) throw new IllegalArgumentException("Missing UI text: " + key);
		return value;
	}
}

/**
 * Seven-row reorderable editor in Holy Empire's own settings dialog.
 * Highlight position is still saved through the regular RuneLite ConfigManager.
 */
final class EmpireHighlightOrderDialog
{
	private EmpireHighlightOrderDialog()
	{
	}

	/** UI is testable without opening a native window (headless CI). */

	static JPanel editor(EmpireHighlightPriority initial, Consumer<EmpireHighlightPriority> save,
						 boolean compact)
	{
		var content = new JPanel(new BorderLayout(0, compact ? 4 : 12));
		content.setName("holyEmpireHighlightOrderEditor");
		// Match RuneLite's stock settings panel, rather than styling
		// the other controls to resemble an Empire-specific card.
		content.setBackground(ColorScheme.DARK_GRAY_COLOR);
		content.setBorder(compact ? createEmptyBorder(2, 0, 2, 0)
								  : createEmptyBorder(8, 10, 8, 10));

		var description = new JLabel(compact ? "Top = highest priority"
												: "Higher rows take priority over lower rows.");
		if (compact)
			description.setFont(description.getFont().deriveFont(11f));
		description.setForeground(ColorScheme.TEXT_COLOR);
		content.add(description, BorderLayout.NORTH);

		var list = new JPanel(new GridLayout(7, 1, 0, compact ? 2 : 5));
		list.setOpaque(false);
		list.setName("holyEmpirePriorityOrderList");
		content.add(list, BorderLayout.CENTER);

		var footer = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		footer.setOpaque(false);
		var position = new JLabel();
		position.setName("holyEmpirePriorityPosition");
		position.setForeground(ColorScheme.TEXT_COLOR);
		position.setFont(position.getFont().deriveFont(Font.BOLD));
		footer.add(position);
		content.add(footer, BorderLayout.SOUTH);

		final EmpireHighlightPriority[] selected = {EmpireHighlightPriority.selected(initial)};
		final Runnable[] render = new Runnable[1];
		render[0] = () ->
		{
			list.removeAll();
			String[] order = selected[0].order();
			for (int i = 0; i < order.length; i++)
			{
				boolean empire = i == selected[0].ordinal();
				var row = new JPanel(new BorderLayout(8, 0));
				row.setName("holyEmpirePriorityRow:" + i);
				row.setOpaque(true);
				// Stock RuneLite settings appearance: one dark background,
				// ordinary white labels and subtle gray separators.
				// Only Holy Empire is emphasized, using RuneLite's accent.
				row.setBackground(ColorScheme.DARK_GRAY_COLOR);
				row.setBorder(createCompoundBorder(
					BorderFactory.createMatteBorder(0, 0, 1, 0, ColorScheme.MEDIUM_GRAY_COLOR),
					createEmptyBorder(compact ? 3 : 6, compact ? 4 : 9,
													compact ? 3 : 6, compact ? 4 : 9)));
				row.setPreferredSize(new Dimension(compact ? 213 : 355, compact ? 30 : 39));
				var name = new JLabel((i + 1) + ".  " + order[i]);
				name.setName("holyEmpirePriorityLabel:" + i);
				name.setForeground(empire ? ColorScheme.BRAND_ORANGE : ColorScheme.TEXT_COLOR);
				if (empire)
					name.setFont(name.getFont().deriveFont(Font.BOLD));
				row.add(name, BorderLayout.CENTER);
				if (empire)
				{
					var actions = new JPanel(new GridLayout(1, 2, compact ? 2 : 5, 0));
					actions.setOpaque(false);
					if (compact)
						actions.setPreferredSize(new Dimension(50, 25));
					JButton up = MoveArrow.button(true);
					up.setName("holyEmpirePriorityMoveUp");
					up.setToolTipText("Move Holy Empire above the preceding highlight");
					up.setEnabled(selected[0] != EmpireHighlightPriority.ABOVE_ALL);
					up.addActionListener(e -> {
						selected[0] = selected[0].moveUp();
						save.accept(selected[0]);
						render[0].run();
					});
					JButton down = MoveArrow.button(false);
					down.setName("holyEmpirePriorityMoveDown");
					down.setToolTipText("Move Holy Empire below the next highlight");
					down.setEnabled(selected[0] != EmpireHighlightPriority.BELOW_CLAN);
					down.addActionListener(e -> {
						selected[0] = selected[0].moveDown();
						save.accept(selected[0]);
						render[0].run();
					});
					actions.add(up);
					actions.add(down);
					row.add(actions, BorderLayout.EAST);
				}
				list.add(row);
			}
			position.setText(compact ? "Holy Empire: " + selected[0].positionLabel()
									 : "Holy Empire: " + selected[0].positionLabel() +
										   "  •  Changes save immediately");
			list.revalidate();
			list.repaint();
		};
		render[0].run();
		return content;
	}
}

/** Plugin-owned preferences, without inspecting or replacing RuneLite config components. */
final class EmpireHighlightOrderSettings
{
	static final String SOUND_PICKER_NAME = "holyEmpirePartySoundPicker";

	private EmpireHighlightOrderSettings()
	{
	}

	static void show(Component parent, ConfigManager manager, Filepath customPartySoundPath)
	{
		FederationConfig config = manager.getConfig(FederationConfig.class);
		JPanel content = new JPanel(new BorderLayout(0, 12));
		content.add(EmpireHighlightOrderDialog.editor(config.empireHighlightPriority(),
			value -> manager.setConfiguration("holyEmpireFederation", "empireHighlightPriority", value),
			false), BorderLayout.CENTER);
		JPanel sound = new JPanel(new BorderLayout(0, 4));
		sound.setBorder(BorderFactory.createTitledBorder("Party notification sound"));
		sound.add(soundPicker(config.partyMessageSoundFile(), customPartySoundPath,
			value -> manager.setConfiguration("holyEmpireFederation", "partyMessageSoundFile", value)),
			BorderLayout.CENTER);
		content.add(sound, BorderLayout.SOUTH);
		EmpireDialogs.showMessageDialog(parent, content, "Holy Empire Settings", JOptionPane.PLAIN_MESSAGE);
	}

	/** Import only bounded data and atomically replace the existing sound in plugin storage. */
	static boolean installPartySound(Filepath selected, Filepath destination) throws IOException
	{
		if (destination == null)
			return false;
		byte[] bytes = FederationPlugin.readPartySoundBytes(selected);
		if (bytes == null)
			return false;
		Filepath parent = destination.getParent();
		if (!parent.exists())
			parent.createDirectories();
		AtomicPluginFile.write(parent, destination, bytes, ".party-sound-", false);
		return true;
	}

	static JPanel soundPicker(String currentName,
		Filepath destinationPath,
		Consumer<String> save)
	{
		var picker = new JPanel(new BorderLayout(4, 4));
		picker.setName(SOUND_PICKER_NAME);
		picker.setOpaque(false);
		final String[] selectedName = { currentName == null ? "" : currentName.trim() };
		var fileLabel = new JLabel();
		fileLabel.setFont(fileLabel.getFont().deriveFont(11f));
		var browseBtn = new JButton("Browse...");
		var clearBtn = new JButton("Clear");
		Runnable syncLabel = () -> {
			if (selectedName[0].isEmpty())
			{
				fileLabel.setText("Default chime");
				fileLabel.setToolTipText("Using built-in Party notification chime.");
				clearBtn.setEnabled(false);
			}
			else
			{
				fileLabel.setText(selectedName[0]);
				fileLabel.setToolTipText("Custom Party sound: " + selectedName[0]);
				clearBtn.setEnabled(true);
			}
		};
		syncLabel.run();
		browseBtn.addActionListener(e -> {
			if (destinationPath == null)
				return;
			Filepath.Chooser chooser =
				new Filepath.Chooser()
					.setIsOpen()
					.setAcceptsFiles()
					.setDialogTitle("Select Party Notification Sound (.wav)")
					.addExtensionFilter("WAV Audio Files (*.wav)", "wav");
			List<Filepath> chosen = chooser.showDialog(picker);
			if (chosen == null || chosen.isEmpty())
				return;
			Filepath selected = chosen.get(0);
			try
			{
				if (!installPartySound(selected, destinationPath))
					return;
				String displayName = selected.getFileName();
				selectedName[0] = (isNullOrEmpty(displayName))
					? FederationPlugin.CUSTOM_PARTY_SOUND_FILE : displayName;
				save.accept(selectedName[0]);
				syncLabel.run();
			}
			catch (IOException ignored)
			{
			}
		});
		clearBtn.addActionListener(e -> {
			if (destinationPath != null)
			{
				try
				{
					destinationPath.deleteIfExists();
				}
				catch (IOException ignored)
				{
				}
			}
			selectedName[0] = "";
			save.accept("");
			syncLabel.run();
		});
		var btnRow = new JPanel(new GridLayout(1, 2, 4, 0));
		btnRow.setOpaque(false);
		btnRow.add(browseBtn);
		btnRow.add(clearBtn);
		picker.add(fileLabel, BorderLayout.NORTH);
		picker.add(btnRow, BorderLayout.SOUTH);
		return picker;
	}

}

/** Non-intrusive emergency marquee above all Holy Empire content pages. */
final class EmpireEmergencyTicker extends JComponent
{
	private String warning = "";
	private int offset;
	private long expiresAt;
	private final Timer timer;

	EmpireEmergencyTicker()
	{
		setName("holyEmpireEmergencyTicker");
		setOpaque(true);
		setBackground(new Color(63, 29, 36));
		setForeground(new Color(255, 205, 127));
		setFont(new Font("SansSerif", Font.BOLD, 12));
		setBorder(BorderFactory.createLineBorder(EmpireTheme.CRIMSON, 2));
		setPreferredSize(new Dimension(240, 33));
		setMaximumSize(new Dimension(Integer.MAX_VALUE, 33));
		setVisible(false);
		timer = new Timer(45, e -> {
			if (!isVisible() || warning.isEmpty())
				return;
			if (expiresAt > 0 && System.currentTimeMillis() / 1000 >= expiresAt)
			{
				setWarning(null);
				return;
			}
			// Seamlessly wrap the repeating text, never reset from a blank screen.
			int cycle = max(1, getFontMetrics(getFont()).stringWidth(warning) + 32);
			offset = (offset + 2) % cycle;
			repaint();
		});
		timer.setRepeats(true);
	}

	void setWarning(EmpireCommunicationsClient.Notice notice)
	{
		if (notice == null || !"emergency".equals(notice.kind) ||
			notice.expiresAt <= System.currentTimeMillis() / 1000)
		{
			warning = "";
			expiresAt = 0;
			setToolTipText(null);
			timer.stop();
			setVisible(false);
			repaint();
			return;
		}
		String text = "⚠ EMERGENCY · " + notice.title + " · " + notice.body + "    ";
		if (!text.equals(warning))
		{
			warning = text;
			offset = 0;
		}
		expiresAt = notice.expiresAt;
		setToolTipText(SwingTextSafety.boxedPlainTooltip(text));
		if (getAccessibleContext() != null)
			getAccessibleContext().setAccessibleDescription(text);
		setVisible(true);
		if (!timer.isRunning())
			timer.start();
		repaint();
	}

	String currentWarning()
	{
		return warning;
	}

	void stopTicker()
	{
		timer.stop();
	}

	@Override protected void paintComponent(Graphics graphics)
	{
		super.paintComponent(graphics);
		if (warning.isEmpty())
			return;
		Graphics2D g = (Graphics2D)graphics.create();
		try
		{
			g.setColor(getBackground());
			g.fillRect(0, 0, getWidth(), getHeight());
			g.setFont(getFont());
			g.setColor(getForeground());
			FontMetrics metrics = g.getFontMetrics();
			int baseline = (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent();
			int cycle = max(1, metrics.stringWidth(warning) + 32);
			// The message copies share one periodic coordinate system. When
			// offset wraps, the pixels move just as they did on every frame.
			for (int x = -(offset % cycle); x < getWidth(); x += cycle)
				g.drawString(warning, x, baseline);
			g.setColor(EmpireTheme.CRIMSON);
			g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
		}
		finally
		{
			g.dispose();
		}
	}
}

/**
 * Small animated card showing a single Empire achievement at a time.
 *
 * A shuffled, no-replacement queue gives every recent achievement an equal
 * chance of appearing once per cycle. The next cycle cannot start with the
 * previous cycle's last item, unless there is only one item.
 *
 * Timers repaint only this card, never the containing RuneLite sidebar.
 */
final class WomAchievementRotator extends JPanel
{
	static final int HOLD_MILLIS = 7000;
	static final int FADE_MILLIS = 280;
	private static final int TICK_MILLIS = 40;

	private enum Phase
	{
		HOLD,
		FADE_OUT,
		FADE_IN
	}

	private final Random random;
	private final List<WomAchievementsClient.Achievement> achievements = new ArrayList<>();
	private final Deque<Integer> shuffled = new ArrayDeque<>();
	private final JLabel player = SwingTextSafety.plainLabel("");
	private final JTextPane description = new JTextPane();
	private final JLabel chapter = SwingTextSafety.plainLabel("");
	private final JLabel footer = SwingTextSafety.plainLabel("Last 24 Hours");
	private final Timer timer;

	private int currentIndex = -1;
	private boolean loaded;
	private long lastAgeAuditMillis;
	private float opacity = 1f;
	private long phaseStartNanos;
	private long unmountedAtNanos;
	private Phase phase = Phase.HOLD;

	WomAchievementRotator()
	{
		this(new Random());
	}

	WomAchievementRotator(Random random)
	{
		this.random = Objects.requireNonNull(random);
		setName("holyEmpireWomAchievementRotator");
		setOpaque(true);
		setBackground(EmpireTheme.PANEL);
		setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		setBorder(EmpireTheme.paddedBorder(EmpireTheme.GOLD_EDGE, 7, 9, 6, 9));
		setAlignmentX(Component.LEFT_ALIGNMENT);
		setPreferredSize(new Dimension(240, 128));
		setMinimumSize(new Dimension(160, 128));
		setMaximumSize(new Dimension(Integer.MAX_VALUE, 128));

		configureLabel(player, "Player", EmpireTheme.GOLD, Font.BOLD, 18f, 26);

		description.setName("holyEmpireWomAchievementDescription");
		description.setFont(description.getFont().deriveFont(Font.BOLD, 18f));
		description.setForeground(EmpireTheme.TEXT);
		description.setOpaque(false);
		description.setEditable(false);
		description.setFocusable(false);
		description.setAlignmentX(Component.CENTER_ALIGNMENT);
		description.setBorder(createEmptyBorder(0, 1, 0, 1));
		description.setMaximumSize(new Dimension(Integer.MAX_VALUE, 50));
		// JTextArea cannot center its lines; JTextPane uses proper
		// paragraph alignment even for wrapped achievement descriptions.
		centerAchievementDescription();

		configureLabel(chapter, "Chapter", EmpireTheme.BLUE, Font.BOLD, 16f, 23);
		configureLabel(footer, "Footer", EmpireTheme.MUTED, Font.ITALIC, 12f, 17);

		add(player);
		add(Box.createVerticalStrut(2));
		add(description);
		add(Box.createVerticalStrut(2));
		add(chapter);
		add(Box.createVerticalStrut(2));
		add(footer);

		timer = new Timer(TICK_MILLIS, event -> tick(nanoTime()));
		timer.setCoalesce(true);
		timer.setRepeats(true);
		phaseStartNanos = nanoTime();
		showEmpty("Loading collective WOM achievements...");
	}

	private static void configureLabel(JLabel label, String suffix, Color color, int style, float size, int height)
	{
		label.setName("holyEmpireWomAchievement" + suffix);
		label.setForeground(color);
		label.setFont(label.getFont().deriveFont(style, size));
		label.setHorizontalAlignment(SwingConstants.CENTER);
		label.setAlignmentX(Component.CENTER_ALIGNMENT);
		label.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
	}

	/**
	 * Updating the cache preserves the current item when still eligible.
	 * Unchanged responses do not interrupt or restart the animation.
	 */
	void setAchievements(List<WomAchievementsClient.Achievement> recent)
	{
		if (!SwingUtilities.isEventDispatchThread())
		{
			SwingUtilities.invokeLater(() -> setAchievements(recent));
			return;
		}
		Objects.requireNonNull(recent);
		// Keep the rolling 24-hour window accurate even if the last server
		// response is cached or a network outage delays further updates.
		long wallSeconds = System.currentTimeMillis() / 1000;
		List<WomAchievementsClient.Achievement> eligible = new ArrayList<>();
		for (WomAchievementsClient.Achievement item : recent)
		{
			if (item != null && item.createdAt >= wallSeconds - 86400 &&
				item.createdAt <= wallSeconds + 300)
				eligible.add(item);
		}
		boolean firstLoad = !loaded;
		loaded = true;
		if (!firstLoad && achievements.equals(eligible))
			return;
		WomAchievementsClient.Achievement previous = current();
		achievements.clear();
		achievements.addAll(eligible);
		shuffled.clear();
		currentIndex = previous == null ? -1 : achievements.indexOf(previous);
		if (achievements.isEmpty())
		{
			currentIndex = -1;
			showEmpty("No recently tracked WOM achievements.");
		}
		else if (currentIndex >= 0)
		{
			// A modified feed starts a fresh permutation, but need not flash
			// the user or restart the currently displayed achievement.
			refillShuffle(true);
			showCurrent();
		}
		else
			advance();
		phase = Phase.HOLD;
		opacity = 1f;
		phaseStartNanos = nanoTime();
		if (unmountedAtNanos != 0)
			unmountedAtNanos = phaseStartNanos;
		adjustTimer();
		repaint();
	}

	void showUnavailable()
	{
		if (!SwingUtilities.isEventDispatchThread())
		{
			SwingUtilities.invokeLater(this::showUnavailable);
			return;
		}
		if (achievements.isEmpty())
			showEmpty("Achievement updates temporarily unavailable.");
	}

	WomAchievementsClient.Achievement current()
	{
		return currentIndex >= 0 && currentIndex < achievements.size()
			? achievements.get(currentIndex)
			: null;
	}

	int totalAchievements()
	{
		return achievements.size();
	}

	/**
	 * Deterministic package-private advance for non-visual shuffle regression
	 * testing. The ordinary UI only invokes this during a fade transition.
	 */
	void advance()
	{
		if (achievements.isEmpty())
		{
			currentIndex = -1;
			showEmpty("No recently tracked WOM achievements.");
			return;
		}
		if (shuffled.isEmpty())
			refillShuffle(false);
		currentIndex = shuffled.removeFirst();
		showCurrent();
	}

	private void refillShuffle(boolean excludeCurrent)
	{
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < achievements.size(); i++)
			if (!excludeCurrent || i != currentIndex)
				order.add(i);
		Collections.shuffle(order, random);
		if (order.size() > 1 && order.get(0) == currentIndex)
			Collections.swap(order, 0, 1);
		shuffled.addAll(order);
	}

	private void centerAchievementDescription()
	{
		var centered = new SimpleAttributeSet();
		StyleConstants.setAlignment(centered, StyleConstants.ALIGN_CENTER);
		description.setParagraphAttributes(centered, true);
		// JTextPane uses styled-document character attributes when painting,
		// not just the component foreground. Explicitly apply the light theme
		// color to the newly set text to avoid black-on-dark achievements.
		var lightText = new SimpleAttributeSet();
		StyleConstants.setForeground(lightText, EmpireTheme.TEXT);
		description.getStyledDocument().setCharacterAttributes(
			0, description.getDocument().getLength(), lightText, false);
	}

	private void showCurrent()
	{
		WomAchievementsClient.Achievement entry = current();
		if (entry == null)
			return;
		player.setText(entry.player);
		showDescription(entry.description);
		chapter.setText(entry.chapter);
		// The date filters the source feed, but never appears in this card.
		String accessible = entry.player + " achieved " + entry.description + " — " + entry.chapter;
		setToolTipText(accessible);
		getAccessibleContext().setAccessibleDescription(accessible);
	}

	private void showEmpty(String message)
	{
		player.setText("Holy Empire Achievements");
		showDescription(message);
		chapter.setText("");
		setToolTipText(message);
	}

	private void showDescription(String text)
	{
		description.setText(text);
		centerAchievementDescription();
		description.setCaretPosition(0);
	}

	void tick(long now)
	{
		long wallMillis = System.currentTimeMillis();
		if (wallMillis - lastAgeAuditMillis >= 60_000)
		{
			lastAgeAuditMillis = wallMillis;
			long cutoff = wallMillis / 1000 - 86400;
			for (WomAchievementsClient.Achievement item : achievements)
			{
				if (item.createdAt < cutoff)
				{
					setAchievements(new ArrayList<>(achievements));
					return;
				}
			}
		}
		if (achievements.size() < 2)
			return;
		long elapsed = max(0, (now - phaseStartNanos) / 1_000_000L);
		switch (phase)
		{
		case HOLD:
			if (elapsed >= HOLD_MILLIS)
			{
				phase = Phase.FADE_OUT;
				phaseStartNanos = now;
			}
			break;
		case FADE_OUT:
		case FADE_IN:
			boolean outgoing = phase == Phase.FADE_OUT;
			float progress = Math.min(1f, (float)elapsed / FADE_MILLIS);
			opacity = outgoing ? 1f - progress : progress;
			if (elapsed >= FADE_MILLIS)
			{
				if (outgoing)
					advance();
				phase = outgoing ? Phase.FADE_IN : Phase.HOLD;
				phaseStartNanos = now;
			}
			repaint();
			break;
		default:
			break;
		}
	}

	private void adjustTimer()
	{
		if (isDisplayable() && achievements.size() > 1)
		{
			if (!timer.isRunning())
			{
				// Rebuilding the sidebar unmounts and re-adds this component.
				// Never restart the 7-second hold period on each remount.
				timer.start();
			}
		}
		else
			timer.stop();
	}

	@Override public void addNotify()
	{
		super.addNotify();
		if (unmountedAtNanos != 0)
		{
			phaseStartNanos += max(0, nanoTime() - unmountedAtNanos);
			unmountedAtNanos = 0;
		}
		adjustTimer();
	}

	@Override public void removeNotify()
	{
		timer.stop();
		if (unmountedAtNanos == 0)
			unmountedAtNanos = nanoTime();
		super.removeNotify();
	}

	void stopAnimation()
	{
		timer.stop();
	}

	boolean animationRunning()
	{
		return timer.isRunning();
	}

	@Override protected void paintChildren(Graphics graphics)
	{
		if (opacity >= 1f)
		{
			super.paintChildren(graphics);
			return;
		}
		// Fade only the player, achievement and chapter. The time-window
		// footer labels the whole carousel, so it must remain fully opaque
		// during both transitions instead of flashing with each item.
		Graphics2D fade = (Graphics2D)graphics.create();
		try
		{
			fade.clipRect(0, 0, getWidth(), max(0, footer.getY()));
			fade.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, opacity));
			super.paintChildren(fade);
		}
		finally
		{
			fade.dispose();
		}
		if (footer.isVisible() && footer.getWidth() > 0 && footer.getHeight() > 0)
		{
			Graphics2D fixed = (Graphics2D)graphics.create(footer.getX(), footer.getY(),
														   footer.getWidth(), footer.getHeight());
			try
			{
				footer.paint(fixed);
			}
			finally
			{
				fixed.dispose();
			}
		}
	}
}
