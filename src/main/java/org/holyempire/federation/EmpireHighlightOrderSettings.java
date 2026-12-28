/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.util.Map;
import java.util.WeakHashMap;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.text.JTextComponent;
import net.runelite.client.config.ConfigManager;

/**
 * RuneLite ConfigPanel only has predefined field types, so the plugin replaces
 * exclusively its own clearly labelled dummy String row with a seven-row
 * embedded Swing editor. We do not reflect into or alter RuneLite classes.
 *
 * A low-frequency EDT timer handles opening the settings, section expansion,
 * and RuneLite's rebuilds after profile changes. It never inspects other
 * plugins' config keys, cookies, game data or UI contents.
 */
final class EmpireHighlightOrderSettings
{
	static final String EDITOR_NAME = "holyEmpireHighlightOrderEditor";
	static final String SOUND_PICKER_NAME = "holyEmpirePartySoundPicker";
	private static final String CONFIG_PANEL = "net.runelite.client.plugins.config.ConfigPanel";
	private final ConfigManager manager;
	private final net.runelite.client.util.Filepath customPartySoundPath;
	private final Map<JPanel, Component> originals = new WeakHashMap<>();
	private Timer timer;
	private volatile boolean running;

	EmpireHighlightOrderSettings(ConfigManager manager)
	{
		this(manager, null);
	}

	EmpireHighlightOrderSettings(ConfigManager manager,
		net.runelite.client.util.Filepath customPartySoundPath)
	{
		this.manager = manager;
		this.customPartySoundPath = customPartySoundPath;
	}

	void start()
	{
		running = true;
		SwingUtilities.invokeLater(() -> {
			if (!running)
			{
				return;
			}
			timer = new Timer(700, e -> update());
			timer.setInitialDelay(0);
			timer.start();
		});
	}

	void stop()
	{
		running = false;
		SwingUtilities.invokeLater(() -> {
			if (timer != null)
			{
				timer.stop();
				timer = null;
			}
			// When the plugin is disabled, restore the stock config rows.
			for (Map.Entry<JPanel, Component> entry : originals.entrySet())
			{
				JPanel row = entry.getKey();
				if (row != null && row.getLayout() instanceof BorderLayout)
				{
					Component current =
						((BorderLayout)row.getLayout()).getLayoutComponent(BorderLayout.SOUTH);
					if (current instanceof JComponent && (EDITOR_NAME.equals(current.getName()) || SOUND_PICKER_NAME.equals(current.getName())))
					{
						row.remove(current);
						row.add(entry.getValue(), BorderLayout.SOUTH);
						row.revalidate();
						row.repaint();
					}
				}
			}
			originals.clear();
		});
	}

	private void update()
	{
		if (!running)
		{
			return;
		}
		for (Window window : Window.getWindows())
		{
			if (!window.isShowing())
			{
				continue;
			}
			Container panel = findConfigPanel(window);
			if (panel == null || !panel.isShowing() || !containsLabel(panel, "Empire Indicators"))
			{
				continue;
			}
			JPanel row = findPlaceholderRow(panel);
			if (row != null)
			{
				attach(row);
			}
			JPanel soundRow = findNamedTextRow(panel, "Party notification sound file");
			if (soundRow != null)
			{
				attachSoundPicker(soundRow);
			}
		}
	}

	private void attach(JPanel row)
	{
		EmpireHighlightPriority current = EmpireHighlightPriority.selected(
			manager.getConfig(FederationConfig.class).empireHighlightPriority());
		Component previous = ((BorderLayout)row.getLayout()).getLayoutComponent(BorderLayout.SOUTH);
		if (replacePlaceholder(row, current,
							   value
							   -> manager.setConfiguration("holyEmpireFederation",
														   "empireHighlightPriority", value)))
		{
			originals.put(row, previous);
		}
	}

	private void attachSoundPicker(JPanel row)
	{
		String current = manager.getConfig(FederationConfig.class).partyMessageSoundFile();
		Component previous = ((BorderLayout)row.getLayout()).getLayoutComponent(BorderLayout.SOUTH);
		if (replaceSoundFilePlaceholder(row, current, customPartySoundPath,
			value -> manager.setConfiguration("holyEmpireFederation", "partyMessageSoundFile", value)))
		{
			originals.put(row, previous);
		}
	}

	static boolean replaceSoundFilePlaceholder(JPanel row, String currentName,
		net.runelite.client.util.Filepath destinationPath,
		java.util.function.Consumer<String> save)
	{
		if (row == null || !(row.getLayout() instanceof BorderLayout) || save == null)
		{
			return false;
		}
		BorderLayout layout = (BorderLayout)row.getLayout();
		Component title = layout.getLayoutComponent(BorderLayout.CENTER);
		Component south = layout.getLayoutComponent(BorderLayout.SOUTH);
		if (!(title instanceof JLabel) || !"Party notification sound file".equals(((JLabel)title).getText())
			|| !(south instanceof JTextComponent))
		{
			return false;
		}
		JPanel picker = new JPanel(new BorderLayout(4, 4));
		picker.setName(SOUND_PICKER_NAME);
		picker.setOpaque(false);
		final String[] selectedName = { currentName == null ? "" : currentName.trim() };
		JLabel fileLabel = new JLabel();
		fileLabel.setFont(fileLabel.getFont().deriveFont(11f));
		javax.swing.JButton browseBtn = new javax.swing.JButton("Browse...");
		javax.swing.JButton clearBtn = new javax.swing.JButton("Clear");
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
			{
				return;
			}
			net.runelite.client.util.Filepath.Chooser chooser =
				new net.runelite.client.util.Filepath.Chooser()
					.setIsOpen()
					.setAcceptsFiles()
					.setDialogTitle("Select Party Notification Sound (.wav)")
					.addExtensionFilter("WAV Audio Files (*.wav)", "wav");
			java.util.List<net.runelite.client.util.Filepath> chosen = chooser.showDialog(picker);
			if (chosen == null || chosen.isEmpty())
			{
				return;
			}
			net.runelite.client.util.Filepath selected = chosen.get(0);
			try
			{
				if (!selected.isFile())
				{
					return;
				}
				long size = selected.size();
				if (size <= 0L || size > FederationPlugin.MAX_CUSTOM_SOUND_BYTES)
				{
					return;
				}
				net.runelite.client.util.Filepath parent = destinationPath.getParent();
				if (parent != null && !parent.exists())
				{
					parent.createDirectories();
				}
				selected.copyTo(destinationPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
				String displayName = selected.getFileName();
				selectedName[0] = (displayName == null || displayName.isEmpty())
					? FederationPlugin.CUSTOM_PARTY_SOUND_FILE : displayName;
				save.accept(selectedName[0]);
				syncLabel.run();
			}
			catch (java.io.IOException ignored)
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
				catch (java.io.IOException ignored)
				{
				}
			}
			selectedName[0] = "";
			save.accept("");
			syncLabel.run();
		});
		JPanel btnRow = new JPanel(new java.awt.GridLayout(1, 2, 4, 0));
		btnRow.setOpaque(false);
		btnRow.add(browseBtn);
		btnRow.add(clearBtn);
		picker.add(fileLabel, BorderLayout.NORTH);
		picker.add(btnRow, BorderLayout.SOUTH);
		row.remove(south);
		row.add(picker, BorderLayout.SOUTH);
		row.revalidate();
		row.repaint();
		return true;
	}

	static JPanel findNamedTextRow(Component node, String labelText)
	{
		if (node instanceof JPanel)
		{
			JPanel row = (JPanel)node;
			if (row.getLayout() instanceof BorderLayout)
			{
				BorderLayout layout = (BorderLayout)row.getLayout();
				Component center = layout.getLayoutComponent(BorderLayout.CENTER);
				Component south = layout.getLayoutComponent(BorderLayout.SOUTH);
				if (center instanceof JLabel && labelText.equals(((JLabel)center).getText())
					&& south instanceof JTextComponent)
				{
					return row;
				}
			}
		}
		if (node instanceof Container)
		{
			for (Component child : ((Container)node).getComponents())
			{
				JPanel found = findNamedTextRow(child, labelText);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}

	/** Exposed to tests, works on one native ConfigItem row only. */
	static boolean replacePlaceholder(JPanel row, EmpireHighlightPriority current,
									  java.util.function.Consumer<EmpireHighlightPriority> save)
	{
		if (row == null || !(row.getLayout() instanceof BorderLayout) || save == null)
		{
			return false;
		}
		BorderLayout layout = (BorderLayout)row.getLayout();
		Component title = layout.getLayoutComponent(BorderLayout.CENTER);
		Component south = layout.getLayoutComponent(BorderLayout.SOUTH);
		if (!(title instanceof JLabel) || !"Highlight Order".equals(((JLabel)title).getText()) ||
			!(south instanceof JTextComponent))
		{
			return false;
		}

		JPanel editor = EmpireHighlightOrderDialog.editor(current, save, true);
		row.remove(south);
		row.add(editor, BorderLayout.SOUTH);
		row.revalidate();
		row.repaint();
		return true;
	}

	static Container findConfigPanel(Component node)
	{
		if (node.getClass().getName().equals(CONFIG_PANEL) && node instanceof Container)
		{
			return (Container)node;
		}
		if (node instanceof Container)
		{
			for (Component child : ((Container)node).getComponents())
			{
				Container found = findConfigPanel(child);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}

	static JPanel findPlaceholderRow(Component node)
	{
		if (node instanceof JPanel)
		{
			JPanel row = (JPanel)node;
			if (row.getLayout() instanceof BorderLayout)
			{
				BorderLayout layout = (BorderLayout)row.getLayout();
				Component center = layout.getLayoutComponent(BorderLayout.CENTER);
				Component south = layout.getLayoutComponent(BorderLayout.SOUTH);
				if (center instanceof JLabel &&
					"Highlight Order".equals(((JLabel)center).getText()) &&
					south instanceof JTextComponent)
				{
					return row;
				}
			}
		}
		if (node instanceof Container)
		{
			for (Component child : ((Container)node).getComponents())
			{
				JPanel found = findPlaceholderRow(child);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}

	static boolean containsLabel(Component node, String name)
	{
		if (node instanceof JLabel && name.equals(((JLabel)node).getText()))
		{
			return true;
		}
		if (node instanceof Container)
		{
			for (Component child : ((Container)node).getComponents())
			{
				if (containsLabel(child, name))
				{
					return true;
				}
			}
		}
		return false;
	}
}
