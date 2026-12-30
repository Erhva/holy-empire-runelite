/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.text.ParseException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.JViewport;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import javax.swing.border.Border;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultCaret;
import javax.swing.text.DocumentFilter;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.ItemID;
import net.runelite.api.Skill;
import net.runelite.api.SpriteID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.hiscore.HiscoreSkill;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.LinkBrowser;
import org.holyempire.federation.AttendanceCumulative.Previous;
import org.holyempire.federation.AttendanceReportClient.ManualEntry;
import org.holyempire.federation.AttendanceTracker.Report;
import org.holyempire.federation.BanDirectoryClient.Entry;
import org.holyempire.federation.ChapterCatalog.Chapter;
import org.holyempire.federation.ChapterConfigClient.RankThreshold;
import org.holyempire.federation.DiscordEventsClient.Event;
import org.holyempire.federation.EmpireCommunicationsClient.Notice;
import org.holyempire.federation.EmpirePartyClient.Person;
import org.holyempire.federation.LfgClient.Activity;
import org.holyempire.federation.PointsClient.Overview;
import org.holyempire.federation.WomDirectoryClient.ChapterMember;

import static com.google.common.base.Strings.isNullOrEmpty;
import static com.google.common.base.Strings.nullToEmpty;
import static java.awt.BorderLayout.CENTER;
import static java.awt.BorderLayout.EAST;
import static java.awt.BorderLayout.SOUTH;
import static java.awt.BorderLayout.WEST;
import static java.awt.Font.BOLD;
import static java.lang.Math.max;
import static java.lang.Math.min;
import static java.lang.Math.round;
import static java.lang.System.currentTimeMillis;
import static java.util.Collections.emptyList;
import static java.util.Collections.emptyMap;
import static java.util.Collections.emptySet;
import static javax.swing.BorderFactory.createCompoundBorder;
import static javax.swing.BorderFactory.createEmptyBorder;
import static javax.swing.BorderFactory.createLineBorder;
import static javax.swing.BorderFactory.createMatteBorder;
import static javax.swing.Box.createVerticalStrut;
import static javax.swing.BoxLayout.Y_AXIS;
import static javax.swing.JOptionPane.PLAIN_MESSAGE;
import static javax.swing.JOptionPane.YES_NO_OPTION;
import static javax.swing.JOptionPane.YES_OPTION;
import static javax.swing.SwingUtilities.getAncestorOfClass;
import static javax.swing.SwingUtilities.invokeLater;
import static org.holyempire.federation.EmpireAssets.chapterIcon;
import static org.holyempire.federation.EmpireTheme.CRIMSON;
import static org.holyempire.federation.EmpireTheme.GOLD;
import static org.holyempire.federation.EmpireTheme.GOLD_EDGE;
import static org.holyempire.federation.EmpireTheme.MUTED;
import static org.holyempire.federation.EmpireTheme.PANEL;
import static org.holyempire.federation.EmpireTheme.RSVP_DECLINED_EDGE;
import static org.holyempire.federation.EmpireTheme.RSVP_GOING_EDGE;
import static org.holyempire.federation.EmpireTheme.SILVER;
import static org.holyempire.federation.EmpireTheme.SILVER_EDGE;
import static org.holyempire.federation.EmpireTheme.STEEL;
import static org.holyempire.federation.EmpireTheme.TEXT;
import static org.holyempire.federation.EmpireTheme.accentBorder;
import static org.holyempire.federation.EmpireTheme.button;
import static org.holyempire.federation.EmpireTheme.paddedBorder;
import static org.holyempire.federation.EmpireTheme.styleRow;
import static org.holyempire.federation.EmpireTheme.styleSearch;
import static org.holyempire.federation.EmpireTheme.styleSection;
import static org.holyempire.federation.EmpireTheme.tab;
import static org.holyempire.federation.LfgClient.activity;
import static org.holyempire.federation.RankDisplay.isEmperor;
import static org.holyempire.federation.SwingTextSafety.escapeHtml;
import static org.holyempire.federation.SwingTextSafety.plainLabel;
import static org.holyempire.federation.UiText.uiText;
import static org.holyempire.federation.WomDirectoryClient.normalize;

/** Holy Empire home screen and one-level-deep chapter rosters. No nested scroll panes. */
public class FederationPanel extends PluginPanel
{
	private static void invokeWhen(BooleanSupplier current, Runnable action)
	{
		invokeLater(() -> {
			if (current.getAsBoolean())
				action.run();
		});
	}

	private static JPanel transparentPanel(LayoutManager layout)
	{
		var panel = new JPanel(layout);
		panel.setOpaque(false);
		return panel;
	}

	private static JPanel transparentPanel()
	{
		var panel = new JPanel();
		panel.setOpaque(false);
		return panel;
	}

	private static JPanel verticalPanel()
	{
		var panel = new JPanel();
		panel.setLayout(new BoxLayout(panel, Y_AXIS));
		return panel;
	}

	private static JPanel transparentVerticalPanel()
	{
		JPanel panel = verticalPanel();
		panel.setOpaque(false);
		return panel;
	}

	private static void fullWidth(JComponent component, int height)
	{
		component.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
	}

	private static void font(JComponent component, int style)
	{
		component.setFont(component.getFont().deriveFont(style));
	}

	private static void font(JComponent component, float size)
	{
		component.setFont(component.getFont().deriveFont(size));
	}

	private static void font(JComponent component, int style, float size)
	{
		component.setFont(component.getFont().deriveFont(style, size));
	}

	private void gap(int height)
	{
		addAligned((JComponent) createVerticalStrut(height));
	}

	private static <T extends JComponent> T named(T component, String name)
	{
		component.setName(name);
		return component;
	}

	private static JLabel namedLabel(String text, String name)
	{
		return named(plainLabel(text), name);
	}

	private static JButton namedButton(String text, boolean restricted, String name)
	{
		return named(button(text, restricted), name);
	}

	private static JButton namedButton(String text, boolean restricted, String name, java.awt.event.ActionListener action)
	{
		JButton result = namedButton(text, restricted, name);
		result.addActionListener(action);
		return result;
	}

	private static JLabel styledLabel(String text, int style, float size, Color color)
	{
		return styledLabel(plainLabel(text), style, size, color);
	}

	private static JLabel styledLabel(JLabel label, int style, float size, Color color)
	{
		font(label, style, size);
		label.setForeground(color);
		return label;
	}

	private static JLabel styledLabel(String text, float size, Color color)
	{
		return styledLabel(plainLabel(text), size, color);
	}

	private static JLabel styledLabel(JLabel label, float size, Color color)
	{
		font(label, size);
		label.setForeground(color);
		return label;
	}

	private static JLabel leftLabel(String text, int style, float size, Color color)
	{
		return leftLabel(plainLabel(text), style, size, color);
	}

	private static JLabel leftLabel(JLabel label, int style, float size, Color color)
	{
		label = styledLabel(label, style, size, color);
		alignLeft(label);
		return label;
	}

	private static JLabel leftLabel(String text, float size, Color color)
	{
		return leftLabel(plainLabel(text), size, color);
	}

	private static JLabel leftLabel(JLabel label, float size, Color color)
	{
		label = styledLabel(label, size, color);
		alignLeft(label);
		return label;
	}

	private static JPanel verticalCard(Border border)
	{
		JPanel card = verticalPanel();
		card.setOpaque(true);
		card.setBackground(PANEL);
		card.setBorder(border);
		return card;
	}

	private static JPanel leftPanel(LayoutManager layout)
	{
		JPanel panel = transparentPanel(layout);
		alignLeft(panel);
		return panel;
	}

	private static void fitWidth(JComponent component)
	{
		fullWidth(component, component.getPreferredSize().height);
	}

	@Setter(AccessLevel.PACKAGE)
	private EventImageLoader eventImageLoader;

	void closeEventImageLoader()
	{
		if (eventImageLoader != null)
		{
			eventImageLoader.close();
			eventImageLoader = null;
		}
	}

	private final BanRegistry banRegistry = new BanRegistry();
	private Set<String> publicBanHashes = emptySet();
	@Setter(AccessLevel.PACKAGE)
	private Runnable officerSettingsOpener;
	private Runnable localSettingsOpener;

	void setLocalSettingsOpener(Runnable opener)
	{
		localSettingsOpener = opener;
	}
	@Setter(AccessLevel.PACKAGE)
	private Consumer<Boolean> banDirectoryLoader;
	private volatile boolean officerSettingsRequested;
	private final JToggleButton rosterTab = tab("Roster", false);
	private final JToggleButton eventsTab = tab("Events", false);
	private final JToggleButton lfgTab = tab("Looking for Group", false);
	private final JToggleButton partyTab = tab("Party", false);
	private boolean showingParty;
	private volatile boolean showingLfg;
	private String selectedLfgActivity = "";
	private final Set<String> joinedQueues=new HashSet<>();
	private JsonObject queueCounts=new JsonObject();
	private SpriteManager partySprites;
	private ItemManager partyItems;
	private final JTextField partyChatInput=new JTextField();
	private JTextArea partyChatHistory;
	private boolean partyRenderPending;
	private final Map<String, Consumer<JsonObject>> partyMemberUpdates = new HashMap<>();
	private volatile String visibleQueue="";
	String visibleQueue(){return showingLfg?visibleQueue:"";}
	private final Set<String> collapsedPartyMembers = new HashSet<>();
	private final Map<String, Integer> partyMemberTabs = new HashMap<>();
	private final Set<String> watchedLfgActivities = new HashSet<>();
	@Setter(AccessLevel.PACKAGE)
	private Consumer<String> lfgWatchAction;
	private BooleanSupplier guestPartyReady = () -> false;
	private boolean partyNavigationResetPending;
	private boolean lfgNavigationResetPending;
	void setWatchedLfgActivities(Set<String> watched){invokeLater(()->{watchedLfgActivities.clear();if(watched!=null)watchedLfgActivities.addAll(watched);refreshIf(showingLfg);});}
	void setGuestPartyReady(BooleanSupplier ready){guestPartyReady=ready!=null?ready:()->false;}
	@Setter(AccessLevel.PACKAGE)
	private Runnable partyChatViewedAction;

	private void markPartyChatViewed()
	{
		if (isPartyChatVisible() && partyChatViewedAction != null)
			partyChatViewedAction.run();
	}
	private volatile boolean sidebarActivated = true;
	@Override public void onActivate()
	{
		sidebarActivated = true;
		markPartyChatViewed();
	}
	@Override public void onDeactivate()
	{
		sidebarActivated = false;
	}
	boolean isPartyChatVisible()
	{
		return sidebarActivated && isShowing() && getWidth() > 20
			&& (showingParty || (!viewingMember() && partySnapshot != null && partySnapshot.inParty()));
	}
	private Icon guestPartyIcon()
	{
		Icon icon = EmpireAssets.activityIcon("guest-party");
		return icon == null ? chapterIcon("holy-empire") : icon;
	}
	private static final String[] PARTY_MEMBER_TAB_NAMES = {"Inventory", "Equipment", "Prayers", "Skills"};
	private static final int[] PARTY_MEMBER_TAB_SPRITES = {SpriteID.TAB_INVENTORY, SpriteID.TAB_EQUIPMENT,
		SpriteID.TAB_PRAYER, SpriteID.TAB_STATS};
	private static final String[] SPELLBOOK_NAMES = {"Standard Spellbook", "Ancient Magicks", "Lunar Spellbook", "Arceuus Spellbook"};
	private static final int[] SPELLBOOK_SPRITES = {SpriteID.TAB_MAGIC, SpriteID.TAB_MAGIC_SPELLBOOK_ANCIENT_MAGICKS,
		SpriteID.TAB_MAGIC_SPELLBOOK_LUNAR, SpriteID.TAB_MAGIC_SPELLBOOK_ARCEUUS};
	private static final Skill[] PARTY_SKILL_ORDER = {
		Skill.ATTACK, Skill.HITPOINTS, Skill.MINING,
		Skill.STRENGTH, Skill.AGILITY, Skill.SMITHING,
		Skill.DEFENCE, Skill.HERBLORE, Skill.FISHING,
		Skill.RANGED, Skill.THIEVING, Skill.COOKING,
		Skill.PRAYER, Skill.CRAFTING, Skill.FIREMAKING,
		Skill.MAGIC, Skill.FLETCHING, Skill.WOODCUTTING,
		Skill.RUNECRAFT, Skill.SLAYER, Skill.FARMING,
		Skill.CONSTRUCTION, Skill.HUNTER, Skill.SAILING
	};
	private static final Color OSRS_BAG_BG = new Color(62, 53, 41);
	private static final Color OSRS_YELLOW = new Color(255, 255, 0);
	private final Map<Integer, BufferedImage> spriteImgCache = new ConcurrentHashMap<>();
	private final Map<String, ImageIcon> scaledSpriteCache = new ConcurrentHashMap<>();
	private final Map<Integer, String> itemNameCache = new ConcurrentHashMap<>();
	private volatile ImageIcon dagannothKingsIcon;

	private void applyItemActivityIcon(JButton button, int itemId)
	{
		if (partyItems == null)
			return;
		net.runelite.client.util.AsyncBufferedImage img = partyItems.getImage(itemId);
		if (img == null)
			return;
		Runnable apply = () -> invokeLater(() -> {
			int w = img.getWidth();
			int h = img.getHeight();
			if (w <= 0 || h <= 0) return;
			double scale = min(28.0 / w, 28.0 / h);
			int nw = max(1, (int) round(w * scale));
			int nh = max(1, (int) round(h * scale));
			button.setIcon(new ImageIcon(img.getScaledInstance(nw, nh, Image.SCALE_SMOOTH)));
		});
		img.onLoaded(apply);
		apply.run();
	}

	private void applyDagannothKingsIcon(JButton button)
	{
		if (dagannothKingsIcon != null)
		{
			button.setIcon(dagannothKingsIcon);
			return;
		}
		if (partySprites == null)
			return;
		int primeId = HiscoreSkill.DAGANNOTH_PRIME.getSpriteId();
		int supremeId = HiscoreSkill.DAGANNOTH_SUPREME.getSpriteId();
		int rexId = HiscoreSkill.DAGANNOTH_REX.getSpriteId();
		Runnable render = () -> {
			if (dagannothKingsIcon != null)
			{
				button.setIcon(dagannothKingsIcon);
				return;
			}
			BufferedImage prime = spriteImgCache.get(primeId);
			BufferedImage supreme = spriteImgCache.get(supremeId);
			BufferedImage rex = spriteImgCache.get(rexId);
			if (prime == null || supreme == null || rex == null)
				return;
			var out = new BufferedImage(34, 30, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = out.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(prime, 0, 0, 20, 20, null);
			g.drawImage(supreme, 14, 0, 20, 20, null);
			g.drawImage(rex, 5, 6, 24, 24, null);
			g.dispose();
			var ic = new ImageIcon(out);
			dagannothKingsIcon = ic;
			button.setIcon(ic);
		};
		cachedSprite(primeId, render);
		cachedSprite(supremeId, render);
		cachedSprite(rexId, render);
		render.run();
	}

	private BufferedImage cachedSprite(int spriteId, Runnable onLoaded)
	{
		if (spriteId < 0) return null;
		BufferedImage cached = spriteImgCache.get(spriteId);
		if (cached != null) return cached;
		if (partySprites != null)
		{
			partySprites.getSpriteAsync(spriteId, 0, img -> {
				if (img != null)
				{
					spriteImgCache.put(spriteId, img);
					if (onLoaded != null) invokeLater(onLoaded);
				}
			});
		}
		return null;
	}

	/** Both labels and buttons reuse the same icon for the same sprite and size. */
	private void applySprite(int spriteId, int size, Consumer<Icon> setIcon)
	{
		String key = spriteId + ":" + size;
		ImageIcon icon = scaledSpriteCache.get(key);
		if (icon != null)
		{
			setIcon.accept(icon);
			return;
		}
		BufferedImage image = cachedSprite(spriteId,
			() -> applyScaledSprite(spriteImgCache.get(spriteId), key, size, setIcon));
		applyScaledSprite(image, key, size, setIcon);
	}

	private void applyScaledSprite(BufferedImage image, String key, int size, Consumer<Icon> setIcon)
	{
		if (image != null)
		{
			setIcon.accept(scaledSpriteCache.computeIfAbsent(key, ignored -> size > 0
				? new ImageIcon(image.getScaledInstance(size, size, Image.SCALE_SMOOTH))
				: new ImageIcon(image)));
		}
	}
	private ClientThread partyClientThread;
	private int barbarianIcon=-1,pestIcon=-1;
	void setMinigameIcons(int ba,int pc)
	{
		invokeLater(()->{barbarianIcon=ba;pestIcon=pc;refreshIf(showingLfg&&selectedLfgActivity.isEmpty());});
	}
	void setPartyAssets(SpriteManager sprites,ItemManager items,ClientThread thread){partySprites=sprites;partyItems=items;partyClientThread=thread;}
	private int queueCount(String id){return queueCounts.has(id)?queueCounts.get(id).getAsInt():0;}
	private Icon inviteBadge(int count)
	{
		BufferedImage img=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
		Graphics2D g=img.createGraphics();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(205,35,45));g.fillOval(0,0,16,16);g.setColor(Color.WHITE);g.setFont(new Font("SansSerif",BOLD,10));
		String n=Integer.toString(count);g.drawString(n,(16-g.getFontMetrics().stringWidth(n))/2,12);g.dispose();return new ImageIcon(img);
	}
	private void activityIcon(JButton button,Activity activity)
	{
		String key=activity.iconKey;
		switch(activity.id)
		{
			case "barbarian_assault":case "pest_control":
				int sprite=activity.id.equals("barbarian_assault")?barbarianIcon:pestIcon;
				if(sprite<0)sprite=SpriteID.MAP_ICON_MINIGAME;
				if (partySprites != null) applySprite(sprite, 29, button::setIcon);
				return;
			case "dagannoth_kings":
				applyDagannothKingsIcon(button);
				return;
			case "volcanic_mine":
				Icon vmIc = EmpireAssets.activityIcon("volcanic-mine");
				if (vmIc != null)
				{
					button.setIcon(vmIc);
					return;
				}
				break;
			case "shield_of_arrav":
				applyItemActivityIcon(button, ItemID.SHIELD_OF_ARRAV);
				return;
			case "heroes_quest":
				applyItemActivityIcon(button, ItemID.PETES_CANDLESTICK);
				return;
		}
		try
		{
			int sprite=HiscoreSkill.valueOf(key).getSpriteId();
			if (partySprites != null) applySprite(sprite, 0, button::setIcon);
		}catch(IllegalArgumentException ignored){}
	}
	private LfgClient.Snapshot lfgSnapshot;
	private String lfgStatus = "Select an activity to see available members.";
	private boolean lfgStatusIsError;
	private long lfgErrorExpiresAtMs;
	private Timer lfgErrorClearTimer;
	private final Map<String, String> activityRequirementBlocks = new HashMap<>();
	private String lastRenderedPageKey = "";
	private boolean chapterConfigScrollTopPending;

	void setActivityRequirementBlock(String activityId, String message)
	{
		if (isNullOrEmpty(activityId)) return;
		final String clean = nullToEmpty(message);
		invokeLater(() -> {
			String prev = activityRequirementBlocks.getOrDefault(activityId, "");
			if (clean.isEmpty()) activityRequirementBlocks.remove(activityId);
			else activityRequirementBlocks.put(activityId, clean);
			refreshIf(!prev.equals(clean) && showingLfg && activityId.equals(selectedLfgActivity));
		});
	}

	private void scrollPanelToTop()
	{
		invokeLater(() -> {
			JViewport viewport = (JViewport) getAncestorOfClass(JViewport.class, this);
			if (viewport != null)
				viewport.setViewPosition(new Point(0, 0));
		});
	}
	private String detectedQuestGang = "";
	private String manualQuestGang = "";

	void setDetectedQuestGang(String gang)
	{
		final String clean = nullToEmpty(gang);
		invokeLater(() -> {
			if (!clean.equals(detectedQuestGang))
			{
				detectedQuestGang = clean;
				refreshIf(showingLfg);
			}
		});
	}

	String selectedQuestGang()
	{
		return !detectedQuestGang.isEmpty() ? detectedQuestGang : manualQuestGang;
	}
	private BiConsumer<String, String> lfgAction;
	private BooleanSupplier lfgSessionReady = () -> false;
	@FunctionalInterface interface PartyAction { void accept(String action,String value,String text); }
	@Setter(AccessLevel.PACKAGE)
	private PartyAction partyAction;
	private EmpirePartyClient.Snapshot partySnapshot;
	private String partyStatus="";
	void clearParty()
	{
		invokeLater(() -> {
			boolean active = partySnapshot != null && partySnapshot.inParty();
			partySnapshot = null;
			partyStatus = "";
			partyTab.setIcon(null);
			partyTab.setToolTipText("Manage your current party.");
			joinedQueues.clear();
			collapsedPartyMembers.clear();
			partyMemberTabs.clear();
			queueCounts = new JsonObject();
			partyChatInput.setText("");
			partyChatHistory = null;
			partyMemberUpdates.clear();
			partyRenderPending = false;
			refreshIf(showingParty || showingLfg || (active && !viewingMember()));
		});
	}

	void displayParty(EmpirePartyClient.Snapshot result, String action, BooleanSupplier current)
	{
		invokeLater(() -> {
			if (!current.getAsBoolean())
				return;
			var previous = partySnapshot;
			boolean command = !action.isEmpty() && !"poll".equals(action);
			boolean wasInParty = previous != null && previous.inParty();
			boolean membershipChanged = wasInParty != result.inParty()
				|| (wasInParty && !previous.activity.equals(result.activity));
			int pending = result.totalPendingCount();
			boolean pendingChanged = previous == null || previous.totalPendingCount() != pending;
			boolean queuesChanged = updateQueues(result.counts, result.joined);
			boolean layoutChanged = !result.sameLayout(previous);
			partyRenderPending |= command || layoutChanged;
			partySnapshot = result;
			if (pendingChanged)
			{
				partyTab.setIcon(pending == 0 ? null : inviteBadge(pending));
				partyTab.setToolTipText(pending == 0 ? "Manage your current party." : pending + " pending party invitations / requests");
			}
			boolean refreshLfg = showingLfg && (queuesChanged || pendingChanged || membershipChanged);
			if (showingLfg && "accept".equals(action))
			{
				selectedLfgActivity = "";
				lfgSnapshot = null;
				refreshLfg = true;
			}
			if (command)
			{
				switch (action)
				{
					case "invite": partyStatus = ""; break;
					case "message": partyStatus = "Message sent."; break;
					case "party_chat": partyStatus = ""; partyChatInput.setText(""); break;
					case "create": partyStatus = "Party created."; break;
					case "join": case "accept": partyStatus = "Joined party."; break;
					case "leave": partyStatus = "Left party."; break;
					case "decline": partyStatus = "Invitation declined."; break;
					case "kick": partyStatus = "Member removed."; break;
					case "block": partyStatus = "Contact blocked for this session."; break;
					case "request_join": partyStatus = "Join request sent."; break;
					case "accept_request": partyStatus = "Join request accepted."; break;
					case "decline_request": partyStatus = "Join request declined."; break;
					default: partyStatus = "";
				}
				if (showingLfg && ("invite".equals(action) || !partyStatus.isEmpty()))
				{
					lfgStatus = "invite".equals(action) ? "Invitation sent." : partyStatus;
					refreshLfg = true;
				}
			}
			markPartyChatViewed();
			boolean activeView = showingParty || (!viewingMember()
				&& (wasInParty || result.inParty() || "leave".equals(action) || "join".equals(action)));
			if (activeView && partyChatHistory != null && (previous == null || !previous.chat.equals(result.chat)))
				updatePartyChat(result.chat);
			if (activeView && !partyRenderPending)
			{
				for (int i = 0; i < result.members.size(); i++)
				{
					Person person = result.members.get(i);
					if (previous != null && person.state.equals(previous.members.get(i).state))
						continue;
					Consumer<JsonObject> update = partyMemberUpdates.get(person.id);
					if (update != null)
						update.accept(person.state);
				}
			}
			refreshIf(refreshLfg || (activeView && partyRenderPending
				&& (layoutChanged || !partyChatInput.hasFocus() || "party_chat".equals(action))));
		});
	}
	private void updatePartyChat(List<String> messages)
	{
		JTextArea chat = partyChatHistory;
		JScrollPane scroll = (JScrollPane)getAncestorOfClass(JScrollPane.class, chat);
		JScrollBar bar = scroll == null ? null : scroll.getVerticalScrollBar();
		boolean atEnd = bar != null && bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum() - 2;
		chat.setText(String.join("\n", messages));
		if (atEnd)
			invokeLater(() -> {
				if (partyChatHistory == chat)
					bar.setValue(bar.getMaximum());
			});
	}

	void failParty(String message)
	{
		invokeLater(() -> {
			partyStatus=message==null?"Party unavailable.":message;
			if (showingLfg)
			{
				lfgStatus=partyStatus;
				refresh();
			}
			else refreshIf(showingParty||!viewingMember());
		});
	}
	private BooleanSupplier telemetryConsentCheck;
	private Runnable telemetryConsentAccept;

	void setTelemetryConsentHandlers(BooleanSupplier check, Runnable accept)
	{
		this.telemetryConsentCheck = check;
		this.telemetryConsentAccept = accept;
	}

	private boolean ensureTelemetryConsent()
	{
		if (telemetryConsentCheck != null && telemetryConsentCheck.getAsBoolean())
			return true;
		int choice = JOptionPane.showConfirmDialog(
			this,
			uiText("listing.lfg.joining"),
			"LFG & Party Sharing",
			YES_NO_OPTION);
		if (choice != YES_OPTION)
			return false;
		if (telemetryConsentAccept != null)
			telemetryConsentAccept.run();
		return true;
	}

	private void partyCommand(String action,String value,String text)
	{
		if(partyAction==null)return;
		if("invite".equals(action)&&!isNullOrEmpty(text))
		{
			String reqBlock=activityRequirementBlocks.getOrDefault(text,"");
			if (!reqBlock.isEmpty())
			{
				failLfg(reqBlock);
				return;
			}
		}
		boolean needsConsent = "create".equals(action) || "join".equals(action)
			|| "accept".equals(action) || "request_join".equals(action)
			|| ("invite".equals(action) && (partySnapshot == null || !partySnapshot.inParty()));
		if (needsConsent && !ensureTelemetryConsent())
			return;
		partyAction.accept(action,value,text);
	}
	private final SkillIconManager lfgIcons = new SkillIconManager();

	void setLfgAction(BiConsumer<String, String> action,
		BooleanSupplier sessionReady)
	{
		lfgAction = action;
		lfgSessionReady = sessionReady == null ? () -> false : sessionReady;
	}

	private boolean updateQueues(JsonObject counts, Set<String> joined)
	{
		if (queueCounts.equals(counts) && joinedQueues.equals(joined))
			return false;
		joinedQueues.clear();
		joinedQueues.addAll(joined);
		queueCounts = counts;
		return true;
	}

	void displayLfg(LfgClient.Snapshot result)
	{
		invokeLater(() -> {
			if(result==null || !verified)return;
			boolean changed = result.joinedIds != null ? updateQueues(result.counts, result.joinedIds)
				: result.joined() ? joinedQueues.add(result.activity.id) : joinedQueues.remove(result.activity.id);
			boolean selected = selectedLfgActivity.equals(result.activity.id);
			if (selected)
			{
				lfgSnapshot=result;
				if(!lfgStatusIsError || currentTimeMillis() >= lfgErrorExpiresAtMs)
				{
					setLfgStatus(null);
				}
			}
			refreshIf(showingLfg && (selected || changed));
		});
	}

	private void setLfgStatus(String message)
	{
		lfgStatus = message;
		lfgStatusIsError = false;
		lfgErrorExpiresAtMs = 0L;
	}

	void failLfg(String message)
	{
		invokeLater(() -> {
			lfgStatus = message == null ? "Looking for Group is unavailable." : message;
			lfgStatusIsError = true;
			final long expiresAt = currentTimeMillis() + 60_000L;
			lfgErrorExpiresAtMs = expiresAt;
			if (lfgErrorClearTimer != null)
				lfgErrorClearTimer.stop();
			lfgErrorClearTimer = new Timer(60_000, evt -> {
				if (lfgStatusIsError && lfgErrorExpiresAtMs == expiresAt)
				{
					setLfgStatus(null);
					refreshIf(showingLfg);
				}
			});
			lfgErrorClearTimer.setRepeats(false);
			lfgErrorClearTimer.start();
			refreshIf(showingLfg);
		});
	}

	private final JToggleButton banListTab = tab("Ban List", true);
	private final JToggleButton announcementsTab = tab("Announcements", false);
	private final JToggleButton adminTab = tab("Admin Controls", true);
	private final EmpireEmergencyTicker emergencyTicker = new EmpireEmergencyTicker();
	// Membership is proven by the active game's roster sync, not rank previews.
	private volatile boolean membershipRequested;
	private boolean confirmedMember;
	private EmpireCommunicationsClient.Snapshot communications;
	private WomAchievementsClient.Snapshot womAchievements;
	private final WomAchievementRotator womRotator = new WomAchievementRotator();
	private String womAchievementsError;
	private boolean showingAnnouncements;
	// Reset the global scrollbar only on explicit Announcements navigation.
	// Feed updates preserve the user's position after they've scrolled.
	private boolean announcementsNavigationResetPending;
	private boolean showingAdmin;

	private enum AdminSubtab
	{
		ATTENDANCE,
		POINTS,
		CHAPTER_CONFIG,
		ANNOUNCEMENTS,
		BROADCASTS
	}

	// Session-local only: never persist a Test View or sensitive role choice.
	private AdminSubtab lastAdminSubtab = AdminSubtab.ATTENDANCE;
	private boolean showingAdminAnnouncements;
	private final JToggleButton adminBroadcastsTab = tab("Broadcasts", true);
	private final JToggleButton adminAnnouncementsTab = tab("Announcements", true);
	private final JToggleButton adminAttendanceTab = tab("Attendance", true);
	private final JToggleButton adminPointsTab = tab("Points", true);
	private final JToggleButton adminChapterConfigTab = tab("Chapter Config", true);
	// Same order as AdminSubtab; also the visual order of the buttons.
	private final JToggleButton[] adminSubtabButtons = {adminAttendanceTab, adminPointsTab,
		adminChapterConfigTab, adminAnnouncementsTab, adminBroadcastsTab};
	private final JPanel adminSections = new JPanel();
	private boolean showingAdminAttendance = true;
	private boolean showingAdminPoints;
	private boolean pointsEligible;
	private Overview pointsOverview;
	private String pointsStatus = "";
	private boolean pointsLoading;
	private final JTextField pointsSearchField = new JTextField();
	private final JPanel pointsMembersBox = new JPanel();
	private final JLabel pointsCountHeading = new JLabel();
	private int pointsVisibleLimit = 30;
	private final Timer pointsSearchTimer = new Timer(120, e -> {
		pointsVisibleLimit = 30;
		if (showingAdmin && showingAdminPoints && pointsEligible)
			rebuildPointsMemberCards();
	});
	private final JTextField pointsAwardAmountField = new JTextField("1");
	private Consumer<String> pointsLoader;
	@FunctionalInterface interface PointsAdjuster { void adjust(String action, String rsn, int amount, String query); }
	@FunctionalInterface interface PointsAttendanceAwarder { void award(String reportNumber, int amount, String query); }
	private PointsAdjuster pointsAdjuster;
	private PointsAttendanceAwarder pointsAttendanceAwarder;

	void setPointsHandlers(Consumer<String> loader, PointsAdjuster adjuster,
		PointsAttendanceAwarder awarder)
	{
		pointsLoader = loader;
		pointsAdjuster = adjuster;
		pointsAttendanceAwarder = awarder;
	}

	void setPointsEligible(boolean eligible)
	{
		invokeLater(() -> {
			boolean changed = pointsEligible != eligible;
			pointsEligible = eligible;
			if (!eligible)
			{
				pointsOverview = null;
				pointsSearchTimer.stop();
				pointsMembersBox.removeAll();
				adminPointsTab.setText("Points");
				pointsStatus = "";
				pointsLoading = false;
				showingAdminPoints = false;
			}
			refreshIf(changed);
		});
	}

	void displayPointsOverview(Overview overview)
	{
		invokeLater(() -> {
			if (!pointsEligible)
				return;
			pointsLoading = false;
			pointsOverview = overview;
			pointsStatus = overview != null && !overview.message.isEmpty() ? overview.message : "";
			if (overview != null && overview.pendingCount > 0)
				adminPointsTab.setText("Points (" + overview.pendingCount + ")");
			else
				adminPointsTab.setText("Points");
			refreshIf(showingAdmin && showingAdminPoints);
		});
	}

	void failPointsOverview(String message)
	{
		invokeLater(() -> {
			pointsLoading = false;
			pointsStatus = message == null ? "Chapter points unavailable." : message;
			refreshIf(showingAdmin && showingAdminPoints);
		});
	}

	private boolean showingAdminChapterConfig;
	private boolean chapterConfigEligible;
	private ChapterConfigClient.Config chapterConfigData;
	private String chapterConfigStatus = "";
	private boolean chapterConfigLoading;
	private final JCheckBox cfgPointsOptIn = new JCheckBox("Enable Points System");
	private final JTextField cfgDefaultRank = new JTextField();
	private final JTextField cfgDiscordJoinRank = new JTextField();
	private final List<JTextField[]> cfgRankRows = new ArrayList<>();
	private final JTextField cfgRecruitmentChannel = new JTextField();
	private final JTextField cfgAttendanceChannel = new JTextField();
	private Runnable chapterConfigLoader;
	@FunctionalInterface interface ChapterPointsSaver
	{
		void save(boolean optedIn, String defaultRank, String discordJoinRank,
			List<RankThreshold> progression);
	}
	private ChapterPointsSaver chapterPointsSaver;
	private Consumer<String> chapterRecruitmentSaver;
	private Consumer<String> chapterAttendanceSaver;

	void setChapterConfigHandlers(Runnable loader, ChapterPointsSaver pointsSaver,
		Consumer<String> recruitmentSaver,
		Consumer<String> attendanceSaver)
	{
		chapterConfigLoader = loader;
		chapterPointsSaver = pointsSaver;
		chapterRecruitmentSaver = recruitmentSaver;
		chapterAttendanceSaver = attendanceSaver;
	}

	void setChapterConfigEligible(boolean eligible)
	{
		invokeLater(() -> {
			boolean changed = chapterConfigEligible != eligible;
			chapterConfigEligible = eligible;
			if (!eligible)
			{
				chapterConfigData = null;
				chapterConfigStatus = "";
				chapterConfigLoading = false;
				showingAdminChapterConfig = false;
			}
			refreshIf(changed);
		});
	}

	void displayChapterConfig(ChapterConfigClient.Config cfg, String statusMsg)
	{
		invokeLater(() -> {
			chapterConfigLoading = false;
			chapterConfigData = cfg;
			chapterConfigStatus = nullToEmpty(statusMsg);
			if (cfg != null)
			{
				cfgPointsOptIn.setSelected(cfg.pointsOptedIn);
				cfgDefaultRank.setText(cfg.defaultRank);
				cfgDiscordJoinRank.setText(cfg.discordJoinRank);
				cfgRankRows.clear();
				for (RankThreshold rt : cfg.progression)
				{
					cfgRankRows.add(new JTextField[] {
						new JTextField(rt.rank),
						new JTextField(Integer.toString(rt.minimumPoints))
					});
				}
				cfgRecruitmentChannel.setText(cfg.recruitmentChannelId);
				cfgAttendanceChannel.setText(cfg.attendanceChannelId);
			}
			for (JTextField field : new JTextField[] {cfgDefaultRank, cfgDiscordJoinRank,
				cfgRecruitmentChannel, cfgAttendanceChannel})
				field.setCaretPosition(0);
			if (showingAdmin && showingAdminChapterConfig)
			{
				refresh();
				if (chapterConfigScrollTopPending)
				{
					chapterConfigScrollTopPending = false;
					scrollPanelToTop();
				}
			}
		});
	}

	void failChapterConfig(String message)
	{
		invokeLater(() -> {
			chapterConfigLoading = false;
			chapterConfigStatus = message == null ? "Chapter configuration unavailable." : message;
			refreshIf(showingAdmin && showingAdminChapterConfig);
		});
	}
	private boolean attendanceEligible;
	private volatile boolean attendanceEligibilityRequested;
	private Report attendanceReport;
	private String attendanceArchiveStatus;
	private String attendanceCopyStatus;
	private String attendanceTitleError;
	private boolean attendanceSaved;
	private Point attendanceArchiveScrollPosition;
	private int attendanceNumber;
	private int lastManualReportNumber;
	private boolean showingManualAttendanceHistory;
	@Setter(AccessLevel.PACKAGE)
	private Runnable manualAttendanceHistoryLoader;
	private String manualAttendanceHistoryStatus;
	private List<ManualEntry> manualAttendanceHistory =
		emptyList();

	void displayManualAttendanceHistory(List<ManualEntry> reports)
	{
		invokeLater(() -> {
			if (!viewingAttendance()) return;
			manualAttendanceHistory = new ArrayList<>(reports);
			manualAttendanceHistoryStatus = null;
			refreshIf(showingAdmin && showingAdminAttendance && showingManualAttendanceHistory);
		});
	}

	void setManualAttendanceHistoryStatus(String message)
	{
		invokeLater(() -> {
			if (!viewingAttendance()) return;
			manualAttendanceHistoryStatus = message;
			refreshIf(showingAdmin && showingAdminAttendance && showingManualAttendanceHistory);
		});
	}

	private Previous attendancePrior;
	private Event trackedAttendanceEvent;
	@FunctionalInterface
	interface AttendanceHistoryAction
	{
		void copy(String eventId);
	}
	@Setter(AccessLevel.PACKAGE)
	private AttendanceHistoryAction attendanceHistoryAction;
	@Setter(AccessLevel.PACKAGE)
	private Runnable attendanceHistoryLoader;
	private Map<String, Integer> eventAttendanceNumbers =
		emptyMap();
	private final JLabel announcementCounter = plainLabel("0 / 350");
	private final JTextField attendanceTitle = new JTextField();
	private final JSpinner attendanceMinimumMinutes = new JSpinner(attendanceMinimumModel());
	private boolean attendanceMinimumInitialized;
	private IntConsumer attendanceMinimumChanged;
	@FunctionalInterface
	interface AttendanceStartAction
	{
		void start(String id, String scope, String chapter, String title);
	}
	private AttendanceStartAction attendanceStart;
	private Runnable attendanceStop;
	private Runnable attendanceSave;
	private Runnable attendancePause;

	void displayAttendanceHistoryNumbers(Map<String, Integer> numbers)
	{
		displayAttendanceHistoryNumbers(numbers, () -> true);
	}

	void displayAttendanceHistoryNumbers(Map<String, Integer> numbers, BooleanSupplier current)
	{
		final Map<String, Integer> safe = new LinkedHashMap<>(numbers);
		invokeWhen(current, () -> {
			if (eventAttendanceNumbers.equals(safe))
				return;
			eventAttendanceNumbers = Collections.unmodifiableMap(safe);
			for (CachedEventCard card : eventCardCache.values())
				updateHistoryAttendance(card);
		});
	}

	private void updateHistoryAttendance(CachedEventCard card)
	{
		if (card.historyCopy == null)
			return;
		Integer number = eventAttendanceNumbers.get(card.eventId);
		boolean available = number != null && number > 0;
		if (card.historyCopy.isEnabled() == available &&
			card.historyNumber.getText().equals(available ? "Attendance #" + number : ""))
			return;
		card.historyNumber.setText(available ? "Attendance #" + number : "");
		card.historyNumber.setVisible(available);
		card.historyCopy.setEnabled(available);
		card.historyCopy.setToolTipText(available ? null : "No event attendance recorded, check manual attendance records.");
		fitEventCardHeight(card.panel);
	}

	void displayAttendancePrior(String reportId, Previous prior)
	{
		if (prior == null) return;
		invokeLater(() -> {
			if (attendanceReport != null && attendanceReport.running &&
				attendanceReport.reportId.equals(reportId) &&
				attendanceReport.eventId.equals(prior.eventId))
			{
				attendancePrior = prior;
				attendanceNumber = prior.number;
				refreshIf(showingEvents || (showingAdmin && showingAdminAttendance));
			}
		});
	}

	void setAttendanceNumber(String reportId, int number)
	{
		invokeLater(() -> {
			if (attendanceReport != null && attendanceReport.reportId.equals(reportId))
			{
				attendanceNumber = number;
				refreshIf(showingEvents || (showingAdmin && showingAdminAttendance));
			}
		});
	}

	long attendanceEventEndMillis(String id)
	{
		if (trackedAttendanceEvent != null && id.equals(trackedAttendanceEvent.id) &&
			trackedAttendanceEvent.end != null)
			return trackedAttendanceEvent.end.toEpochMilli();
		for (Event event :
			 eventFeed == null ? Collections.<Event>emptyList()
							   : eventFeed.events)
			if (event.id.equals(id) && event.end != null)
				return event.end.toEpochMilli();
		for (Event event : chapterEventFeed)
			if (event.id.equals(id) && event.end != null)
				return event.end.toEpochMilli();
		return 0L;
	}

	static String discordAttendanceCodeBlock(String text)
	{
		if (isNullOrEmpty(text))
			return "";
		String table = text.replace("```", "[code fence]").stripTrailing();
		return "```\n" + table + "\n```";
	}

	private void copyAttendanceList(String report)
	{
		copyAttendanceText(discordAttendanceCodeBlock(report));
	}

	private void copyAttendanceText(String text)
	{
		if (isNullOrEmpty(text))
			return;
		try
		{
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
				new StringSelection(text), null);
			attendanceCopyStatus = "Attendance copied to clipboard.";
		}
		catch (java.awt.HeadlessException | IllegalStateException error)
		{
			attendanceCopyStatus = "Clipboard unavailable in this desktop session.";
		}
		refreshIf(showingEvents || (showingAdmin && showingAdminAttendance));
	}

	void copyArchivedAttendanceText(String content)
	{
		invokeLater(() -> {
			if (showingManualAttendanceHistory) manualAttendanceHistoryStatus = null;
			copyAttendanceList(content);
		});
	}

	void setAttendanceHistoryStatus(String message)
	{
		invokeLater(() -> {
			if (showingAdmin && showingAdminAttendance && showingManualAttendanceHistory)
			{
				manualAttendanceHistoryStatus = message;
				refresh();
			}
			else
			{
				attendanceArchiveStatus = message;
				refreshIf(showingEvents);
			}
		});
	}

	void setAttendanceActions(AttendanceStartAction start, Runnable stop, Runnable save,
							  Runnable pause)
	{
		attendanceStart = start;
		attendanceStop = stop;
		attendanceSave = save;
		attendancePause = pause;
	}

	private void rememberAttendanceEventScrollPosition()
	{
		if (!showingEvents) return;
		JViewport currentViewport = (JViewport)getAncestorOfClass(
			JViewport.class, this);
		if (currentViewport != null)
			attendanceArchiveScrollPosition = new Point(currentViewport.getViewPosition());
	}

	void attendanceArchivedAndReset(boolean returnToEvents, int confirmedNumber)
	{
		invokeLater(() -> {
			if (!returnToEvents && confirmedNumber > 0 && viewingAttendance())
			{
				lastManualReportNumber = confirmedNumber;
				if (showingManualAttendanceHistory && manualAttendanceHistoryLoader != null)
					manualAttendanceHistoryLoader.run();
			}
			attendanceReport = null;
			attendanceSaved = false;
			attendanceNumber = 0;
			attendancePrior = null;
			trackedAttendanceEvent = null;
			attendanceArchiveStatus = null;
			attendanceCopyStatus = null;
			attendanceTitleError = null;
			attendanceMinimumMinutes.setValue(10);
			if (returnToEvents)
			{
				showingEvents = true;
				showingEventHistory = false;
				showingAdmin = false;
				showingAnnouncements = false;
			}
			refresh();
			final Point keep = attendanceArchiveScrollPosition;
			attendanceArchiveScrollPosition = null;
			if (keep != null && returnToEvents)
			{
				// Restore after the new event cards have completed layout.
				invokeLater(() -> {
					JViewport viewport = (JViewport)getAncestorOfClass(
						JViewport.class, this);
					if (viewport == null || !showingEvents)
						return;
					viewport.revalidate();
					int maxY = max(0,
						viewport.getViewSize().height - viewport.getExtentSize().height);
					viewport.setViewPosition(new Point(keep.x,
						max(0, min(keep.y, maxY))));
				});
			}
		});
	}

	void displayAttendance(Report report, String message, boolean saved)
	{
		invokeLater(() -> {
			if (report == null || attendanceReport == null ||
				!report.reportId.equals(attendanceReport.reportId))
			{
				attendanceNumber = 0;
				attendancePrior = null;
			}
			boolean newManual =
				report != null && report.running && "manual".equals(report.scope) &&
				(attendanceReport == null || !report.reportId.equals(attendanceReport.reportId));
			attendanceReport = report;
			attendanceArchiveStatus = message;
			attendanceSaved = saved;
			if (newManual)
			{
				attendanceTitle.setText("");
				attendanceTitleError = null;
				attendanceCopyStatus = null;
			}
			refreshIf((showingAdmin && showingAdminAttendance) || showingEvents);
		});
	}

	void setAttendanceEligible(boolean permitted)
	{
		if (attendanceEligibilityRequested == permitted)
			return;
		attendanceEligibilityRequested = permitted;
		invokeLater(() -> {
			if (attendanceEligible == attendanceEligibilityRequested)
				return;
			attendanceEligible = attendanceEligibilityRequested;
			if (!attendanceEligible) clearManualAttendanceHistory();
			if (!attendanceEligible && showingAdminAttendance)
			{
				showingAdminAttendance = false;
				if (!viewingEmpireOwner())
				{
					showingAdmin = false;
					showingAnnouncements = true;
				}
			}
			refreshIf(verified);
		});
	}

	private volatile boolean adminEligibleRequested;
	private boolean adminEligible;
	private String communicationsError;
	private String publishStatus;
	@FunctionalInterface
	interface PublishAction
	{
		void send(String kind, String title, String body);
	}
	private PublishAction publishAction;
	@FunctionalInterface
	interface ScopedBroadcastAction
	{
		void send(String kind, String title, String body, String audience);
	}
	private ScopedBroadcastAction scopedBroadcastAction;
	private final JComboBox<String> broadcastAudience =
		new JComboBox<>(new String[] {"Chapter Command", "All Admins", "Empire-Wide"});
	@FunctionalInterface
	interface PublishWithLinkAction
	{
		void send(String kind, String title, String body, String url);
	}
	@FunctionalInterface
	interface ManageAnnouncementAction
	{
		void send(String action, long id, String title, String body, String url);
	}
	private PublishWithLinkAction publishWithLinkAction;
	private ManageAnnouncementAction manageAnnouncementAction;
	private Consumer<String> emergencyAction;
	// Separate announcement powers from broadcast and emergency powers.
	private BooleanSupplier ownerSessionReady;
	private BooleanSupplier broadcastSessionReady;
	private Runnable ownerDiscordConnect;
	private final JTextField broadcastTitle = new JTextField("Holy Empire");
	private final JTextArea broadcastBody = new JTextArea(3, 22);
	private final JLabel broadcastCounter = new JLabel("0 / 200 characters");
	private final JTextField announcementTitle = new JTextField();
	private final JTextArea announcementBody = new JTextArea(5, 22);
	private final JTextField announcementLink = new JTextField();
	private final JTextField emergencyTitle = new JTextField("Emergency Announcement");
	private final JTextArea emergencyBody = new JTextArea(3, 22);
	private final JLabel emergencyCounter = new JLabel("0 / 200 characters");
	private boolean showingEvents;
	private boolean showingEventHistory;
	@Setter(AccessLevel.PACKAGE)
	private Runnable eventsLoader;
	private DiscordEventsClient.Snapshot eventFeed;
	// A successful Empire feed is authoritative. Never resurrect a deleted
	// Empire event merely because attendance previously cached its details.
	// Null until the first successful fetch; temporary network errors must not
	// erase previously displayed events.
	private Set<String> authoritativeEmpireEventIds;
	private final Map<String, Event> attendanceKnownEvents =
		new LinkedHashMap<>();
	// Successful chapter reads are authoritative. Attendance history must not
	// resurrect an event that the server has since deleted or canceled.
	private final Map<String, Set<String>> authoritativeChapterEventIds =
		new LinkedHashMap<>();
	private volatile List<String> attendanceStatusIds = emptyList();
	private java.util
		.Map<String, AttendanceEventStatusClient.State> attendanceServerStates =
		emptyMap();
	private long attendanceStatusesFetchedAt;

	List<String> attendanceVisibleEventIds()
	{
		return attendanceStatusIds;
	}

	void displayAttendanceServerStates(
		Map<String, AttendanceEventStatusClient.State> states)
	{
		final Map<String, AttendanceEventStatusClient.State> safe =
			new LinkedHashMap<>(states);
		invokeLater(() -> {
			attendanceServerStates = Collections.unmodifiableMap(safe);
			attendanceStatusesFetchedAt = currentTimeMillis();
			List<Event> discovered = new ArrayList<>();
			for (Map.Entry<String, AttendanceEventStatusClient.State> item :
				 safe.entrySet())
			{
				AttendanceEventStatusClient.State state = item.getValue();
				Event previous = attendanceKnownEvents.get(item.getKey());
				if ((state.trackerActive() || state.endedAt > 0) && !state.scope.isEmpty() &&
					!state.title.isEmpty() && state.startsAt > 0 &&
					(previous == null || previous.end == null && state.endedAt > 0))
				{
					Instant started = Instant.ofEpochSecond(state.startsAt);
					long effective = state.endedAt > 0		  ? state.endedAt
									 : state.scheduledEnd > 0 ? state.scheduledEnd
															  : state.startsAt + 86400;
					discovered.add(new Event(
						state.scope, state.chapter, item.getKey(), state.title, "",
						state.trackerActive() ? "active" : "completed", state.location, started,
						Instant.ofEpochSecond(max(effective, state.startsAt + 1)),
						state.url, "", 0, 0, 0, ""));
				}
			}
			if (!discovered.isEmpty())
				rememberEvents(discovered);
			refreshIf(showingEvents);
		});
	}

	private boolean trackingEvent(String id)
	{
		AttendanceEventStatusClient.State state = attendanceServerStates.get(id);
		return (state != null && state.trackerActive() &&
				currentTimeMillis() - attendanceStatusesFetchedAt < 120_000L) ||
			(attendanceReport != null && attendanceReport.running &&
			 id.equals(attendanceReport.eventId));
	}

	private boolean absentFromAuthoritativeChapterFeed(Event event)
	{
		if (event == null || !"chapter".equals(event.scope))
			return false;
		Set<String> current = authoritativeChapterEventIds.get(event.chapter);
		return current != null && !current.contains(event.id);
	}

	private boolean absentFromAuthoritativeEventFeed(Event event)
	{
		return event != null && (
			("empire".equals(event.scope) && authoritativeEmpireEventIds != null &&
			 !authoritativeEmpireEventIds.contains(event.id)) ||
			absentFromAuthoritativeChapterFeed(event));
	}

	/** Active or completed attendance is still meaningful after Discord retires
	 * a scheduled event. Do not mistake that history for a deleted event. */
	private boolean retainAbsentEmpireAttendance(Event event)
	{
		if (event == null || !"empire".equals(event.scope))
			return false;
		if (trackingEvent(event.id))
			return true;
		AttendanceEventStatusClient.State state =
			attendanceServerStates.get(event.id);
		return state != null && state.endedAt > 0 &&
			EventHistory.isHistorical(event, Instant.now(), eventHistoryDays);
	}

	private boolean pruneAbsentEvent(Event event)
	{
		return absentFromAuthoritativeEventFeed(event) &&
			!retainAbsentEmpireAttendance(event);
	}

	static Set<String> eventIds(List<Event> events, Predicate<Event> include)
	{
		Set<String> ids = new HashSet<>();
		for (Event event : events)
			if (include.test(event))
				ids.add(event.id);
		return Collections.unmodifiableSet(ids);
	}

	private void reconcileEmpireEvents(List<Event> fresh)
	{
		authoritativeEmpireEventIds = eventIds(fresh, event -> "empire".equals(event.scope));
		pruneEventCards(this::pruneAbsentEvent, "empire");
	}

	private void reconcileChapterEvents(String chapter,
							  List<Event> events)
	{
		if (isNullOrEmpty(chapter))
			return;
		authoritativeChapterEventIds.put(chapter, eventIds(events,
			event -> "chapter".equals(event.scope) && chapter.equals(event.chapter)));
		pruneEventCards(this::absentFromAuthoritativeChapterFeed, "chapter");
	}

	private void pruneEventCards(Predicate<Event> absent, String scope)
	{
		attendanceKnownEvents.entrySet().removeIf(entry -> {
			if (!absent.test(entry.getValue())) return false;
			eventCardCache.remove("next:" + scope + ":" + entry.getKey());
			eventCardCache.remove("past:" + scope + ":" + entry.getKey());
			return true;
		});
		refreshAttendanceStatusIds();
	}

	private void rememberEvents(List<Event> events)
	{
		for (Event event : events)
		{
			if (!pruneAbsentEvent(event))
				attendanceKnownEvents.put(event.id, event);
		}
		while (attendanceKnownEvents.size() > 180)
		{
			String first = attendanceKnownEvents.keySet().iterator().next();
			attendanceKnownEvents.remove(first);
		}
		refreshAttendanceStatusIds();
	}

	private void refreshAttendanceStatusIds()
	{
		List<String> recent = new ArrayList<>(attendanceKnownEvents.keySet());
		attendanceStatusIds = recent.size() <= 80 ? Collections.unmodifiableList(recent)
			: Collections.unmodifiableList(new ArrayList<>(recent.subList(recent.size() - 80, recent.size())));
	}

	private void supplementRememberedEvents(List<Event> entries)
	{
		Set<String> displayed = eventIds(entries, event -> true);
		Instant cutoff = Instant.now().minusSeconds(31L * 86400L);
		for (Event e : attendanceKnownEvents.values())
		{
			if (pruneAbsentEvent(e) ||
				displayed.contains(e.id) || (e.end == null && !trackingEvent(e.id)) ||
				(e.end != null && e.end.isBefore(cutoff)))
				continue;
			if ("chapter".equals(e.scope) &&
				!(eventMemberConnected &&
				  ("*".equals(activeEventChapter) || activeEventChapter.equals(e.chapter))))
				continue;
			entries.add(e);
		}
	}

	private int eventHistoryDays = 30;
	private long eventFetchedAt;
	private long eventLastAttemptAt;
	private boolean eventsLoading;
	private String eventsError;
	private final Map<JLabel, Event> activeEventClocks = new LinkedHashMap<>();
	private final Map<String, CachedEventCard> eventCardCache = new LinkedHashMap<>();
	private final LinkedHashSet<String> collapsedEventIds = new LinkedHashSet<>();
	private Consumer<String> saveCollapsedEvents = value -> {};

	void setEventCollapsePersistence(String saved, Consumer<String> onSave)
	{
		collapsedEventIds.clear();
		if (saved != null)
			for (String entry : saved.split(","))
				if (entry.matches("[A-Za-z0-9:_-]{1,96}") && collapsedEventIds.size() < 200)
					collapsedEventIds.add(entry);
		saveCollapsedEvents = onSave == null ? value -> {} : onSave;
		eventCardCache.clear();
	}

	private void toggleCollapsedEvent(String eventKey)
	{
		if (!collapsedEventIds.remove(eventKey))
		{
			if (collapsedEventIds.size() >= 200)
				collapsedEventIds.remove(collapsedEventIds.iterator().next());
			collapsedEventIds.add(eventKey);
		}
		saveCollapsedEvents.accept(String.join(",", collapsedEventIds));
	}

	/** Measure wrapped event text at the available width without blank rows. */
	private static void fitEventText(JTextArea area, int width)
	{
		int usable = max(140, width);
		area.setRows(0);
		area.setColumns(0);
		area.setPreferredSize(null);
		area.setSize(usable, 32767);
		int height = max(area.getFontMetrics(area.getFont()).getHeight(),
			area.getPreferredSize().height);
		area.setPreferredSize(new Dimension(usable, height));
		fullWidth(area, height);
		area.revalidate();
	}

	private static void fitEventCardHeight(JPanel card)
	{
		// Event images and wrapped descriptions update after the initial
		// layout. A maximum height equal to the first preferred height can
		// clip the RSVP actions or bottom border when those children grow.
		// Keep the preferred height unchanged (no unnecessary blank rows),
		// but give BoxLayout headroom to refit dynamically loaded content.
		card.invalidate();
		int preferredHeight = card.getPreferredSize().height;
		fullWidth(card, preferredHeight > Integer.MAX_VALUE - 96
				? Integer.MAX_VALUE : preferredHeight + 96);
		card.revalidate();
		if (card.getParent() != null)
			card.getParent().revalidate();
		card.repaint();
	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	private static final class CachedEventCard
	{
		final JPanel panel;
		final JLabel time;
		final JLabel compactTime;
		final JLabel interested;
		final JLabel rsvpMark;
		final JButton rsvpToggle;
		final JPanel rsvpChoices;
		final JButton attendance;
		final String eventId;
		final JLabel historyNumber;
		final JButton historyCopy;
		final List<Object> signature;

	}

	/**
	 * In-game Discord event interest status. The bell is purely informational:
	 * the adjacent Event Details / RSVP button remains the only RSVP action.
	 */
	private static JLabel empireEventBellStatus(String eventId, String myRsvp, int buttonHeight)
	{
		boolean interested = "going".equals(myRsvp);
		JLabel badge = namedLabel("", "holyEmpireEventDiscordBell:" + eventId);
		badge.setIcon(new EmpireEventBellIcon(interested));
		badge.setHorizontalAlignment(SwingConstants.CENTER);
		badge.setVerticalAlignment(SwingConstants.CENTER);
		badge.setOpaque(true);
		badge.setBackground(STEEL);
		badge.setBorder(createLineBorder(
			interested ? RSVP_GOING_EDGE : SILVER_EDGE,
			interested ? 2 : 1));
		badge.setPreferredSize(new Dimension(34, max(28, buttonHeight)));
		badge.setToolTipText(interested ? "Discord: You marked Interested"
			: "Discord: Interested status not confirmed");
		badge.getAccessibleContext().setAccessibleName(
			interested ? "Discord event: Interested" : "Discord event: Interest not confirmed");
		return badge;
	}

	/** Resolution-independent outline of Discord's notification bell. */
	private static final class EmpireEventBellIcon implements Icon
	{
		private final Color color;

		private EmpireEventBellIcon(boolean interested)
		{
			color = interested ? RSVP_GOING_EDGE : MUTED;
		}

		@Override public int getIconWidth() { return 20; }
		@Override public int getIconHeight() { return 20; }

		@Override public void paintIcon(Component component, Graphics graphics, int x, int y)
		{
			Graphics2D g = (Graphics2D)graphics.create();
			try
			{
				g.translate(x, y);
				g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
					RenderingHints.VALUE_ANTIALIAS_ON);
				g.setColor(color);
				g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND,
					BasicStroke.JOIN_ROUND));
				Path2D bell = new Path2D.Double();
				bell.moveTo(4, 14);
				bell.curveTo(5.5, 12, 6, 11, 6, 8);
				bell.curveTo(6, 4.7, 7.5, 3.5, 10, 3.5);
				bell.curveTo(12.5, 3.5, 14, 4.7, 14, 8);
				bell.curveTo(14, 11, 14.5, 12, 16, 14);
				g.draw(bell);
				g.drawLine(3, 15, 17, 15);
				g.drawArc(8, 15, 4, 3, 180, 180);
			}
			finally
			{
				g.dispose();
			}
		}
	}

	static String personalEventRsvpMark(String status)
	{
		if ("going".equals(status)) return "✓";
		if ("maybe".equals(status)) return "?";
		if ("declined".equals(status)) return "✕";
		return "";
	}

	private static void stylePersonalEventRsvp(JLabel badge, String status)
	{
		badge.setText(personalEventRsvpMark(status));
		badge.setForeground("going".equals(status) ? RSVP_GOING_EDGE :
			"declined".equals(status) ? RSVP_DECLINED_EDGE :
			GOLD);
		badge.setToolTipText("going".equals(status) ? "Your RSVP: Going" :
			"maybe".equals(status) ? "Your RSVP: Maybe" :
			"declined".equals(status) ? "Your RSVP: Not Attending" : null);
	}

	private static boolean rsvpOnlyFeedChange(List<Event> before, List<Event> after)
	{
		return sameEvents(before, after, true);
	}

	static String interestedLabel(Event event)
	{
		return "Interested: " + (event.interestedCount >= 0
			? Integer.toString(event.interestedCount) : "—");
	}

	static String rsvpButtonText(String status, boolean expanded)
	{
		String label = status.isEmpty() ? "" : " · " + ("declined".equals(status)
			? "Can't Go" : "maybe".equals(status) ? "Maybe" : "Going");
		return "RSVP" + label + (expanded ? " ▲" : " ▼");
	}

	static void styleRsvpBorder(JButton button, String status)
	{
		accentBorder(button, "going".equals(status) ? RSVP_GOING_EDGE
			: "declined".equals(status) ? RSVP_DECLINED_EDGE : null);
	}

	private boolean chapterRsvpReady()
	{
		return chapterRsvpAuthorized != null && chapterRsvpHandler != null &&
			chapterRsvpAuthorized.getAsBoolean();
	}

	private static String rsvpChoiceTooltip(boolean ready)
	{
		return ready ? "Save your chapter RSVP to Discord and RuneLite"
			: "Connect your Discord chapter account to RSVP";
	}

	private boolean updateRsvpCardsWithoutReload(List<Event> events)
	{
		for (Event e : events)
		{
			CachedEventCard old = eventCardCache.get("next:chapter:" + e.id);
			// Finished events may remain in the feed without a visible card.
			if (old == null) continue;
			JButton button = old.rsvpToggle;
			if (button == null) return false;
			old.interested.setText(interestedLabel(e));
			button.setText(rsvpButtonText(e.myRsvp, button.getText().endsWith("▲")));
			styleRsvpBorder(button, e.myRsvp);
			stylePersonalEventRsvp(old.rsvpMark, e.myRsvp);
			old.rsvpMark.setVisible(collapsedEventIds.contains("chapter:" + e.id) &&
				!old.rsvpMark.getText().isEmpty());
			boolean ready = chapterRsvpReady();
			for (Component child : old.rsvpChoices.getComponents())
			{
				child.setEnabled(ready);
				((JButton)child).setToolTipText(rsvpChoiceTooltip(ready));
			}
			old.signature.set(0, e.viewKey());
			old.signature.set(1, ready);
			old.panel.repaint();
		}
		return true;
	}

	private static boolean sameEvents(List<Event> a, List<Event> b, boolean ignoreRsvp)
	{
		if (a.size() != b.size()) return false;
		for (int i = 0; i < a.size(); i++)
		{
			var left = a.get(i).viewKey();
			var right = b.get(i).viewKey();
			if (!(ignoreRsvp ? left.get(0).equals(right.get(0)) : left.equals(right)))
				return false;
		}
		return true;
	}

	private String activeEventChapter = "";
	private boolean eventMemberConnected;
	private boolean chapterEventsLoading;
	private long chapterEventsLastAttemptAt;
	private String chapterEventsError;
	private List<Event> chapterEventFeed = emptyList();
	private Consumer<String> chapterCodeRedeemer;
	private Runnable chapterEventsLoader;
	private BiConsumer<String, String> chapterRsvpHandler;
	private Runnable discordConnectAction;
	private BooleanSupplier chapterRsvpAuthorized;
	private String rsvpResultMessage;
	private final JPanel navigationTabs = new JPanel(new GridBagLayout());
	private final JButton discordVerifyButton = button("Join The Empire", true);
	// Native chapter membership may precede the corresponding WOM roster sync.
	// This only exposes onboarding; it never unlocks protected tabs or data.
	private boolean discordOnboardingCandidate;
	private boolean nativeClanDetected;
	private BooleanSupplier discordSessionReady;
	private final JTextField banSearch = new JTextField();
	private BiConsumer<Entry, Integer>
		banReasonClearAction;
	private Predicate<Entry>
		banReasonClearAuthorized = entry -> false;
	private final JTextField banChapterSearch = new JTextField();
	private final JLabel banChapterTitle = plainLabel("");
	private boolean showingBans = false;
	private String selectedBanChapter = null;
	private volatile BanDirectoryClient.Snapshot banDirectory = null;
	private volatile long banDirectoryCachedAt = 0;
	private boolean banDirectoryLoading = false;
	private String banDirectoryError = null;
	private final Timer privateCacheTimer;
	private final Timer searchDebounceTimer =
		new Timer(175, e -> refresh());
	private Map<String, Integer> cachedBanCounts = emptyMap();
	private List<Entry> sortedBanEntries = emptyList();
	private volatile boolean officerSettingsEligible;
	// Global search-only must not result in downloading private chapter lists.
	private volatile boolean globalBanSearchEligible;
	private String adminVerificationStatus;

	void showAdminVerificationStatus(String message,
									 BooleanSupplier stillAuthorized)
	{
		invokeWhen(() -> stillAuthorized.getAsBoolean() && officerSettingsEligible && verified, () -> {
			adminVerificationStatus = message;
			refresh();
		});
	}

	void setAdminPublishing(PublishAction action,
							BooleanSupplier announcementsAuthorized,
							BooleanSupplier broadcastsAuthorized,
							Runnable connect)
	{
		publishAction = action;
		ownerSessionReady = announcementsAuthorized;
		broadcastSessionReady = broadcastsAuthorized;
		ownerDiscordConnect = connect;
	}

	void setBroadcastScopePublisher(ScopedBroadcastAction publisher)
	{
		scopedBroadcastAction = publisher;
	}

	void setAnnouncementActions(PublishWithLinkAction publish, ManageAnnouncementAction manage)
	{
		publishWithLinkAction = publish;
		manageAnnouncementAction = manage;
	}

	void setEmergencyActions(Consumer<String> handler)
	{
		emergencyAction = handler;
	}

	private boolean viewingMember()
	{
		return verified;
	}

	private boolean viewingOfficer()
	{
		return officerSettingsEligible || globalBanSearchEligible;
	}

	private boolean viewingEmpireOwner()
	{
		return adminEligible;
	}

	private boolean viewingAttendance()
	{
		return attendanceEligible;
	}

	private boolean viewingChapterConfig()
	{
		return chapterConfigEligible;
	}

	private boolean viewingPoints()
	{
		return pointsEligible;
	}

	private boolean viewingEventAttendance()
	{
		// Creators may take attendance subject to server-side chapter authorization.
		return verified && !provisionalMember && discordSessionReady != null &&
			discordSessionReady.getAsBoolean();
	}

	private boolean viewingChapterBanLists()
	{
		return officerSettingsEligible;
	}

	private boolean viewingBroadcasts()
	{
		return broadcastEligible;
	}

	private volatile boolean broadcastEligible;
	private volatile boolean broadcastEligibleRequested;

	void setBroadcastEligible(boolean enabled)
	{
		broadcastEligibleRequested = enabled;
		invokeLater(() -> {
			if (broadcastEligible == broadcastEligibleRequested)
				return;
			broadcastEligible = broadcastEligibleRequested;
			if (!broadcastEligible && showingAdmin && !showingAdminAnnouncements &&
				!showingAdminAttendance)
				showingAdminAnnouncements = true;
			refreshIf(verified);
		});
	}

	void setAdminEligible(boolean enabled)
	{
		adminEligibleRequested = enabled;
		invokeLater(() -> {
			if (adminEligible == adminEligibleRequested)
				return;
			adminEligible = adminEligibleRequested;
			if (!adminEligible && showingAdmin && !attendanceEligible)
			{
				showingAdmin = false;
				showingAnnouncements = true;
				announcementsTab.setSelected(true);
			}
			if (!adminEligible)
				publishStatus = null;
			refresh();
		});
	}

	/** Purge old chapter/admin-only notices before a different RSN takes over. */
	void clearTargetedBroadcasts()
	{
		invokeLater(() -> {
			if (communications == null)
				return;
			List<Notice> publicNotes = new ArrayList<>();
			for (Notice notice : communications.broadcasts)
				if ("empire".equals(notice.scope))
					publicNotes.add(notice);
			communications = new EmpireCommunicationsClient.Snapshot(
				communications.generatedAt, communications.sequence, communications.announcements,
				publicNotes, communications.emergency, emptySet());
			refreshIf(showingAnnouncements);
		});
	}

	/** Discord authorization needs a logged-in character and its primary CC. */
	void setJoinEmpireContext(boolean loggedIn, boolean clanDetected)
	{
		invokeLater(() -> {
			boolean changed = discordOnboardingCandidate != loggedIn ||
				nativeClanDetected != (loggedIn && clanDetected);
			discordOnboardingCandidate = loggedIn;
			nativeClanDetected = loggedIn && clanDetected;
			refreshIf(changed && !verified);
		});
	}

	static boolean shouldAttemptDiscordVerification(boolean loggedIn, boolean clanDetected)
	{
		return loggedIn && clanDetected;
	}

	/** WOM-confirmed members verify Discord; applicants join the server first. */
	private void joinTheEmpire()
	{
		if ((verified || shouldAttemptDiscordVerification(discordOnboardingCandidate,
					nativeClanDetected)) && discordConnectAction != null &&
			(discordSessionReady == null || !discordSessionReady.getAsBoolean()))
		{
			discordConnectAction.run();
		}
		else
			LinkBrowser.browse(JOIN_URL);
	}

	void setMembershipConfirmed(boolean isEligible)
	{
		if (membershipRequested == isEligible)
			return;
		membershipRequested = isEligible;
		invokeLater(() -> {
			if (membershipRequested != isEligible)
				return;
			confirmedMember = isEligible;
			updateEmergencyTickerVisibility();
		});
	}

	private boolean emergencyTickerEnabled = true;

	void setEmergencyTickerEnabled(boolean enabled)
	{
		invokeLater(() -> {
			if (emergencyTickerEnabled == enabled) return;
			emergencyTickerEnabled = enabled;
			updateEmergencyTickerVisibility();
		});
	}

	private void updateEmergencyTickerVisibility()
	{
		boolean canShow = emergencyTickerEnabled && confirmedMember && verified && !denied;
		emergencyTicker.setWarning(canShow && communications != null ? communications.emergency
																	 : null);
	}

	void displayCommunications(EmpireCommunicationsClient.Snapshot news,
							   BooleanSupplier stillCurrent)
	{
		invokeWhen(stillCurrent, () -> {
			long previous = communications == null ? -1 : communications.sequence;
			boolean recovered = communicationsError != null;
			communications = news;
			communicationsError = null;
			updateEmergencyTickerVisibility();
			// An outage banner must disappear after a successful poll,
			// even if the announcement sequence has not advanced.
			refreshIf((showingAnnouncements || showingAdmin) && (previous != news.sequence || recovered));
		});
	}

	void displayWomAchievements(WomAchievementsClient.Snapshot feed,
								BooleanSupplier stillCurrent)
	{
		invokeWhen(stillCurrent, () -> {
			womAchievements = feed;
			womAchievementsError = null;
			// Animate only the single persistent achievement card. Polling never
			// reconstructs or flashes the Announcements page or its cards.
			womRotator.setAchievements(feed.entries);
		});
	}

	void failWomAchievements(BooleanSupplier stillCurrent)
	{
		invokeWhen(stillCurrent, () -> {
			womAchievementsError = "Achievement updates temporarily unavailable";
			womRotator.showUnavailable();
		});
	}

	void failCommunications(String error, BooleanSupplier stillCurrent)
	{
		invokeWhen(stillCurrent, () -> {
			communicationsError = error;
			refreshIf(showingAnnouncements);
		});
	}

	void showPublishStatus(String message, BooleanSupplier stillCurrent)
	{
		invokeWhen(() -> stillCurrent.getAsBoolean() && verified, () -> {
			publishStatus = message;
			refreshIf(showingAdmin || showingAnnouncements);
		});
	}

	void setEventHistoryDays(int days)
	{
		int bounded = max(1, min(365, days));
		invokeLater(() -> {
			if (eventHistoryDays != bounded)
			{
				eventHistoryDays = bounded;
				refreshIf(verified && showingEvents);
			}
		});
	}

	void setChapterEventsHandlers(Consumer<String> redeem, Runnable load)
	{
		chapterCodeRedeemer = redeem;
		chapterEventsLoader = load;
	}

	void setDiscordConnector(Runnable connector)
	{
		discordConnectAction = connector;
	}

	void setDiscordAuthorization(BooleanSupplier ready)
	{
		discordSessionReady = ready;
		invokeLater(this::refresh);
	}

	void beginLoginSession()
	{
		invokeLater(() -> {
			showingAnnouncements = true;
			announcementsNavigationResetPending = true;
			showingEvents = false;
			showingEventHistory = false;
			showingAdmin = false;
			showingBans = false;
			selectedChapter = null;
			selectedBanChapter = null;
			publishStatus = null;
			rsvpResultMessage = null;
			refresh();
		});
	}

	void setChapterRsvpHandler(BiConsumer<String, String> submit,
							   BooleanSupplier authorized)
	{
		chapterRsvpHandler = submit;
		chapterRsvpAuthorized = authorized;
	}

	/**
	 * A failed Join The Empire verification is a modal error, independent of the
	 * selected sidebar tab. Never publish verification failures into RSVP
	 * status text; no credentials or connection details are displayed.
	 */
	/** Unverified clan members must see real verification errors too. */
	static boolean shouldShowDiscordVerificationError(boolean verified,
		boolean onboardingCandidate, boolean stillCurrent)
	{
		return stillCurrent && (verified || onboardingCandidate);
	}

	/**
	 * OAuth authorization may briefly show onboarding before the server
	 * completes its live-role check. These are waiting states, not errors.
	 * Never show a blocking onboarding dialog after the Discord role has
	 * already been verified; keep legitimate errors visible.
	 */
	static boolean isDiscordOnboardingNotice(String message)
	{
		return message != null && (
			message.startsWith("Complete Discord server onboarding") ||
			message.startsWith("Complete Discord screening") ||
			message.startsWith("Discord is connected. Finish server onboarding") ||
			message.startsWith("Discord already connected. Finish Discord chapter selection") ||
			message.startsWith("Discord is already connected. Complete server chapter selection") ||
			message.startsWith("Your chapter selection is awaiting officer approval") ||
			message.startsWith("Discord connected. Your chapter approval is pending.") ||
			message.startsWith("Discord connected. Character ownership awaits verification."));
	}

	static boolean shouldPopupDiscordVerificationError(boolean verified,
		boolean onboardingCandidate, boolean stillCurrent, boolean discordConnected,
		String message)
	{
		return shouldShowDiscordVerificationError(verified, onboardingCandidate,
			stillCurrent) && !discordConnected && !isDiscordOnboardingNotice(message);
	}

	void showDiscordVerificationError(String message,
									  BooleanSupplier stillAuthorized)
	{
		if (isNullOrEmpty(message))
			return;
		invokeLater(() -> {
			// The callback can finish verifying between the poll and EDT.
			// Do not display a stale onboarding popup over a valid session.
			boolean connected = discordSessionReady != null &&
				discordSessionReady.getAsBoolean();
			if (!shouldPopupDiscordVerificationError(verified, discordOnboardingCandidate,
					stillAuthorized.getAsBoolean(), connected, message))
				return;
			if (GraphicsEnvironment.isHeadless())
				return;
			JTextArea text = readableText(message);
			text.setColumns(34);
			text.setForeground(javax.swing.UIManager.getColor("Label.foreground"));
			boolean notice = message.startsWith("Complete Discord server onboarding") ||
				message.startsWith("Discord connected.") ||
				message.startsWith("Complete Discord screening");
			JOptionPane.showMessageDialog(this, text, "Join The Empire",
				notice ? JOptionPane.INFORMATION_MESSAGE :
					JOptionPane.ERROR_MESSAGE);
		});
	}

	void rsvpResult(String message, BooleanSupplier stillAuthorized)
	{
		invokeWhen(() -> stillAuthorized.getAsBoolean() && verified, () -> {
			// A successful one-time Discord verification is reflected by
			// permissions and the hidden Verify button; it is not an RSVP
			// status, and a verbose confirmation crowds the Events page.
			if (message != null && message.startsWith("Discord verified as "))
				return;
			if (discordSessionReady != null && discordSessionReady.getAsBoolean()
				&& isDiscordOnboardingNotice(message))
				return;
			rsvpResultMessage = message;
			if (showingEvents && (message == null ||
				(!message.startsWith("Your RSVP was saved.") &&
				 !message.startsWith("Saving RSVP"))))
				refresh();
		});
	}

	void setChapterEventsScope(String chapter)
	{
		final String verifiedChapter = nullToEmpty(chapter);
		invokeLater(() -> {
			if (activeEventChapter.equals(verifiedChapter))
				return;
			activeEventChapter = verifiedChapter;
			clearChapterEventAccess();
			refreshIf(verified && showingEvents);
		});
	}

	private void clearManualAttendanceHistory()
	{
		lastManualReportNumber = 0;
		showingManualAttendanceHistory = false;
		manualAttendanceHistory = emptyList();
		manualAttendanceHistoryStatus = null;
	}

	private void clearChapterEventAccess()
	{
		clearManualAttendanceHistory();
		// Roster synchronization is enough to request events from the backend.
		eventMemberConnected = !activeEventChapter.isEmpty();
		chapterEventsLoading = false;
		chapterEventsLastAttemptAt = 0;
		chapterEventsError = null;
		chapterEventFeed = emptyList();
		if (eventFeed != null)
			eventFeed = DiscordEventsClient.withPersonalEmpireInterest(
				eventFeed, emptySet());
		rsvpResultMessage = null;
	}

	void chapterEventsExpired(BooleanSupplier stillAuthorized)
	{
		invokeWhen(stillAuthorized, () -> {
			clearChapterEventAccess();
			chapterEventsError = "Discord verification is required again.";
			// Role loss must reveal the single global verification entry point.
			refreshIf(verified);
		});
	}

	void chapterEventsConnected(BooleanSupplier stillAuthorized)
	{
		chapterEventsConnected(stillAuthorized, false);
	}

	/** Keep confirmed event interest on a silent renewal of the same authority. */
	void chapterEventsConnected(BooleanSupplier stillAuthorized,
									 boolean preservePersonalInterest)
	{
		invokeLater(() -> {
			if (verified && stillAuthorized.getAsBoolean())
			{
				eventMemberConnected = true;
				// Initial verification must clear any prior Discord identity.
				// Periodic silent renewal of the same authority must NOT erase
				// a previously confirmed Interested RSVP while the HTTP poll runs.
				if (!preservePersonalInterest && eventFeed != null)
					eventFeed = DiscordEventsClient.withPersonalEmpireInterest(
						eventFeed, emptySet());
				chapterEventsError = null;
				if (rsvpResultMessage != null &&
					(rsvpResultMessage.startsWith("Discord verified as ") ||
						isDiscordOnboardingNotice(rsvpResultMessage)))
					rsvpResultMessage = null;
				// The single Join The Empire button disappears regardless
				// of which page was open when OAuth/silent resume completed.
				refresh();
				if (showingEvents)
					requestChapterEvents();
			}
		});
	}

	private void requestChapterEvents()
	{
		if (!verified || !eventMemberConnected || activeEventChapter.isEmpty() ||
			chapterEventsLoading || chapterEventsLoader == null)
			return;
		chapterEventsLoading = true;
		chapterEventsLastAttemptAt = currentTimeMillis();
		chapterEventsError = null;
		refreshIf(showingEvents && chapterEventFeed.isEmpty());
		chapterEventsLoader.run();
	}

	void displayChapterEvents(List<Event> events,
							  BooleanSupplier stillAuthorized)
	{
		// Backward-compatible helper for callers with no authenticated scope.
		displayChapterEvents(events, "", stillAuthorized);
	}

	void displayChapterEvents(List<Event> events,
							  String authorizedChapter,
							  BooleanSupplier stillAuthorized)
	{
		invokeWhen(() -> verified && stillAuthorized.getAsBoolean(), () -> {
			boolean loadingFinished = chapterEventsLoading;
			chapterEventsLoading = false;
			chapterEventsError = null;
			// A successful empty response means all previously cached events
			// from this verified chapter are gone. Failed reads do not get here.
			reconcileChapterEvents(authorizedChapter, events);
			boolean changed = !sameEvents(chapterEventFeed, events, false);
			// Even submitting the same RSVP must clear the temporary
			// "Saving" label and re-enable options without rebuilding Events.
			boolean inPlace = showingEvents && !events.isEmpty() &&
				rsvpOnlyFeedChange(chapterEventFeed, events) &&
				updateRsvpCardsWithoutReload(events);
			chapterEventFeed = Collections.unmodifiableList(new ArrayList<>(events));
			rememberEvents(events);
			// Even identical/empty results must clear a previously rendered spinner.
			refreshIf(showingEvents && !inPlace && (changed || loadingFinished));
		});
	}

	void failChapterEvents(String reason, BooleanSupplier stillAuthorized)
	{
		invokeWhen(() -> verified && stillAuthorized.getAsBoolean(), () -> {
			chapterEventsLoading = false;
			chapterEventsError = reason;
			refreshIf(showingEvents);
		});
	}

	private void clearEvents()
	{
		eventCardCache.clear();
		eventAttendanceNumbers = emptyMap();
		attendanceArchiveScrollPosition = null;
		attendanceKnownEvents.clear();
		authoritativeEmpireEventIds = null;
		authoritativeChapterEventIds.clear();
		attendanceServerStates = emptyMap();
		attendanceStatusesFetchedAt = 0L;
		attendanceStatusIds = emptyList();
		showingEvents = false;
		eventsLoading = false;
		eventsError = null;
		eventFeed = null;
		eventFetchedAt = 0;
		eventLastAttemptAt = 0;
		activeEventChapter = "";
		clearChapterEventAccess();
	}

	private void requestEvents(boolean force)
	{
		if (!verified || eventsLoading || eventsLoader == null)
			return;
		if (!force && eventFeed != null && currentTimeMillis() - eventFetchedAt < 5 * 60_000)
			return;
		eventsLoading = true;
		eventLastAttemptAt = currentTimeMillis();
		eventsError = null;
		// Keep existing event cards visible during background refresh.
		refreshIf(eventFeed == null);
		eventsLoader.run();
	}

	/** Keep last-confirmed positive interest if the fresh private lookup failed. */
	void displayEvents(DiscordEventsClient.Snapshot snapshot,
					   BooleanSupplier stillAuthorized,
					   boolean lookupTemporarilyUnavailable)
	{
		invokeWhen(() -> verified && stillAuthorized.getAsBoolean(), () -> {
			boolean loadingFinished = eventsLoading;
			DiscordEventsClient.Snapshot next = lookupTemporarilyUnavailable
				? DiscordEventsClient.retainConfirmedEmpireInterest(snapshot, eventFeed)
				: snapshot;
			boolean changed = eventFeed == null || !sameEvents(eventFeed.events, next.events, false);
			eventFeed = next;
			// A successful empty or reduced feed means deleted Empire events
			// are genuinely gone. Never run this path on fetch failures.
			reconcileEmpireEvents(next.events);
			rememberEvents(next.events);
			eventFetchedAt = currentTimeMillis();
			eventsLoading = false;
			eventsError = null;
			// Loading is UI state, even when the returned Empire feed is identical.
			refreshIf(showingEvents && (changed || loadingFinished));
		});
	}

	void failEvents(String error, BooleanSupplier stillAuthorized)
	{
		invokeWhen(() -> verified && stillAuthorized.getAsBoolean(), () -> {
			eventsLoading = false;
			eventsError = error;
			refreshIf(showingEvents);
		});
	}

	/** Clear only current-chapter private reasons with independently verified officer access. */
	void setBanReasonClearAction(
		BiConsumer<Entry, Integer> action,
		Predicate<Entry> authorized)
	{
		banReasonClearAction = action;
		banReasonClearAuthorized = authorized == null ? entry -> false : authorized;
	}

	private boolean banCacheFresh()
	{
		return banDirectory != null && currentTimeMillis() - banDirectoryCachedAt <
										   BanDirectoryClient.CACHE_MILLIS;
	}

	private void requestBanDirectory(boolean force)
	{
		if (!officerSettingsEligible || !verified || banDirectoryLoader == null ||
			banDirectoryLoading)
			return;
		if (!force && banCacheFresh())
			return;
		invalidateBanData();
		banDirectoryError = null;
		banDirectoryLoading = true;
		refresh();
		banDirectoryLoader.accept(force);
	}

	private void invalidateBanData()
	{
		banDirectory = null;
		banDirectoryCachedAt = 0;
		cachedBanCounts = emptyMap();
		sortedBanEntries = emptyList();
	}

	/** Always clear private names before a new account may use this panel. */
	private void clearPrivateBanDirectory()
	{
		showingBans = false;
		selectedBanChapter = null;
		invalidateBanData();
		banDirectoryLoading = false;
		banDirectoryError = null;
		banSearch.setText("");
		banChapterSearch.setText("");
	}

	void displayBanDirectory(BanDirectoryClient.Snapshot snapshot,
							 BooleanSupplier stillAuthorized)
	{
		invokeWhen(() -> verified && officerSettingsEligible && stillAuthorized.getAsBoolean(), () -> {
			banDirectory = snapshot;
			Map<String, Integer> counts = new HashMap<>();
			List<Entry> sorted = new ArrayList<>(snapshot.entries);
			sorted.sort(Comparator
							.comparing((Entry e)
										   -> normalize(e.name))
							.thenComparing(e -> e.chapter));
			for (Entry entry : sorted)
				counts.merge(entry.chapter, 1, Integer::sum);
			cachedBanCounts = Collections.unmodifiableMap(counts);
			sortedBanEntries = Collections.unmodifiableList(sorted);
			banDirectoryCachedAt = currentTimeMillis();
			banDirectoryError = null;
			banDirectoryLoading = false;
			refresh();
		});
	}

	void failBanDirectory(String message, BooleanSupplier stillAuthorized)
	{
		invokeWhen(() -> verified && officerSettingsEligible && stillAuthorized.getAsBoolean(), () -> {
			invalidateBanData();
			banDirectoryLoading = false;
			banDirectoryError = message;
			refresh();
		});
	}

	BanDirectoryClient.Snapshot freshRecruitmentBanDirectory()
	{
		if (!verified || !officerSettingsEligible || !banCacheFresh())
			return null;
		return banDirectory;
	}

	void preloadBanDirectory()
	{
		invokeLater(() -> requestBanDirectory(false));
	}

	/** An equipment event can bypass the private cache TTL, but not officer auth. */
	void refreshPrivateBansOnVexillumEquip()
	{
		invokeLater(() -> requestBanDirectory(true));
	}

	void stopPrivateCacheTimer()
	{
		emergencyTicker.stopTicker();
		womRotator.stopAnimation();
		privateCacheTimer.stop();
		searchDebounceTimer.stop();
	}

	void setGlobalBanSearchEligible(boolean eligible)
	{
		invokeLater(() -> {
			if (globalBanSearchEligible == eligible)
				return;
			globalBanSearchEligible = eligible;
			if (!eligible && !officerSettingsEligible && showingBans)
			{
				clearPrivateBanDirectory();
				showingAnnouncements = true;
			}
			refreshIf(verified);
		});
	}

	void setOfficerSettingsEligible(boolean eligible)
	{
		if (officerSettingsRequested == eligible)
			return;
		officerSettingsRequested = eligible;
		invokeLater(() -> {
			// An older queued grant must not restore officer controls after rank loss.
			if (officerSettingsEligible == officerSettingsRequested)
				return;
			officerSettingsEligible = officerSettingsRequested;
			if (!officerSettingsEligible)
			{
				boolean wasViewingBans = showingBans;
				adminVerificationStatus = null;
				clearPrivateBanDirectory();
				// Retain the search-only tab if that narrower role remains.
				if (wasViewingBans && !globalBanSearchEligible)
					showingAnnouncements = true;
			}
			refreshIf(verified);
			if (officerSettingsEligible && verified)
				requestBanDirectory(false);
		});
	}

	BanRegistry banRegistry()
	{
		return banRegistry;
	}

	void clearOfficerEvidence()
	{
		invokeLater(() -> {
			adminVerificationStatus = null;
			banRegistry.clear();
			clearPrivateBanDirectory();
			refreshIf(verified);
		});
	}

	private static final String[] PARTY_ACTIVITY_LABELS = java.util.stream.Stream.concat(
		java.util.stream.Stream.of("None/Hidden"), LfgClient.ACTIVITIES.stream().map(a -> a.title))
		.toArray(String[]::new);

	private static final int SEARCH_PREVIEW_LIMIT = 120;
	private final JTextField globalSearch = new JTextField();
	private final JTextField chapterSearch = new JTextField();
	private final JPanel content = new JPanel();
	private final JPanel headerCards = new JPanel(new CardLayout());
	private final JLabel chapterTitle = plainLabel("");
	private final JLabel status = new JLabel("Log in to load Holy Empire.");
	private volatile boolean verified = false;
	private boolean provisionalMember;
	private boolean denied = false;
	private static final String DENIAL_MESSAGE =
		uiText("only.verified.members");
	private static final String JOIN_URL = "https://discord.gg/w465";
	private static final String CLANFINDER_URL = "https://osrsclanfinder.com/clans/holy-empire";

	private Map<String, List<String>> members = emptyMap();
	private Map<String, List<ChapterMember>> chapters = emptyMap();
	private Map<String, String> rosterAltLinks = emptyMap();
	private Map<String, Map<String, ChapterMember>> chapterRankIndex =
		emptyMap();
	private String emptyMessage = "Log in to load Holy Empire.";
	private boolean cachedStale = false;
	private String selectedChapter = null;

	private EnumSet<AdminSubtab> allowedAdminSubtabs()
	{
		EnumSet<AdminSubtab> allowed = EnumSet.noneOf(AdminSubtab.class);
		if (viewingAttendance()) allowed.add(AdminSubtab.ATTENDANCE);
		if (viewingPoints()) allowed.add(AdminSubtab.POINTS);
		if (viewingChapterConfig()) allowed.add(AdminSubtab.CHAPTER_CONFIG);
		if (viewingEmpireOwner())
		{
			allowed.add(AdminSubtab.ANNOUNCEMENTS);
			if (viewingBroadcasts()) allowed.add(AdminSubtab.BROADCASTS);
		}
		return allowed;
	}

	private AdminSubtab activeAdminSubtab()
	{
		return showingAdminAttendance ? AdminSubtab.ATTENDANCE
			: showingAdminPoints ? AdminSubtab.POINTS
			: showingAdminChapterConfig ? AdminSubtab.CHAPTER_CONFIG
			: showingAdminAnnouncements ? AdminSubtab.ANNOUNCEMENTS : AdminSubtab.BROADCASTS;
	}

	private void showAdminSubtab(AdminSubtab subtab)
	{
		showingAdminAttendance = subtab == AdminSubtab.ATTENDANCE;
		showingAdminPoints = subtab == AdminSubtab.POINTS;
		showingAdminChapterConfig = subtab == AdminSubtab.CHAPTER_CONFIG;
		showingAdminAnnouncements = subtab == AdminSubtab.ANNOUNCEMENTS;
	}

	private void selectAdminSubtab(AdminSubtab subtab)
	{
		showAdminSubtab(subtab);
		lastAdminSubtab = subtab;
		publishStatus = null;
	}

	private void showMainTab(JToggleButton tab)
	{
		showingLfg = tab == lfgTab;
		showingParty = tab == partyTab;
		showingEvents = tab == eventsTab;
		showingBans = tab == banListTab;
		showingAnnouncements = tab == announcementsTab;
		showingAdmin = tab == adminTab;
		if (tab != rosterTab) selectedChapter = null;
		if (tab != banListTab) selectedBanChapter = null;
		if (!showingLfg && !showingParty) showingEventHistory = false;
	}

	private void loadPointsIfNeeded()
	{
		if (pointsOverview == null && !pointsLoading && pointsLoader != null)
		{
			pointsLoading = true;
			pointsLoader.accept("");
		}
	}

	private void loadChapterConfigIfNeeded()
	{
		if (chapterConfigData == null && !chapterConfigLoading && chapterConfigLoader != null)
		{
			chapterConfigLoading = true;
			chapterConfigLoader.run();
		}
	}

	private static void configureSearch(JTextField field, String name, String placeholder, DocumentListener listener)
	{
		field.setName(name);
		field.putClientProperty("JTextField.placeholderText", placeholder);
		styleSearch(field);
		field.getDocument().addDocumentListener(listener);
	}

	public FederationPanel()
	{
		partyChatInput.addActionListener(e -> sendPartyChat());
		searchDebounceTimer.setRepeats(false);
		setLayout(new BorderLayout(0, 7));
		setBackground(STEEL);
		content.setLayout(new BoxLayout(content, Y_AXIS));
		content.setBackground(STEEL);
		add(content, CENTER);
		status.setForeground(MUTED);
		status.setBackground(STEEL);
		status.setBorder(createCompoundBorder(
			createMatteBorder(1, 0, 0, 0, GOLD_EDGE),
			createEmptyBorder(4, 6, 3, 4)));
		add(status, SOUTH);
		DocumentListener refreshOnSearch = documentChanges(this::queueSearchRefresh);
		configureSearch(globalSearch, "holyEmpireGlobalSearch", "Search player names", refreshOnSearch);
		configureSearch(chapterSearch, "holyEmpireChapterSearch", "Search this chapter's roster", refreshOnSearch);
		configureSearch(banSearch, "holyEmpireBanGlobalSearch", "Search all synchronized bans", refreshOnSearch);
		configureSearch(banChapterSearch, "holyEmpireBanChapterSearch", "Search this chapter's bans", refreshOnSearch);
		pointsSearchTimer.setRepeats(false);
		configureSearch(pointsSearchField, "holyEmpirePointsSearch", "Search member points", documentChanges(pointsSearchTimer::restart));
		pointsMembersBox.setLayout(new BoxLayout(pointsMembersBox, Y_AXIS));
		pointsMembersBox.setOpaque(false);
		alignLeft(pointsMembersBox);
		styleSearch(broadcastTitle);
		styleSearch(announcementTitle);
		styleSearch(announcementLink);
		announcementLink.setName("holyEmpireAdminAnnouncementDiscordLink");
		announcementLink.putClientProperty("JTextField.placeholderText",
										   "Optional Discord post link");
		enforcePublisherBodyLimit(announcementBody, 350);
		announcementCounter.setName("holyEmpireAnnouncementCharacterCounter");
		watchPublisherLength(announcementBody, announcementCounter, 350);
		enforcePublisherBodyLimit(broadcastBody, 200);
		enforcePublisherBodyLimit(emergencyBody, 200);
		watchPublisherLength(broadcastBody, broadcastCounter, 200);
		watchPublisherLength(emergencyBody, emergencyCounter, 200);
		styleSearch(emergencyTitle);
		for (JTextArea editor : new JTextArea[] {broadcastBody, announcementBody, emergencyBody})
		{
			editor.setLineWrap(true);
			editor.setWrapStyleWord(true);
			editor.setBackground(PANEL);
			editor.setForeground(TEXT);
			editor.setCaretColor(EmpireTheme.BLUE);
			editor.setBorder(paddedBorder(GOLD_EDGE, 5, 5));
		}
		buildHeaders();
		headerCards.setName("holyEmpireHeaderCards");
		JPanel top = verticalPanel();
		top.setBackground(STEEL);
		top.setName("holyEmpireTop");
		top.add(buildSocialLinks());
		JLabel empireName = named(new JLabel("Holy Empire", SwingConstants.CENTER), "holyEmpireHeader");
		JPanel empireBanner = EmpireTheme.banner(empireName, "For the Emperor!", false);
		// Increase only the permanent Empire brand, not shared banner styles
		// used for the Ban List or restricted-member screens.
		font(empireName, BOLD, 20f);
		fitWidth(empireName);
		empireBanner.setName("holyEmpireBrandHeader");
		top.add(empireBanner);
		emergencyTicker.setAlignmentX(Component.CENTER_ALIGNMENT);
		top.add(emergencyTicker);
		rosterTab.setName("holyEmpireRosterTab");
		eventsTab.setName("holyEmpireEventsTab");
		banListTab.setName("holyEmpireBanListTab");
		announcementsTab.setName("holyEmpireAnnouncementsTab");
		announcementsTab.setToolTipText("Empire Announcements");
		adminTab.setName("holyEmpireAdminControlsTab");
		adminTab.setToolTipText("Verified officer administration and attendance");
		discordVerifyButton.setName("holyEmpireDiscordVerify");
		discordVerifyButton.setToolTipText(uiText("verify.discord.wom"));
		fullWidth(discordVerifyButton, 35);
		discordVerifyButton.setRequestFocusEnabled(false);
		discordVerifyButton.addActionListener(e -> joinTheEmpire());
		var group = new ButtonGroup();
		for (JToggleButton tab : new JToggleButton[] {rosterTab, eventsTab, lfgTab, partyTab, banListTab, announcementsTab, adminTab})
			group.add(tab);
		adminSections.setOpaque(false);
		adminSections.setLayout(new BoxLayout(adminSections, Y_AXIS));
		adminSections.setName("holyEmpireAdminSubtabs");
		adminBroadcastsTab.setName("holyEmpireAdminBroadcastsSubtab");
		adminAnnouncementsTab.setName("holyEmpireAdminAnnouncementsSubtab");
		addHierarchyListener(e -> {
			if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0)
			{
				invokeLater(() -> {
					markPartyChatViewed();
				});
			}
		});
		adminAttendanceTab.setName("holyEmpireAdminAttendanceSubtab");
		adminPointsTab.setName("holyEmpireAdminPointsSubtab");
		adminChapterConfigTab.setName("holyEmpireAdminChapterConfigSubtab");
		var adminGroup = new ButtonGroup();
		for (JToggleButton tab : adminSubtabButtons)
			adminGroup.add(tab);
		adminAttendanceTab.setSelected(true);
		adminBroadcastsTab.addActionListener(e -> {
			if (!viewingBroadcasts())
				return;
			selectAdminSubtab(AdminSubtab.BROADCASTS);
			refresh();
		});
		adminAnnouncementsTab.addActionListener(e -> {
			selectAdminSubtab(AdminSubtab.ANNOUNCEMENTS);
			refresh();
		});
		adminAttendanceTab.addActionListener(e -> {
			if (!viewingAttendance())
				return;
			selectAdminSubtab(AdminSubtab.ATTENDANCE);
			refresh();
		});
		adminPointsTab.addActionListener(e -> {
			if (!viewingPoints())
				return;
			selectAdminSubtab(AdminSubtab.POINTS);
			pointsVisibleLimit = 30;
			loadPointsIfNeeded();
			refresh();
		});
		adminChapterConfigTab.addActionListener(e -> {
			if (!viewingChapterConfig())
				return;
			chapterConfigScrollTopPending = true;
			selectAdminSubtab(AdminSubtab.CHAPTER_CONFIG);
			chapterConfigStatus = "";
			loadChapterConfigIfNeeded();
			refresh();
		});
		// Stable preferred order: Attendance, Points, Chapter Config, Announcements, Broadcasts.
		for (JToggleButton subtab : adminSubtabButtons)
		{
			leftWidth(subtab, 38);
			adminSections.add(subtab);
		}
		rosterTab.setSelected(true);
		rosterTab.addActionListener(e -> {
			showMainTab(rosterTab);

			refresh();
		});
		eventsTab.addActionListener(e -> {
			showMainTab(eventsTab);

			refresh();
			requestEvents(false);
			requestChapterEvents();
		});
		banListTab.addActionListener(e -> {
			if (!viewingOfficer() || !viewingMember())
				return;
			showMainTab(banListTab);

			refresh();
			requestBanDirectory(false);
		});
		announcementsTab.addActionListener(e -> {
			showMainTab(announcementsTab);
			announcementsNavigationResetPending = true;

			refresh();
		});
		adminTab.addActionListener(e -> {
			var allowed = allowedAdminSubtabs();
			if (allowed.isEmpty() || !viewingMember())
				return;
			showAdminSubtab(allowed.contains(lastAdminSubtab) ? lastAdminSubtab : allowed.iterator().next());
			if (showingAdminPoints) loadPointsIfNeeded();
			if (showingAdminChapterConfig) loadChapterConfigIfNeeded();
			publishStatus = null;
			showMainTab(adminTab);
			refresh();
		});
		lfgTab.setName("holyEmpireLookingForGroupTab");
		lfgTab.setToolTipText("Browse activity queues.");
		lfgTab.addActionListener(e -> {
			if (!viewingMember()) return;
			showMainTab(lfgTab);
			lfgNavigationResetPending = true;

			selectedLfgActivity="";lfgSnapshot=null;lfgStatus="";
			refresh();
			requestLfg("summary", "");
		});
		partyTab.setName("holyEmpirePartyTab");
		partyTab.setIconTextGap(4);
		partyTab.setToolTipText("Manage your current party.");
		partyTab.addActionListener(e -> {
			if(!viewingMember())return;
			showMainTab(partyTab);
			partyNavigationResetPending=true;

			if(partyChatViewedAction!=null)partyChatViewedAction.run();
			refresh();
			partyCommand("poll","","");
		});
		navigationTabs.setName("holyEmpireNavigationTabs");
		navigationTabs.setBackground(STEEL);
		navigationTabs.setBorder(createEmptyBorder(3, 5, 7, 5));
		addNavigationTab(rosterTab, 1, 1, 1, new Insets(0, 2, 2, 0));
		addNavigationTab(eventsTab, 0, 1, 1, new Insets(0, 0, 2, 2));
		addNavigationTab(lfgTab, 0, 2, 1, new Insets(1, 0, 2, 2));
		addNavigationTab(partyTab, 1, 2, 1, new Insets(1, 2, 2, 0));
		addNavigationTab(banListTab, 1, 3, 1, new Insets(1, 2, 2, 0));
		addNavigationTab(announcementsTab, 0, 0, 2, new Insets(0, 0, 3, 0));
		addNavigationTab(adminTab, 0, 3, 1, new Insets(1, 0, 2, 2));
		addNavigationTab(discordVerifyButton, 0, 4, 2, new Insets(2, 0, 0, 0));
		top.add(navigationTabs);
		top.add(headerCards);
		add(top, BorderLayout.NORTH);
		privateCacheTimer = new Timer(30_000, e -> {
			// One-hour bearer expiry can occur without a panel navigation;
			// update the verification control without rebuilding the page.
			boolean showVerify =
				(verified || discordOnboardingCandidate) && discordConnectAction != null &&
				(discordSessionReady == null || !discordSessionReady.getAsBoolean());
			if (discordVerifyButton.isVisible() != showVerify)
			{
				discordVerifyButton.setVisible(showVerify);
				repaintLayout(navigationTabs);
			}
			if (banDirectory != null && !banCacheFresh())
			{
				invalidateBanData();
				if (verified && officerSettingsEligible )
					requestBanDirectory(false);
			}
			// A Discord bot announcement becomes visible in a member's Events
			// tab without having to leave and re-open it. No constant polling
			// when the tab is hidden or when Discord membership is unverified.
			if (verified && showingEvents)
			{
				Instant now = Instant.now();
				ZoneId zone = ZoneId.systemDefault();
				for (Map.Entry<JLabel, Event> clock :
					 activeEventClocks.entrySet())
				{
					Event ev = clock.getValue();
					boolean tracking = trackingEvent(ev.id);
					String label = tracking ? "ONGOING · TRACKING"
						: EventTimeDisplay.label(ev.start, ev.end, now, zone);
					if (!label.equals(clock.getKey().getText()))
						clock.getKey().setText(label);
					clock.getKey().setForeground(eventTimeColor(label));
					CachedEventCard cached = eventCardCache.get(
						"next:" + ev.scope + ":" + ev.id);
					if (cached != null)
					{
						String compact = EventTimeDisplay.label(ev.start, ev.end, now, zone, false);
						if (!compact.equals(cached.compactTime.getText()))
							cached.compactTime.setText(compact);
						cached.compactTime.setForeground(eventTimeColor(compact));
					}
					// Keep both expanded and collapsed live states in sync as
					// the clock crosses the start/end boundary without a feed fetch.
					// The countdown must unlock the attendance control at one
					// hour even if no new Discord payload arrives.
					if (viewingAttendance() && attendanceStart != null)
					{
						JButton attendance = cached == null ? null : cached.attendance;
						if (attendance != null && !tracking)
						{
							boolean eligible = eventAttendanceWindow(ev.start, ev.end, now);
							attendance.setEnabled(eligible &&
								(attendanceReport == null || attendanceSaved));
							attendance.setToolTipText(!eligible
								? uiText("attendance.tracking.becomes")
								: uiText("observe.holy.empire"));
						}
					}
				}
				if (currentTimeMillis() - eventLastAttemptAt >= 300_000)
					requestEvents(false);
				if (eventMemberConnected &&
					currentTimeMillis() - chapterEventsLastAttemptAt >= 120_000)
				{
					requestChapterEvents();
				}
			}
		});
		privateCacheTimer.start();
		refresh();
	}

	/** Debounce only large datasets to reduce Swing reconstruction under rapid typing. */
	private void queueSearchRefresh()
	{
		int banCount = banDirectory == null ? 0 : banDirectory.entries.size();
		if (members.size() + banCount >= 250)
			searchDebounceTimer.restart();
		else
		{
			searchDebounceTimer.stop();
			refresh();
		}
	}

	/** Always-visible shortcut row above the home, chapter and denied headers. */
	private JPanel buildSocialLinks()
	{
		JPanel links = named(transparentPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0)), "holyEmpireSocialLinks");
		links.setBorder(createEmptyBorder(2, 2, 3, 4));
		JButton settings = namedButton("Settings", false, "holyEmpireLocalSettings");
		settings.setToolTipText("Highlight order and party notification sound");
		settings.addActionListener(e ->
		{
			if (localSettingsOpener != null)
			{
				localSettingsOpener.run();
			}
		});
		links.add(settings);
		links.add(linkButton("holyEmpireDiscordLink", "Discord",
							 EmpireAssets.socialIcon("discord"), JOIN_URL));
		links.add(linkButton("holyEmpireClanFinderLink", "ClanFinder",
							 EmpireAssets.socialIcon("clanfinder"), CLANFINDER_URL));
		return links;
	}

	private static JButton linkButton(String name, String label, Icon icon, String url)
	{
		JButton button = new JButton()
		{
			@Override protected void paintComponent(Graphics graphics)
			{
				// RuneLite's Swing LAF paints a highlighted JButton's *content area*
				// only, leaving its padded edges dark. Fill the entire 31x31 square
				// behind the icon before the look-and-feel draws the icon itself.
				if (Boolean.TRUE.equals(getClientProperty("holyEmpireHover")))
				{
					Graphics2D surface = (Graphics2D)graphics.create();
					try
					{
						surface.setColor(EmpireTheme.HOVER);
						surface.fillRect(0, 0, getWidth(), getHeight());
					}
					finally
					{
						surface.dispose();
					}
				}
				super.paintComponent(graphics);
			}
		};
		button.setName(name);
		button.setIcon(icon);
		button.setText(icon == null ? label : "");
		button.setToolTipText(label + " — " + url);
		button.getAccessibleContext().setAccessibleName(label + " link");
		button.putClientProperty("holyEmpireLinkURL", url);
		EmpireTheme.configureSocialLink(button);
		button.setPreferredSize(new Dimension(31, 31));
		button.setMinimumSize(new Dimension(31, 31));
		button.addActionListener(e -> LinkBrowser.browse(url));
		return button;
	}

	private static void addChapterHeader(JPanel panel, JLabel title, JTextField search, float size, Color edge)
	{
		alignLeft(title);
		font(title, BOLD, size);
		title.setForeground(GOLD);
		title.setBorder(createCompoundBorder(
			createMatteBorder(0, 0, 1, 0, edge),
			createEmptyBorder(8, 3, 5, 3)));
		panel.add(title);
		leftWidth(search, 32);
		panel.add(search);
	}

	private void buildHeaders()
	{
		// The persistent imperial banner lives above navigation, so these cards
		// contain only view-specific content and do not duplicate the header.
		JPanel home = verticalPanel();
		home.setBackground(STEEL);
		globalSearch.setAlignmentX(Component.CENTER_ALIGNMENT);
		fitWidth(globalSearch);
		addSpaced(home, 7, globalSearch);
		headerCards.add(home, "home");
		JPanel gatedHeader = transparentPanel();
		gatedHeader.setPreferredSize(new Dimension(0, 0));
		headerCards.add(gatedHeader, "status");

		JPanel chapter = verticalPanel();
		chapter.setBackground(STEEL);
		JButton back = namedButton("← Back to chapters", false, "holyEmpireChapterBack");
		alignLeft(back);
		back.setHorizontalAlignment(SwingConstants.LEFT);
		fullWidth(back, 34);
		back.addActionListener(e -> {
			selectedChapter = null;
			refresh();
		});
		chapter.add(back);
		addChapterHeader(chapter, chapterTitle, chapterSearch, 15f, GOLD_EDGE);
		headerCards.add(chapter, "chapter");
		JPanel banHome = verticalPanel();
		banHome.setBackground(STEEL);
		JLabel banHeader = named(new JLabel("Chapter Ban-Lists", SwingConstants.CENTER), "holyEmpireBanListHeader");
		banSearch.setAlignmentX(Component.CENTER_ALIGNMENT);
		fitWidth(banSearch);
		banHome.add(EmpireTheme.banner(banHeader, "Restricted Chapter Records", true));
		addSpaced(banHome, 7, banSearch);
		headerCards.add(banHome, "bans");
		JPanel chapterBans = verticalPanel();
		chapterBans.setBackground(STEEL);
		JButton backBans = namedButton("← Back to all bans", true, "holyEmpireBanChapterBack");
		leftWidth(backBans, 34);
		backBans.addActionListener(e -> {
			selectedBanChapter = null;
			refresh();
		});
		chapterBans.add(backBans);
		addChapterHeader(chapterBans, banChapterTitle, banChapterSearch, 17f, EmpireTheme.CRIMSON_EDGE);
		headerCards.add(chapterBans, "banChapter");
		JPanel eventsHeader = transparentPanel();
		eventsHeader.setPreferredSize(new Dimension(0, 0));
		headerCards.add(eventsHeader, "events");
	}

	public void showMessage(String message)
	{
		showMessage(message, () -> true);
	}

	public void showMessage(String message, BooleanSupplier stillCurrent)
	{
		showUnavailableState(message, false, stillCurrent);
	}

	/** Called only after a complete WOM snapshot proves the active account is absent. */
	public void showNotVerified()
	{
		showNotVerified(() -> true);
	}

	public void showNotVerified(BooleanSupplier stillCurrent)
	{
		showUnavailableState(null, true, stillCurrent);
	}

	private void showUnavailableState(String message, boolean deniedState, BooleanSupplier stillCurrent)
	{
		invokeWhen(stillCurrent, () -> {
			if (!verified && denied && deniedState)
				return;
			verified = false;
			provisionalMember = false;
			denied = deniedState;
			clearRosterState(true);
			if (!deniedState)
				emptyMessage = message;
			selectedChapter = null;
			refresh();
		});
	}

	private void clearRosterState(boolean clearEventFeed)
	{
		banRegistry.clear();
		clearPrivateBanDirectory();
		if (clearEventFeed)
			clearEvents();
		publicBanHashes = emptySet();
		members = emptyMap();
		chapters = emptyMap();
		rosterAltLinks = emptyMap();
		chapterRankIndex = emptyMap();
		cachedStale = false;
	}

	public void update(Map<String, List<String>> roster,
					   Map<String, List<ChapterMember>> chapterRosters)
	{
		update(roster, chapterRosters, false);
	}

	public void update(Map<String, List<String>> roster,
					   Map<String, List<ChapterMember>> chapterRosters,
					   boolean stale)
	{
		update(roster, chapterRosters, stale, () -> true);
	}

	public void update(Map<String, List<String>> roster,
					   Map<String, List<ChapterMember>> chapterRosters,
					   boolean stale, BooleanSupplier stillAuthorized)
	{
		update(roster, chapterRosters, stale, stillAuthorized, emptySet());
	}

	void update(Map<String, List<String>> roster,
				Map<String, List<ChapterMember>> chapterRosters, boolean stale,
				BooleanSupplier stillAuthorized, Set<String> publicWarningHashes)
	{
		Set<String> safeHashes = Collections.unmodifiableSet(new HashSet<>(publicWarningHashes));
		invokeWhen(stillAuthorized, () -> {
			verified = true;
			provisionalMember = false;
			denied = false;
			members = new HashMap<>(roster);
			chapters = new HashMap<>(chapterRosters);
			rosterAltLinks = RosterIndex.altLinks(chapters);
			chapterRankIndex = ChapterRankIndex.build(chapters);
			publicBanHashes = safeHashes;
			cachedStale = stale;
			emptyMessage = "No roster loaded";
			refresh();
			if (officerSettingsEligible)
				requestBanDirectory(false);
		});
	}

	/**
	 * Server-confirmed Discord membership allows member-only features while
	 * WOM synchronization is pending. This is never an officer credential:
	 * native/WOM/admin capabilities remain independently enforced.
	 */
	void showProvisionalMember(BooleanSupplier stillCurrent)
	{
		invokeWhen(stillCurrent, () -> {
			if (verified && provisionalMember && !denied)
				return;
			verified = true;
			provisionalMember = true;
			denied = false;
			clearRosterState(false);
			showingAnnouncements = false;
			showingEvents = true;
			showingBans = false;
			showingAdmin = false;
			selectedChapter = null;
			emptyMessage = "Temporary membership — roster synchronization pending.";
			refresh();
		});
	}

	boolean provisionalMember()
	{
		return provisionalMember;
	}

	/** Refresh the displayed chapter images once the background worker finishes. */
	void refreshChapterImages(BooleanSupplier stillCurrent)
	{
		invokeLater(() -> {
			refreshIf(verified && stillCurrent.getAsBoolean());
		});
	}

	/** Existing roster cards switch to standard client rank art when sprites load. */
	void refreshRankImages(BooleanSupplier stillCurrent)
	{
		invokeLater(() -> {
			if (verified && stillCurrent.getAsBoolean() && !showingLfg && !showingParty
				&& !showingEvents && !showingAnnouncements && !showingAdmin && !showingBans)
			{
				refresh();
			}
		});
	}

	private void refreshIf(boolean visible)
	{
		if (visible)
			refresh();
	}

	private static void alignLeft(JComponent component)
	{
		component.setAlignmentX(LEFT_ALIGNMENT);
	}

	private static void leftWidth(JComponent component, int height)
	{
		alignLeft(component);
		fullWidth(component, height);
	}

	private static void addSpace(JPanel panel, int spacing)
	{
		panel.add(createVerticalStrut(spacing));
	}

	private static void addSpaced(JPanel panel, int spacing, Component child)
	{
		addSpace(panel, spacing);
		panel.add(child);
	}

	private static void repaintLayout(JComponent component)
	{
		component.revalidate();
		component.repaint();
	}

	private void addAligned(JComponent item)
	{
		alignLeft(item);
		content.add(item);
	}

	private void addAligned(JComponent item, int height)
	{
		fullWidth(item, height);
		addAligned(item);
	}

	private void addAlignedFitted(JComponent item)
	{
		fitWidth(item);
		addAligned(item);
	}

	private static JTextArea readOnlyWrappedArea(String text)
	{
		var area = new JTextArea(text);
		area.setEditable(false);
		area.setFocusable(false);
		area.setOpaque(false);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		return area;
	}

	private static JTextArea wrappedTextArea(String text)
	{
		JTextArea area = readOnlyWrappedArea(text);
		if (area.getCaret() instanceof DefaultCaret)
		{
			((DefaultCaret) area.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
		}
		return area;
	}

	private JTextArea wrappedCardHeader(String text)
	{
		JTextArea area = wrappedTextArea(text);
		font(area, BOLD, 12f);
		area.setForeground(TEXT);
		alignLeft(area);
		area.setBorder(createEmptyBorder(0, 0, 2, 0));
		fullWidth(area, 60);
		return area;
	}

	private void requestLfg(String action, String activityId)
	{
		if (lfgAction != null)
			lfgAction.accept(action, activityId);
	}

	private void addLfgWarning(String message, int padding, float size, int height)
	{
		var box = new JPanel(new BorderLayout());
		box.setBackground(new Color(52, 22, 22));
		box.setBorder(paddedBorder(new Color(215, 68, 68), padding, 7));
		JTextArea text = readableText(message);
		text.setForeground(new Color(255, 110, 110));
		font(text, BOLD, size);
		box.add(text, CENTER);
		fullWidth(box, height);
		gap(4);
		addAligned(box);
	}

	private void addNotice(String message)
	{
		addAligned(readableText(message));
	}

	private JTextArea readableText(String message)
	{
		JTextArea area = wrappedTextArea(message);
		area.setColumns(20);
		// Allow longer wrapped notices to grow instead of silently clipping
		// them at the old nine-line maximum on narrower RuneLite sidebars.
		int lines = min(30, max(2, (message.length() + 15) / 16));
		area.setRows(lines);
		area.setMaximumSize(new Dimension(
			Integer.MAX_VALUE, area.getFontMetrics(area.getFont()).getHeight() * (lines + 1)));
		alignLeft(area);
		area.setForeground(MUTED);
		return area;
	}

	private static JLabel sectionHeading(String text, int size)
	{
		JLabel label = plainLabel(text);
		font(label, BOLD, (float)size);
		styleSection(label);
		label.setBorder(createEmptyBorder(8, 3, 5, 3));
		return label;
	}

	private void heading(String text, int size)
	{
		addAligned(sectionHeading(text, size));
	}

	/** Center section text within the entire RuneLite sidebar width. */
	private void centeredHeading(String text, int size, String name)
	{
		JLabel label = named(sectionHeading(text, size), name);
		label.setHorizontalAlignment(SwingConstants.CENTER);
		// In BoxLayout, CENTER on a label with only preferred text width
		// would have no visible effect. Stretch the label across its row.
		addAlignedFitted(label);
	}

	/** Rank details come from the same verified chapter rosters as chapter rows. */
	private ChapterMember findRank(String player, String clan)
	{
		return ChapterRankIndex.find(chapterRankIndex, clan, player);
	}

	private void addGlobalResult(String name)
	{
		JPanel row = named(verticalPanel(), "holyEmpireGlobalRow:" + name);
		styleRow(row, isEmperor(name), false);
		String altSubtitle = "";
		List<String> affiliations = members.getOrDefault(name, emptyList());
		JLabel rsn = plainLabel(name);
		font(rsn, BOLD);
		rsn.setForeground(isEmperor(name) ? RankDisplay.GOLD
																: TEXT);
		alignLeft(rsn);
		row.add(rsn);
		for (String clan : affiliations)
		{
			ChapterMember member = findRank(name, clan);
			if (member != null && member.alt)
			{
				String subtitle = member.altSubtitle();
				// Prefer an attested main name over an older alt-only label.
				if (altSubtitle.isEmpty() || ("Alt".equals(altSubtitle) && !"Alt".equals(subtitle)))
					altSubtitle = subtitle;
			}
			JLabel rank = namedLabel("", "holyEmpireGlobalRank:" + name + ":" + clan);
			alignLeft(rank);
			if (member != null)
			{
				rank.setText(clan + " · " + RankDisplay.title(member));
				rank.setIcon(RankDisplay.icon(member));
				rank.setIconTextGap(5);
				rank.setForeground(RankDisplay.titleColor(member));
			}
			else if (isEmperor(name))
			{
				rank.setText(clan + " · Emperor");
				rank.setIcon(EmpireAssets.emperorIcon());
				rank.setForeground(RankDisplay.GOLD);
			}
			else
			{
				rank.setText(clan + " · Rank unavailable");
				rank.setForeground(new Color(165, 165, 165));
			}
			font(rank, 11f);
			row.add(rank);
		}
		if (!altSubtitle.isEmpty())
		{
			JLabel alt = altSubtitleLabel(altSubtitle, "holyEmpireGlobalAltOf:" + name);
			row.add(alt);
		}
		row.setMaximumSize(new Dimension(
			Integer.MAX_VALUE,
			max(49, 27 + affiliations.size() * 23
				+ (altSubtitle.isEmpty() ? 0 : 17))));
		addAligned(row);
	}

	private void setStatus(String fullText, String displayText)
	{
		status.putClientProperty("html.disable", Boolean.TRUE);
		status.setText(displayText);
		status.setToolTipText("<html>" + escapeHtml(fullText) + "</html>");
	}

	/** Only call with trusted markup and escaped dynamic content. */
	private void setHtmlStatus(String fullText, String safeHtml)
	{
		status.putClientProperty("html.disable", Boolean.FALSE);
		status.setText(safeHtml);
		status.setToolTipText("<html>" + escapeHtml(fullText) + "</html>");
	}

	private void showUnavailable()
	{
		if (denied)
		{
			JTextArea notice = named(readOnlyWrappedArea(DENIAL_MESSAGE), "holyEmpireAccessDenied");
			font(notice, BOLD, 14f);
			notice.setBorder(createEmptyBorder(18, 7, 16, 7));
			addAligned(notice, 120);
			// One Join button, shared behavior with the member navigation.
			// Clan chat present: verify Discord. No clan chat: open the
			// existing Discord invite; do not show duplicate instructions.
			JButton join = namedButton("Join The Empire", false, "holyEmpireJoinHere");
			join.setToolTipText(JOIN_URL);
			join.addActionListener(e -> joinTheEmpire());
			JPanel joinRow = named(transparentPanel(new FlowLayout(FlowLayout.CENTER, 0, 0)), "holyEmpireJoinButtonRow");
			joinRow.add(join);
			addAligned(joinRow, join.getPreferredSize().height + 6);
			gap(10);
			showGuestPartySection();
			setStatus("", "");
		}
		else
		{
			JTextArea notice = readOnlyWrappedArea(emptyMessage);
			notice.setBorder(createEmptyBorder(12, 7, 8, 7));
			addAligned(notice, 120);
			setStatus(emptyMessage, emptyMessage);
		}
	}

	private JButton lfgActivityButton(Activity activity)
	{
		boolean listed = joinedQueues.contains(activity.id);
		boolean watching = watchedLfgActivities.contains(activity.id);
		int count = queueCount(activity.id);
		JButton button = EmpireTheme.lfgActivityButton(Integer.toString(count), listed, watching);
		button.setName("holyEmpireLfgActivity:" + activity.id);
		button.setToolTipText(activity.title + (listed ? "\n(Listed)" : "")
			+ (watching ? "\n(Notifications on)" : ""));
		button.setPreferredSize(new Dimension(64, 48));
		button.setMargin(new Insets(2, 2, 2, 2));
		String difficulty = activity.difficulty();
		if (!difficulty.isEmpty())
		{
			String mode = "Challenge Mode".equals(difficulty) ? "CM" : difficulty;
			button.setText("<html><center>" + count + "<br>" + mode + "</center></html>");
			font(button, 10f);
		}
		activityIcon(button, activity);
		button.addActionListener(e -> {
			selectedLfgActivity = activity.id;
			lfgNavigationResetPending = true;
			lfgSnapshot = null;
			setLfgStatus("Loading " + activity.title + " listings...");
			refresh();
			requestLfg("list", activity.id);
		});
		return button;
	}

	private void addActivityGrid(String title, String category)
	{
		heading(title, 18);
		JPanel grid = transparentPanel(new GridLayout(0, 3, 3, 3));
		for (Activity activity : LfgClient.ACTIVITIES)
		{
			if (category.equals(activity.category()))
				grid.add(lfgActivityButton(activity));
		}
		addAligned(grid);
		gap(6);
	}

	/** Preserve each raid/quest row's three-column layout and empty slots. */
	private void addActivityRow(List<Activity> activities, int rows)
	{
		JPanel row = transparentPanel(new GridLayout(rows, 3, 3, 3));
		for (Activity activity : activities)
			if (activity != null)
				row.add(lfgActivityButton(activity));
		for (int pad = activities.size(); pad < 3; pad++)
		{
			JLabel spacer = new JLabel();
			spacer.setOpaque(false);
			row.add(spacer);
		}
		addAligned(row);
		gap(4);
	}

	private void showLfg()
	{
		visibleQueue = selectedLfgActivity;
		JLabel lfgHeader = styledLabel(new JLabel("Looking for Group", SwingConstants.CENTER), BOLD, 20f, GOLD);
		addAligned(lfgHeader, 30);
		if (partySnapshot != null && partySnapshot.totalPendingCount() > 0)
		{
			JButton pendingBtn = button("Pending Invitations", false);
			pendingBtn.setIcon(partyTab.getIcon());
			pendingBtn.setIconTextGap(6);
			leftWidth(pendingBtn, 34);
			pendingBtn.addActionListener(e -> partyTab.doClick());
			addAligned(pendingBtn);
			gap(4);
		}
		setStatus("Selected activity", selectedLfgActivity.isEmpty() ? "Choose an activity" : queueCount(selectedLfgActivity) + " looking");
		if (selectedLfgActivity.isEmpty())
		{
			setStatus("Active listings", joinedQueues.size() + " / 5 active");

			// 1. Bossing
			addActivityGrid("Bossing", "Bossing");

			// 2. Raids (explicit order: CoX, ToB, ToA, TFA; each row sorted Entry -> Normal -> Hard/Expert/CM)
			heading("Raids", 18);
			for (List<Activity> variants : LfgClient.RAID_ROWS)
				addActivityRow(variants, 1);

			// 3. Minigames
			addActivityGrid("Minigames/Skilling Bosses", "Minigames");

			// 4. Quests
			heading("Quests", 18);
			addActivityRow(Arrays.asList(activity("shield_of_arrav"), activity("heroes_quest")), 0);
			addNotice(uiText("select.activity.find"));
			addAligned(partyButton("Refresh counts", () -> {
				requestLfg("summary", "");
			}));
			return;
		}
		addAligned(partyButton("Back to activities", () -> {
			selectedLfgActivity = "";
			lfgNavigationResetPending = true;
			lfgSnapshot = null;
			refresh();
			requestLfg("summary", "");
		}));
		final String activityId = selectedLfgActivity;
		Activity curActivity = activity(activityId);
		JPanel actHeaderRow = transparentPanel(new BorderLayout(4, 0));
		actHeaderRow.setBorder(createEmptyBorder(4, 0, 4, 0));
		JLabel actTitle = styledLabel(curActivity != null ? curActivity.title : activityId, BOLD, 15f, GOLD);
		actHeaderRow.add(actTitle, CENTER);
		boolean watching = watchedLfgActivities.contains(activityId);
		JButton bellBtn = button("", watching);
		bellBtn.setIcon(EmpireAssets.watchBell(watching));
		bellBtn.setPreferredSize(new Dimension(30, 28));
		bellBtn.setMargin(new Insets(2, 2, 2, 2));
		bellBtn.setToolTipText(watching ? uiText("notifications.on.click") : "Notify me when someone joins this activity");
		bellBtn.addActionListener(e -> {
			if (lfgWatchAction != null)
				lfgWatchAction.accept(activityId);
		});
		actHeaderRow.add(bellBtn, EAST);
		addAligned(actHeaderRow, 34);

		boolean ready = lfgSessionReady.getAsBoolean();
		final boolean isQuest = curActivity != null && curActivity.isQuest();
		if (isQuest)
		{
			JPanel gangRow = transparentPanel(new BorderLayout(4, 0));
			JLabel gangLbl = styledLabel("Gang:", BOLD, 12f, SILVER);
			gangRow.add(gangLbl, WEST);
			if (!detectedQuestGang.isEmpty())
			{
				JLabel detectedLbl = styledLabel(detectedQuestGang + " (Detected)", BOLD, 12f, GOLD);
				gangRow.add(detectedLbl, CENTER);
			}
			else
			{
				String[] gangOpts = {"Select Gang...", "Black Arm Gang", "Phoenix Gang"};
				JComboBox<String> gangBox = new JComboBox<>(gangOpts);
				if ("Black Arm Gang".equals(manualQuestGang)) gangBox.setSelectedIndex(1);
				else if ("Phoenix Gang".equals(manualQuestGang)) gangBox.setSelectedIndex(2);
				gangBox.addActionListener(e -> {
					int idx = gangBox.getSelectedIndex();
					manualQuestGang = idx == 1 ? "Black Arm Gang" : idx == 2 ? "Phoenix Gang" : "";
					refresh();
				});
				gangRow.add(gangBox, CENTER);
			}
			addAligned(gangRow, 28);
			gap(4);
		}
		final boolean questGangReady = !isQuest || !selectedQuestGang().isEmpty();
		final String reqBlock = activityRequirementBlocks.getOrDefault(activityId, "");
		final boolean reqsMet = reqBlock.isEmpty();
		JPanel actions = transparentPanel(new GridLayout(0, 1, 3, 4));
		final boolean listed = joinedQueues.contains(activityId);
		final boolean inPartyForActivity = partySnapshot != null && partySnapshot.inParty() && activityId.equals(partySnapshot.activity);
		JButton membership = button(
			listed ? "Remove Listing" : (inPartyForActivity ? "In Party for Activity" : (!reqsMet ? "Requirements Not Met" : "List Myself")), listed);
		membership.setEnabled(ready && lfgAction != null && (listed || (!inPartyForActivity && reqsMet && questGangReady && joinedQueues.size() < 5)));
		membership.addActionListener(e -> {
			if (!listed && !ensureTelemetryConsent())
				return;
			setLfgStatus(listed ? "Removing listing..." : "Listing you...");
			membership.setEnabled(false);
			lfgAction.accept(listed ? "leave" : "join", activityId);
		});
		actions.add(membership);
		JButton refreshButton = button("Refresh", false);
		refreshButton.addActionListener(e -> {
			requestLfg("list", activityId);
		});
		actions.add(refreshButton);
		addAlignedFitted(actions);
		if (!listed && !reqsMet)
			addLfgWarning(reqBlock, 5, 14f, 320);
		else if (!listed && isQuest && !questGangReady)
		{
			addNotice(uiText("select.black.arm"));
		}
		else if (!listed && joinedQueues.size() >= 5)
		{
			addNotice(uiText("listed.five.activities"));
		}
		if (!ready)
		{
			addNotice(uiText("log.empire.roster"));
			return;
		}
		if (!isNullOrEmpty(lfgStatus))
		{
			if (lfgStatusIsError)
			{
				addLfgWarning(lfgStatus, 6, 12f, 120);
				gap(4);
			}
			else
				addNotice(lfgStatus);
		}
		if (lfgSnapshot == null || !selectedLfgActivity.equals(lfgSnapshot.activity.id))
			return;
		if (lfgSnapshot.parties != null && !lfgSnapshot.parties.isEmpty())
		{
			heading("Active Parties", 15);
			String primarySkillName = lfgSnapshot.activity.skills.isEmpty() ? "" : lfgSnapshot.activity.skills.get(0);
			Skill primarySkillEnum = null;
			if (!lfgSnapshot.activity.combat && !primarySkillName.isEmpty())
			{
				try
				{
					primarySkillEnum = Skill.valueOf(primarySkillName.toUpperCase(Locale.ROOT));
				}
				catch (IllegalArgumentException ignored)
				{
				}
			}
			boolean viewerInAnyParty = partySnapshot != null && partySnapshot.inParty();
			for (LfgClient.ActiveParty ap : lfgSnapshot.parties)
			{
				JPanel pCard = verticalCard(paddedBorder(GOLD_EDGE, 6, 7));
				JLabel pTitle = leftLabel(ap.leader + "'s Party (" + ap.members.size() + ")", BOLD, 13f, GOLD);
				pCard.add(pTitle);
				addSpace(pCard, 3);
				for (LfgClient.PartyMemberSummary pm : ap.members)
				{
					JPanel mRow = leftPanel(new BorderLayout(4, 0));
					JLabel mName = styledLabel(pm.name + (pm.leader ? " ★" : ""), 12f, TEXT);
					mRow.add(mName, CENTER);
					if (lfgSnapshot.activity.combat)
					{
						JLabel stat = styledLabel(pm.combat != null ? "CB " + pm.combat : "CB —", BOLD, 12f, GOLD);
						mRow.add(stat, EAST);
					}
					else if (primarySkillEnum != null)
					{
						JLabel stat = styledLabel(new JLabel(pm.primarySkill != null ? Integer.toString(pm.primarySkill) : "—",
							new ImageIcon(lfgIcons.getSkillImage(primarySkillEnum, true)), SwingConstants.RIGHT), BOLD, 12f, GOLD);
						stat.setToolTipText(primarySkillName);
						mRow.add(stat, EAST);
					}
					pCard.add(mRow);
				}
				if (!ap.mine && !viewerInAnyParty && partyAction != null)
				{
					addSpace(pCard, 5);
					JButton reqBtn = button(ap.requested ? "Request Sent" : "Request to Join", false);
					reqBtn.setEnabled(!ap.requested);
					leftWidth(reqBtn, 28);
					reqBtn.addActionListener(e -> {
						reqBtn.setEnabled(false);
						reqBtn.setText("Request Sent");
						partyCommand("request_join", ap.id, lfgSnapshot.activity.id);
					});
					pCard.add(reqBtn);
				}
				addAlignedFitted(pCard);
				gap(5);
			}
		}
		if (lfgSnapshot.members.isEmpty())
			addNotice("No members currently looking for this activity.");
		for (LfgClient.Member member : lfgSnapshot.members)
		{
			JPanel card = verticalCard(paddedBorder(SILVER, 7, 7));
			JPanel top = transparentPanel(new BorderLayout(4, 0));
			JLabel name = styledLabel(member.rsn + (member.mine ? " (You)" : ""), BOLD, 15f, TEXT);
			top.add(name, CENTER);
			if (lfgSnapshot.activity.combat && member.combatLevel != null)
			{
				JLabel cb = styledLabel("CB " + member.combatLevel, BOLD, 14f, GOLD);
				cb.setToolTipText("Combat level");
				top.add(cb, EAST);
			}
			alignLeft(top);
			card.add(top);
			JLabel chapter = leftLabel(member.chapter, 13f, SILVER);
			card.add(chapter);
			if (lfgSnapshot.activity.isQuest())
			{
				if (!member.gang.isEmpty())
				{
					addSpace(card, 4);
					JLabel gangBadge = leftLabel("Gang: " + member.gang, BOLD, 13f, "Phoenix Gang".equals(member.gang) ? new Color(255, 165, 70) : new Color(170, 195, 255));
					card.add(gangBadge);
				}
			}
			else
			{
				addSkillGrid(card, lfgSnapshot.activity.skills, member.skills, true);
			}
			if (lfgSnapshot.activity.raid)
			{
				addSpace(card, 5);
				JLabel kcHeader = leftLabel("# of Completions:", BOLD, 12f, SILVER);
				card.add(kcHeader);
				for (String mode : lfgSnapshot.activity.modes())
				{
					String label = "cm".equals(mode) ? "CM" : Character.toUpperCase(mode.charAt(0)) + mode.substring(1);
					Integer count = member.raidModes.get(mode);
					JLabel row = styledLabel(label + " - " + (count == null ? "—" : String.format(Locale.US, "%,d", count)), BOLD, 13f, GOLD);
					row.setToolTipText(uiText("collection.log.where"));
					alignLeft(row);
					card.add(row);
				}
			}
			if (!member.mine && !member.contactId.isEmpty() && partyAction != null)
			{
				JPanel buttons = leftPanel(new GridLayout(1, 1, 0, 0));
				JButton invite = button(reqsMet ? "Invite to Party" : "Requirements Not Met", false);
				invite.setEnabled(reqsMet);
				if (!reqsMet) invite.setToolTipText(reqBlock);
				invite.addActionListener(e -> partyCommand("invite", member.contactId, lfgSnapshot.activity.id));
				buttons.add(invite);
				addSpaced(card, 5, buttons);
			}
			addAlignedFitted(card);
			gap(5);
		}
		addNotice(uiText("listing.remains.active"));
	}

	private JButton partyButton(String label, Runnable action)
	{
		JButton button = button(label, false);
		alignLeft(button);
		button.addActionListener(e -> action.run());
		return button;
	}

	private JPanel partyRow()
	{
		return leftPanel(new GridLayout(1, 0, 3, 0));
	}

	private void promptPartyCode()
	{
		String code = JOptionPane.showInputDialog(this, "Enter five-digit party code", "Join Party", PLAIN_MESSAGE);
		if (code != null && !code.trim().isEmpty())
			partyCommand("join", code.trim(), "");
	}

	private void showGuestPartySection()
	{
		EmpirePartyClient.Snapshot snap = partySnapshot;
		heading("Guest Party", 15);
		if (!partyStatus.isEmpty())
			addNotice(partyStatus);
		if (!guestPartyReady.getAsBoolean())
		{
			addNotice(uiText("log.old.school"));
			return;
		}
		if (snap == null || !snap.inParty())
		{
			addNotice(uiText("have.party.code"));
			JButton joinBtn = partyButton("Join Party by Code", this::promptPartyCode);
			JPanel btnRow = transparentPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
			btnRow.add(joinBtn);
			addAligned(btnRow, joinBtn.getPreferredSize().height + 6);
			return;
		}
		markPartyChatViewed();
		renderActivePartyBody(snap, true);
	}

	/** LFG listings and pending parties share skill icons while retaining their own spacing and tooltips. */
	private void addSkillGrid(JPanel card, Iterable<String> names, Map<String, Integer> skills, boolean listing)
	{
		if (!listing && skills.isEmpty())
			return;
		int spacing = listing ? 4 : 3;
		JPanel grid = leftPanel(new GridLayout(0, 3, spacing, spacing));
		for (String name : names)
		{
			Integer level = skills.get(name);
			if (listing && level == null) continue;
			try
			{
				Skill gameSkill = Skill.valueOf(name.toUpperCase(Locale.ROOT));
				JLabel stat = styledLabel(new JLabel(Integer.toString(level),
					new ImageIcon(lfgIcons.getSkillImage(gameSkill, true)), SwingConstants.LEFT),
					BOLD, listing ? 14f : 12f, TEXT);
				stat.setToolTipText(listing ? name + " " + level : name);
				grid.add(stat);
			}
			catch (IllegalArgumentException invalid)
			{
				if (listing) throw invalid;
			}
		}
		addSpaced(card, listing ? 5 : 4, grid);
	}

	private void addPendingPartyCard(Person person, boolean request)
	{
		JPanel card = verticalCard(paddedBorder(GOLD_EDGE, 6, 6));
		String activity = isNullOrEmpty(person.activity) ? "" :
			(request ? " (" + person.activity + ")" : " for " + person.activity);
		card.add(wrappedCardHeader(person.name + (request ? " requested to join" : " invited you") + activity));
		if (!request)
		{
			int members = max(1, person.memberCount);
			card.add(leftLabel("Party size: " + members + (members == 1 ? " player" : " players"), 11f, SILVER));
		}
		else if (person.combat > 0)
		{
			card.add(leftLabel("Combat Level: " + person.combat, BOLD, 11f, GOLD));
		}
		addSkillGrid(card, person.skills.keySet(), person.skills, false);
		addSpace(card, 5);
		JPanel row = partyRow();
		row.add(partyButton("Accept", () -> partyCommand(request ? "accept_request" : "accept", person.id, "")));
		row.add(partyButton("Decline", () -> partyCommand(request ? "decline_request" : "decline", person.id, "")));
		card.add(row);
		if (request && !isNullOrEmpty(person.requirementWarning))
		{
			addSpace(card, 5);
			JTextArea warning = readableText("Warning: Does not meet requirements (" + person.requirementWarning + ")");
			warning.setForeground(new Color(255, 110, 110));
			font(warning, BOLD, 11f);
			card.add(warning);
		}
		addAlignedFitted(card);
		gap(4);
	}

	private void showParty()
	{
		markPartyChatViewed();
		heading("Party", 16);
		EmpirePartyClient.Snapshot snap = partySnapshot;
		setStatus("Current party members", (snap == null ? 0 : snap.members.size()) + " party members");
		if (snap != null && snap.totalPendingCount() > 0)
		{
			JLabel invHeader = styledLabel(new JLabel("Pending Invitations", partyTab.getIcon(), SwingConstants.LEFT), BOLD, 14f, GOLD);
			invHeader.setIconTextGap(6);
			addAligned(invHeader);
			for (Person invite : snap.invites)
				addPendingPartyCard(invite, false);
			for (Person request : snap.joinRequests)
				addPendingPartyCard(request, true);
		}
		if (!partyStatus.isEmpty())
			addNotice(partyStatus);
		if (!lfgSessionReady.getAsBoolean() && (snap == null || !snap.inParty()))
		{
			addNotice("Log in with a synchronized Empire account.");
			return;
		}
		if (snap == null || !snap.inParty())
		{
			JPanel controls = partyRow();
			controls.add(partyButton("Create Party", () -> partyCommand("create", "", "")));
			controls.add(partyButton("Join by Code", this::promptPartyCode));
			addAligned(controls);
		}
		else
			renderActivePartyBody(snap, false);
	}

	private void renderActivePartyBody(EmpirePartyClient.Snapshot snap, boolean guestView)
	{
		JLabel code = styledLabel("Code: " + snap.code, BOLD, 14f, GOLD);
		addAligned(code);
		JPanel controls = partyRow();
		controls.add(partyButton("Copy Code", () -> {
			try
			{
				Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
					new StringSelection(snap.code), null);
				partyStatus = "Party code copied.";
				refresh();
			}
			catch (RuntimeException e)
			{
				failParty("Clipboard unavailable.");
			}
		}));
		controls.add(partyButton("Leave Party", () -> partyCommand("leave", "", "")));
		addAligned(controls);
		boolean leader = !guestView && snap.leader();
		if (!guestView)
		{
			gap(4);
			JPanel actRow = transparentPanel(new BorderLayout(4, 0));
			JLabel actLbl = styledLabel("Activity:", BOLD, 11f, SILVER);
			actRow.add(actLbl, WEST);
			JComboBox<String> actBox = new JComboBox<>(PARTY_ACTIVITY_LABELS);
			actBox.setSelectedIndex(LfgClient.ACTIVITIES.indexOf(activity(snap.activity)) + 1);
			actBox.setEnabled(leader);
			actBox.setToolTipText(leader ? uiText("select.lfg.activity") : "Only the party leader can change the activity");
			if (leader)
			{
				actBox.addActionListener(e -> {
					int idx = actBox.getSelectedIndex();
					if (idx >= 0 && idx < PARTY_ACTIVITY_LABELS.length)
					{
						String chosenId = idx == 0 ? "" : LfgClient.ACTIVITIES.get(idx - 1).id;
						if (!chosenId.equals(snap.activity))
							partyCommand("set_activity", chosenId, "");
					}
				});
			}
			actRow.add(actBox, CENTER);
			addAligned(actRow, 28);
		}
		gap(4);
		int shownOthers = 0;
		for (Person person : snap.members)
		{
			if (person.mine)
				continue;
			addAligned(buildPartyMemberCard(person, leader));
			gap(5);
			shownOthers++;
		}
		if (shownOthers == 0)
			addNotice(uiText("waiting.other.party") + snap.code + " or invite from LFG.");
		heading("Party Chat", 14);
		var chat = new JTextArea(String.join("\n", snap.chat), 6, 20);
		partyChatHistory = chat;
		chat.setEditable(false);
		chat.setFocusable(false);
		if (chat.getCaret() instanceof DefaultCaret)
		{
			((DefaultCaret) chat.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
		}
		chat.setLineWrap(true);
		chat.setWrapStyleWord(true);
		var chatScroll = new JScrollPane(chat);
		chatScroll.setPreferredSize(new Dimension(210, 115));
		addAligned(chatScroll, 115);
		invokeLater(() -> {
			javax.swing.JScrollBar bar = chatScroll.getVerticalScrollBar();
			if (bar != null) bar.setValue(bar.getMaximum());
		});
		JPanel send = transparentPanel(new BorderLayout(3, 0));
		send.add(partyChatInput, CENTER);
		send.add(partyButton("Send", this::sendPartyChat), EAST);
		addAligned(send);
	}

	private void sendPartyChat()
	{
		String msg = partyChatInput.getText().trim();
		if (!msg.isEmpty() && msg.length() <= 300)
			partyCommand("party_chat", "", msg);
	}

	private JLabel spriteBgLabel(int bgSpriteId, Dimension size)
	{
		JLabel label = new JLabel("", SwingConstants.CENTER)
		{
			@Override protected void paintComponent(Graphics g)
			{
				BufferedImage bg = cachedSprite((Integer)getClientProperty("partyBackgroundSprite"), this::repaint);
				if (bg != null)
					g.drawImage(bg, 0, 0, getWidth(), getHeight(), null);
				super.paintComponent(g);
			}
		};
		label.setPreferredSize(size);
		label.setOpaque(false);
		setPartyBackgroundSprite(label, bgSpriteId);
		return label;
	}

	private void setPartyBackgroundSprite(JLabel label, int sprite)
	{
		if (Objects.equals(label.getClientProperty("partyBackgroundSprite"), sprite))
			return;
		label.putClientProperty("partyBackgroundSprite", sprite);
		cachedSprite(sprite, label::repaint);
		label.repaint();
	}

	/** Ignore a delayed sprite callback if the member has changed that slot again. */
	private void setPartySprite(JLabel label, int sprite, int size)
	{
		String key = sprite + ":" + size;
		if (key.equals(label.getClientProperty("partySprite")))
			return;
		label.putClientProperty("partySprite", key);
		label.setIcon(null);
		if (sprite >= 0)
			applySprite(sprite, size, icon -> {
				if (key.equals(label.getClientProperty("partySprite")))
					label.setIcon(icon);
			});
	}

	private JPanel buildPartyMemberCard(Person person, boolean viewerIsLeader)
	{
		boolean collapsed = collapsedPartyMembers.contains(person.id);
		boolean hasState = person.state.size() > 0;
		int activeTab = partyMemberTabs.getOrDefault(person.id, 0);
		JPanel card = named(verticalCard(createLineBorder(GOLD_EDGE, 1)), "holyEmpirePartyMember:" + person.id);
		List<Consumer<JsonObject>> updates = new ArrayList<>();

		// Hub Party Panel Banner (Chapter Icon | Name (level-XX) + World | Chevron + Spellbook Icon)
		JPanel banner = verticalPanel();
		banner.setBackground(STEEL);
		banner.setBorder(createEmptyBorder(6, 6, 6, 6));
		alignLeft(banner);
		banner.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		banner.addMouseListener(new MouseAdapter()
		{
			@Override public void mouseClicked(MouseEvent e)
			{
				if (!collapsedPartyMembers.remove(person.id))
					collapsedPartyMembers.add(person.id);
				refresh();
			}
		});

		JPanel headerRow = leftPanel(new BorderLayout(6, 0));

		String chapSlug = person.chapter.toLowerCase(Locale.ROOT).replace(' ', '-');
		Icon memberIcon = "guest".equals(chapSlug) ? guestPartyIcon() : chapterIcon(chapSlug);
		var iconBox = new JLabel(memberIcon, SwingConstants.CENTER);
		iconBox.setPreferredSize(new Dimension(34, 34));
		iconBox.setOpaque(false);
		iconBox.setBorder(null);
		iconBox.setToolTipText(person.chapter);
		headerRow.add(iconBox, WEST);

		JPanel identity = transparentVerticalPanel();
		JLabel identityName = leftLabel("", BOLD, 12f, TEXT);
		JLabel world = leftLabel("", 11f, "Guest".equals(person.chapter) ? new Color(180, 195, 220) : SILVER);
		identity.add(identityName);
		identity.add(world);
		updates.add(state -> {
			int combat = JsonFields.intIfAbsent(state, "combat", 0);
			identityName.setText(person.name + (combat > 0 ? " (level-" + combat + ")" : "") + (person.leader ? " ★" : ""));
			String worldText = state.has("world") ? "World " + state.get("world").getAsInt() : "World —";
			world.setText(worldText + " · " + person.chapter);
		});
		headerRow.add(identity, CENTER);

		JPanel rightCol = transparentVerticalPanel();
		JLabel chevron = styledLabel(new JLabel(collapsed ? "▾" : "▴", SwingConstants.RIGHT), BOLD, 13f, SILVER);
		chevron.setAlignmentX(Component.RIGHT_ALIGNMENT);
		rightCol.add(chevron);
		if (hasState)
		{
			var sbIcon = new JLabel("", SwingConstants.RIGHT);
			sbIcon.setPreferredSize(new Dimension(18, 18));
			sbIcon.setAlignmentX(Component.RIGHT_ALIGNMENT);
			updates.add(state -> {
				int sb = JsonFields.intIfAbsent(state, "spellbook", 0);
				if (sb < 0 || sb >= SPELLBOOK_NAMES.length)
					sb = 0;
				sbIcon.setToolTipText(SwingTextSafety.boxedTooltip(SPELLBOOK_NAMES[sb]));
				setPartySprite(sbIcon, SPELLBOOK_SPRITES[sb], 18);
			});
			rightCol.add(sbIcon);
		}
		headerRow.add(rightCol, EAST);
		banner.add(headerRow);

		// Single horizontal 4-stat bar: Hitpoints | Prayer | Special Attack | Run Energy
		if (hasState)
		{
			JPanel statRow = leftPanel(new GridLayout(1, 4, 2, 0));
			statRow.setBorder(createEmptyBorder(5, 0, 0, 0));
			JLabel hp = partyOrbValueStat("—", SpriteID.MINIMAP_ORB_HITPOINTS_ICON, "Hitpoints", TEXT);
			JLabel prayer = partyOrbValueStat("—", SpriteID.MINIMAP_ORB_PRAYER_ICON, "Prayer", TEXT);
			JLabel spec = partyOrbValueStat("—", SpriteID.MINIMAP_ORB_SPECIAL_ICON, "Special Attack", TEXT);
			JLabel run = partyOrbValueStat("—", SpriteID.MINIMAP_ORB_RUN_ICON, "Run Energy", TEXT);
			for (JLabel stat : Arrays.asList(hp, prayer, spec, run))
				statRow.add(stat);
			updates.add(state -> {
				JsonObject sk = JsonFields.objectIfAbsent(state, "skills");
				updatePartyOrbCurrentStat(hp, sk, Skill.HITPOINTS);
				updatePartyOrbCurrentStat(prayer, sk, Skill.PRAYER);
				updatePartyOrbValueStat(spec, state, "spec");
				updatePartyOrbValueStat(run, state, "run");
			});
			banner.add(statRow);
		}
		card.add(banner);

		if (!collapsed)
		{
			// Hub Party Panel 4-icon tab bar with gold bottom underline on active tab
			var tabBar = new JPanel(new GridLayout(1, 4, 4, 0));
			tabBar.setBackground(PANEL);
			tabBar.setBorder(createEmptyBorder(4, 6, 4, 6));
			alignLeft(tabBar);
			for (int i = 0; i < PARTY_MEMBER_TAB_NAMES.length; i++)
			{
				final int idx = i;
				var tab = new JButton();
				tab.setToolTipText(PARTY_MEMBER_TAB_NAMES[i]);
				tab.setFocusPainted(false);
				tab.setOpaque(true);
				tab.setPreferredSize(new Dimension(44, 30));
				tab.setBackground(STEEL);
				tab.setBorder(createMatteBorder(0, 0, 2, 0, idx == activeTab ? GOLD : PANEL));
				tab.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
				applySprite(PARTY_MEMBER_TAB_SPRITES[i], 0, tab::setIcon);
				tab.addActionListener(e -> {
					partyMemberTabs.put(person.id, idx);
					refresh();
				});
				tabBar.add(tab);
			}
			card.add(tabBar);

			JPanel body = named(buildPartyTabContent(person, activeTab, updates), "holyEmpirePartyTabBody:" + person.id);
			alignLeft(body);
			card.add(body);

			if (!person.mine && viewerIsLeader)
			{
				JPanel footer = transparentPanel(new BorderLayout());
				footer.setBorder(createEmptyBorder(2, 6, 6, 6));
				alignLeft(footer);
				footer.add(partyButton("Remove", () -> {
					if (JOptionPane.showConfirmDialog(this, "Remove " + person.name + " from the party?", "Remove member", YES_NO_OPTION) == YES_OPTION)
						partyCommand("kick", person.id, "");
				}), CENTER);
				card.add(footer);
			}
		}
		Consumer<JsonObject> update = state -> updates.forEach(task -> task.accept(state));
		update.accept(person.state);
		partyMemberUpdates.put(person.id, update);
		fitWidth(card);
		return card;
	}

	private void updatePartyOrbCurrentStat(JLabel label, JsonObject sk, Skill skill)
	{
		String text = "—";
		Color color = TEXT;
		if (sk.has(skill.name()))
		{
			try
			{
				JsonArray pair = sk.getAsJsonArray(skill.name());
				int real = pair.get(0).getAsInt();
				int boost = pair.get(1).getAsInt();
				text = Integer.toString(boost);
				color = skillLevelColor(boost, real, TEXT);
			}
			catch (RuntimeException ignored)
			{
			}
		}
		label.setText(text);
		label.setForeground(color);
	}

	private static void updatePartyOrbValueStat(JLabel label, JsonObject state, String key)
	{
		int value = JsonFields.intIfAbsent(state, key, -1);
		label.setText(value >= 0 ? Integer.toString(value) : "—");
	}

	private JLabel partyOrbValueStat(String text, int spriteId, String tooltip, Color color)
	{
		var label = new JLabel(text, SwingConstants.LEFT);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(color);
		label.setToolTipText(tooltip);
		applySprite(spriteId, 16, label::setIcon);
		return label;
	}

	private void applyItemTooltip(JLabel label, int id, String key)
	{
		String cached = itemNameCache.get(id);
		if (cached != null)
		{
			label.setToolTipText(SwingTextSafety.boxedTooltip(cached));
			return;
		}
		if (partyClientThread != null && partyItems != null)
		{
			partyClientThread.invoke(() -> {
				try
				{
					String name = partyItems.getItemComposition(id).getName();
					if (name != null)
					{
						itemNameCache.put(id, name);
						invokeLater(() -> {
							if (key.equals(label.getClientProperty("partyItem")))
								label.setToolTipText(SwingTextSafety.boxedTooltip(name));
						});
					}
				}
				catch (RuntimeException ignored)
				{
				}
			});
		}
	}

	/** Update just the changed cell; never detach its fixed-size slot or grid. */
	private void updatePartyItem(JLabel target, JsonArray slots, int slot, String slotName, int placeholder)
	{
		int id = -1, qty = 0;
		if (slot >= 0 && slot < slots.size())
		{
			JsonArray pair = slots.get(slot).getAsJsonArray();
			id = pair.get(0).getAsInt();
			qty = pair.get(1).getAsInt();
		}
		String key = id + ":" + qty;
		if (key.equals(target.getClientProperty("partyItem")))
			return;
		target.putClientProperty("partyItem", key);
		target.putClientProperty("partySprite", null);
		target.setToolTipText(slotName == null ? null : SwingTextSafety.boxedTooltip(slotName));
		if (id < 0 || partyItems == null)
		{
			setPartySprite(target, placeholder, 0);
			return;
		}
		net.runelite.client.util.AsyncBufferedImage image = partyItems.getImage(id, qty, qty > 1);
		if (image == null)
		{
			setPartySprite(target, placeholder, 0);
			return;
		}
		target.setIcon(new ImageIcon(image));
		image.onLoaded(() -> invokeLater(() -> {
			if (key.equals(target.getClientProperty("partyItem")))
				target.repaint();
		}));
		applyItemTooltip(target, id, key);
	}

	private static final List<Map.Entry<String, Integer>> PARTY_EQUIPMENT_LAYOUT = Arrays.asList(
		null, Map.entry("HEAD", SpriteID.EQUIPMENT_SLOT_HEAD), null,
		Map.entry("CAPE", SpriteID.EQUIPMENT_SLOT_CAPE), Map.entry("AMULET", SpriteID.EQUIPMENT_SLOT_NECK), Map.entry("AMMO", SpriteID.EQUIPMENT_SLOT_AMMUNITION),
		Map.entry("WEAPON", SpriteID.EQUIPMENT_SLOT_WEAPON), Map.entry("BODY", SpriteID.EQUIPMENT_SLOT_TORSO), Map.entry("SHIELD", SpriteID.EQUIPMENT_SLOT_SHIELD),
		null, Map.entry("LEGS", SpriteID.EQUIPMENT_SLOT_LEGS), null,
		Map.entry("GLOVES", SpriteID.EQUIPMENT_SLOT_HANDS), Map.entry("BOOTS", SpriteID.EQUIPMENT_SLOT_FEET), Map.entry("RING", SpriteID.EQUIPMENT_SLOT_RING));

	private static final Color BOOSTED = new Color(110, 210, 120), DRAINED = new Color(230, 100, 100);

	private static Color skillLevelColor(int boost, int real, Color unchanged)
	{
		return boost > real ? BOOSTED : boost < real ? DRAINED : unchanged;
	}

	private JPanel osrsSkillTile(Skill skill, int boost, int real)
	{
		final BufferedImage skillImg = lfgIcons.getSkillImage(skill, false);
		JPanel tile = new JPanel()
		{
			@Override protected void paintComponent(Graphics g)
			{
				super.paintComponent(g);
				int boost = (Integer)getClientProperty("partySkillBoost");
				int real = (Integer)getClientProperty("partySkillReal");
				Color cTop = skillLevelColor(boost, real, OSRS_YELLOW);
				String topStr = Integer.toString(boost), botStr = Integer.toString(real);
				Graphics2D g2 = (Graphics2D) g.create();
				int w = getWidth(), h = getHeight();
				int half = w / 2;
				BufferedImage leftBg = cachedSprite(SpriteID.STATS_TILE_HALF_LEFT, this::repaint);
				BufferedImage rightBg = cachedSprite(SpriteID.STATS_TILE_HALF_RIGHT_WITH_SLASH, this::repaint);
				if (leftBg != null && rightBg != null)
				{
					g2.drawImage(leftBg, 0, 0, half, h, null);
					g2.drawImage(rightBg, half, 0, w - half, h, null);
				}
				else
				{
					g2.setColor(new Color(72, 65, 56));
					g2.fillRect(0, 0, w, h);
					g2.setColor(new Color(45, 40, 34));
					g2.drawRect(0, 0, w - 1, h - 1);
				}
				if (skillImg != null)
				{
					int maxDim = min(25, h - 6);
					double scale = min(1.0, min((double) maxDim / skillImg.getWidth(), (double) maxDim / skillImg.getHeight()));
					int iw = max(1, (int) round(skillImg.getWidth() * scale));
					int ih = max(1, (int) round(skillImg.getHeight() * scale));
					g2.drawImage(skillImg, max(3, (half - iw) / 2 + 1), (h - ih) / 2, iw, ih, null);
				}
				g2.setFont(FontManager.getRunescapeSmallFont());
				int tx = half + 1;
				int ty = 15;
				int bx = w - g2.getFontMetrics().stringWidth(botStr) - 4;
				int by = h - 5;
				g2.setColor(Color.BLACK);
				g2.drawString(topStr, tx + 1, ty + 1);
				g2.drawString(botStr, bx + 1, by + 1);
				g2.setColor(cTop);
				g2.drawString(topStr, tx, ty);
				g2.setColor(OSRS_YELLOW);
				g2.drawString(botStr, bx, by);
				g2.dispose();
			}
		};
		tile.setOpaque(false);
		tile.setPreferredSize(new Dimension(66, 34));
		updateSkillTile(tile, skill, boost, real);
		return tile;
	}

	private static void updateSkillTile(JPanel tile, Skill skill, int boost, int real)
	{
		if (Objects.equals(tile.getClientProperty("partySkillBoost"), boost) &&
			Objects.equals(tile.getClientProperty("partySkillReal"), real))
			return;
		tile.putClientProperty("partySkillBoost", boost);
		tile.putClientProperty("partySkillReal", real);
		tile.setToolTipText(SwingTextSafety.boxedTooltip(skill.name() + " " + boost + "/" + real));
		tile.repaint();
	}

	private static void stylePartyEquipmentPanel(JPanel panel, int top, int left, int bottom, int right)
	{
		panel.setOpaque(true);
		panel.setBackground(OSRS_BAG_BG);
		panel.setBorder(paddedBorder(SILVER_EDGE, top, left, bottom, right));
	}

	private JPanel buildPartyTabContent(Person person, int tabIndex)
	{
		return buildPartyTabContent(person, tabIndex, new ArrayList<>());
	}

	private JPanel buildPartyTabContent(Person person, int tabIndex, List<Consumer<JsonObject>> memberUpdates)
	{
		List<Consumer<JsonObject>> updates = new ArrayList<>();
		JPanel wrapper = transparentPanel(new BorderLayout());
		wrapper.setBorder(createEmptyBorder(2, 6, 6, 6));
		if (person.state.size() == 0)
		{
			wrapper.add(readableText("Waiting for player status..."), CENTER);
			return wrapper;
		}

		if (tabIndex == 0)
		{
			// Combined Inventory panel matching Hub Party Panel
			var grid = new JPanel(new GridLayout(7, 4, 0, 0));
			stylePartyEquipmentPanel(grid, 4, 4, 4, 4);
			for (int i = 0; i < 28; i++)
			{
				final int slot = i;
				var item = new JLabel("", SwingConstants.CENTER);
				item.setPreferredSize(new Dimension(42, 36));
				grid.add(item);
				updates.add(state -> updatePartyItem(item,
					JsonFields.arrayIfAbsent(state, "inventory"), slot, null, -1));
			}
			wrapper.add(grid, CENTER);
		}
		else if (tabIndex == 1)
		{
			// Equipment: Hub Party Panel 3x5 paper-doll on OSRS_BAG_BG with dark metallic connecting bars
			JPanel grid = new JPanel(new GridLayout(5, 3, 12, 8))
			{
				@Override protected void paintComponent(Graphics g)
				{
					super.paintComponent(g);
					Graphics2D g2 = (Graphics2D) g.create();
					int padX = 18, padY = 10;
					int iw = getWidth() - padX * 2;
					int ih = getHeight() - padY * 2;
					if (iw > 0 && ih > 0)
					{
						int col0 = padX + iw / 6;
						int col1 = padX + iw / 2;
						int col2 = padX + (iw * 5) / 6;
						int r0 = padY + ih / 10;
						int r1 = padY + (ih * 3) / 10;
						int r2 = padY + ih / 2;
						int r4 = padY + (ih * 9) / 10;
						// Draw the dark outlines first, then the narrower metallic centers.
						for (int halfWidth = 4; halfWidth >= 2; halfWidth -= 2)
						{
							g2.setColor(halfWidth == 4 ? new Color(28, 25, 22) : new Color(58, 53, 47));
							int width = halfWidth * 2;
							g2.fillRect(col1 - halfWidth, r0, width, r4 - r0);
							g2.fillRect(col0, r1 - halfWidth, col2 - col0, width);
							g2.fillRect(col0, r2 - halfWidth, col2 - col0, width);
							g2.fillRect(col0 - halfWidth, r2, width, r4 - r2);
							g2.fillRect(col2 - halfWidth, r2, width, r4 - r2);
						}
					}
					g2.dispose();
				}
			};
			stylePartyEquipmentPanel(grid, 10, 18, 10, 18);
			for (var cell : PARTY_EQUIPMENT_LAYOUT)
			{
				if (cell == null)
					grid.add(new JLabel());
				else
				{
					String slot = cell.getKey();
					String name = slot.charAt(0) + slot.substring(1).toLowerCase(Locale.ROOT);
					JLabel item = spriteBgLabel(SpriteID.EQUIPMENT_SLOT_TILE, new Dimension(40, 40));
					grid.add(item);
					int index = EquipmentInventorySlot.valueOf(slot).getSlotIdx();
					updates.add(state -> updatePartyItem(item,
						JsonFields.arrayIfAbsent(state, "equipment"), index, name, cell.getValue()));
				}
			}
			wrapper.add(grid, CENTER);
		}
		else
		{
			boolean prayers = tabIndex == 2;
			// Both views use the same bag-styled container and footer.
			var box = new JPanel(new BorderLayout(0, 4));
			int vpad = prayers ? 6 : 4;
			stylePartyEquipmentPanel(box, vpad, 4, vpad, 4);
			JPanel grid = transparentPanel(new GridLayout(0, prayers ? 5 : 3, 2, 2));
			JLabel footer;
			if (prayers)
			{
				List<JLabel> cells = new ArrayList<>();
				for (PartyPrayer prayer : PartyPrayer.values())
				{
					JLabel cell = spriteBgLabel(-1, new Dimension(34, 34));
					cells.add(cell);
					grid.add(cell);
				}
				footer = new JLabel("", SwingConstants.CENTER);
				footer.setToolTipText("Prayer");
				applySprite(SpriteID.MINIMAP_ORB_PRAYER_ICON, 16, footer::setIcon);
				updates.add(state -> updatePartyPrayers(state, cells, footer));
			}
			else
			{
				JsonObject sk = JsonFields.objectIfAbsent(person.state, "skills");
				Map<Skill, JPanel> tiles = new LinkedHashMap<>();
				for (Skill skill : PARTY_SKILL_ORDER)
				{
					if (!sk.has(skill.name())) continue;
					try
					{
						JsonArray pair = sk.getAsJsonArray(skill.name());
						int real = pair.get(0).getAsInt();
						int boost = pair.get(1).getAsInt();
						JPanel tile = osrsSkillTile(skill, boost, real);
						tiles.put(skill, tile);
						grid.add(tile);
					}
					catch (RuntimeException ignored)
					{
					}
				}
				footer = new JLabel("", SwingConstants.CENTER);
				updates.add(state -> {
					JsonObject skills = JsonFields.objectIfAbsent(state, "skills");
					int total = 0;
					for (var entry : tiles.entrySet())
					{
						try
						{
							JsonArray pair = skills.getAsJsonArray(entry.getKey().name());
							int real = pair.get(0).getAsInt(), boost = pair.get(1).getAsInt();
							total += real;
							updateSkillTile(entry.getValue(), entry.getKey(), boost, real);
						}
						catch (RuntimeException ignored)
						{
						}
					}
					footer.setText("Total level: " + total);
				});
				footer.setOpaque(true);
				footer.setBackground(Color.BLACK);
				footer.setBorder(paddedBorder(new Color(85, 80, 72), 4, 4));
			}
			footer.setFont(FontManager.getRunescapeSmallFont());
			footer.setForeground(OSRS_YELLOW);
			box.add(grid, CENTER);
			box.add(footer, SOUTH);
			wrapper.add(box, CENTER);
		}
		Consumer<JsonObject> update = state -> updates.forEach(task -> task.accept(state));
		update.accept(person.state);
		memberUpdates.add(update);
		return wrapper;
	}

	private void updatePartyPrayers(JsonObject state, List<JLabel> cells, JLabel footer)
	{
		Set<String> active = JsonFields.stringSetIfAbsent(state, "prayers");
		Set<String> unlocked = JsonFields.stringSetIfAbsent(state, "unlocked_prayers");
		boolean hasUnlockedList = state.has("unlocked_prayers");
		int prayerReal = 1, prayerBoost = 1;
		try
		{
			JsonArray pair = JsonFields.objectIfAbsent(state, "skills").getAsJsonArray("PRAYER");
			if (pair != null)
			{
				prayerReal = pair.get(0).getAsInt();
				prayerBoost = pair.get(1).getAsInt();
			}
		}
		catch (RuntimeException ignored)
		{
		}
		int i = 0;
		for (PartyPrayer prayer : PartyPrayer.values())
		{
			JLabel cell = cells.get(i++);
			String prayerName = prayer.name();
			boolean on = active.contains(prayerName);
			boolean usable = on || (hasUnlockedList ? unlocked.contains(prayerName) : prayerReal >= prayer.level);
			String labelText = prayerName.replace('_', ' ');
			setPartyBackgroundSprite(cell, on ? SpriteID.ACTIVATED_PRAYER_BACKGROUND : -1);
			cell.setToolTipText(SwingTextSafety.boxedTooltip(labelText + (on ? " (Active)" : usable ? "" : " (Locked)")));
			int sprite = prayer.sprite(usable);
			setPartySprite(cell, sprite, 0);
			cell.setText(sprite >= 0 ? "" : labelText.substring(0, min(4, labelText.length())));
			if (sprite < 0)
				font(cell, 9f);
		}
		footer.setText(prayerBoost + "/" + prayerReal);
	}

	private <T> void showSearchPreview(String title, List<T> matches, String emptyMessage, Consumer<T> addRow)
	{
		heading(title, 12);
		if (matches.isEmpty())
			addAligned(new JLabel(emptyMessage));
		for (int i = 0; i < min(matches.size(), SEARCH_PREVIEW_LIMIT); i++)
			addRow.accept(matches.get(i));
		if (matches.size() > SEARCH_PREVIEW_LIMIT)
			addAligned(new JLabel("Showing " + SEARCH_PREVIEW_LIMIT + "; refine search for more."));
	}

	private void addChapterCard(Chapter info, boolean restricted, JPanel lines, String count, String tooltip)
	{
		String prefix = restricted ? "holyEmpireBanChapter" : "holyEmpireChapter";
		String chapter = info.name;
		JButton button = namedButton("", restricted, prefix + ":" + chapter);
		button.setLayout(new BorderLayout(7, 0));
		button.setFocusPainted(false);
		button.setPreferredSize(new Dimension(210, 58));
		fullWidth(button, 58);
		button.setBorder(paddedBorder(GOLD_EDGE, 6, 7));
		JLabel icon = new JLabel(chapterIcon(info.iconKey, info.iconSha256));
		if (!restricted)
			icon.setName("holyEmpireChapterIcon:" + chapter);
		button.add(icon, WEST);
		button.add(lines, CENTER);
		JLabel total = named(new JLabel(count), prefix + "Count:" + chapter);
		total.setForeground(GOLD);
		button.add(total, EAST);
		if (tooltip != null)
			button.setToolTipText(tooltip);
		button.addActionListener(e -> {
			if (restricted)
				selectedBanChapter = chapter;
			else
				selectedChapter = chapter;
			(restricted ? banChapterSearch : chapterSearch).setText("");
			refresh();
		});
		addAligned(button);
		addSpace(content, 5);
	}

	private void showHome()
	{
		String target = globalSearch.getText().trim();
		String query = normalize(target);
		List<String> warningMatches = officerSettingsEligible && banCacheFresh()
			? RecruitmentGuard.matchingChapters(banDirectory, target) : emptyList();
		if (warningMatches.isEmpty() && !members.containsKey(query))
			warningMatches = banRegistry.matches(target);
		String warningText = !warningMatches.isEmpty()
			? RecruitmentGuard.warningText(target, warningMatches, true)
			: PublicBanWarnings.matches(target, publicBanHashes, members) ? PublicBanWarnings.publicWarningText(target) : null;
		if (warningText != null)
		{
			JTextArea warning = named(readOnlyWrappedArea(warningText), "holyEmpireRecruitWarning");
			warning.setForeground(new Color(240, 100, 100));
			warning.setBorder(createEmptyBorder(5, 6, 5, 6));
			addAligned(warning, 105);
		}
		if (!query.isEmpty() && !members.isEmpty())
		{
			List<String> matches = RosterIndex.searchIndexed(members, rosterAltLinks, query);
			showSearchPreview("Global results · " + matches.size(), matches, "No matching members or chapters.", this::addGlobalResult);
		}
		heading("Chapters of the Holy Empire", 13);
		for (Chapter info : ChapterCatalog.ORDERED)
		{
			final String clan = info.name;
			List<ChapterMember> roster =
				chapters.getOrDefault(clan, emptyList());
			JPanel lines = transparentVerticalPanel();
			JLabel title = namedLabel(clan, "holyEmpireChapterTitle:" + clan);
			title.setFont(
				title.getFont().deriveFont(BOLD, EmpireTheme.CHAPTER_NAME_FONT_SIZE_PT));
			alignLeft(title);
			JLabel subtitle = leftLabel(namedLabel(info.subtitle(), "holyEmpireChapterDescription:" + clan), 14f, MUTED);
			lines.add(title);
			addSpaced(lines, 3, subtitle);
			addChapterCard(info, false, lines, info.hasWomRoster() ? Integer.toString(roster.size()) : "—",
				info.hasWomRoster() ? clan + " · " + roster.size() + " members"
					: "No Wise Old Man group configured for " + clan);
		}
		String total = String.format(Locale.ROOT, "%,d", members.size());
		String totals = total + " players · " + ChapterCatalog.ORDERED.size() + " chapters";
		String details = chapters.size() + " WOM rosters" + (cachedStale ? " · WOM cached" : "");
		setHtmlStatus(totals + " · " + details, "<html>" + totals + "<br>" + details + "</html>");
	}

	private static JLabel altSubtitleLabel(String label, String componentName)
	{
		return leftLabel(namedLabel(label, componentName), 10f, MUTED);
	}

	private void addRankRow(ChapterMember member)
	{
		JPanel row = named(new JPanel(new BorderLayout(5, 1)), "holyEmpireRosterRow:" + member.name);
		styleRow(row, isEmperor(member.name), false);
		JLabel name = plainLabel(member.name);
		font(name, BOLD);
		name.setForeground(isEmperor(member.name) ? RankDisplay.GOLD
																		: TEXT);
		JLabel rank = namedLabel(RankDisplay.title(member), "holyEmpireRank:" + member.name);
		rank.setIcon(RankDisplay.icon(member));
		rank.setIconTextGap(4);
		rank.setForeground(RankDisplay.titleColor(member));
		// Keep the existing name and rank components directly on the row:
		// accessibility and plugin UI consumers depend on that structure.
		row.add(name, WEST);
		row.add(rank, EAST);
		if (member.alt)
		{
			JLabel alt = altSubtitleLabel(member.altSubtitle(),
				"holyEmpireRosterAltOf:" + member.name);
			alt.setBorder(createEmptyBorder(0, 2, 1, 0));
			row.add(alt, SOUTH);
		}
		addAligned(row, member.alt ? 48 : 31);
	}

	private Chapter setChapterHeading(JLabel label, String chapter)
	{
		Chapter info = ChapterCatalog.get(chapter);
		label.setText(chapter);
		label.setIcon(info == null ? null : chapterIcon(info.iconKey, info.iconSha256));
		return info;
	}

	private void showChapter()
	{
		String clan = selectedChapter;
		Chapter info = setChapterHeading(chapterTitle, clan);
		chapterTitle.setIconTextGap(7);
		if (info != null && !info.hasWomRoster())
		{
			heading("Roster unavailable", 12);
			addAligned(new JLabel("Wise Old Man group not configured."));
			setHtmlStatus(clan + " · awaiting WOM group ID",
						  "<html>" + escapeHtml(clan) +
							  "<br>Awaiting WOM group ID</html>");
			return;
		}
		List<ChapterMember> all =
			chapters.getOrDefault(clan, emptyList());
		List<ChapterMember> filtered =
			RosterIndex.searchChapterIndexed(all, chapterSearch.getText(), members, rosterAltLinks);
		// Stable ordering moves the Emperor first without sorting unrelated search results.
		filtered.sort(Comparator.comparingInt(m -> isEmperor(m.name) ? 0 : 1));
		heading("Roster · " + filtered.size() + " / " + all.size(), 12);
		if (filtered.isEmpty())
			addAligned(new JLabel("No matching members."));
		for (ChapterMember member : filtered)
			addRankRow(member);
		String order = "WOM rank order" + (cachedStale ? " · cached" : "");
		setHtmlStatus(clan + " · " + order, "<html>" + escapeHtml(clan) + "<br>" + order + "</html>");
	}

	private List<Entry> filteredBans(String chapter, String query)
	{
		if (banDirectory == null)
			return emptyList();
		String needle = normalize(query);
		List<Entry> selected = new ArrayList<>();
		for (Entry entry : sortedBanEntries)
		{
			if ((chapter == null || chapter.equals(entry.chapter)) &&
				(needle.isEmpty() || normalize(entry.name).contains(needle)))
			{
				selected.add(entry);
			}
		}
		// Cached entries are sorted once, not on every search keystroke.
		return selected;
	}

	private void addBanEntry(Entry entry, boolean showChapter)
	{
		JPanel row = named(new JPanel(new BorderLayout(4, 1)), "holyEmpireBanEntry");
		styleRow(row, false, true);
		JLabel name = styledLabel(entry.name, BOLD, 12f, TEXT);
		name.setName("holyEmpireBanName:" + entry.name);
		row.add(name, WEST);
		JLabel details = styledLabel(
			(showChapter ? entry.chapter + " · " : "") +
			(entry.identityStatus.equals("tracked") ? "WOM tracked" : "Name not yet tracked"), 10f, MUTED);
		JPanel metadata = transparentVerticalPanel();
		metadata.add(details);
		if (!entry.category.isEmpty())
		{
			String summary = entry.reason.replace('\n', ' ').replace('\t',' ').trim();
			if (summary.length() > 95)
				summary = summary.substring(0, 95) + "…";
			JLabel explanation = namedLabel(
				"Reason: " + entry.category +
				(entry.reason.isEmpty() ? "" : " — " + summary), "holyEmpireBanReason:" + entry.name);
			explanation.setForeground(GOLD);
			font(explanation, 11f);
			explanation.setToolTipText("Category: " + entry.category +
				"\nReason: " + (entry.reason.isEmpty() ? "Not specified" : entry.reason) +
				(entry.discordPosted ? "\nPosted by Servo-Skull in #ban-list" :
				 "\nPrivate staff record"));
			metadata.add(explanation);
		}
		row.add(metadata, SOUTH);
		// Only the matching chapter's currently authorized officer may clear.
		// The entry stays banned; this only removes private annotation fields.
		if (verified && officerSettingsEligible &&
			banDirectory != null && banReasonClearAction != null &&
			!entry.category.isEmpty() && banReasonClearAuthorized.test(entry))
		{
			BanDirectoryClient.Chapter chapter =
				banDirectory.chapters.get(entry.chapter);
			if (chapter != null)
			{
				JButton clear = namedButton("Clear", false, "holyEmpireClearBanReason:" + entry.chapter + ":" + entry.name);
				font(clear, 10f);
				clear.setToolTipText(uiText("clear.saved.category"));
				clear.addActionListener(e -> banReasonClearAction.accept(entry, chapter.revision));
				row.add(clear, EAST);
			}
		}
		addAligned(row, entry.category.isEmpty() ? 46 : 70);
	}

	/** Collapsed cards retain the regular date unless the event is actually live. */
	static String collapsedEventTime(Instant start, Instant end,
		Instant now)
	{
		return EventTimeDisplay.label(start, end, now, ZoneId.systemDefault(), false);
	}

	static Color eventTimeColor(String state)
	{
		return "HAPPENING NOW".equals(state) ? RSVP_GOING_EDGE :
			MUTED;
	}

	/** Mix only public Empire events with the privately authenticated native chapter. */
	private List<Event> visibleEvents()
	{
		List<Event> entries = new ArrayList<>();
		if (eventFeed != null)
		{
			// Discord's official scheduled-event list is always Empire-wide.
			for (Event event : eventFeed.events)
			{
				if ("empire".equals(event.scope))
					entries.add(event);
			}
		}
		if (eventMemberConnected)
		{
			for (Event event : chapterEventFeed)
			{
				if ("chapter".equals(event.scope) &&
					("*".equals(activeEventChapter) || activeEventChapter.equals(event.chapter)))
				{
					entries.add(event);
				}
			}
		}
		supplementRememberedEvents(entries);
		return entries;
	}

	private void showEvents()
	{
		activeEventClocks.clear();
		centeredHeading(showingEventHistory ? "Event History" : "Events", 17,
						"holyEmpireEventsHeading");
		JButton historyButton = namedButton(
			showingEventHistory ? "Back to Upcoming Events" : "Event History", false, showingEventHistory ? "holyEmpireEventsHistoryBack"
												  : "holyEmpireEventsHistoryOpen");
		historyButton.setRequestFocusEnabled(false);
		fullWidth(historyButton, 34);
		historyButton.addActionListener(e -> {
			showingEventHistory = !showingEventHistory;
			if (showingEventHistory)
			{
				// The report index is authoritative, not the existence of a past
				// Discord event. Clear old results while requesting fresh ones.
				eventAttendanceNumbers = emptyMap();
				if (attendanceHistoryLoader != null)
					attendanceHistoryLoader.run();
			}
			refresh();
		});
		addAligned(historyButton);
		addSpace(content, 6);
		if (showingEventHistory)
		{
			showEventHistory();
			return;
		}
		JButton refreshButton = namedButton("Refresh Events", false, "holyEmpireEventsRefresh");
		// Clicking must not steal keyboard focus and scroll the viewport to a
		// replacement component when the Events panel is rebuilt.
		refreshButton.setRequestFocusEnabled(false);
		fullWidth(refreshButton, 32);
		refreshButton.addActionListener(e -> {
			requestEvents(true);
			requestChapterEvents();
		});
		addAligned(refreshButton);
		addSpace(content, 6);
		// Manual attendance belongs exclusively to Admin Controls, not
		// the public Events tab, whether tracking or already finished.
		if (attendanceReport != null && !"manual".equals(attendanceReport.scope) &&
			(viewingAttendance() || viewingEventAttendance()))
		{
			heading("Attendance", 14);
			showAttendanceReport();
			addSpace(content, 10);
		}

		if (eventsLoading)
		{
			addAligned(namedLabel("Loading Empire events...", "holyEmpireEventsLoading"));
		}
		else if (eventsError != null)
		{
			addAligned(namedLabel("Empire events unavailable. Use Refresh to retry.", "holyEmpireEventsError"));
		}
		else if (eventFeed == null)
		{
			addAligned(plainLabel("Empire calendar not loaded."));
		}

		if (activeEventChapter.isEmpty())
		{
			addAligned(plainLabel(
				"Join your recognized chapter to view private chapter events."));
		}
		else
		{
			if (chapterEventsLoading)
			{
				addAligned(namedLabel("Loading your chapter events...", "holyEmpireChapterEventsLoading"));
			}
			if (chapterEventsError != null)
			{
				JTextArea error = named(readableText(chapterEventsError), "holyEmpireChapterEventsError");
				addAligned(error);
			}
			// Chapter events are still authored exclusively via Discord.
			// A Discord-verified member session permits only a personal RSVP.
		}
		if (!activeEventChapter.isEmpty() && chapterRsvpAuthorized != null)
		{
			if (rsvpResultMessage != null &&
				!rsvpResultMessage.startsWith("Authorize Holy Empire in Discord"))
			{
				JTextArea result = named(readableText(rsvpResultMessage), "holyEmpireRsvpStatus");
				result.setForeground(MUTED);
				addAligned(result);
			}
		}
		addSpace(content, 6);

		List<Event> entries = visibleEvents();
		Instant now = Instant.now();
		List<Event> upcoming = EventHistory.current(entries, now);
		Set<String> upcomingIds = new HashSet<>();
		for (Event event : upcoming)
			upcomingIds.add(event.id);
		for (Event event : entries)
		{
			if (trackingEvent(event.id) && upcomingIds.add(event.id))
				upcoming.add(event);
		}
		if (attendanceReport != null && attendanceReport.running &&
			trackedAttendanceEvent != null &&
			!pruneAbsentEvent(trackedAttendanceEvent) &&
			attendanceReport.eventId.equals(trackedAttendanceEvent.id) &&
			!upcomingIds.contains(trackedAttendanceEvent.id))
			upcoming.add(trackedAttendanceEvent);
		if (upcoming.isEmpty() && !eventsLoading && !chapterEventsLoading)
			addAligned(plainLabel("No upcoming events loaded."));
		for (Event event : upcoming)
			addEventCard(event, false);
		setStatus("Displayed upcoming Empire and chapter events", upcoming.size() + " upcoming");
	}

	private void showEventHistory()
	{
		addAligned(named(readableText("Past " + eventHistoryDays + (eventHistoryDays == 1 ? " day" : " days") +
			" · Change under Holy Empire settings"), "holyEmpireEventHistoryWindow"));
		addSpace(content, 6);
		List<Event> entries = visibleEvents();
		List<Event> history =
			EventHistory.past(entries, Instant.now(), eventHistoryDays);
		history.removeIf(event -> trackingEvent(event.id));
		if (history.isEmpty() && !eventsLoading && !chapterEventsLoading)
		{
			JLabel empty = namedLabel("No events in this history window.", "holyEmpireEventHistoryEmpty");
			addAligned(empty);
		}
		else if (history.isEmpty())
		{
			addAligned(plainLabel("Loading past events..."));
		}
		for (Event event : history)
			addEventCard(event, true);
		setStatus("Displayed Empire and chapter history", history.size() + " historical events");
	}

	/** Fit an event image across the card's content area without distortion. */
	static ImageIcon fitEventCardImage(ImageIcon source, int targetWidth)
	{
		if (source == null || source.getIconWidth() < 1 || source.getIconHeight() < 1)
			return null;
		int width = max(1, min(580, targetWidth));
		int height = max(
			1, round(source.getIconHeight() * (width / (float)source.getIconWidth())));
		Image resized = source.getImage().getScaledInstance(width, height, Image.SCALE_SMOOTH);
		return new ImageIcon(resized);
	}

	static boolean eventAttendanceWindow(
		Instant start, Instant end, Instant now)
	{
		return start != null && now != null &&
			!now.isBefore(start.minusSeconds(3600)) &&
			(end == null || now.isBefore(end));
	}

	private void addEventCard(Event event, boolean historical)
	{
		String cacheKey = (historical ? "past:" : "next:") + event.scope + ":" + event.id;
		String collapseKey = event.scope + ":" + event.id;
		boolean initiallyCollapsed = collapsedEventIds.contains(collapseKey);
		// Keep the event payload and RSVP authorization first for in-place RSVP updates.
		var attendanceState = attendanceServerStates.get(event.id);
		List<Object> signature = Arrays.asList(event.viewKey(),
			!historical && "chapter".equals(event.scope) && chapterRsvpReady(),
			!historical && viewingAttendance(),
			attendanceReport == null ? "" : attendanceReport.eventId,
			attendanceReport != null && attendanceReport.running,
			attendanceState == null ? 0 : attendanceState.activeCount,
			attendanceSaved, historical && attendanceHistoryAction != null &&
				(viewingAttendance() || viewingEventAttendance()));
		CachedEventCard old = eventCardCache.get(cacheKey);
		if (old != null && old.signature.equals(signature))
		{
			if (!historical)
				activeEventClocks.put(old.time, event);
			else
				updateHistoryAttendance(old);
			addAligned(old.panel);
			addSpace(content, 8);
			return;
		}
		boolean chapter = "chapter".equals(event.scope);
		JPanel card = named(verticalCard(paddedBorder(chapter ? SILVER_EDGE : GOLD_EDGE, 7, 8)),
			(historical ? "holyEmpireHistoryEvent:" : "holyEmpireEvent:") + event.id);
		JLabel scope = leftLabel(namedLabel(chapter ? "CHAPTER EVENT" : "EMPIRE EVENT", "holyEmpireEventScope:" + event.id), BOLD, 13f, chapter ? SILVER : GOLD);
		JPanel scopeStack = transparentVerticalPanel();
		scopeStack.add(scope);
		int headerTextHeight = scope.getPreferredSize().height;
		if (chapter)
		{
			JLabel chapterHeading = leftLabel(namedLabel(event.chapter, "holyEmpireEventChapterHeading:" + event.id), BOLD, 12f, SILVER);
			scopeStack.add(chapterHeading);
			headerTextHeight += chapterHeading.getPreferredSize().height;
		}
		// Separate the text and right-hand controls to prevent overlap.
		JPanel headerRow = leftPanel(new BorderLayout(6, 0));
		JButton collapse = namedButton(initiallyCollapsed ? "Expand ▾" : "Collapse ▴", false, "holyEmpireEventCollapse:" + event.id);
		collapse.setToolTipText(uiText("toggle.event.s"));
		collapse.setRequestFocusEnabled(false);
		font(collapse, 10f);
		JPanel collapseRow = transparentPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
		collapseRow.add(collapse);
		headerRow.add(scopeStack, CENTER);
		headerRow.add(collapseRow, EAST);
		fullWidth(headerRow, max(headerTextHeight, collapse.getPreferredSize().height) + 3);
		JLabel interested = namedLabel(interestedLabel(event), "holyEmpireEventInterested:" + event.id);
		interested.setToolTipText(chapter ? "Going and Maybe RSVPs combined"
										  : "Discord scheduled-event subscribers");
		interested.setForeground(chapter ? SILVER : GOLD);
		font(interested, Font.PLAIN, 12f);
		interested.setHorizontalAlignment(SwingConstants.RIGHT);
		card.add(headerRow);
		JTextArea name = named(readableText(event.name), "holyEmpireEventName:" + event.id);
		name.setForeground(chapter ? SILVER : GOLD);
		name.setToolTipText(null);
		font(name, BOLD, 18f);
		int titleWidth = max(140, content.getWidth() > 0 ? content.getWidth() - 35 : 210);
		fitEventText(name, titleWidth);
		alignLeft(name);
		card.add(name);
		String compactTime = historical ? EventTimeDisplay.date(event.start, ZoneId.systemDefault()) :
			collapsedEventTime(event.start, event.end, Instant.now());
		JLabel compactDate = namedLabel(compactTime, "holyEmpireEventCompactDate:" + event.id);
		compactDate.setForeground(eventTimeColor(compactTime));
		alignLeft(compactDate);
		compactDate.setVisible(initiallyCollapsed);
		JLabel rsvpMark = namedLabel("", "holyEmpireEventPersonalRsvp:" + event.id);
		font(rsvpMark, BOLD, 18f);
		stylePersonalEventRsvp(rsvpMark,
			"empire".equals(event.scope) && historical ? "" :
			"empire".equals(event.scope) && !"going".equals(event.myRsvp)
				? "" : event.myRsvp);
		rsvpMark.setVisible(initiallyCollapsed && !rsvpMark.getText().isEmpty());
		rsvpMark.setPreferredSize(new Dimension(25, 25));
		rsvpMark.setHorizontalAlignment(SwingConstants.RIGHT);
		JPanel compactFooter = named(new JPanel(new BorderLayout(8, 0)), "holyEmpireEventCompactFooter:" + event.id);
		leftWidth(compactFooter, 28);
		compactFooter.setOpaque(false);
		compactFooter.add(compactDate, CENTER);
		compactFooter.add(rsvpMark, EAST);
		compactFooter.setVisible(initiallyCollapsed);
		card.add(compactFooter);
		JPanel details = named(verticalPanel(), "holyEmpireEventExpanded:" + event.id);
		details.setBackground(PANEL);
		details.setOpaque(false);
		alignLeft(details);
		// Keep the image between the title and the event details. Use a
		// full-width centered JLabel so a resized image stays centered.
		if (!historical && !event.imageUrl.isEmpty())
		{
			JLabel preview = namedLabel("Loading event image...", "holyEmpireEventImagePreview:" + event.id);
			font(preview, preview.getFont().getSize2D() + 2f);
			preview.setForeground(MUTED);
			alignLeft(preview);
			preview.setHorizontalAlignment(SwingConstants.CENTER);
			fitWidth(preview);
			addSpaced(details, 5, preview);
			if (eventImageLoader != null)
			{
				final ImageIcon[] original = {null};
				final int[] fittedWidth = {0};
				Runnable fit = () ->
				{
					if (original[0] == null)
						return;
					Insets margin = card.getInsets();
					int usable = card.getWidth() - margin.left - margin.right;
					if (usable < 40)
					{
						// First layout may not have completed when an image
						// is already cached. A componentResized event will
						// apply the exact card width once Swing lays it out.
						usable =
							max(180, content.getWidth() - margin.left - margin.right - 10);
					}
					usable = min(580, max(1, usable));
					if (usable == fittedWidth[0])
						return;
					ImageIcon scaled = fitEventCardImage(original[0], usable);
					if (scaled == null)
						return;
					fittedWidth[0] = usable;
					preview.setIcon(scaled);
					preview.setText("");
					fullWidth(preview, scaled.getIconHeight());
					preview.setPreferredSize(new Dimension(usable, scaled.getIconHeight()));
					preview.revalidate();
					fitEventCardHeight(card);
					repaintLayout(card);
				};
				card.addComponentListener(new ComponentAdapter()
				{
					@Override public void componentResized(ComponentEvent event)
					{
						fit.run();
					}
				});
				eventImageLoader.load(event, icon -> {
					if (icon != null)
					{
						original[0] = icon;
						fit.run();
					}
					else
					{
						preview.setText("Image unavailable");
						preview.setToolTipText(SwingTextSafety.boxedTooltip(
							uiText("image.preview.unavailable")));
						fitWidth(preview);
						preview.revalidate();
						card.revalidate();
					}
				});
			}
		}
		boolean inAttendance = trackingEvent(event.id);
		String when = inAttendance ? "ONGOING · TRACKING"
					  : historical
						  ? EventTimeDisplay.date(event.start, ZoneId.systemDefault())
						  : EventTimeDisplay.label(event.start, event.end, Instant.now(),
												   ZoneId.systemDefault());
		JLabel time = namedLabel(when, "holyEmpireEventTime:" + event.id);
		font(time, time.getFont().getSize2D() + 2f);
		time.setForeground(eventTimeColor(when));
		alignLeft(time);
		details.add(time);
		if (!historical)
			activeEventClocks.put(time, event);
		if (!event.location.isEmpty())
		{
			JTextArea location = named(readableText("Location: " + event.location), "holyEmpireEventLocation:" + event.id);
			location.setForeground(MUTED);
			font(location, location.getFont().getSize2D() + 2f);
			// JTextArea defaults can indent text compared to JLabel.
			// Clear both margin and border so Location and date share x=0.
			location.setMargin(new Insets(0, 0, 0, 0));
			location.setBorder(createEmptyBorder());
			fitEventText(location, titleWidth);
			alignLeft(location);
			details.add(location);
		}
		if (!event.description.isEmpty())
		{
			// All event text stays visible; the user can collapse the card.
			JTextArea description = named(readOnlyWrappedArea(event.description), "holyEmpireEventDescription:" + event.id);
			description.setToolTipText(null);
			description.setFont(
				description.getFont().deriveFont(description.getFont().getSize2D() + 2f));
			fitEventText(description, titleWidth);
			description.setForeground(TEXT);
			alignLeft(description);
			details.add(description);
		}
		// Keep the RSVP total on its own full-width row ABOVE actions, not
		// beside potentially long chapter names.
		if (!historical)
		{
			JPanel countRow = leftPanel(new BorderLayout());
			fullWidth(countRow, 26);
			countRow.add(interested, EAST);
			addSpaced(details, 5, countRow);
		}
		// Past Empire events are informational only: no RSVP link or bell.
		// Chapter history retains its read-only View Discord Post shortcut.
		if (!event.url.isEmpty() && (!historical || chapter))
		{
			JButton link = namedButton(
				chapter ? "View Discord Post" : "Event Details / RSVP", false, (chapter ? "holyEmpireEventDiscordPost:" : "holyEmpireEventRSVP:") +
						 event.id);
			link.putClientProperty("holyEmpireEventURL", event.url);
			link.setToolTipText(chapter ? "Open the announcement in its chapter's Discord channel"
										: "Open the official Discord scheduled event to RSVP");
			link.addActionListener(e -> LinkBrowser.browse(event.url));
			JPanel actionRow = named(transparentPanel(new FlowLayout(
				chapter ? FlowLayout.CENTER : FlowLayout.LEFT, chapter ? 0 : 6, 0)),
				(chapter ? "holyEmpireEventDiscordPostRow:" : "holyEmpireEventDiscordActionRow:") + event.id);
			leftWidth(actionRow, link.getPreferredSize().height);
			actionRow.add(link);
			if (!chapter)
				actionRow.add(empireEventBellStatus(event.id, event.myRsvp, link.getPreferredSize().height));
			addSpaced(details, 5, actionRow);
		}
		JButton rsvpToggle = null;
		JPanel rsvpChoices = null;
		if (chapter && !historical && !event.url.isEmpty())
		{
			boolean authenticated = chapterRsvpReady();
			JButton toggle = namedButton(rsvpButtonText(event.myRsvp, false), false,
				"holyEmpireEventRsvpOpen:" + event.id);
			styleRsvpBorder(toggle, event.myRsvp);
			toggle.setToolTipText("View chapter RSVP choices");
			leftWidth(toggle, 34);
			addSpaced(details, 6, toggle);
			JPanel actions = named(transparentPanel(new GridLayout(2, 2, 3, 3)), "holyEmpireEventRsvpOptions:" + event.id);
			String[] choices = {"going", "maybe", "declined", "clear"};
			String[] labels = {"Going", "Maybe", "Can't Go", "Clear RSVP"};
			for (int i = 0; i < choices.length; i++)
			{
				final String choice = choices[i];
				JButton action = namedButton(labels[i], false, "holyEmpireEventRsvp:" + choice + ":" + event.id);
				action.setEnabled(authenticated);
				action.setToolTipText(rsvpChoiceTooltip(authenticated));
				action.addActionListener(e -> {
					if (chapterRsvpReady())
					{
						rsvpResultMessage = "Saving RSVP...";
						for (Component item : actions.getComponents())
							item.setEnabled(false);
						toggle.setText("RSVP · Saving...");
						chapterRsvpHandler.accept(event.id, choice);
					}
				});
				actions.add(action);
			}
			fullWidth(actions, 68);
			alignLeft(actions);
			actions.setVisible(false);
			toggle.addActionListener(e -> {
				boolean expanded = !actions.isVisible();
				actions.setVisible(expanded);
				toggle.setText(toggle.getText().replaceFirst(" [▲▼]$", "") +
					(expanded ? " ▲" : " ▼"));
				fitEventCardHeight(card);
				repaintLayout(card);
			});
			details.add(actions);
			rsvpToggle = toggle;
			rsvpChoices = actions;
		}
		// No new event attendance session may start until one hour before its
		// scheduled start. An already running tracker may always be stopped.
		boolean attendanceWindow = eventAttendanceWindow(
			event.start, event.end, Instant.now());
		JButton attendanceButton = null;
		if (!historical && viewingAttendance() && attendanceStart != null)
		{
			boolean trackingThis = attendanceReport != null && attendanceReport.running &&
								   event.id.equals(attendanceReport.eventId);
			JButton attendance = namedButton(
				trackingThis ? "Stop Attendance" : "Track Attendance", false, "holyEmpireEventAttendance:" + event.id);
			leftWidth(attendance, 34);
			attendance.setEnabled((trackingThis || attendanceWindow) &&
								  (trackingThis || attendanceReport == null || attendanceSaved));
			attendance.setToolTipText(!trackingThis && !attendanceWindow
				? uiText("attendance.tracking.becomes")
				: uiText("observe.holy.empire"));
			attendance.addActionListener(e -> {

				if (trackingThis)
				{
					if (attendanceStop != null)
					{
						rememberAttendanceEventScrollPosition();
						attendanceStop.run();
					}
				}
				else
				{
					int minutes = 10;
					// Headless tests cannot display the production modal dialog.
					if (!GraphicsEnvironment.isHeadless())
					{
						var minimumInput = new JSpinner(attendanceMinimumModel());
						minimumInput.setName("holyEmpireEventAttendanceMinimumDialog");
						var prompt = new JPanel(new BorderLayout(0, 6));
						prompt.add(plainLabel(
							"Minimum observed attendance (0-120 minutes):"), BorderLayout.NORTH);
						prompt.add(minimumInput, CENTER);
						if (JOptionPane.showConfirmDialog(this, prompt,
							"Start Event Attendance", JOptionPane.OK_CANCEL_OPTION,
							JOptionPane.QUESTION_MESSAGE) != JOptionPane.OK_OPTION)
							return;
						try
						{
							minimumInput.commitEdit();
						}
						catch (ParseException invalid)
						{
							return;
						}
						minutes = ((Number)minimumInput.getValue()).intValue();
						if (minutes < 0 || minutes > 120) return;
					}
					attendanceMinimumMinutes.setValue(minutes);
					trackedAttendanceEvent = event;
					attendanceStart.start(event.id, event.scope, event.chapter, event.name);
				}
			});
			addSpaced(details, 5, attendance);
			attendanceButton = attendance;
		}
		JLabel historyNumber = null;
		JButton historyCopy = null;
		if (historical && attendanceHistoryAction != null &&
			(viewingAttendance() || viewingEventAttendance()))
		{
			Integer number = eventAttendanceNumbers.get(event.id);
			boolean hasRecordedAttendance = number != null && number > 0;
			historyNumber = namedLabel(hasRecordedAttendance ? "Attendance #" + number : "",
				"holyEmpireEventAttendanceNumber:" + event.id);
			font(historyNumber, historyNumber.getFont().getSize2D() + 2f);
			historyNumber.setForeground(GOLD);
			alignLeft(historyNumber);
			historyNumber.setVisible(hasRecordedAttendance);
			details.add(historyNumber);
			historyCopy = namedButton("Copy Event Attendance", false, "holyEmpireEventCopyAttendance:" + event.id);
			alignLeft(historyCopy);
			historyCopy.setEnabled(hasRecordedAttendance);
			if (!hasRecordedAttendance)
				historyCopy.setToolTipText("No event attendance recorded, check manual attendance records.");
			historyCopy.addActionListener(e -> {
				Integer currentNumber = eventAttendanceNumbers.get(event.id);
				if (currentNumber != null && currentNumber > 0 && attendanceHistoryAction != null &&
					(viewingAttendance() || viewingEventAttendance()))
					attendanceHistoryAction.copy(event.id);
			});
			JPanel copyRow = named(transparentPanel(new FlowLayout(FlowLayout.CENTER, 0, 0)), "holyEmpireEventCopyAttendanceRow:" + event.id);
			leftWidth(copyRow, historyCopy.getPreferredSize().height + 2);
			copyRow.add(historyCopy);
			addSpaced(details, 5, copyRow);
		}
		// Refit the cards when RuneLite's sidebar is resized.
		final int[] lastTextWidth = {-1};
		card.addComponentListener(new ComponentAdapter()
		{
			@Override public void componentResized(ComponentEvent e)
			{
				Insets insets = card.getInsets();
				int width = card.getWidth() - insets.left - insets.right;
				if (width < 100 || Math.abs(width - lastTextWidth[0]) < 2)
					return;
				lastTextWidth[0] = width;
				fitEventText(name, width);
				for (Component child : details.getComponents())
					if (child instanceof JTextArea)
						fitEventText((JTextArea)child, width);
				fitEventCardHeight(card);
			}
		});
		// The expanded panel can grow when Discord imagery loads or RSVP opens.
		details.setVisible(!initiallyCollapsed);
		card.add(details);
		collapse.addActionListener(e -> {
			toggleCollapsedEvent(collapseKey);
			boolean collapsed = collapsedEventIds.contains(collapseKey);
			details.setVisible(!collapsed);
			compactDate.setVisible(collapsed);
			compactFooter.setVisible(collapsed);
			rsvpMark.setVisible(collapsed && !rsvpMark.getText().isEmpty());
			collapse.setText(collapsed ? "Expand ▾" : "Collapse ▴");
			fitEventCardHeight(card);
		});
		fitEventCardHeight(card);
		eventCardCache.put(cacheKey, new CachedEventCard(card, time, compactDate,
			interested, rsvpMark, rsvpToggle, rsvpChoices, attendanceButton, event.id, historyNumber, historyCopy, signature));
		if (eventCardCache.size() > 200)
		{
			String oldest = eventCardCache.keySet().iterator().next();
			eventCardCache.remove(oldest);
		}
		addAligned(card);
		addSpace(content, 8);
	}

	private void showAnnouncements()
	{
		// The achievement spotlight leads the page; announcements follow it.
		// Keep it visible while the official notices load or are unavailable.
		showWomAchievements();
		centeredHeading("Announcements", 18, "holyEmpireAnnouncementsHeading");
		if (!isNullOrEmpty(publishStatus) && discordSessionReady != null &&
			discordSessionReady.getAsBoolean())
		{
			JTextArea feedback = named(readableText(publishStatus), "holyEmpireAnnouncementManageStatus");
			feedback.setForeground(GOLD);
			addAligned(feedback);
		}
		if (communicationsError != null)
		{
			JTextArea unavailable =
				readableText("Feed unavailable. Existing announcements may be outdated.");
			unavailable.setName("holyEmpireAnnouncementsFeedUnavailable");
			unavailable.setForeground(CRIMSON);
			addAligned(unavailable);
		}
		if (communications == null)
		{
			String message = communicationsError == null
								 ? "Loading announcements..."
								 : "Empire announcements are temporarily unavailable.";
			addNotice(message);
			setStatus(message, "Announcements unavailable");
			return;
		}
		if (communications.announcements.isEmpty())
			addAligned(plainLabel("No Empire announcements yet."));
		for (Notice notice : communications.announcements)
		{
			JPanel card = named(verticalCard(paddedBorder(GOLD_EDGE, 7, 8)), "holyEmpireAnnouncement:" + notice.id);
			JTextArea title = named(readOnlyWrappedArea(notice.title), "holyEmpireAnnouncementTitle:" + notice.id);
			title.setMargin(new Insets(0, 0, 0, 0));
			title.setBorder(createEmptyBorder());
			font(title, BOLD, 16f);
			title.setForeground(GOLD);
			title.setToolTipText(SwingTextSafety.boxedPlainTooltip(notice.title));
			int titleWidth = max(150, content.getWidth() > 0 ? content.getWidth() - 38 : 185);
			int titlePixels = title.getFontMetrics(title.getFont()).stringWidth(notice.title);
			int titleRows = max(2, (titlePixels + titleWidth - 1) / titleWidth + 2);
			title.setRows(titleRows);
			title.setColumns(22);
			fullWidth(title, title.getFontMetrics(title.getFont()).getHeight() * titleRows + 10);
			alignLeft(title);
			card.add(title);
			String date = DateTimeFormatter
							  .ofPattern("MMM d, yyyy · h:mm a z", Locale.getDefault())
							  .withZone(ZoneId.systemDefault())
							  .format(Instant.ofEpochSecond(notice.createdAt));
			JLabel when = plainLabel(date);
			when.setForeground(MUTED);
			alignLeft(when);
			card.add(when);
			JTextArea message = named(readOnlyWrappedArea(notice.body), "holyEmpireAnnouncementBody:" + notice.id);
			message.setToolTipText(SwingTextSafety.boxedPlainTooltip(notice.body));
			message.setForeground(TEXT);
			message.setBorder(createEmptyBorder(6, 0, 2, 0));
			alignLeft(message);
			int visibleChars = 22;
			int wrappedLines = 0;
			for (String line : notice.body.split("\n", -1))
				wrappedLines += max(1, (line.length() + visibleChars - 1) / visibleChars);
			message.setRows(max(2, wrappedLines + 3));
			message.setColumns(22);
			fullWidth(message, message.getPreferredSize().height + 12);
			card.add(message);
			if (!notice.discordUrl.isEmpty() &&
				EmpireCommunicationsClient.isDiscordPostUrl(notice.discordUrl))
			{
				JButton open = namedButton("View Discord Post", false, "holyEmpireAnnouncementDiscordPost:" + notice.id);
				alignLeft(open);
				open.addActionListener(
					e -> LinkBrowser.browse(notice.discordUrl));
				card.add(open);
			}
			JLabel author = leftLabel(namedLabel("Posted by " + notice.postedBy, "holyEmpireAnnouncementPoster:" + notice.id), Font.PLAIN, 10f, MUTED);
			author.setBorder(createEmptyBorder(5, 0, 1, 0));
			card.add(author);
			if (notice.canManage && discordSessionReady != null &&
				discordSessionReady.getAsBoolean())
				addInlineAnnouncementControls(card, notice);
			addAlignedFitted(card);
			addSpace(content, 7);
		}
		setStatus("Empire announcements", "Announcements · " + communications.announcements.size());
	}

	private void addInlineAnnouncementControls(JPanel card,
											   Notice notice)
	{
		JPanel controls = named(new JPanel(), "holyEmpireAnnouncementControls:" + notice.id);
		controls.setBackground(STEEL);
		controls.setLayout(new BoxLayout(controls, Y_AXIS));
		alignLeft(controls);
		controls.setBorder(paddedBorder(GOLD_EDGE, 5, 6));
		JLabel heading = leftLabel("Manage Announcement", BOLD, 12f, GOLD);
		controls.add(heading);
		JPanel buttons = transparentPanel(new GridLayout(1, 2, 5, 0));
		JButton edit = namedButton("Edit", false, "holyEmpireAnnouncementEdit:" + notice.id,
			e -> editAnnouncement(notice));
		JButton remove = namedButton("Remove", true, "holyEmpireAnnouncementRemove:" + notice.id,
			e -> removeAnnouncement(notice));
		buttons.add(edit);
		buttons.add(remove);
		fullWidth(buttons, 36);
		controls.add(buttons);
		addSpaced(card, 6, controls);
	}

	private void showWomAchievements()
	{
		JLabel heading = styledLabel(namedLabel("Today\u0027s Achievements", "holyEmpireAchievementsHeading"), BOLD, 14f, GOLD);
		heading.setBorder(createEmptyBorder(7, 3, 5, 3));
		heading.setHorizontalAlignment(SwingConstants.CENTER);
		addAlignedFitted(heading);
		// The footer still labels the rolling 24-hour time window.
		addAligned(womRotator);
		addSpace(content, 9);
	}

	private static void enforcePublisherBodyLimit(JTextArea field, int cap)
	{
		((javax.swing.text.AbstractDocument)field.getDocument()).setDocumentFilter(
			new DocumentFilter()
			{
				@Override public void insertString(FilterBypass fb, int offset, String text,
					AttributeSet attrs) throws BadLocationException
				{
					replace(fb, offset, 0, text, attrs);
				}
				@Override public void replace(FilterBypass fb, int offset, int length,
					String text, AttributeSet attrs)
					throws BadLocationException
				{
					String insert = nullToEmpty(text);
					int space = max(0, cap - fb.getDocument().getLength() + length);
					fb.replace(offset, length, insert.substring(0, min(space, insert.length())), attrs);
				}
			});
	}

	private static DocumentListener documentChanges(Runnable change)
	{
		return new DocumentListener()
		{
			@Override public void insertUpdate(DocumentEvent event) { change.run(); }
			@Override public void removeUpdate(DocumentEvent event) { change.run(); }
			@Override public void changedUpdate(DocumentEvent event) { change.run(); }
		};
	}

	private static void watchPublisherLength(JTextArea field, JLabel counter, int limit)
	{
		counter.setHorizontalAlignment(SwingConstants.RIGHT);
		counter.setForeground(MUTED);
		field.getDocument().addDocumentListener(documentChanges(() -> {
			int count = field.getDocument().getLength();
			boolean reached = count >= limit;
			counter.setText(count + " / " + limit + " characters" + (reached ? " · limit reached" : ""));
			counter.setForeground(reached ? GOLD : MUTED);
		}));
	}

	private void addPublisher(String heading, String kind, JTextField title, JTextArea message,
							  String submitLabel)
	{
		JLabel label = plainLabel(heading);
		label.setForeground("emergency".equals(kind) ? CRIMSON
													   : GOLD);
		font(label, BOLD, 16f);
		addAligned(label);
		title.setName("holyEmpireAdminTitle:" + kind);
		addAligned(title, 32);
		message.setName("holyEmpireAdminBody:" + kind);
		fullWidth(message, "announcement".equals(kind) ? 130 : 87);
		alignLeft(message);
		{
			// Every editor scrolls inside a bounded area.
			JPanel editor = leftPanel(new BorderLayout(0, 2));
			fullWidth(editor, "announcement".equals(kind) ? 170 : 135);
			var bounded = new JScrollPane(message, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
												  JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
			int editorHeight = "announcement".equals(kind) ? 130 : 96;
			bounded.setPreferredSize(new Dimension(230, editorHeight));
			fullWidth(bounded, editorHeight);
			editor.add(bounded, CENTER);
			editor.add("announcement".equals(kind) ? announcementCounter :
				"broadcast".equals(kind) ? broadcastCounter : emergencyCounter, SOUTH);
			addAligned(editor);
		}
		if ("broadcast".equals(kind))
		{
			JLabel recipients = leftLabel(namedLabel("Target Recipients:", "holyEmpireBroadcastAudienceLabel"), BOLD, 16f, GOLD);
			recipients.setBorder(createEmptyBorder(8, 2, 6, 2));
			addAligned(recipients);
			broadcastAudience.setName("holyEmpireBroadcastAudience");
			broadcastAudience.setToolTipText(
				uiText("chapter.command.all"));
			font(broadcastAudience, BOLD, 16f);
			broadcastAudience.setBackground(EmpireTheme.SELECTED);
			broadcastAudience.setForeground(TEXT);
			broadcastAudience.setBorder(paddedBorder(GOLD_EDGE, 2, 5, 5));
			addAligned(broadcastAudience, 42);
			addSpace(content, 6);
		}
		if ("announcement".equals(kind))
		{
			alignLeft(announcementLink);
			addAligned(announcementLink, 32);
		}
		JButton submit = namedButton(submitLabel, "emergency".equals(kind), "holyEmpireAdminPublish:" + kind);
		fullWidth(submit, 35);
		alignLeft(submit);
		BooleanSupplier canPublish =
			"announcement".equals(kind) ? ownerSessionReady : broadcastSessionReady;
		submit.setEnabled(canPublish != null && canPublish.getAsBoolean() &&
						  publishAction != null);
		submit.addActionListener(e -> {
			if (publishAction == null || canPublish == null ||
				!canPublish.getAsBoolean())
				return;
			String subject = title.getText().trim();
			String text = message.getText().trim();
			if (subject.isEmpty() || text.isEmpty())
			{
				// Do not leave a persistent validation banner above the tabs.
				if (publishStatus != null)
				{
					publishStatus = null;
					refresh();
				}
				return;
			}
			int limit = "announcement".equals(kind) ? 350 : 200;
			if (text.length() > limit || subject.length() > 72)
			{
				publishStatus = (subject.length() > 72
									 ? "Title exceeds 72 characters."
									 : "Announcement exceeds the " + limit + "-character limit.");
				refresh();
				return;
			}
			if ("emergency".equals(kind) &&
				JOptionPane.showConfirmDialog(
					this,
					uiText("send.emergency.warning"),
					"Confirm Empire Emergency", YES_NO_OPTION,
					JOptionPane.WARNING_MESSAGE) != YES_OPTION)
				return;
			publishStatus = "Sending " + heading.toLowerCase(Locale.ROOT) + "...";
			refresh();
			if ("announcement".equals(kind) && publishWithLinkAction != null)
				publishWithLinkAction.send(kind, subject, text, announcementLink.getText().trim());
			else if ("broadcast".equals(kind) && scopedBroadcastAction != null)
				scopedBroadcastAction.send(
					kind, subject, text,
					new String[] {"chapter_command", "all_admins",
								  "empire"}[max(0, broadcastAudience.getSelectedIndex())]);
			else
				publishAction.send(kind, subject, text);
		});
		addAligned(submit);
		// Publication feedback belongs beside the action that produced it,
		// not above the Admin Controls tabs.
		if ("announcement".equals(kind))
			showAdminPublishFeedback();
		addSpace(content, 16);
	}

	private boolean canManageAnnouncement(Notice notice)
	{
		return manageAnnouncementAction != null && notice.canManage &&
			discordSessionReady != null && discordSessionReady.getAsBoolean();
	}

	private void editAnnouncement(Notice notice)
	{
		if (!canManageAnnouncement(notice))
			return;
		var title = new JTextField(notice.title);
		var body = new JTextArea(notice.body, 6, 24);
		body.setLineWrap(true);
		body.setWrapStyleWord(true);
		var url = new JTextField(notice.discordUrl);
		JPanel fields = verticalPanel();
		fields.add(plainLabel("Announcement title"));
		fields.add(title);
		fields.add(plainLabel("Message"));
		fields.add(new JScrollPane(body));
		fields.add(plainLabel("Discord message link (optional)"));
		fields.add(url);
		int result =
			JOptionPane.showConfirmDialog(this, fields, "Edit Empire Announcement",
										  JOptionPane.OK_CANCEL_OPTION, PLAIN_MESSAGE);
		if (result != JOptionPane.OK_OPTION)
			return;
		String subject = title.getText().trim();
		String message = body.getText().trim();
		String link = url.getText().trim();
		if (subject.isEmpty() || message.isEmpty() ||
			(!link.isEmpty() && !EmpireCommunicationsClient.isDiscordPostUrl(link)))
		{
			showPublishStatus(uiText("enter.title.message"),
							  () -> true);
			return;
		}
		publishStatus = "Updating announcement...";
		refresh();
		manageAnnouncementAction.send("edit", notice.id, subject, message, link);
	}

	private void removeAnnouncement(Notice notice)
	{
		if (!canManageAnnouncement(notice))
			return;
		if (JOptionPane.showConfirmDialog(
				this, "Remove announcement: " + notice.title + " for every plugin user?",
				"Confirm Announcement Removal", YES_NO_OPTION,
				JOptionPane.WARNING_MESSAGE) != YES_OPTION)
			return;
		publishStatus = "Removing announcement...";
		refresh();
		manageAnnouncementAction.send("remove", notice.id, "", "", "");
	}

	private void confirmEmergencyAction(String action, String title, String question, String status)
	{
		if (JOptionPane.showConfirmDialog(this, question, title, YES_NO_OPTION) != YES_OPTION)
			return;
		publishStatus = status;
		refresh();
		emergencyAction.accept(action);
	}

	private void showEmergencyManagement()
	{
		if (communications == null || communications.emergency == null)
			return;
		heading("Active Emergency", 16);
		JTextArea warning =
			readableText(communications.emergency.title + ": " + communications.emergency.body);
		warning.setName("holyEmpireActiveEmergency");
		warning.setForeground(CRIMSON);
		addAligned(warning);
		// Full-width vertically stacked actions avoid truncated text in RuneLite's
		// narrow sidebar, even when large fonts or scaling are enabled.
		JPanel actions = transparentVerticalPanel();
		leftWidth(actions, 86);
		boolean enabled = broadcastSessionReady != null &&
						  broadcastSessionReady.getAsBoolean() && emergencyAction != null;
		JButton end = namedButton("End Emergency", true, "holyEmpireEndEmergency");
		end.setEnabled(enabled);
		end.addActionListener(e -> confirmEmergencyAction("end", "End Emergency",
			"End this emergency and broadcast that it is over?", "Ending emergency and notifying members..."));
		JButton cancel = namedButton("Cancel Quietly", false, "holyEmpireCancelEmergency");
		cancel.setEnabled(enabled);
		cancel.addActionListener(e -> confirmEmergencyAction("cancel", "Cancel Emergency",
			"Cancel this emergency without notifying members?", "Quietly cancelling emergency..."));
		fullWidth(end, 38);
		fullWidth(cancel, 38);
		alignLeft(end);
		alignLeft(cancel);
		actions.add(end);
		addSpaced(actions, 6, cancel);
		addAligned(actions);
		addSpace(content, 12);
	}

	static SpinnerNumberModel attendanceMinimumModel()
	{
		// SpinnerNumberModel normally permits out-of-range setValue calls.
		// Validate the model itself, including typed editor submissions.
		return new SpinnerNumberModel(10, 0, 120, 1)
		{
			@Override
			public void setValue(Object value)
			{
				if (!(value instanceof Number))
					throw new IllegalArgumentException("Attendance minutes must be numeric");
				double parsed = ((Number) value).doubleValue();
				if (!Double.isFinite(parsed) || parsed < 0 || parsed > 120 ||
					parsed != Math.rint(parsed))
					throw new IllegalArgumentException("Attendance minutes must be between 0 and 120");
				super.setValue((int)parsed);
			}
		};
	}

	int attendanceMinimum()
	{
		try
		{
			attendanceMinimumMinutes.commitEdit();
		}
		catch (ParseException invalid)
		{
			// Keep the last valid value rather than accepting an invalid duration.
		}
		return ((Number)attendanceMinimumMinutes.getValue()).intValue();
	}

	void setAttendanceMinimumAction(IntConsumer action)
	{
		attendanceMinimumChanged = action;
	}

	private void showAttendanceMinimum()
	{
		if (!attendanceMinimumInitialized)
		{
			attendanceMinimumInitialized = true;
			attendanceMinimumMinutes.addChangeListener(e -> {
				if (attendanceReport != null && attendanceReport.running && attendanceMinimumChanged != null)
					attendanceMinimumChanged.accept(((Number)attendanceMinimumMinutes.getValue()).intValue());
				refreshIf(attendanceReport != null);
			});
		}
		JLabel title = namedLabel("Minimum time present (minutes)", "holyEmpireAttendanceMinimumLabel");
		addAligned(title);
		attendanceMinimumMinutes.setName("holyEmpireAttendanceMinimumMinutes");
		fullWidth(attendanceMinimumMinutes, 32);
		attendanceMinimumMinutes.setToolTipText(uiText("enter.any.whole"));
		addAligned(attendanceMinimumMinutes);
	}

	private void showAttendanceControls()
	{
		heading("Manual Attendance", 18);
		// The second argument to Theme.tab controls restricted styling, not
		// selection. Both buttons belong to Admin Controls, and the chosen
		// view must remain visibly pressed across each panel rebuild.
		JToggleButton currentTab = tab("Tracker", true);
		JToggleButton historyTab = tab("History", true);
		currentTab.setName("holyEmpireManualAttendanceCurrent");
		historyTab.setName("holyEmpireManualAttendanceHistory");
		currentTab.setSelected(!showingManualAttendanceHistory);
		historyTab.setSelected(showingManualAttendanceHistory);
		currentTab.addActionListener(e -> {
			showingManualAttendanceHistory = false;
			refresh();
		});
		historyTab.addActionListener(e -> {
			showingManualAttendanceHistory = true;
			requestManualAttendanceHistory();
		});
		var attendanceViews = new ButtonGroup();
		attendanceViews.add(currentTab);
		attendanceViews.add(historyTab);
		JPanel attendanceTabs = named(transparentPanel(new GridLayout(1, 2, 6, 0)), "holyEmpireManualAttendanceTabs");
		fullWidth(attendanceTabs, 40);
		attendanceTabs.add(currentTab);
		attendanceTabs.add(historyTab);
		addAligned(attendanceTabs);
		if (showingManualAttendanceHistory)
		{
			showManualAttendanceHistory();
			return;
		}
		if (lastManualReportNumber > 0)
		{
			JLabel saved = namedLabel("Saved · Report #" + lastManualReportNumber, "holyEmpireManualAttendanceSavedId");
			addAligned(saved);
			final int number = lastManualReportNumber;
			addCopyAttendanceId("Copy Report ID", "holyEmpireManualAttendanceSavedCopy", () -> number);
		}
		JTextArea note =
			readableText(uiText("manual.proximity.tracking"));
		note.setForeground(MUTED);
		addAligned(note, 55);
		addSpace(content, 7);
		showAttendanceMinimum();
		addSpace(content, 7);
		if (attendanceReport == null || !attendanceReport.running)
		{
			heading("New attendance session", 13);
			attendanceTitle.setName("holyEmpireAttendanceManualTitle");
			addAligned(attendanceTitle, 32);
			JButton begin = namedButton("Start Attendance", false, "holyEmpireAttendanceStartManual");
			begin.setEnabled(attendanceStart != null && viewingAttendance());
			begin.addActionListener(e -> {
				String title = attendanceTitle.getText().trim();
				if (title.isEmpty())
				{
					attendanceTitleError = "Please name the event before starting attendance.";
					refresh();
					return;
				}
				if (attendanceStart != null)
				{
					attendanceTitleError = null;
					attendanceStart.start("manual:" + java.util.UUID.randomUUID(), "manual", "",
										  title);
				}
			});
			addAligned(begin);
			if (attendanceTitleError != null)
			{
				JTextArea warning = named(readableText(attendanceTitleError), "holyEmpireAttendanceNameError");
				warning.setForeground(CRIMSON);
				addAligned(warning);
			}
		}
		showAttendanceReport();
	}

	private void requestManualAttendanceHistory()
	{
		// A new account may share a Discord session with an alt. Never show
		// cached history from the previous in-game account while loading.
		manualAttendanceHistory = emptyList();
		manualAttendanceHistoryStatus = "Loading saved manual attendance...";
		if (manualAttendanceHistoryLoader != null)
			manualAttendanceHistoryLoader.run();
		else
			manualAttendanceHistoryStatus = "Manual attendance history unavailable.";
		refresh();
	}

	private void addCopyAttendanceId(String label, String name, IntSupplier number)
	{
		JButton copy = namedButton(label, false, name,
			e -> copyAttendanceText(Integer.toString(number.getAsInt())));
		addAligned(copy);
	}

	private void showManualAttendanceHistory()
	{
		if (manualAttendanceHistoryStatus != null)
			addNotice(manualAttendanceHistoryStatus);
		if (attendanceCopyStatus != null)
			addNotice(attendanceCopyStatus);
		if (manualAttendanceHistory.isEmpty() && manualAttendanceHistoryStatus == null)
			addNotice("No attendance logged in history.");
		DateTimeFormatter formatter = DateTimeFormatter.ofPattern("MMM d, uuuu HH:mm").withZone(ZoneId.systemDefault());
		for (ManualEntry entry : manualAttendanceHistory)
		{
			heading("#" + entry.number + " · " + entry.title, 14);
			String date = formatter.format(Instant.ofEpochSecond(entry.endedAt));
			addNotice("Taken by: " + entry.host + " · " + date);
			addCopyAttendanceId("Copy Report ID", "holyEmpireManualAttendanceCopy:" + entry.number, () -> entry.number);
			JButton copyReport = button("Copy Attendance List", false);
			copyReport.setEnabled(attendanceHistoryAction != null);
			copyReport.addActionListener(e -> attendanceHistoryAction.copy(entry.eventId));
			addAligned(copyReport);
			addSpace(content, 7);
		}
	}

	private void showAttendanceReport()
	{
		Report report = attendanceReport;
		if (report == null)
		{
			// No report yet: place any start error below the start control.
			if (!isNullOrEmpty(attendanceArchiveStatus))
				addAttendanceArchiveFeedback();
			return;
		}
		addSpace(content, 8);
		heading(report.title, 14);
		int minimum = report.running ? attendanceMinimum() : report.minimumMinutes;
		Previous prior =
			attendancePrior != null && attendancePrior.eventId.equals(report.eventId)
				? attendancePrior : null;
		List<AttendanceCumulative.Member> members =
			AttendanceCumulative.forDisplay(prior, report);
		int qualified = 0;
		long totalSeconds = 0;
		for (AttendanceCumulative.Member item : members)
		{
			if (item.meets(minimum)) qualified++;
			totalSeconds += item.seconds();
		}
		if (prior != null)
		{
			JTextArea continuing = named(readableText("Continuing attendance #" +
				prior.number + " · " + prior.sourceSessions +
				uiText("archived.session.s")), "holyEmpireAttendanceCumulative");
			continuing.setForeground(SILVER);
			addAligned(continuing, 85);
		}
		JTextArea summary =
			readableText((report.running	? report.paused ? "PAUSED" : "TRACKING"
						  : attendanceSaved ? "SAVED"
											: archiveStatusLabel(attendanceArchiveStatus)) +
						 " · " + qualified + " met minimum · " + (members.size() - qualified) + " below minimum · " +
						 totalSeconds + " combined observed seconds");
		summary.setName("holyEmpireAttendanceSummary");
		addAligned(summary, 65);
		JButton action = button(
			report.running ? "Stop and Archive Attendance" : "Save Attendance Report", false);
		// Don't let Swing move the scroll pane when the clicked button
		// disappears after a successful asynchronous archive.
		action.setRequestFocusEnabled(false);
		action.setName(report.running ? "holyEmpireAttendanceStop" : "holyEmpireAttendanceSave");
		// An archived report remains selectable: the Save action returns an
		// explicit "already archived" success rather than appearing broken.
		action.setEnabled(report.running ? attendanceStop != null
										 : attendanceSave != null &&
											   (viewingAttendance() || viewingEventAttendance()));
		action.addActionListener(e -> {
			rememberAttendanceEventScrollPosition();
			if (report.running && attendanceStop != null)
				attendanceStop.run();
			else if (!report.running && attendanceSave != null)
				attendanceSave.run();
		});
		addAligned(action);
		if (report.running && attendancePause != null)
		{
			JButton pause = namedButton(
				report.paused ? "Resume Attendance" : "Pause Attendance", false, report.paused ? "holyEmpireAttendanceResume"
										: "holyEmpireAttendancePause",
				e -> attendancePause.run());
			addAligned(pause);
		}
		// Save/automatic-retry feedback appears immediately under Save,
		// or under the active controls before the member list.
		if (!isNullOrEmpty(attendanceArchiveStatus))
			addAttendanceArchiveFeedback();
		int shown = 0;
		for (int section = 0; section < 2; section++)
		{
			boolean met = section == 0;
			int count = met ? qualified : members.size() - qualified;
			heading((met ? "Met minimum" : "Below minimum") + " (" + count + ")", 13);
			String chapterName = "";
			for (AttendanceCumulative.Member entry : members)
			{
				if (entry.meets(minimum) != met) continue;
				if (shown >= 100) break;
				shown++;
				if (!chapterName.equals(entry.chapter))
				{
					chapterName = entry.chapter;
					heading(chapterName, 12);
				}
				long seconds = entry.seconds();
				JLabel line = namedLabel(entry.name + " · " +
					seconds / 60 + "m " + seconds % 60 + "s", "holyEmpireAttendanceMember:" + entry.name);
				addAligned(line);
			}
			if (shown >= 100) break;
		}
		if (members.size() > 100)
			addAligned(plainLabel("More attendees included in the saved report."));
		if (!report.running)
		{
			JLabel id = namedLabel(attendanceNumber > 0
													   ? "Attendance #" + attendanceNumber
													   : "Attendance report pending archive", "holyEmpireAttendanceReportId");
			id.setForeground(MUTED);
			addAligned(id);
			if (attendanceNumber > 0)
				addCopyAttendanceId("Copy Report Number", "holyEmpireAttendanceCopyReportNumber", () -> attendanceNumber);
			JButton copyList = namedButton(
					prior == null ? "Copy List" : "Copy Current Session", false, "holyEmpireAttendanceCopyList",
				e -> copyAttendanceList(
					AttendanceReportClient.formatLocal(report, attendanceNumber)));
			addAligned(copyList);
			if (!isNullOrEmpty(attendanceCopyStatus))
			{
				JTextArea copied = named(readableText(attendanceCopyStatus), "holyEmpireAttendanceCopyStatus");
				addAligned(copied, 85);
			}
		}
	}

	static String archiveStatusLabel(String feedback)
	{
		// Do not call a successful local checkpoint a Discord archive.
		if (feedback != null)
		{
			String text = feedback.toLowerCase(Locale.ROOT);
			if (text.contains("queued for the private discord archive") ||
				text.contains("saving to the private discord archive") ||
				text.contains("automatic archive retry"))
				return "QUEUED FOR ARCHIVE";
			if (text.contains("could not be saved locally") ||
				text.contains("could not persist attendance locally"))
				return "SAVE FAILED";
			if (text.contains("saved locally"))
				return "SAVED LOCALLY · AWAITING ARCHIVE";
		}
		return "NOT YET ARCHIVED";
	}

	private void addAttendanceArchiveFeedback()
	{
		JTextArea feedback = named(readableText(attendanceArchiveStatus), "holyEmpireAttendanceStatus");
		addAligned(feedback, 100);
	}

	private void showAdminPublishFeedback()
	{
		if (isNullOrEmpty(publishStatus))
			return;
		JTextArea feedback = named(readableText(publishStatus), "holyEmpireAdminPublishStatus");
		feedback.setForeground(SILVER);
		addAligned(feedback, 70);
	}

	private void showAdminControls()
	{
		var allowed = allowedAdminSubtabs();
		if (allowed.isEmpty())
		{
			showingAdmin = false;
			showHome();
			return;
		}
		heading("Admin Controls", 17);
		alignLeft(adminSections);
		showingAdminAttendance &= allowed.contains(AdminSubtab.ATTENDANCE);
		showingAdminPoints &= allowed.contains(AdminSubtab.POINTS);
		showingAdminChapterConfig &= allowed.contains(AdminSubtab.CHAPTER_CONFIG);
		showingAdminAnnouncements &= allowed.contains(AdminSubtab.ANNOUNCEMENTS);
		AdminSubtab active = activeAdminSubtab();
		if (!allowed.contains(active))
		{
			active = allowed.iterator().next();
			showAdminSubtab(active);
		}
		for (AdminSubtab subtab : AdminSubtab.values())
		{
			JToggleButton button = adminSubtabButtons[subtab.ordinal()];
			button.setVisible(allowed.contains(subtab));
			button.setSelected(subtab == active);
		}
		int available = allowed.size();
		fullWidth(adminSections, available * 38 + max(0, available - 1) * 6);
		addAligned(adminSections);
		addSpace(content, 11);
		if (showingAdminAttendance)
			showAttendanceControls();
		else if (showingAdminPoints)
		{
			showPointsControls();
		}
		else if (showingAdminChapterConfig)
		{
			showChapterConfigControls();
		}
		else if (showingAdminAnnouncements)
		{
			heading("Announcements", 18);
			addPublisher("Post Announcement", "announcement", announcementTitle, announcementBody,
						 "Publish Announcement");
		}
		else
		{
			heading("Broadcasts", 18);
			addPublisher("Chatbox Broadcast", "broadcast", broadcastTitle, broadcastBody,
						 "Broadcast to Plugin Users");
			addPublisher("Emergency Announcement", "emergency", emergencyTitle, emergencyBody,
						 "Send Emergency Warning");
			showEmergencyManagement();
			showAdminPublishFeedback();
		}
		setStatus("Verified officer communications", showingAdminAttendance ? "Attendance controls"
													 : showingAdminChapterConfig ? "Chapter configuration"
													 : showingAdminAnnouncements
														 ? "Announcement controls"
														 : "Broadcast controls");
	}

	private void addAdminStatus(String message)
	{
		if (!isNullOrEmpty(message))
		{
			gap(4);
			JTextArea statusText = readableText(message);
			statusText.setForeground(GOLD);
			addAligned(statusText);
		}
	}

	private void showPointsControls()
	{
		Overview ov = pointsOverview;
		String title = ov != null && !ov.chapter.isEmpty() ? "Points · " + ov.chapter : "Chapter Points";
		heading(title, 16);
		addAligned(partyButton(pointsLoading ? "Loading..." : "Refresh Points", () -> {
			if (pointsLoader != null && !pointsLoading)
			{
				pointsLoading = true;
				pointsStatus = "";
				refresh();
				pointsLoader.accept("");
			}
		}));
		addAdminStatus(pointsStatus);
		if (ov == null)
		{
			addNotice(pointsLoading ? "Loading synchronized chapter points..." : "Click Refresh Points to load chapter ledger.");
			return;
		}
		if (ov.pendingCount > 0)
		{
			gap(5);
			var promoBanner = new JPanel(new BorderLayout());
			promoBanner.setBackground(new Color(66, 52, 20));
			promoBanner.setBorder(paddedBorder(GOLD, 5, 7));
			JLabel promoLbl = styledLabel("★ " + ov.pendingCount + " member(s) pending promotion", BOLD, 12f, GOLD);
			promoBanner.add(promoLbl, CENTER);
			addAligned(promoBanner, 30);
		}

		// Award Points from Attendance Report
		gap(8);
		heading("Award Attendance Points", 14);
		if (ov.reports.isEmpty())
			addNotice("No recent archived attendance reports found for your chapter.");
		else
		{
			String[] reportLabels = new String[ov.reports.size()];
			for (int i = 0; i < ov.reports.size(); i++)
			{
				PointsClient.ReportEntry r = ov.reports.get(i);
				reportLabels[i] = "#" + r.number + " " + r.title + " (" + r.attendees + ")" + (r.awarded ? " [Awarded]" : "");
			}
			JComboBox<String> reportBox = new JComboBox<>(reportLabels);
			addAligned(reportBox, 26);
			gap(3);
			JPanel awardRow = transparentPanel(new BorderLayout(4, 0));
			JLabel ptsLbl = plainLabel("Pts:");
			ptsLbl.setForeground(SILVER);
			awardRow.add(ptsLbl, WEST);
			pointsAwardAmountField.setPreferredSize(new Dimension(48, 26));
			awardRow.add(pointsAwardAmountField, CENTER);
			awardRow.add(partyButton("Award", () -> {
				int idx = reportBox.getSelectedIndex();
				if (idx < 0 || idx >= ov.reports.size() || pointsAttendanceAwarder == null) return;
				int amt;
				try
				{
					amt = Integer.parseInt(pointsAwardAmountField.getText().trim());
				}
				catch (NumberFormatException ex)
				{
					failPointsOverview("Enter a valid point amount (1-10000).");
					return;
				}
				if (amt < 1 || amt > 10000)
				{
					failPointsOverview("Point amount must be 1-10000.");
					return;
				}
				PointsClient.ReportEntry chosen = ov.reports.get(idx);
				pointsLoading = true;
				pointsStatus = "Awarding " + amt + " pts for Report #" + chosen.number + "...";
				refresh();
				pointsAttendanceAwarder.award(chosen.number, amt, "");
			}), EAST);
			addAligned(awardRow, 28);
		}

		// Member Search & Ledger (dynamic client-side filter like clan roster)
		gap(8);
		font(pointsCountHeading, BOLD, 14f);
		pointsCountHeading.setForeground(GOLD);
		addAligned(pointsCountHeading);
		gap(4);
		addAligned(pointsSearchField, 28);
		gap(5);
		rebuildPointsMemberCards();
		addAligned(pointsMembersBox);
	}

	static List<PointsClient.MemberEntry> filterPointMembers(Overview ov, Map<String, ChapterMember> chapterRoster,
		Map<String, List<String>> roster, Map<String, String> altLinks, String needle)
	{
		if (needle.isEmpty())
			return ov.members;
		var linked = RosterIndex.memberMatcher(roster, altLinks, needle);
		List<PointsClient.MemberEntry> filtered = new ArrayList<>();
		for (PointsClient.MemberEntry member : ov.members)
		{
			String key = normalize(member.rsn);
			ChapterMember cm = chapterRoster.get(key);
			if (key.contains(needle) || linked.test(key) ||
				(cm != null && cm.alt && normalize(cm.altOf).contains(needle)))
				filtered.add(member);
		}
		return filtered;
	}

	private void rebuildPointsMemberCards()
	{
		pointsMembersBox.removeAll();
		Overview ov = pointsOverview;
		if (ov == null)
		{
			pointsCountHeading.setText("Member Points");
			repaintLayout(pointsMembersBox);
			return;
		}
		Map<String, ChapterMember> chapterRosterByKey = chapterRankIndex.getOrDefault(ov.chapter, emptyMap());
		List<PointsClient.MemberEntry> filtered = filterPointMembers(ov, chapterRosterByKey,
			members, rosterAltLinks, normalize(pointsSearchField.getText()));
		pointsCountHeading.setText("Member Points · " + filtered.size() + " / " + ov.members.size());
		if (filtered.isEmpty())
		{
			pointsMembersBox.add(readableText("No matching chapter members found."));
			repaintLayout(pointsMembersBox);
			return;
		}
		int limit = min(filtered.size(), max(pointsVisibleLimit, ov.pendingCount));
		for (int i = 0; i < limit; i++)
		{
			PointsClient.MemberEntry m = filtered.get(i);
			ChapterMember cm = chapterRosterByKey.get(normalize(m.rsn));
			JPanel card = verticalPanel();
			card.setBackground(m.promote ? new Color(62, 50, 22) : PANEL);
			card.setBorder(paddedBorder(m.promote ? GOLD : SILVER_EDGE, 5, 6));
			alignLeft(card);
			JPanel topRow = leftPanel(new BorderLayout(4, 0));
			Icon rankIc = isEmperor(m.rsn)
				? EmpireAssets.emperorIcon()
				: EmpireAssets.rankIcon(m.rawRank);
			JLabel nameLbl = styledLabel(m.rsn, BOLD, 12f, m.promote ? GOLD : TEXT);
			if (rankIc != null)
			{
				nameLbl.setIcon(rankIc);
				nameLbl.setIconTextGap(5);
			}
			topRow.add(nameLbl, CENTER);
			JLabel ptsBadge = styledLabel(m.points + " pts", BOLD, 12f, GOLD);
			topRow.add(ptsBadge, EAST);
			card.add(topRow);
			if (cm != null && cm.alt)
			{
				JLabel altLbl = altSubtitleLabel(cm.altSubtitle(), "holyEmpirePointsAltOf:" + m.rsn);
				altLbl.setBorder(createEmptyBorder(1, 0, 1, 0));
				card.add(altLbl);
			}
			String rankLine = m.promote
				? "PROMOTION READY: " + m.currentRank + " → " + m.eligibleRank
				: "Rank: " + m.currentRank;
			JLabel rkLbl = leftLabel(rankLine, m.promote ? BOLD : Font.PLAIN, 11f,
				m.promote ? new Color(255, 220, 100) : SILVER);
			card.add(rkLbl);
			addSpace(card, 4);
			JPanel btnRow = leftPanel(new GridLayout(1, 2, 4, 0));
			btnRow.add(partyButton("+ Add", () -> promptPointChange("add", m.rsn)));
			btnRow.add(partyButton("- Subtract", () -> promptPointChange("subtract", m.rsn)));
			card.add(btnRow);
			fitWidth(card);
			pointsMembersBox.add(card);
			addSpace(pointsMembersBox, 4);
		}
		if (limit < filtered.size())
		{
			int remaining = filtered.size() - limit;
			pointsMembersBox.add(partyButton("Show more (" + remaining + " remaining)", () -> {
				pointsVisibleLimit += 40;
				rebuildPointsMemberCards();
			}));
		}
		repaintLayout(pointsMembersBox);
	}

	private void promptPointChange(String action, String rsn)
	{
		if (pointsAdjuster == null) return;
		String verb = "add".equals(action) ? "Add points to " : "Subtract points from ";
		String raw = JOptionPane.showInputDialog(this, verb + rsn + " (1-10000):", "Chapter Points", PLAIN_MESSAGE);
		if (raw == null || raw.trim().isEmpty()) return;
		int amt;
		try
		{
			amt = Integer.parseInt(raw.trim());
		}
		catch (NumberFormatException ex)
		{
			failPointsOverview("Enter a valid whole number.");
			return;
		}
		if (amt < 1 || amt > 10000)
		{
			failPointsOverview("Point adjustment must be 1-10000.");
			return;
		}
		pointsLoading = true;
		pointsStatus = ("add".equals(action) ? "Adding " : "Subtracting ") + amt + " pts for " + rsn + "...";
		refresh();
		pointsAdjuster.adjust(action, rsn, amt, "");
	}

	private void showChapterConfigControls()
	{
		if (chapterConfigScrollTopPending && chapterConfigData != null)
		{
			chapterConfigScrollTopPending = false;
			scrollPanelToTop();
		}
		String chapTitle = chapterConfigData != null && !chapterConfigData.chapter.isEmpty()
			? "Chapter Config · " + chapterConfigData.chapter : "Chapter Configuration";
		heading(chapTitle, 16);
		addAligned(partyButton(chapterConfigLoading ? "Loading..." : "Refresh Config", () -> {
			if (chapterConfigLoader != null && !chapterConfigLoading)
			{
				chapterConfigLoading = true;
				chapterConfigStatus = "";
				refresh();
				chapterConfigLoader.run();
			}
		}));
		addAdminStatus(chapterConfigStatus);
		if (chapterConfigLoading && chapterConfigData == null)
		{
			addNotice("Loading your chapter configuration...");
			return;
		}

		// --- Section 1: Points System ---
		gap(6);
		heading("Points System", 15);
		cfgPointsOptIn.setOpaque(false);
		cfgPointsOptIn.setForeground(TEXT);
		addAligned(cfgPointsOptIn);

		addAligned(plainLabel("Default Rank (new members):"));
		addAligned(cfgDefaultRank, 26);

		addAligned(plainLabel("Discord Join Rank (optional):"));
		addAligned(cfgDiscordJoinRank, 26);

		gap(4);
		addAligned(plainLabel("Rank-Up Thresholds (Rank | Min Points):"));
		for (int i = 0; i < cfgRankRows.size(); i++)
		{
			final int rowIdx = i;
			JTextField[] pair = cfgRankRows.get(i);
			JPanel rowPanel = transparentPanel(new BorderLayout(3, 0));
			fullWidth(rowPanel, 26);
			JPanel fields = transparentPanel(new GridLayout(1, 2, 3, 0));
			fields.add(pair[0]);
			fields.add(pair[1]);
			rowPanel.add(fields, CENTER);
			JButton del = button("×", false);
			del.setPreferredSize(new Dimension(26, 26));
			del.setMargin(new Insets(0, 0, 0, 0));
			del.addActionListener(e -> {
				cfgRankRows.remove(rowIdx);
				refresh();
			});
			rowPanel.add(del, EAST);
			addAligned(rowPanel);
			gap(2);
		}
		JPanel rankBtns = partyRow();
		rankBtns.add(partyButton("+ Add Rank", () -> {
			cfgRankRows.add(new JTextField[] {new JTextField(""), new JTextField("0")});
			refresh();
		}));
		rankBtns.add(partyButton("Save Points", () -> {
			if (chapterPointsSaver == null) return;
			List<RankThreshold> prog = new ArrayList<>();
			for (JTextField[] pair : cfgRankRows)
			{
				String rk = pair[0].getText().trim();
				if (rk.isEmpty()) continue;
				int pts;
				try
				{
					pts = Integer.parseInt(pair[1].getText().trim());
				}
				catch (NumberFormatException ex)
				{
					failChapterConfig("Invalid point threshold for " + rk);
					return;
				}
				prog.add(new RankThreshold(rk, pts));
			}
			chapterConfigStatus = "Saving Points System...";
			refresh();
			chapterPointsSaver.save(cfgPointsOptIn.isSelected(), cfgDefaultRank.getText().trim(),
				cfgDiscordJoinRank.getText().trim(), prog);
		}));
		addAligned(rankBtns);

		addChannelSetting("Recruitment Tracking", "Recruitment Channel",
			uiText("recruitment.channel.description"),
			cfgRecruitmentChannel, () -> chapterRecruitmentSaver);
		addChannelSetting("Attendance Tracking", "Attendance Channel",
			uiText("attendance.channel.description"),
			cfgAttendanceChannel, () -> chapterAttendanceSaver);
	}

	private void addChannelSetting(String title, String label, String description,
		JTextField field, java.util.function.Supplier<Consumer<String>> saver)
	{
		gap(10);
		heading(title, 15);
		addNotice(description);
		addAligned(field, 26);
		gap(3);
		addAligned(partyButton("Save " + label, () -> {
			if (saver.get() == null) return;
			chapterConfigStatus = "Saving " + label.toLowerCase(Locale.ROOT) + "...";
			refresh();
			saver.get().accept(field.getText().trim());
		}));
	}

	private void showBans()
	{
		if (!viewingOfficer())
		{
			clearPrivateBanDirectory();
			showHome();
			return;
		}
		if (!viewingChapterBanLists())
		{
			heading("Global Ban Search", 17);
			var query = new JTextField();
			query.setName("holyEmpireGlobalBanSearch");
			query.putClientProperty("JTextField.placeholderText", "Search the global ban list");
			query.setEnabled(false);
			styleSearch(query);
			addAligned(query, 34);
			addNotice(uiText("chapter.admins.can"));
			setStatus("Chapter Admin",
					  "Global ban search only");
			return;
		}
		JButton refreshBans = namedButton(
			banDirectoryLoading ? "Loading bans..." : "Refresh ban list", true, "holyEmpireBanRefresh");
		refreshBans.setEnabled(!banDirectoryLoading);
		leftWidth(refreshBans, 36);
		refreshBans.addActionListener(e -> requestBanDirectory(true));
		addAligned(refreshBans);
		addSpace(content, 5);
		if (!banCacheFresh())
		{
			addAligned(new JLabel(banDirectoryLoading ? "Loading authorized ban lists..."
													  : "Private ban list not loaded."));
			if (banDirectoryError != null)
			{
				var error = new JTextArea(banDirectoryError);
				error.setEditable(false);
				error.setOpaque(false);
				error.setLineWrap(true);
				error.setWrapStyleWord(true);
				error.setForeground(new Color(220, 155, 130));
				addAligned(error, 85);
			}
			setStatus("Authorized officer access required", "Private ban list unavailable");
			return;
		}
		String search = banSearch.getText().trim();
		if (!search.isEmpty())
		{
			List<Entry> matches = filteredBans(null, search);
			showSearchPreview("Combined results · " + matches.size(), matches, "No matches in synchronized ban lists.",
				entry -> addBanEntry(entry, true));
		}
		else
		{
			heading("Combined chapter ban lists", 15);
			for (Chapter info : ChapterCatalog.ORDERED)
			{
				final String chapter = info.name;
				BanDirectoryClient.Chapter snapshot = banDirectory.chapters.get(chapter);
				int count = cachedBanCounts.getOrDefault(chapter, 0);
				JPanel desc = transparentVerticalPanel();
				JLabel name = styledLabel(chapter, BOLD, 12f, TEXT);
				JLabel secondary = named(new JLabel(snapshot == null ? "Not synchronized yet"
											  : count == 0	   ? "Synchronized - No Bans"
															   : (count + " synchronized bans")), "holyEmpireBanChapterStatus:" + chapter);
				styledLabel(secondary, 10f, MUTED);
				desc.add(name);
				desc.add(secondary);
				addChapterCard(info, true, desc, snapshot == null ? "—" : Integer.toString(count), null);
			}
		}
		String full = banDirectory.entries.size() + " entries from " +
					  banDirectory.chapters.size() +
					  " synchronized chapters. Private cache expires in 5 minutes.";
		setStatus(full, banDirectory.entries.size() + " synchronized bans · " +
							banDirectory.chapters.size() + " chapters");
	}

	private void showBanChapter()
	{
		if (!viewingChapterBanLists())
		{
			selectedBanChapter = null;
			showBans();
			return;
		}
		if (!banCacheFresh())
		{
			showBans();
			return;
		}
		String chapter = selectedBanChapter;
		setChapterHeading(banChapterTitle, chapter);
		BanDirectoryClient.Chapter capture = banDirectory.chapters.get(chapter);
		if (capture == null)
		{
			heading("Not synchronized", 12);
			addNotice("This chapter has not uploaded a ban list yet.");
			setStatus("No synchronized ban list for " + chapter, "Not synchronized");
			return;
		}
		List<Entry> entries =
			filteredBans(chapter, banChapterSearch.getText());
		int total = cachedBanCounts.getOrDefault(chapter, 0);
		showSearchPreview("Ban list · " + entries.size() + " / " + total, entries,
			total == 0 && banChapterSearch.getText().isEmpty() ? "Synchronized - No Bans" : "No matching bans.",
			entry -> addBanEntry(entry, false));
		setStatus(chapter + " · revision " + capture.revision + " · authorized private cache",
				  chapter + " · " + total + " bans");
	}

	/** Give all Holy Empire tooltips a consistent, boxed multiline format. */
	private static void formatHolyEmpireTooltips(Component root)
	{
		if (root instanceof JComponent)
		{
			JComponent control = (JComponent)root;
			String tooltip = control.getToolTipText();
			if (!isNullOrEmpty(tooltip) &&
				!tooltip.startsWith("<html><table width='280'"))
				control.setToolTipText(SwingTextSafety.boxedTooltip(tooltip));
		}
		if (root instanceof Container)
			for (Component child : ((Container)root).getComponents())
				formatHolyEmpireTooltips(child);
	}

	private String currentPageKey()
	{
		if (showingAdmin)
		{
			if (showingAdminAttendance) return "admin:attendance";
			if (showingAdminPoints) return "admin:points";
			if (showingAdminChapterConfig) return "admin:chapter_config";
			if (showingAdminAnnouncements) return "admin:announcements";
			return "admin:broadcasts";
		}
		if (showingEvents) return showingEventHistory ? "events:history" : "events:upcoming";
		if (showingAnnouncements) return "announcements";
		if (showingBans) return "bans:" + (nullToEmpty(selectedBanChapter));
		if (showingLfg) return "lfg:" + (nullToEmpty(selectedLfgActivity));
		if (showingParty) return "party";
		if (selectedChapter != null) return "chapter:" + selectedChapter;
		return "home";
	}

	private void addNavigationTab(JComponent tab, int x, int y, int span, Insets insets)
	{
		var constraints = new GridBagConstraints();
		constraints.gridx = x;
		constraints.gridy = y;
		constraints.gridwidth = span;
		constraints.weightx = 1.0;
		constraints.fill = GridBagConstraints.HORIZONTAL;
		constraints.insets = insets;
		navigationTabs.add(tab, constraints);
	}

	private void refresh()
	{
		final String pageKey = currentPageKey();
		final boolean pageChanged = !pageKey.equals(lastRenderedPageKey);
		lastRenderedPageKey = pageKey;
		final JViewport viewport = (JViewport)getAncestorOfClass(JViewport.class, this);
		final Point genericScrollPosition = scrollPosition(viewport, true,
			pageChanged || (showingAdmin && showingAdminChapterConfig && chapterConfigScrollTopPending));
		// Keep specialized restoration behavior, including the archive override
		// and explicit navigation resets, while sharing one viewport lookup.
		final Point eventScrollPosition = viewport != null && showingEvents && !pageChanged && attendanceArchiveScrollPosition != null
			? new Point(attendanceArchiveScrollPosition) : scrollPosition(viewport, showingEvents, pageChanged);
		final Point announcementsScrollPosition = scrollPosition(viewport, showingAnnouncements,
			announcementsNavigationResetPending);
		announcementsNavigationResetPending = false;
		final Point manualScrollPosition = scrollPosition(viewport, showingAdmin && showingAdminAttendance, false);
		final boolean partyViewportActive = showingParty || (!viewingMember() && partySnapshot != null && partySnapshot.inParty());
		final Point partyScrollPosition = scrollPosition(viewport, partyViewportActive,
			showingParty && partyNavigationResetPending);
		partyNavigationResetPending = false;
		final Point lfgScrollPosition = scrollPosition(viewport, showingLfg, lfgNavigationResetPending);
		lfgNavigationResetPending = false;
		content.removeAll();
		partyChatHistory = null;
		partyMemberUpdates.clear();
		partyRenderPending = false;
		updateEmergencyTickerVisibility();
		boolean unverified = !viewingMember();
		if (unverified)
		{
			lfgSnapshot = null;
			lfgTab.setIcon(null);
			joinedQueues.clear();
			queueCounts = new JsonObject();
			showingLfg = false;
			showingParty = false;
		}
		if (!viewingChapterBanLists() && banDirectory != null)
		{
			clearPrivateBanDirectory();
			if (viewingOfficer())
				showingBans = true;
		}
		if (!viewingOfficer() && showingBans)
			clearPrivateBanDirectory();
		navigationTabs.setVisible(!unverified);
		boolean showOfficerTab = viewingOfficer() && !unverified;
		boolean showOwnerTab = !unverified && !allowedAdminSubtabs().isEmpty();
		banListTab.setVisible(showOfficerTab);
		adminTab.setVisible(showOwnerTab);
		lfgTab.setVisible(!unverified);
		partyTab.setVisible(!unverified);
		if (!showOfficerTab && showingBans)
		{
			showingBans = false;
			selectedBanChapter = null;
			showingAnnouncements = true;
		}
		if (!showOwnerTab && showingAdmin)
		{
			showingAdmin = false;
			showingAnnouncements = true;
		}
		// The sole verification control is located below every navigation tab.
		// WOM access is independent of Discord role approval. The member
		// action connects private Discord features, never invites again.
		discordVerifyButton.setText(unverified ? "Join The Empire" : "Verify Discord");
		boolean showVerify = (!unverified || discordOnboardingCandidate) &&
							 discordConnectAction != null &&
							 (discordSessionReady == null || !discordSessionReady.getAsBoolean());
		discordVerifyButton.setVisible(showVerify);
		navigationTabs.revalidate();
		rosterTab.setSelected(!showingBans && !showingEvents && !showingAnnouncements &&
							  !showingAdmin && !showingLfg && !showingParty);
		eventsTab.setSelected(showingEvents);
		lfgTab.setSelected(showingLfg);
		partyTab.setSelected(showingParty);
		announcementsTab.setSelected(showingAnnouncements);
		banListTab.setSelected(showingBans);
		adminTab.setSelected(showingAdmin);
		String selectedHeader = unverified												? "status"
								: showingEvents || showingAnnouncements || showingAdmin || showingLfg || showingParty ? "events"
								: showingBans ? (selectedBanChapter == null ? "bans" : "banChapter")
								: selectedChapter == null ? "home"
														  : "chapter";
		((CardLayout)headerCards.getLayout()).show(headerCards, selectedHeader);
		// Size from the selected card, independent of card registration order.
		for (Component header : headerCards.getComponents())
		{
			if (header.isVisible())
			{
				headerCards.setPreferredSize(new Dimension(0, header.getPreferredSize().height));
				break;
			}
		}
		// While membership is being checked, the main content already contains
		// the loading text. Showing the footer would duplicate that message.
		status.setVisible(viewingMember() && !denied  );
		if (unverified)
			showUnavailable();
		else if (showingParty)
		{
			showParty();
		}
		else if (showingLfg)
		{
			showLfg();
		}
		else if (showingEvents)
		{
			showEvents();
		}
		else if (showingAnnouncements)
		{
			showAnnouncements();
		}
		else if (showingAdmin)
		{
			showAdminControls();
		}
		else if (showingBans && selectedBanChapter != null)
		{
			showBanChapter();
		}
		else if (showingBans)
		{
			showBans();
		}
		else if (provisionalMember)
		{
			addNotice(uiText("discord.membership.active"));
		}
		else if (selectedChapter == null)
		{
			showHome();
		}
		else
			showChapter();
		formatHolyEmpireTooltips(this);
		repaintLayout(content);
		revalidate();
		repaint();
		if (eventScrollPosition != null)
		{
			invokeLater(() -> {
				if (!showingEvents || !pageKey.equals(lastRenderedPageKey) || !isDescendingFromViewport(viewport))
					return;
				applyBoundedScroll(viewport, eventScrollPosition);
			});
		}
		restoreScroll(viewport, announcementsScrollPosition, () -> showingAnnouncements);
		restoreScroll(viewport, partyScrollPosition, () -> pageKey.equals(lastRenderedPageKey));
		restoreScroll(viewport, lfgScrollPosition, () -> showingLfg);
		restoreScroll(viewport, manualScrollPosition, () -> showingAdmin && showingAdminAttendance);
		if (genericScrollPosition != null && eventScrollPosition == null && announcementsScrollPosition == null
			&& partyScrollPosition == null && lfgScrollPosition == null && manualScrollPosition == null)
		{
			final boolean resetTop = pageChanged || (showingAdmin && showingAdminChapterConfig && chapterConfigScrollTopPending);
			Runnable applyScroll = () -> {
				if (!pageKey.equals(lastRenderedPageKey) || !isDescendingFromViewport(viewport)) return;
				viewport.revalidate();
				if (resetTop)
					viewport.setViewPosition(new Point(0, 0));
				else
					applyBoundedScroll(viewport, genericScrollPosition);
			};
			invokeLater(() -> {
				applyScroll.run();
				if (resetTop) invokeLater(applyScroll);
			});
		}
	}

	static Point scrollPosition(JViewport viewport, boolean active, boolean resetTop)
	{
		if (!active || viewport == null)
			return null;
		return resetTop ? new Point(0, 0) : viewport.getViewPosition();
	}

	private void restoreScroll(JViewport viewport, Point position, BooleanSupplier visible)
	{
		if (position != null)
		{
			invokeLater(() -> {
				if (visible.getAsBoolean() && isDescendingFromViewport(viewport))
				{
					viewport.revalidate();
					applyBoundedScroll(viewport, position);
				}
			});
		}
	}

	private static void applyBoundedScroll(JViewport viewport, Point position)
	{
		int maxX = max(0, viewport.getViewSize().width - viewport.getExtentSize().width);
		int maxY = max(0, viewport.getViewSize().height - viewport.getExtentSize().height);
		viewport.setViewPosition(new Point(
			max(0, min(position.x, maxX)), max(0, min(position.y, maxY))));
	}

	private boolean isDescendingFromViewport(JViewport viewport)
	{
		return getAncestorOfClass(JViewport.class, this) == viewport;
	}
}
