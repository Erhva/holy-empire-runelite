/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Event;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Point;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.JToggleButton;
import javax.swing.JViewport;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.PluginPanel;

/** Holy Empire home screen and one-level-deep chapter rosters. No nested scroll panes. */
public class FederationPanel extends PluginPanel
{
	private EventImageLoader eventImageLoader;

	void setEventImageLoader(EventImageLoader loader)
	{
		eventImageLoader = loader;
	}

	void closeEventImageLoader()
	{
		if (eventImageLoader != null)
		{
			eventImageLoader.close();
			eventImageLoader = null;
		}
	}

	private final FederationBanRegistry banRegistry = new FederationBanRegistry();
	private Set<String> publicBanHashes = Collections.emptySet();
	private Runnable officerSettingsOpener;
	private java.util.function.Consumer<Boolean> banDirectoryLoader;
	private volatile boolean officerSettingsRequested;
	private final JToggleButton rosterTab = HolyEmpireTheme.tab("Roster", false);
	private final JToggleButton eventsTab = HolyEmpireTheme.tab("Events", false);
	private final JToggleButton lfgTab = HolyEmpireTheme.tab("Looking for Group", false);
	private final JToggleButton partyTab = HolyEmpireTheme.tab("Party", false);
	private boolean showingParty;
	private volatile boolean showingLfg;
	private String selectedLfgActivity = "";
	private final java.util.Set<String> joinedQueues=new java.util.HashSet<>();
	private com.google.gson.JsonObject queueCounts=new com.google.gson.JsonObject();
	private net.runelite.client.game.SpriteManager partySprites;
	private net.runelite.client.game.ItemManager partyItems;
	private final JTextField partyChatInput=new JTextField();
	private JTextArea partyChatHistory;
	private volatile String visibleQueue="";
	String visibleQueue(){return showingLfg?visibleQueue:"";}
	private final java.util.Set<String> collapsedPartyMembers = new java.util.HashSet<>();
	private final java.util.Map<String, Integer> partyMemberTabs = new java.util.HashMap<>();
	private final java.util.Set<String> watchedLfgActivities = new java.util.HashSet<>();
	private java.util.function.Consumer<String> lfgWatchAction;
	private java.util.function.BooleanSupplier guestPartyReady = () -> false;
	private boolean partyNavigationResetPending;
	private boolean lfgNavigationResetPending;
	void setLfgWatchAction(java.util.function.Consumer<String> action){lfgWatchAction=action;}
	void setWatchedLfgActivities(java.util.Set<String> watched){SwingUtilities.invokeLater(()->{watchedLfgActivities.clear();if(watched!=null)watchedLfgActivities.addAll(watched);if(showingLfg)refresh();});}
	void setGuestPartyReady(java.util.function.BooleanSupplier ready){guestPartyReady=ready!=null?ready:()->false;}
	private Runnable partyChatViewedAction;
	void setPartyChatViewedAction(Runnable action){partyChatViewedAction=action;}
	private volatile boolean sidebarActivated = true;
	@Override public void onActivate()
	{
		sidebarActivated = true;
		if (isPartyChatVisible() && partyChatViewedAction != null)
		{
			partyChatViewedAction.run();
		}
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
	private ImageIcon guestPartyIcon;
	private Icon guestPartyIcon()
	{
		if (guestPartyIcon != null) return guestPartyIcon;
		try (java.io.InputStream in = FederationPanel.class.getResourceAsStream("/activity-icons/guest-party.png"))
		{
			if (in != null)
			{
				java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(in);
				if (img != null)
				{
					guestPartyIcon = new ImageIcon(img);
					return guestPartyIcon;
				}
			}
		}
		catch (java.io.IOException ignored) {}
		return HolyEmpireAssets.chapterIcon("holy-empire");
	}
	private static final Color OSRS_BAG_BG = new Color(62, 53, 41);
	private static final Color OSRS_YELLOW = new Color(255, 255, 0);
	private final java.util.Map<Integer, java.awt.image.BufferedImage> spriteImgCache = new java.util.concurrent.ConcurrentHashMap<>();
	private final java.util.Map<String, ImageIcon> scaledSpriteCache = new java.util.concurrent.ConcurrentHashMap<>();
	private final java.util.Map<Integer, String> itemNameCache = new java.util.concurrent.ConcurrentHashMap<>();
	private ImageIcon volcanicMineIcon;
	private volatile ImageIcon dagannothKingsIcon;

	private void applyItemActivityIcon(JButton button, int itemId)
	{
		if (partyItems == null)
		{
			return;
		}
		net.runelite.client.util.AsyncBufferedImage img = partyItems.getImage(itemId);
		if (img == null)
		{
			return;
		}
		Runnable apply = () -> SwingUtilities.invokeLater(() -> {
			int w = img.getWidth();
			int h = img.getHeight();
			if (w <= 0 || h <= 0) return;
			double scale = Math.min(28.0 / w, 28.0 / h);
			int nw = Math.max(1, (int) Math.round(w * scale));
			int nh = Math.max(1, (int) Math.round(h * scale));
			button.setIcon(new ImageIcon(img.getScaledInstance(nw, nh, java.awt.Image.SCALE_SMOOTH)));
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
		{
			return;
		}
		int primeId = net.runelite.client.hiscore.HiscoreSkill.DAGANNOTH_PRIME.getSpriteId();
		int supremeId = net.runelite.client.hiscore.HiscoreSkill.DAGANNOTH_SUPREME.getSpriteId();
		int rexId = net.runelite.client.hiscore.HiscoreSkill.DAGANNOTH_REX.getSpriteId();
		Runnable render = () -> {
			java.awt.image.BufferedImage prime = spriteImgCache.get(primeId);
			java.awt.image.BufferedImage supreme = spriteImgCache.get(supremeId);
			java.awt.image.BufferedImage rex = spriteImgCache.get(rexId);
			if (prime == null || supreme == null || rex == null)
			{
				return;
			}
			java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(34, 30, java.awt.image.BufferedImage.TYPE_INT_ARGB);
			java.awt.Graphics2D g = out.createGraphics();
			g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(prime, 0, 0, 20, 20, null);
			g.drawImage(supreme, 14, 0, 20, 20, null);
			g.drawImage(rex, 5, 6, 24, 24, null);
			g.dispose();
			ImageIcon ic = new ImageIcon(out);
			dagannothKingsIcon = ic;
			button.setIcon(ic);
		};
		cachedSprite(primeId, render);
		cachedSprite(supremeId, render);
		cachedSprite(rexId, render);
		render.run();
	}

	private ImageIcon volcanicMineIcon()
	{
		if (volcanicMineIcon != null) return volcanicMineIcon;
		try (java.io.InputStream in = FederationPanel.class.getResourceAsStream("/activity-icons/volcanic-mine.png"))
		{
			if (in != null)
			{
				java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(in);
				if (img != null)
				{
					volcanicMineIcon = new ImageIcon(img);
					return volcanicMineIcon;
				}
			}
		}
		catch (java.io.IOException ignored) {}
		return null;
	}

	private java.awt.image.BufferedImage cachedSprite(int spriteId, Runnable onLoaded)
	{
		if (spriteId < 0) return null;
		java.awt.image.BufferedImage cached = spriteImgCache.get(spriteId);
		if (cached != null) return cached;
		if (partySprites != null)
		{
			partySprites.getSpriteAsync(spriteId, 0, img -> {
				if (img != null)
				{
					spriteImgCache.put(spriteId, img);
					if (onLoaded != null) SwingUtilities.invokeLater(onLoaded);
				}
			});
		}
		return null;
	}

	private void applyCachedSprite(javax.swing.AbstractButton target, int spriteId)
	{
		java.awt.image.BufferedImage img = cachedSprite(spriteId, () -> {
			java.awt.image.BufferedImage loaded = spriteImgCache.get(spriteId);
			if (loaded != null) target.setIcon(new ImageIcon(loaded));
		});
		if (img != null) target.setIcon(new ImageIcon(img));
	}

	private void applyCachedSprite(JLabel target, int spriteId, int size)
	{
		String key = spriteId + ":" + size;
		ImageIcon scaled = scaledSpriteCache.get(key);
		if (scaled != null)
		{
			target.setIcon(scaled);
			return;
		}
		java.awt.image.BufferedImage img = cachedSprite(spriteId, () -> {
			java.awt.image.BufferedImage loaded = spriteImgCache.get(spriteId);
			if (loaded != null)
			{
				ImageIcon ic = size > 0
					? new ImageIcon(loaded.getScaledInstance(size, size, java.awt.Image.SCALE_SMOOTH))
					: new ImageIcon(loaded);
				scaledSpriteCache.put(key, ic);
				target.setIcon(ic);
			}
		});
		if (img != null)
		{
			ImageIcon ic = size > 0
				? new ImageIcon(img.getScaledInstance(size, size, java.awt.Image.SCALE_SMOOTH))
				: new ImageIcon(img);
			scaledSpriteCache.put(key, ic);
			target.setIcon(ic);
		}
	}
	private net.runelite.client.callback.ClientThread partyClientThread;
	private int barbarianIcon=-1,pestIcon=-1;
	void setMinigameIcons(int ba,int pc)
	{
		SwingUtilities.invokeLater(()->{barbarianIcon=ba;pestIcon=pc;if(showingLfg&&selectedLfgActivity.isEmpty())refresh();});
	}
	void setPartyAssets(net.runelite.client.game.SpriteManager sprites,net.runelite.client.game.ItemManager items,net.runelite.client.callback.ClientThread thread){partySprites=sprites;partyItems=items;partyClientThread=thread;}
	private int queueCount(String id){return queueCounts.has(id)?queueCounts.get(id).getAsInt():0;}
	private javax.swing.Icon inviteBadge(int count)
	{
		java.awt.image.BufferedImage img=new java.awt.image.BufferedImage(16,16,java.awt.image.BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D g=img.createGraphics();g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(205,35,45));g.fillOval(0,0,16,16);g.setColor(Color.WHITE);g.setFont(new Font("SansSerif",Font.BOLD,10));
		String n=Integer.toString(count);g.drawString(n,(16-g.getFontMetrics().stringWidth(n))/2,12);g.dispose();return new ImageIcon(img);
	}
	private void activityIcon(JButton button,HolyEmpireLfgClient.Activity activity)
	{
		String key=activity.id.toUpperCase(Locale.ROOT);
		switch(activity.id)
		{
			case "gwd_graardor":key="GENERAL_GRAARDOR";break;
			case "gwd_zilyana":key="COMMANDER_ZILYANA";break;
			case "gwd_kree_arra":key="KREEARRA";break;
			case "gwd_kril_tsutsaroth":key="KRIL_TSUTSAROTH";break;
			case "hueycoatl":key="THE_HUEYCOATL";break;
			case "royal_titans":key="THE_ROYAL_TITANS";break;
			case "guardians_of_the_rift":key="RIFTS_CLOSED";break;
			case "barbarian_assault":case "pest_control":
				int sprite=activity.id.equals("barbarian_assault")?barbarianIcon:pestIcon;
				if(sprite<0)sprite=net.runelite.api.SpriteID.MAP_ICON_MINIGAME;
				if(partySprites!=null)partySprites.getSpriteAsync(sprite,0,img->{if(img!=null)SwingUtilities.invokeLater(()->button.setIcon(new ImageIcon(img.getScaledInstance(29,29,java.awt.Image.SCALE_SMOOTH))));});
				return;
			case "chambers_of_xeric_cm":key="CHAMBERS_OF_XERIC_CHALLENGE_MODE";break;
			case "theatre_of_blood_hard":key="THEATRE_OF_BLOOD_HARD_MODE";break;
			case "theatre_of_blood_entry":key="THEATRE_OF_BLOOD";break;
			case "tombs_of_amascut_expert":key="TOMBS_OF_AMASCUT_EXPERT";break;
			case "tombs_of_amascut_entry":key="TOMBS_OF_AMASCUT";break;
			case "dagannoth_kings":
				applyDagannothKingsIcon(button);
				return;
			case "volcanic_mine":
				ImageIcon vmIc = volcanicMineIcon();
				if (vmIc != null) { button.setIcon(vmIc); return; }
				key="MINING";break;
			case "shield_of_arrav":
				applyItemActivityIcon(button, net.runelite.api.ItemID.SHIELD_OF_ARRAV);
				return;
			case "heroes_quest":
				applyItemActivityIcon(button, net.runelite.api.ItemID.PETES_CANDLESTICK);
				return;
		}
		try
		{
			int sprite=net.runelite.client.hiscore.HiscoreSkill.valueOf(key).getSpriteId();
			if(partySprites!=null && sprite>=0)partySprites.addSpriteTo(button,sprite,0);
		}catch(IllegalArgumentException ignored){}
	}
	private HolyEmpireLfgClient.Snapshot lfgSnapshot;
	private String lfgStatus = "Select an activity to see available members.";
	private boolean lfgStatusIsError;
	private long lfgErrorExpiresAtMs;
	private javax.swing.Timer lfgErrorClearTimer;
	private final java.util.Map<String, String> activityRequirementBlocks = new java.util.HashMap<>();
	private String lastRenderedPageKey = "";
	private boolean chapterConfigScrollTopPending;

	void setActivityRequirementBlock(String activityId, String message)
	{
		if (activityId == null || activityId.isEmpty()) return;
		final String clean = message == null ? "" : message;
		SwingUtilities.invokeLater(() -> {
			String prev = activityRequirementBlocks.getOrDefault(activityId, "");
			if (clean.isEmpty()) activityRequirementBlocks.remove(activityId);
			else activityRequirementBlocks.put(activityId, clean);
			if (!prev.equals(clean) && showingLfg && activityId.equals(selectedLfgActivity))
			{
				refresh();
			}
		});
	}

	private void scrollPanelToTop()
	{
		SwingUtilities.invokeLater(() -> {
			JViewport viewport = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, this);
			if (viewport != null)
			{
				viewport.setViewPosition(new Point(0, 0));
			}
		});
	}
	private String detectedQuestGang = "";
	private String manualQuestGang = "";

	void setDetectedQuestGang(String gang)
	{
		final String clean = gang == null ? "" : gang;
		SwingUtilities.invokeLater(() -> {
			if (!clean.equals(detectedQuestGang))
			{
				detectedQuestGang = clean;
				if (showingLfg) refresh();
			}
		});
	}

	String selectedQuestGang()
	{
		return !detectedQuestGang.isEmpty() ? detectedQuestGang : manualQuestGang;
	}
	private java.util.function.BiConsumer<String, String> lfgAction;
	private java.util.function.BooleanSupplier lfgSessionReady = () -> false;
	@FunctionalInterface interface PartyAction { void accept(String action,String value,String text); }
	private PartyAction partyAction;
	private HolyEmpirePartyClient.Snapshot partySnapshot;
	private String partyStatus="";
	void setPartyAction(PartyAction action){partyAction=action;}
	void clearParty()
	{
		SwingUtilities.invokeLater(() -> {
			partySnapshot=null;partyStatus="";partyTab.setText("Party");partyTab.setIcon(null);lfgTab.setIcon(null);joinedQueues.clear();collapsedPartyMembers.clear();partyMemberTabs.clear();queueCounts=new com.google.gson.JsonObject();partyChatInput.setText("");
			if(showingParty || showingLfg)refresh();
		});
	}
	void displayParty(HolyEmpirePartyClient.Snapshot result,String action,java.util.function.BooleanSupplier current)
	{
		SwingUtilities.invokeLater(() -> {
			if(!current.getAsBoolean())return;
			boolean changed=partySnapshot==null||!partySnapshot.signature.equals(result.signature);
			boolean queuesChanged=!queueCounts.equals(result.counts)||!joinedQueues.equals(result.joined);
			joinedQueues.clear();joinedQueues.addAll(result.joined);queueCounts=result.counts;
			int prevInvites=partySnapshot==null?0:partySnapshot.invites.size();
			boolean invitesChanged=prevInvites!=result.invites.size();
			partySnapshot=result;
			int totalPending=result.totalPendingCount();
			lfgTab.setIcon(null);
			lfgTab.setToolTipText("Browse activity queues.");
			partyTab.setIcon(totalPending==0?null:inviteBadge(totalPending));
			partyTab.setIconTextGap(4);
			partyTab.setText("Party");
			partyTab.setToolTipText(totalPending==0?"Manage your current party.":totalPending+" pending party invitations / requests");
			if(showingLfg&&(queuesChanged||invitesChanged))
			{
				if("accept".equals(action)){selectedLfgActivity="";lfgSnapshot=null;}
				refresh();
			}
			if(!action.isEmpty()&&!"poll".equals(action))
			{
				switch(action)
				{
					case "invite":partyStatus="";if(showingLfg){lfgStatus="Invitation sent.";refresh();}break;
					case "message":partyStatus="Message sent.";break;
					case "party_chat":partyStatus="";partyChatInput.setText("");break;
					case "create":partyStatus="Party created.";break;
					case "join":case "accept":partyStatus="Joined party.";break;
					case "leave":partyStatus="Left party.";break;
					case "decline":partyStatus="Invitation declined.";break;
					case "kick":partyStatus="Member removed.";break;
					case "block":partyStatus="Contact blocked for this session.";break;
					case "request_join":partyStatus="Join request sent.";break;
					case "accept_request":partyStatus="Join request accepted.";break;
					case "decline_request":partyStatus="Join request declined.";break;
					case "set_activity":partyStatus="";break;
					default:partyStatus="";
				}
				if(showingLfg&&!partyStatus.isEmpty()){lfgStatus=partyStatus;refresh();}
			}
			partyTab.setText("Party");
			if(isPartyChatVisible()&&partyChatViewedAction!=null)partyChatViewedAction.run();
			boolean guestViewingParty=!viewingMember()&&(result.inParty()||"leave".equals(action)||"join".equals(action));
			boolean activePartyView=showingParty||guestViewingParty;
			if(partyChatHistory!=null&&activePartyView){String chat=String.join("\n",result.chat);if(!chat.equals(partyChatHistory.getText())){partyChatHistory.setText(chat);}}
			if(activePartyView&&(changed||!action.isEmpty())&&!partyChatInput.hasFocus())refresh();
			else if(activePartyView&&"party_chat".equals(action))refresh();
		});
	}
	void failParty(String message)
	{
		SwingUtilities.invokeLater(() -> {
			partyStatus=message==null?"Party unavailable.":message;
			if(showingLfg){lfgStatus=partyStatus;refresh();}
			else if(showingParty||!viewingMember())refresh();
		});
	}
	private java.util.function.BooleanSupplier telemetryConsentCheck;
	private Runnable telemetryConsentAccept;

	void setTelemetryConsentHandlers(java.util.function.BooleanSupplier check, Runnable accept)
	{
		this.telemetryConsentCheck = check;
		this.telemetryConsentAccept = accept;
	}

	private boolean ensureTelemetryConsent()
	{
		if (telemetryConsentCheck != null && telemetryConsentCheck.getAsBoolean())
		{
			return true;
		}
		int choice = JOptionPane.showConfirmDialog(
			this,
			"Listing in LFG or joining/requesting a party shares your RSN, chapter, activity stats, "
				+ "world, combat level, inventory, equipment, active and unlocked prayers, run energy, "
				+ "special attack energy, spellbook, and skill levels with Holy Empire services "
				+ "(live party state is shared with current party members only). "
				+ "This confirmation is saved once per account. Continue?",
			"LFG & Party Sharing",
			JOptionPane.YES_NO_OPTION);
		if (choice != JOptionPane.YES_OPTION)
		{
			return false;
		}
		if (telemetryConsentAccept != null)
		{
			telemetryConsentAccept.run();
		}
		return true;
	}

	private void partyCommand(String action,String value,String text)
	{
		if(partyAction==null)return;
		if("invite".equals(action)&&text!=null&&!text.isEmpty())
		{
			String reqBlock=activityRequirementBlocks.getOrDefault(text,"");
			if(!reqBlock.isEmpty()){failLfg(reqBlock);return;}
		}
		boolean needsConsent = "create".equals(action) || "join".equals(action)
			|| "accept".equals(action) || "request_join".equals(action)
			|| ("invite".equals(action) && (partySnapshot == null || !partySnapshot.inParty()));
		if (needsConsent && !ensureTelemetryConsent())
		{
			return;
		}
		partyAction.accept(action,value,text);
	}
	private final net.runelite.client.game.SkillIconManager lfgIcons = new net.runelite.client.game.SkillIconManager();

	void setLfgAction(java.util.function.BiConsumer<String, String> action,
		java.util.function.BooleanSupplier sessionReady)
	{
		lfgAction = action;
		lfgSessionReady = sessionReady == null ? () -> false : sessionReady;
	}

	void displayLfg(HolyEmpireLfgClient.Snapshot result)
	{
		SwingUtilities.invokeLater(() -> {
			if(result==null || !verified)return;
			if(result.joinedIds!=null){joinedQueues.clear();joinedQueues.addAll(result.joinedIds);queueCounts=result.counts;}
			else if(result.joined())joinedQueues.add(result.activity.id);else joinedQueues.remove(result.activity.id);
			if(selectedLfgActivity.equals(result.activity.id))
			{
				lfgSnapshot=result;
				if(!lfgStatusIsError || System.currentTimeMillis() >= lfgErrorExpiresAtMs)
				{
					lfgStatus=null;
					lfgStatusIsError=false;
					lfgErrorExpiresAtMs=0L;
				}
			}
			if(showingLfg)refresh();
		});
	}

	void failLfg(String message)
	{
		SwingUtilities.invokeLater(() -> {
			lfgStatus = message == null ? "Looking for Group is unavailable." : message;
			lfgStatusIsError = true;
			final long expiresAt = System.currentTimeMillis() + 60_000L;
			lfgErrorExpiresAtMs = expiresAt;
			if (lfgErrorClearTimer != null)
			{
				lfgErrorClearTimer.stop();
			}
			lfgErrorClearTimer = new javax.swing.Timer(60_000, evt -> {
				if (lfgStatusIsError && lfgErrorExpiresAtMs == expiresAt)
				{
					lfgStatus = null;
					lfgStatusIsError = false;
					lfgErrorExpiresAtMs = 0L;
					if (showingLfg) refresh();
				}
			});
			lfgErrorClearTimer.setRepeats(false);
			lfgErrorClearTimer.start();
			if (showingLfg) refresh();
		});
	}

	private final JToggleButton banListTab = HolyEmpireTheme.tab("Ban List", true);
	private final JToggleButton announcementsTab = HolyEmpireTheme.tab("Announcements", false);
	private final JToggleButton adminTab = HolyEmpireTheme.tab("Admin Controls", true);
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
	private final JToggleButton adminBroadcastsTab = HolyEmpireTheme.tab("Broadcasts", true);
	private final JToggleButton adminAnnouncementsTab = HolyEmpireTheme.tab("Announcements", true);
	private final JToggleButton adminAttendanceTab = HolyEmpireTheme.tab("Attendance", true);
	private final JToggleButton adminPointsTab = HolyEmpireTheme.tab("Points", true);
	private final JToggleButton adminChapterConfigTab = HolyEmpireTheme.tab("Chapter Config", true);
	private final JPanel adminSections = new JPanel();
	private boolean showingAdminAttendance = true;
	private boolean showingAdminPoints;
	private boolean pointsEligible;
	private HolyEmpirePointsClient.Overview pointsOverview;
	private String pointsStatus = "";
	private boolean pointsLoading;
	private final JTextField pointsSearchField = new JTextField();
	private final JPanel pointsMembersBox = new JPanel();
	private final JLabel pointsCountHeading = new JLabel();
	private int pointsVisibleLimit = 30;
	private final Timer pointsSearchTimer = new Timer(120, e -> {
		pointsVisibleLimit = 30;
		rebuildPointsMemberCards();
	});
	private final JTextField pointsAwardAmountField = new JTextField("1");
	private java.util.function.Consumer<String> pointsLoader;
	@FunctionalInterface interface PointsAdjuster { void adjust(String action, String rsn, int amount, String query); }
	@FunctionalInterface interface PointsAttendanceAwarder { void award(String reportNumber, int amount, String query); }
	private PointsAdjuster pointsAdjuster;
	private PointsAttendanceAwarder pointsAttendanceAwarder;

	void setPointsHandlers(java.util.function.Consumer<String> loader, PointsAdjuster adjuster,
		PointsAttendanceAwarder awarder)
	{
		pointsLoader = loader;
		pointsAdjuster = adjuster;
		pointsAttendanceAwarder = awarder;
	}

	void setPointsEligible(boolean eligible)
	{
		SwingUtilities.invokeLater(() -> {
			boolean changed = pointsEligible != eligible;
			pointsEligible = eligible;
			if (!eligible)
			{
				pointsOverview = null;
				pointsStatus = "";
				pointsLoading = false;
				showingAdminPoints = false;
			}
			if (changed) refresh();
		});
	}

	void displayPointsOverview(HolyEmpirePointsClient.Overview overview)
	{
		SwingUtilities.invokeLater(() -> {
			pointsLoading = false;
			pointsOverview = overview;
			pointsStatus = overview != null && !overview.message.isEmpty() ? overview.message : "";
			if (overview != null && overview.pendingCount > 0)
			{
				adminPointsTab.setText("Points (" + overview.pendingCount + ")");
			}
			else
			{
				adminPointsTab.setText("Points");
			}
			if (showingAdmin && showingAdminPoints) refresh();
		});
	}

	void failPointsOverview(String message)
	{
		SwingUtilities.invokeLater(() -> {
			pointsLoading = false;
			pointsStatus = message == null ? "Chapter points unavailable." : message;
			if (showingAdmin && showingAdminPoints) refresh();
		});
	}

	private boolean showingAdminChapterConfig;
	private boolean chapterConfigEligible;
	private HolyEmpireChapterConfigClient.Config chapterConfigData;
	private String chapterConfigStatus = "";
	private boolean chapterConfigLoading;
	private final javax.swing.JCheckBox cfgPointsOptIn = new javax.swing.JCheckBox("Enable Points System");
	private final JTextField cfgDefaultRank = new JTextField();
	private final JTextField cfgDiscordJoinRank = new JTextField();
	private final java.util.List<JTextField[]> cfgRankRows = new java.util.ArrayList<>();
	private final JTextField cfgRecruitmentChannel = new JTextField();
	private final JTextField cfgAttendanceChannel = new JTextField();
	private Runnable chapterConfigLoader;
	@FunctionalInterface interface ChapterPointsSaver
	{
		void save(boolean optedIn, String defaultRank, String discordJoinRank,
			java.util.List<HolyEmpireChapterConfigClient.RankThreshold> progression);
	}
	private ChapterPointsSaver chapterPointsSaver;
	private java.util.function.Consumer<String> chapterRecruitmentSaver;
	private java.util.function.Consumer<String> chapterAttendanceSaver;

	void setChapterConfigHandlers(Runnable loader, ChapterPointsSaver pointsSaver,
		java.util.function.Consumer<String> recruitmentSaver,
		java.util.function.Consumer<String> attendanceSaver)
	{
		chapterConfigLoader = loader;
		chapterPointsSaver = pointsSaver;
		chapterRecruitmentSaver = recruitmentSaver;
		chapterAttendanceSaver = attendanceSaver;
	}

	void setChapterConfigEligible(boolean eligible)
	{
		SwingUtilities.invokeLater(() -> {
			boolean changed = chapterConfigEligible != eligible;
			chapterConfigEligible = eligible;
			if (!eligible)
			{
				chapterConfigData = null;
				chapterConfigStatus = "";
				chapterConfigLoading = false;
				showingAdminChapterConfig = false;
			}
			if (changed) refresh();
		});
	}

	void displayChapterConfig(HolyEmpireChapterConfigClient.Config cfg, String statusMsg)
	{
		SwingUtilities.invokeLater(() -> {
			chapterConfigLoading = false;
			chapterConfigData = cfg;
			chapterConfigStatus = statusMsg == null ? "" : statusMsg;
			if (cfg != null)
			{
				cfgPointsOptIn.setSelected(cfg.pointsOptedIn);
				cfgDefaultRank.setText(cfg.defaultRank);
				cfgDiscordJoinRank.setText(cfg.discordJoinRank);
				cfgRankRows.clear();
				for (HolyEmpireChapterConfigClient.RankThreshold rt : cfg.progression)
				{
					cfgRankRows.add(new JTextField[] {
						new JTextField(rt.rank),
						new JTextField(Integer.toString(rt.minimumPoints))
					});
				}
				cfgRecruitmentChannel.setText(cfg.recruitmentChannelId);
				cfgAttendanceChannel.setText(cfg.attendanceChannelId);
			}
			cfgDefaultRank.setCaretPosition(0);
			cfgDiscordJoinRank.setCaretPosition(0);
			cfgRecruitmentChannel.setCaretPosition(0);
			cfgAttendanceChannel.setCaretPosition(0);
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
		SwingUtilities.invokeLater(() -> {
			chapterConfigLoading = false;
			chapterConfigStatus = message == null ? "Chapter configuration unavailable." : message;
			if (showingAdmin && showingAdminChapterConfig) refresh();
		});
	}
	private boolean attendanceEligible;
	private volatile boolean attendanceEligibilityRequested;
	private HolyEmpireAttendanceTracker.Report attendanceReport;
	private String attendanceArchiveStatus;
	private String attendanceCopyStatus;
	private String attendanceTitleError;
	private boolean attendanceSaved;
	private Point attendanceArchiveScrollPosition;
	private int attendanceNumber;
	private int lastManualReportNumber;
	private boolean showingManualAttendanceHistory;
	private Runnable manualAttendanceHistoryLoader;
	private String manualAttendanceHistoryStatus;
	private java.util.List<HolyEmpireAttendanceReportClient.ManualEntry> manualAttendanceHistory =
		java.util.Collections.emptyList();

	void setManualAttendanceHistoryLoader(Runnable loader)
	{
		manualAttendanceHistoryLoader = loader;
	}

	void displayManualAttendanceHistory(java.util.List<HolyEmpireAttendanceReportClient.ManualEntry> reports)
	{
		SwingUtilities.invokeLater(() -> {
			if (!viewingAttendance()) return;
			manualAttendanceHistory = new java.util.ArrayList<>(reports);
			manualAttendanceHistoryStatus = null;
			if (showingAdmin && showingAdminAttendance && showingManualAttendanceHistory) refresh();
		});
	}

	void setManualAttendanceHistoryStatus(String message)
	{
		SwingUtilities.invokeLater(() -> {
			if (!viewingAttendance()) return;
			manualAttendanceHistoryStatus = message;
			if (showingAdmin && showingAdminAttendance && showingManualAttendanceHistory) refresh();
		});
	}

	private HolyEmpireAttendanceCumulative.Previous attendancePrior;
	private DiscordEventsClient.Event trackedAttendanceEvent;
	@FunctionalInterface
	interface AttendanceHistoryAction {
		void copy(String eventId);
	}
	private AttendanceHistoryAction attendanceHistoryAction;
	private Runnable attendanceHistoryLoader;
	private java.util.Map<String, Integer> eventAttendanceNumbers =
		java.util.Collections.emptyMap();
	private final JLabel announcementCounter = SwingTextSafety.plainLabel("0 / 350");
	private final JTextField attendanceTitle = new JTextField();
	private final JSpinner attendanceMinimumMinutes = new JSpinner(attendanceMinimumModel());
	private boolean attendanceMinimumInitialized;
	private java.util.function.IntConsumer attendanceMinimumChanged;
	@FunctionalInterface
	interface AttendanceStartAction {
		void start(String id, String scope, String chapter, String title);
	}
	private AttendanceStartAction attendanceStart;
	private Runnable attendanceStop;
	private Runnable attendanceSave;
	private Runnable attendancePause;

	void setAttendanceHistoryAction(AttendanceHistoryAction action)
	{
		attendanceHistoryAction = action;
	}

	void setAttendanceHistoryLoader(Runnable loader)
	{
		attendanceHistoryLoader = loader;
	}

	void displayAttendanceHistoryNumbers(java.util.Map<String, Integer> numbers)
	{
		final java.util.Map<String, Integer> safe = new java.util.LinkedHashMap<>(numbers);
		SwingUtilities.invokeLater(() -> {
			eventAttendanceNumbers = java.util.Collections.unmodifiableMap(safe);
			if (showingEvents && showingEventHistory)
				refresh();
		});
	}

	void displayAttendancePrior(String reportId, HolyEmpireAttendanceCumulative.Previous prior)
	{
		if (prior == null) return;
		SwingUtilities.invokeLater(() -> {
			if (attendanceReport != null && attendanceReport.running &&
				attendanceReport.reportId.equals(reportId) &&
				attendanceReport.eventId.equals(prior.eventId))
			{
				attendancePrior = prior;
				attendanceNumber = prior.number;
				if (showingEvents || (showingAdmin && showingAdminAttendance))
					refresh();
			}
		});
	}

	void setAttendanceNumber(String reportId, int number)
	{
		SwingUtilities.invokeLater(() -> {
			if (attendanceReport != null && attendanceReport.reportId.equals(reportId))
			{
				attendanceNumber = number;
				if (showingEvents || (showingAdmin && showingAdminAttendance))
					refresh();
			}
		});
	}

	long attendanceEventEndMillis(String id)
	{
		if (trackedAttendanceEvent != null && id.equals(trackedAttendanceEvent.id) &&
			trackedAttendanceEvent.end != null)
			return trackedAttendanceEvent.end.toEpochMilli();
		for (DiscordEventsClient.Event event :
			 eventFeed == null ? java.util.Collections.<DiscordEventsClient.Event>emptyList()
							   : eventFeed.events)
			if (event.id.equals(id) && event.end != null)
				return event.end.toEpochMilli();
		for (DiscordEventsClient.Event event : chapterEventFeed)
			if (event.id.equals(id) && event.end != null)
				return event.end.toEpochMilli();
		return 0L;
	}

	static String discordAttendanceCodeBlock(String text)
	{
		if (text == null || text.isEmpty())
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
		if (text == null || text.isEmpty())
			return;
		try
		{
			java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
				new java.awt.datatransfer.StringSelection(text), null);
			attendanceCopyStatus = "Attendance copied to clipboard.";
		}
		catch (java.awt.HeadlessException | IllegalStateException error)
		{
			attendanceCopyStatus = "Clipboard unavailable in this desktop session.";
		}
		if (showingEvents || (showingAdmin && showingAdminAttendance))
			refresh();
	}

	void copyArchivedAttendanceText(String content)
	{
		SwingUtilities.invokeLater(() -> {
			if (showingManualAttendanceHistory) manualAttendanceHistoryStatus = null;
			copyAttendanceList(content);
		});
	}

	void setAttendanceHistoryStatus(String message)
	{
		SwingUtilities.invokeLater(() -> {
			if (showingAdmin && showingAdminAttendance && showingManualAttendanceHistory)
			{
				manualAttendanceHistoryStatus = message;
				refresh();
			}
			else
			{
				attendanceArchiveStatus = message;
				if (showingEvents) refresh();
			}
		});
	}

	void setAttendanceActions(AttendanceStartAction start, Runnable stop, Runnable save)
	{
		setAttendanceActions(start, stop, save, null);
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
		JViewport currentViewport = (JViewport)SwingUtilities.getAncestorOfClass(
			JViewport.class, this);
		if (currentViewport != null)
			attendanceArchiveScrollPosition = new Point(currentViewport.getViewPosition());
	}

	void attendanceArchivedAndReset(boolean returnToEvents)
	{
		attendanceArchivedAndReset(returnToEvents, 0);
	}

	void attendanceArchivedAndReset(boolean returnToEvents, int confirmedNumber)
	{
		SwingUtilities.invokeLater(() -> {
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
				SwingUtilities.invokeLater(() -> {
					JViewport viewport = (JViewport)SwingUtilities.getAncestorOfClass(
						JViewport.class, this);
					if (viewport == null || !showingEvents)
						return;
					viewport.revalidate();
					int maxY = Math.max(0,
						viewport.getViewSize().height - viewport.getExtentSize().height);
					viewport.setViewPosition(new Point(keep.x,
						Math.max(0, Math.min(keep.y, maxY))));
				});
			}
		});
	}

	void displayAttendance(HolyEmpireAttendanceTracker.Report report, String message, boolean saved)
	{
		SwingUtilities.invokeLater(() -> {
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
			if ((showingAdmin && showingAdminAttendance) || showingEvents)
				refresh();
		});
	}

	void setAttendanceEligible(boolean permitted)
	{
		if (attendanceEligibilityRequested == permitted)
			return;
		attendanceEligibilityRequested = permitted;
		SwingUtilities.invokeLater(() -> {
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
			if (verified)
				refresh();
		});
	}

	private volatile boolean adminEligibleRequested;
	private boolean adminEligible;
	private String communicationsError;
	private String publishStatus;
	@FunctionalInterface
	interface PublishAction {
		void send(String kind, String title, String body);
	}
	private PublishAction publishAction;
	@FunctionalInterface
	interface ScopedBroadcastAction {
		void send(String kind, String title, String body, String audience);
	}
	private ScopedBroadcastAction scopedBroadcastAction;
	private final JComboBox<String> broadcastAudience =
		new JComboBox<>(new String[] {"Chapter Command", "All Admins", "Empire-Wide"});
	@FunctionalInterface
	interface PublishWithLinkAction {
		void send(String kind, String title, String body, String url);
	}
	@FunctionalInterface
	interface ManageAnnouncementAction {
		void send(String action, long id, String title, String body, String url);
	}
	private PublishWithLinkAction publishWithLinkAction;
	private ManageAnnouncementAction manageAnnouncementAction;
	private java.util.function.Consumer<String> emergencyAction;
	// Separate announcement powers from broadcast and emergency powers.
	private java.util.function.BooleanSupplier ownerSessionReady;
	private java.util.function.BooleanSupplier broadcastSessionReady;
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
	private Runnable eventsLoader;
	private DiscordEventsClient.Snapshot eventFeed;
	// A successful Empire feed is authoritative. Never resurrect a deleted
	// Empire event merely because attendance previously cached its details.
	// Null until the first successful fetch; temporary network errors must not
	// erase previously displayed events.
	private java.util.Set<String> authoritativeEmpireEventIds;
	private final java.util.Map<String, DiscordEventsClient.Event> attendanceKnownEvents =
		new java.util.LinkedHashMap<>();
	// Successful chapter reads are authoritative. Attendance history must not
	// resurrect an event that the server has since deleted or canceled.
	private final java.util.Map<String, java.util.Set<String>> authoritativeChapterEventIds =
		new java.util.LinkedHashMap<>();
	private volatile java.util.List<String> attendanceStatusIds = java.util.Collections.emptyList();
	private java.util
		.Map<String, HolyEmpireAttendanceEventStatusClient.State> attendanceServerStates =
		java.util.Collections.emptyMap();
	private long attendanceStatusesFetchedAt;

	java.util.List<String> attendanceVisibleEventIds()
	{
		return attendanceStatusIds;
	}

	void displayAttendanceServerStates(
		java.util.Map<String, HolyEmpireAttendanceEventStatusClient.State> states)
	{
		final java.util.Map<String, HolyEmpireAttendanceEventStatusClient.State> safe =
			new java.util.LinkedHashMap<>(states);
		SwingUtilities.invokeLater(() -> {
			attendanceServerStates = java.util.Collections.unmodifiableMap(safe);
			attendanceStatusesFetchedAt = System.currentTimeMillis();
			java.util.List<DiscordEventsClient.Event> discovered = new java.util.ArrayList<>();
			for (java.util.Map.Entry<String, HolyEmpireAttendanceEventStatusClient.State> item :
				 safe.entrySet())
			{
				HolyEmpireAttendanceEventStatusClient.State state = item.getValue();
				DiscordEventsClient.Event previous = attendanceKnownEvents.get(item.getKey());
				if ((state.trackerActive() || state.endedAt > 0) && !state.scope.isEmpty() &&
					!state.title.isEmpty() && state.startsAt > 0 &&
					(previous == null || previous.end == null && state.endedAt > 0))
				{
					java.time.Instant started = java.time.Instant.ofEpochSecond(state.startsAt);
					long effective = state.endedAt > 0		  ? state.endedAt
									 : state.scheduledEnd > 0 ? state.scheduledEnd
															  : state.startsAt + 86400;
					discovered.add(new DiscordEventsClient.Event(
						state.scope, state.chapter, item.getKey(), state.title, "",
						state.trackerActive() ? "active" : "completed", state.location, started,
						java.time.Instant.ofEpochSecond(Math.max(effective, state.startsAt + 1)),
						state.url));
				}
			}
			if (!discovered.isEmpty())
				rememberEvents(discovered);
			if (showingEvents)
				refresh();
		});
	}

	private boolean trackingEvent(String id)
	{
		HolyEmpireAttendanceEventStatusClient.State state = attendanceServerStates.get(id);
		return (state != null && state.trackerActive() &&
				System.currentTimeMillis() - attendanceStatusesFetchedAt < 120_000L) ||
			(attendanceReport != null && attendanceReport.running &&
			 id.equals(attendanceReport.eventId));
	}

	private boolean absentFromAuthoritativeChapterFeed(DiscordEventsClient.Event event)
	{
		if (event == null || !"chapter".equals(event.scope))
			return false;
		java.util.Set<String> current = authoritativeChapterEventIds.get(event.chapter);
		return current != null && !current.contains(event.id);
	}

	private boolean absentFromAuthoritativeEventFeed(DiscordEventsClient.Event event)
	{
		return event != null && (
			("empire".equals(event.scope) && authoritativeEmpireEventIds != null &&
			 !authoritativeEmpireEventIds.contains(event.id)) ||
			absentFromAuthoritativeChapterFeed(event));
	}

	/** Active or completed attendance is still meaningful after Discord retires
	 * a scheduled event. Do not mistake that history for a deleted event. */
	private boolean retainAbsentEmpireAttendance(DiscordEventsClient.Event event)
	{
		if (event == null || !"empire".equals(event.scope))
			return false;
		if (trackingEvent(event.id))
			return true;
		HolyEmpireAttendanceEventStatusClient.State state =
			attendanceServerStates.get(event.id);
		return state != null && state.endedAt > 0 &&
			EventHistory.isHistorical(event, java.time.Instant.now(), eventHistoryDays);
	}

	private boolean pruneAbsentEvent(DiscordEventsClient.Event event)
	{
		return absentFromAuthoritativeEventFeed(event) &&
			!retainAbsentEmpireAttendance(event);
	}

	private void reconcileEmpireEvents(java.util.List<DiscordEventsClient.Event> fresh)
	{
		java.util.Set<String> ids = new java.util.HashSet<>();
		for (DiscordEventsClient.Event event : fresh)
			if ("empire".equals(event.scope))
				ids.add(event.id);
		authoritativeEmpireEventIds = java.util.Collections.unmodifiableSet(ids);
		java.util.Set<String> removed = new java.util.HashSet<>();
		attendanceKnownEvents.entrySet().removeIf(entry -> {
			if (!pruneAbsentEvent(entry.getValue()))
				return false;
			removed.add(entry.getKey());
			return true;
		});
		for (String id : removed)
		{
			eventCardCache.remove("next:empire:" + id);
			eventCardCache.remove("past:empire:" + id);
		}
		refreshAttendanceStatusIds();
	}

	private void reconcileChapterEvents(String chapter,
							  java.util.List<DiscordEventsClient.Event> events)
	{
		if (chapter == null || chapter.isEmpty())
			return;
		java.util.Set<String> ids = new java.util.HashSet<>();
		for (DiscordEventsClient.Event event : events)
		{
			if ("chapter".equals(event.scope) && chapter.equals(event.chapter))
				ids.add(event.id);
		}
		authoritativeChapterEventIds.put(chapter,
			java.util.Collections.unmodifiableSet(ids));
		java.util.Set<String> removed = new java.util.HashSet<>();
		attendanceKnownEvents.entrySet().removeIf(entry -> {
			if (!absentFromAuthoritativeChapterFeed(entry.getValue()))
				return false;
			removed.add(entry.getKey());
			return true;
		});
		for (String id : removed)
		{
			eventCardCache.remove("next:chapter:" + id);
			eventCardCache.remove("past:chapter:" + id);
		}
		refreshAttendanceStatusIds();
	}

	private void rememberEvents(java.util.List<DiscordEventsClient.Event> events)
	{
		for (DiscordEventsClient.Event event : events)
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
		java.util.LinkedHashSet<String> ids =
			new java.util.LinkedHashSet<>(attendanceKnownEvents.keySet());
		java.util.List<String> recent = new java.util.ArrayList<>(ids);
		if (recent.size() > 80)
			recent = recent.subList(recent.size() - 80, recent.size());
		attendanceStatusIds =
			java.util.Collections.unmodifiableList(new java.util.ArrayList<>(recent));
	}

	private void supplementRememberedEvents(java.util.List<DiscordEventsClient.Event> entries)
	{
		java.util.Set<String> displayed = new java.util.HashSet<>();
		for (DiscordEventsClient.Event e : entries)
			displayed.add(e.id);
		java.time.Instant cutoff = java.time.Instant.now().minusSeconds(31L * 86400L);
		for (DiscordEventsClient.Event e : attendanceKnownEvents.values())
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
	private final Map<JLabel, DiscordEventsClient.Event> activeEventClocks = new LinkedHashMap<>();
	private final Map<String, CachedEventCard> eventCardCache = new LinkedHashMap<>();
	private final java.util.LinkedHashSet<String> collapsedEventIds = new java.util.LinkedHashSet<>();
	private java.util.function.Consumer<String> saveCollapsedEvents = value -> {};

	void setEventCollapsePersistence(String saved, java.util.function.Consumer<String> onSave)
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
		int usable = Math.max(140, width);
		area.setRows(0);
		area.setColumns(0);
		area.setPreferredSize(null);
		area.setSize(usable, 32767);
		int height = Math.max(area.getFontMetrics(area.getFont()).getHeight(),
			area.getPreferredSize().height);
		area.setPreferredSize(new Dimension(usable, height));
		area.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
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
		card.setMaximumSize(new Dimension(Integer.MAX_VALUE,
			preferredHeight > Integer.MAX_VALUE - 96
				? Integer.MAX_VALUE : preferredHeight + 96));
		card.revalidate();
		if (card.getParent() != null)
			card.getParent().revalidate();
		card.repaint();
	}


	private static final class CachedEventCard
	{
		final JPanel panel;
		final JLabel time;
		final JLabel compactTime;
		final List<Object> signature;

		CachedEventCard(JPanel panel, JLabel time, JLabel compactTime, List<Object> signature)
		{
			this.panel = panel;
			this.time = time;
			this.compactTime = compactTime;
			this.signature = signature;
		}
	}

	private static List<Object> eventSignature(DiscordEventsClient.Event event)
	{
		return Arrays.asList(event.scope, event.chapter, event.id, event.name, event.description,
							 event.status, event.location, event.start, event.end, event.url,
							 event.imageUrl, event.rsvpGoing, event.rsvpMaybe, event.rsvpDeclined,
							 event.myRsvp, event.interestedCount);
	}

	/**
	 * In-game Discord event interest status. The bell is purely informational:
	 * the adjacent Event Details / RSVP button remains the only RSVP action.
	 */
	private static JLabel empireEventBellStatus(String eventId, String myRsvp, int buttonHeight)
	{
		boolean interested = "going".equals(myRsvp);
		JLabel badge = SwingTextSafety.plainLabel("");
		badge.setName("holyEmpireEventDiscordBell:" + eventId);
		badge.setIcon(new EmpireEventBellIcon(interested));
		badge.setHorizontalAlignment(SwingConstants.CENTER);
		badge.setVerticalAlignment(SwingConstants.CENTER);
		badge.setOpaque(true);
		badge.setBackground(HolyEmpireTheme.STEEL);
		badge.setBorder(BorderFactory.createLineBorder(
			interested ? HolyEmpireTheme.RSVP_GOING_EDGE : HolyEmpireTheme.SILVER_EDGE,
			interested ? 2 : 1));
		badge.setPreferredSize(new Dimension(34, Math.max(28, buttonHeight)));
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
			color = interested ? HolyEmpireTheme.RSVP_GOING_EDGE : HolyEmpireTheme.MUTED;
		}

		@Override public int getIconWidth() { return 20; }
		@Override public int getIconHeight() { return 20; }

		@Override public void paintIcon(Component component, Graphics graphics, int x, int y)
		{
			Graphics2D g = (Graphics2D)graphics.create();
			try
			{
				g.translate(x, y);
				g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
					java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
				g.setColor(color);
				g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND,
					BasicStroke.JOIN_ROUND));
				java.awt.geom.Path2D bell = new java.awt.geom.Path2D.Double();
				bell.moveTo(4, 14);
				bell.curveTo(5.5, 12, 6, 11, 6, 8);
				bell.curveTo(6, 4.7, 7.5, 3.5, 10, 3.5);
				bell.curveTo(12.5, 3.5, 14, 4.7, 14, 8);
				bell.curveTo(14, 11, 14.5, 12, 16, 14);
				g.draw(bell);
				g.drawLine(3, 15, 17, 15);
				g.drawArc(8, 15, 4, 3, 180, 180);
			}
			finally { g.dispose(); }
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
		badge.setForeground("going".equals(status) ? HolyEmpireTheme.RSVP_GOING_EDGE :
			"declined".equals(status) ? HolyEmpireTheme.RSVP_DECLINED_EDGE :
			HolyEmpireTheme.GOLD);
		badge.setToolTipText("going".equals(status) ? "Your RSVP: Going" :
			"maybe".equals(status) ? "Your RSVP: Maybe" :
			"declined".equals(status) ? "Your RSVP: Not Attending" : null);
	}

	private static boolean rsvpOnlyFeedChange(List<DiscordEventsClient.Event> before,
		List<DiscordEventsClient.Event> after)
	{
		if (before.size() != after.size()) return false;
		for (int i = 0; i < before.size(); i++)
			if (!eventSignature(before.get(i)).subList(0, 11)
				.equals(eventSignature(after.get(i)).subList(0, 11))) return false;
		return true;
	}

	private static <T extends JComponent> T findRsvpControl(JComponent parent,
		String name, Class<T> type)
	{
		if (name.equals(parent.getName()) && type.isInstance(parent)) return type.cast(parent);
		for (java.awt.Component child : parent.getComponents())
			if (child instanceof JComponent)
			{
				T found = findRsvpControl((JComponent)child, name, type);
				if (found != null) return found;
			}
		return null;
	}

	private boolean updateRsvpCardsWithoutReload(List<DiscordEventsClient.Event> events)
	{
		for (DiscordEventsClient.Event e : events)
		{
			CachedEventCard old = eventCardCache.get("next:chapter:" + e.id);
			// Finished events may remain in the feed without a visible card.
			if (old == null) continue;
			if (old.signature.size() < 16) return false;
			JLabel interested = findRsvpControl(old.panel,
				"holyEmpireEventInterested:" + e.id, JLabel.class);
			JButton button = findRsvpControl(old.panel,
				"holyEmpireEventRsvpOpen:" + e.id, JButton.class);
			if (interested == null || button == null) return false;
			interested.setText("Interested: " +
				(e.interestedCount >= 0 ? Integer.toString(e.interestedCount) : "—"));
			String status = e.myRsvp.isEmpty() ? "" :
				" · " + ("declined".equals(e.myRsvp) ? "Can't Go" :
				"maybe".equals(e.myRsvp) ? "Maybe" : "Going");
			String arrow = button.getText().endsWith("▲") ? " ▲" : " ▼";
			button.setText("RSVP" + status + arrow);
			button.setBorder(HolyEmpireTheme.button("RSVP", false).getBorder());
			if ("going".equals(e.myRsvp))
				HolyEmpireTheme.accentBorder(button, HolyEmpireTheme.RSVP_GOING_EDGE);
			else if ("declined".equals(e.myRsvp))
				HolyEmpireTheme.accentBorder(button, HolyEmpireTheme.RSVP_DECLINED_EDGE);
			JLabel badge = findRsvpControl(old.panel,
				"holyEmpireEventPersonalRsvp:" + e.id, JLabel.class);
			if (badge == null) return false;
			stylePersonalEventRsvp(badge, e.myRsvp);
			badge.setVisible(collapsedEventIds.contains("chapter:" + e.id) &&
				!badge.getText().isEmpty());
			JPanel choices = findRsvpControl(old.panel,
				"holyEmpireEventRsvpOptions:" + e.id, JPanel.class);
			if (choices != null)
				for (java.awt.Component child : choices.getComponents())
					child.setEnabled(true);
			List<Object> fresh = eventSignature(e);
			for (int j = 11; j < 16; j++) old.signature.set(j, fresh.get(j));
			old.panel.repaint();
		}
		return true;
	}

	private static boolean sameEvents(List<DiscordEventsClient.Event> a,
									  List<DiscordEventsClient.Event> b)
	{
		if (a.size() != b.size())
			return false;
		for (int i = 0; i < a.size(); i++)
			if (!eventSignature(a.get(i)).equals(eventSignature(b.get(i))))
				return false;
		return true;
	}

	private String activeEventChapter = "";
	private boolean eventMemberConnected;
	private boolean chapterEventsLoading;
	private long chapterEventsLastAttemptAt;
	private String chapterEventsError;
	private java.util.List<DiscordEventsClient.Event> chapterEventFeed = Collections.emptyList();
	private java.util.function.Consumer<String> chapterCodeRedeemer;
	private Runnable chapterEventsLoader;
	private java.util.function.BiConsumer<String, String> chapterRsvpHandler;
	private Runnable discordConnectAction;
	private java.util.function.BooleanSupplier chapterRsvpAuthorized;
	private String rsvpResultMessage;
	private final JPanel navigationTabs = new JPanel(new GridBagLayout());
	private final JButton discordVerifyButton = HolyEmpireTheme.button("Join The Empire", true);
	// Native chapter membership may precede the corresponding WOM roster sync.
	// This only exposes onboarding; it never unlocks protected tabs or data.
	private boolean discordOnboardingCandidate;
	private boolean nativeClanDetected;
	private java.util.function.BooleanSupplier discordSessionReady;
	private final JTextField banSearch = new JTextField();
	private java.util.function.BiConsumer<FederationBanDirectoryClient.Entry, Integer>
		banReasonClearAction;
	private java.util.function.Predicate<FederationBanDirectoryClient.Entry>
		banReasonClearAuthorized = entry -> false;
	private final JTextField banChapterSearch = new JTextField();
	private final JLabel banChapterTitle = SwingTextSafety.plainLabel("");
	private boolean showingBans = false;
	private String selectedBanChapter = null;
	private volatile FederationBanDirectoryClient.Snapshot banDirectory = null;
	private volatile long banDirectoryCachedAt = 0;
	private boolean banDirectoryLoading = false;
	private String banDirectoryError = null;
	private final javax.swing.Timer privateCacheTimer;
	private final javax.swing.Timer searchDebounceTimer =
		new javax.swing.Timer(175, e -> refresh());
	private Map<String, Integer> cachedBanCounts = Collections.emptyMap();
	private List<FederationBanDirectoryClient.Entry> sortedBanEntries = Collections.emptyList();
	private volatile boolean officerSettingsEligible;
	// Global search-only must not result in downloading private chapter lists.
	private volatile boolean globalBanSearchEligible;
	private String adminVerificationStatus;

	void showAdminVerificationStatus(String message,
									 java.util.function.BooleanSupplier stillAuthorized)
	{
		SwingUtilities.invokeLater(() -> {
			if (!stillAuthorized.getAsBoolean() || !officerSettingsEligible || !verified)
			{
				return;
			}
			adminVerificationStatus = message;
			refresh();
		});
	}

	void setOfficerSettingsOpener(Runnable opener)
	{
		officerSettingsOpener = opener;
	}

	void setAdminPublishing(PublishAction action, java.util.function.BooleanSupplier authorized,
							Runnable connect)
	{
		setAdminPublishing(action, authorized, authorized, connect);
	}

	void setAdminPublishing(PublishAction action,
							java.util.function.BooleanSupplier announcementsAuthorized,
							java.util.function.BooleanSupplier broadcastsAuthorized,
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

	void setEmergencyActions(java.util.function.Consumer<String> handler)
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
		SwingUtilities.invokeLater(() -> {
			if (broadcastEligible == broadcastEligibleRequested)
				return;
			broadcastEligible = broadcastEligibleRequested;
			if (!broadcastEligible && showingAdmin && !showingAdminAnnouncements &&
				!showingAdminAttendance)
				showingAdminAnnouncements = true;
			if (verified)
				refresh();
		});
	}

	void setAdminEligible(boolean enabled)
	{
		adminEligibleRequested = enabled;
		SwingUtilities.invokeLater(() -> {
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
		SwingUtilities.invokeLater(() -> {
			if (communications == null)
				return;
			List<EmpireCommunicationsClient.Notice> publicNotes = new ArrayList<>();
			for (EmpireCommunicationsClient.Notice notice : communications.broadcasts)
				if ("empire".equals(notice.scope))
					publicNotes.add(notice);
			communications = new EmpireCommunicationsClient.Snapshot(
				communications.generatedAt, communications.sequence, communications.announcements,
				publicNotes, communications.emergency);
			if (showingAnnouncements)
				refresh();
		});
	}

	/** Discord authorization needs a logged-in character and its primary CC. */
	void setJoinEmpireContext(boolean loggedIn, boolean clanDetected)
	{
		SwingUtilities.invokeLater(() -> {
			boolean changed = discordOnboardingCandidate != loggedIn;
			discordOnboardingCandidate = loggedIn;
			nativeClanDetected = loggedIn && clanDetected;
			if (changed && !verified)
				refresh();
		});
	}

	/** Legacy panel-only tests; actual client supplies native clan detection. */
	void setDiscordOnboardingCandidate(boolean eligible)
	{
		setJoinEmpireContext(eligible, false);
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
		{
			net.runelite.client.util.LinkBrowser.browse(JOIN_URL);
		}
	}

	void setMembershipConfirmed(boolean isEligible)
	{
		if (membershipRequested == isEligible)
			return;
		membershipRequested = isEligible;
		SwingUtilities.invokeLater(() -> {
			if (membershipRequested != isEligible)
				return;
			confirmedMember = isEligible;
			updateEmergencyTickerVisibility();
		});
	}

	private boolean emergencyTickerEnabled = true;

	void setEmergencyTickerEnabled(boolean enabled)
	{
		SwingUtilities.invokeLater(() -> {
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
							   java.util.function.BooleanSupplier stillCurrent)
	{
		SwingUtilities.invokeLater(() -> {
			if (!stillCurrent.getAsBoolean())
				return;
			long previous = communications == null ? -1 : communications.sequence;
			boolean recovered = communicationsError != null;
			communications = news;
			communicationsError = null;
			updateEmergencyTickerVisibility();
			// An outage banner must disappear after a successful poll,
			// even if the announcement sequence has not advanced.
			if ((showingAnnouncements || showingAdmin) && (previous != news.sequence || recovered))
				refresh();
		});
	}

	void displayWomAchievements(WomAchievementsClient.Snapshot feed,
								java.util.function.BooleanSupplier stillCurrent)
	{
		SwingUtilities.invokeLater(() -> {
			if (!stillCurrent.getAsBoolean())
				return;
			womAchievements = feed;
			womAchievementsError = null;
			// Animate only the single persistent achievement card. Polling never
			// reconstructs or flashes the Announcements page or its cards.
			womRotator.setAchievements(feed.entries);
		});
	}

	void failWomAchievements(java.util.function.BooleanSupplier stillCurrent)
	{
		SwingUtilities.invokeLater(() -> {
			if (!stillCurrent.getAsBoolean())
				return;
			womAchievementsError = "Achievement updates temporarily unavailable";
			womRotator.showUnavailable();
		});
	}

	void failCommunications(String error, java.util.function.BooleanSupplier stillCurrent)
	{
		SwingUtilities.invokeLater(() -> {
			if (!stillCurrent.getAsBoolean())
				return;
			communicationsError = error;
			if (showingAnnouncements)
				refresh();
		});
	}

	void showPublishStatus(String message, java.util.function.BooleanSupplier stillCurrent)
	{
		SwingUtilities.invokeLater(() -> {
			if (!stillCurrent.getAsBoolean() || !verified)
				return;
			publishStatus = message;
			if (showingAdmin || showingAnnouncements)
				refresh();
		});
	}

	void setEventHistoryDays(int days)
	{
		int bounded = Math.max(1, Math.min(365, days));
		SwingUtilities.invokeLater(() -> {
			if (eventHistoryDays != bounded)
			{
				eventHistoryDays = bounded;
				if (verified && showingEvents)
				{
					refresh();
				}
			}
		});
	}

	void setEventsLoader(Runnable loader)
	{
		eventsLoader = loader;
	}

	void setChapterEventsHandlers(java.util.function.Consumer<String> redeem, Runnable load)
	{
		chapterCodeRedeemer = redeem;
		chapterEventsLoader = load;
	}

	void setDiscordConnector(Runnable connector)
	{
		discordConnectAction = connector;
	}

	void setDiscordAuthorization(java.util.function.BooleanSupplier ready)
	{
		discordSessionReady = ready;
		SwingUtilities.invokeLater(this::refresh);
	}

	void beginLoginSession()
	{
		SwingUtilities.invokeLater(() -> {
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

	void setChapterRsvpHandler(java.util.function.BiConsumer<String, String> submit,
							   java.util.function.BooleanSupplier authorized)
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
									  java.util.function.BooleanSupplier stillAuthorized)
	{
		if (message == null || message.isEmpty())
			return;
		SwingUtilities.invokeLater(() -> {
			// The callback can finish verifying between the poll and EDT.
			// Do not display a stale onboarding popup over a valid session.
			boolean connected = discordSessionReady != null &&
				discordSessionReady.getAsBoolean();
			if (!shouldPopupDiscordVerificationError(verified, discordOnboardingCandidate,
					stillAuthorized.getAsBoolean(), connected, message))
				return;
			if (java.awt.GraphicsEnvironment.isHeadless())
				return;
			JTextArea text = readableText(message);
			text.setColumns(34);
			text.setForeground(javax.swing.UIManager.getColor("Label.foreground"));
			boolean notice = message.startsWith("Complete Discord server onboarding") ||
				message.startsWith("Discord connected.") ||
				message.startsWith("Complete Discord screening");
			javax.swing.JOptionPane.showMessageDialog(this, text, "Join The Empire",
				notice ? javax.swing.JOptionPane.INFORMATION_MESSAGE :
					javax.swing.JOptionPane.ERROR_MESSAGE);
		});
	}

	void rsvpResult(String message, java.util.function.BooleanSupplier stillAuthorized)
	{
		SwingUtilities.invokeLater(() -> {
			if (!stillAuthorized.getAsBoolean() || !verified)
			{
				return;
			}
			// A successful one-time Discord verification is reflected by
			// permissions and the hidden Verify button; it is not an RSVP
			// status, and a verbose confirmation crowds the Events page.
			if (message != null && message.startsWith("Discord verified as "))
				return;
			if (discordSessionReady != null && discordSessionReady.getAsBoolean()
				&& isDiscordOnboardingNotice(message))
			{
				return;
			}
			rsvpResultMessage = message;
			if (showingEvents && (message == null ||
				(!message.startsWith("Your RSVP was saved.") &&
				 !message.startsWith("Saving RSVP"))))
				refresh();
		});
	}

	void setChapterEventsScope(String chapter)
	{
		final String verifiedChapter = chapter == null ? "" : chapter;
		SwingUtilities.invokeLater(() -> {
			if (activeEventChapter.equals(verifiedChapter))
			{
				return;
			}
			activeEventChapter = verifiedChapter;
			clearChapterEventAccess();
			if (verified && showingEvents)
			{
				refresh();
			}
		});
	}

	private void clearManualAttendanceHistory()
	{
		lastManualReportNumber = 0;
		showingManualAttendanceHistory = false;
		manualAttendanceHistory = java.util.Collections.emptyList();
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
		chapterEventFeed = Collections.emptyList();
		if (eventFeed != null)
			eventFeed = DiscordEventsClient.withPersonalEmpireInterest(
				eventFeed, Collections.emptySet());
		rsvpResultMessage = null;
	}

	void chapterEventsExpired(java.util.function.BooleanSupplier stillAuthorized)
	{
		SwingUtilities.invokeLater(() -> {
			if (!stillAuthorized.getAsBoolean())
			{
				return;
			}
			clearChapterEventAccess();
			chapterEventsError = "Discord verification is required again.";
			// Role loss must reveal the single global verification entry point.
			if (verified)
				refresh();
		});
	}

	void chapterEventsConnected(java.util.function.BooleanSupplier stillAuthorized)
	{
		chapterEventsConnected(stillAuthorized, false);
	}

	/** Keep confirmed event interest on a silent renewal of the same authority. */
	void chapterEventsConnected(java.util.function.BooleanSupplier stillAuthorized,
									 boolean preservePersonalInterest)
	{
		SwingUtilities.invokeLater(() -> {
			if (verified && stillAuthorized.getAsBoolean())
			{
				eventMemberConnected = true;
				// Initial verification must clear any prior Discord identity.
				// Periodic silent renewal of the same authority must NOT erase
				// a previously confirmed Interested RSVP while the HTTP poll runs.
				if (!preservePersonalInterest && eventFeed != null)
					eventFeed = DiscordEventsClient.withPersonalEmpireInterest(
						eventFeed, Collections.emptySet());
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
		{
			return;
		}
		chapterEventsLoading = true;
		chapterEventsLastAttemptAt = System.currentTimeMillis();
		chapterEventsError = null;
		if (showingEvents && chapterEventFeed.isEmpty())
			refresh();
		chapterEventsLoader.run();
	}

	void displayChapterEvents(java.util.List<DiscordEventsClient.Event> events,
							  java.util.function.BooleanSupplier stillAuthorized)
	{
		// Backward-compatible helper for callers with no authenticated scope.
		displayChapterEvents(events, "", stillAuthorized);
	}

	void displayChapterEvents(java.util.List<DiscordEventsClient.Event> events,
							  String authorizedChapter,
							  java.util.function.BooleanSupplier stillAuthorized)
	{
		SwingUtilities.invokeLater(() -> {
			if (!verified || !stillAuthorized.getAsBoolean())
			{
				return;
			}
			boolean loadingFinished = chapterEventsLoading;
			chapterEventsLoading = false;
			chapterEventsError = null;
			// A successful empty response means all previously cached events
			// from this verified chapter are gone. Failed reads do not get here.
			reconcileChapterEvents(authorizedChapter, events);
			boolean changed = !sameEvents(chapterEventFeed, events);
			// Even submitting the same RSVP must clear the temporary
			// "Saving" label and re-enable options without rebuilding Events.
			boolean inPlace = showingEvents && !events.isEmpty() &&
				rsvpOnlyFeedChange(chapterEventFeed, events) &&
				updateRsvpCardsWithoutReload(events);
			chapterEventFeed = Collections.unmodifiableList(new ArrayList<>(events));
			rememberEvents(events);
			// Even identical/empty results must clear a previously rendered spinner.
			if (showingEvents && !inPlace && (changed || loadingFinished))
				refresh();
		});
	}

	void failChapterEvents(String reason, java.util.function.BooleanSupplier stillAuthorized)
	{
		SwingUtilities.invokeLater(() -> {
			if (!verified || !stillAuthorized.getAsBoolean())
			{
				return;
			}
			chapterEventsLoading = false;
			chapterEventsError = reason;
			if (showingEvents)
			{
				refresh();
			}
		});
	}

	private void clearEvents()
	{
		eventCardCache.clear();
		attendanceKnownEvents.clear();
		authoritativeEmpireEventIds = null;
		authoritativeChapterEventIds.clear();
		attendanceServerStates = java.util.Collections.emptyMap();
		attendanceStatusesFetchedAt = 0L;
		attendanceStatusIds = java.util.Collections.emptyList();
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
		{
			return;
		}
		if (!force && eventFeed != null && System.currentTimeMillis() - eventFetchedAt < 5 * 60_000)
		{
			return;
		}
		eventsLoading = true;
		eventLastAttemptAt = System.currentTimeMillis();
		eventsError = null;
		// Keep existing event cards visible during background refresh.
		if (eventFeed == null)
			refresh();
		eventsLoader.run();
	}

	void displayEvents(DiscordEventsClient.Snapshot snapshot,
					   java.util.function.BooleanSupplier stillAuthorized)
	{
		displayEvents(snapshot, stillAuthorized, false);
	}

	/** Keep last-confirmed positive interest if the fresh private lookup failed. */
	void displayEvents(DiscordEventsClient.Snapshot snapshot,
					   java.util.function.BooleanSupplier stillAuthorized,
					   boolean lookupTemporarilyUnavailable)
	{
		SwingUtilities.invokeLater(() -> {
			if (!verified || !stillAuthorized.getAsBoolean())
			{
				return;
			}
			boolean loadingFinished = eventsLoading;
			DiscordEventsClient.Snapshot next = lookupTemporarilyUnavailable
				? DiscordEventsClient.retainConfirmedEmpireInterest(snapshot, eventFeed)
				: snapshot;
			boolean changed = eventFeed == null || !sameEvents(eventFeed.events, next.events);
			eventFeed = next;
			// A successful empty or reduced feed means deleted Empire events
			// are genuinely gone. Never run this path on fetch failures.
			reconcileEmpireEvents(next.events);
			rememberEvents(next.events);
			eventFetchedAt = System.currentTimeMillis();
			eventsLoading = false;
			eventsError = null;
			// Loading is UI state, even when the returned Empire feed is identical.
			if (showingEvents && (changed || loadingFinished))
				refresh();
		});
	}

	void failEvents(String error, java.util.function.BooleanSupplier stillAuthorized)
	{
		SwingUtilities.invokeLater(() -> {
			if (!verified || !stillAuthorized.getAsBoolean())
			{
				return;
			}
			eventsLoading = false;
			eventsError = error;
			if (showingEvents)
			{
				refresh();
			}
		});
	}

	void setBanDirectoryLoader(java.util.function.Consumer<Boolean> callback)
	{
		banDirectoryLoader = callback;
	}

	/** Clear only current-chapter private reasons with independently verified officer access. */
	void setBanReasonClearAction(
		java.util.function.BiConsumer<FederationBanDirectoryClient.Entry, Integer> action,
		java.util.function.Predicate<FederationBanDirectoryClient.Entry> authorized)
	{
		banReasonClearAction = action;
		banReasonClearAuthorized = authorized == null ? entry -> false : authorized;
	}

	private boolean banCacheFresh()
	{
		return banDirectory != null && System.currentTimeMillis() - banDirectoryCachedAt <
										   FederationBanDirectoryClient.CACHE_MILLIS;
	}

	private void requestBanDirectory(boolean force)
	{
		if (!officerSettingsEligible || !verified || banDirectoryLoader == null ||
			banDirectoryLoading)
		{
			return;
		}
		if (!force && banCacheFresh())
		{
			return;
		}
		banDirectory = null;
		banDirectoryCachedAt = 0;
		cachedBanCounts = Collections.emptyMap();
		sortedBanEntries = Collections.emptyList();
		banDirectoryError = null;
		banDirectoryLoading = true;
		refresh();
		banDirectoryLoader.accept(force);
	}

	/** Always clear private names before a new account may use this panel. */
	private void clearPrivateBanDirectory()
	{
		showingBans = false;
		selectedBanChapter = null;
		banDirectory = null;
		banDirectoryCachedAt = 0;
		banDirectoryLoading = false;
		banDirectoryError = null;
		cachedBanCounts = Collections.emptyMap();
		sortedBanEntries = Collections.emptyList();
		banSearch.setText("");
		banChapterSearch.setText("");
	}

	void displayBanDirectory(FederationBanDirectoryClient.Snapshot snapshot,
							 java.util.function.BooleanSupplier stillAuthorized)
	{
		SwingUtilities.invokeLater(() -> {
			if (!verified || !officerSettingsEligible || !stillAuthorized.getAsBoolean())
			{
				return;
			}
			banDirectory = snapshot;
			Map<String, Integer> counts = new HashMap<>();
			List<FederationBanDirectoryClient.Entry> sorted = new ArrayList<>(snapshot.entries);
			sorted.sort(Comparator
							.comparing((FederationBanDirectoryClient.Entry e)
										   -> WomDirectoryClient.normalize(e.name))
							.thenComparing(e -> e.chapter));
			for (FederationBanDirectoryClient.Entry entry : sorted)
			{
				counts.merge(entry.chapter, 1, Integer::sum);
			}
			cachedBanCounts = Collections.unmodifiableMap(counts);
			sortedBanEntries = Collections.unmodifiableList(sorted);
			banDirectoryCachedAt = System.currentTimeMillis();
			banDirectoryError = null;
			banDirectoryLoading = false;
			refresh();
		});
	}

	void failBanDirectory(String message, java.util.function.BooleanSupplier stillAuthorized)
	{
		SwingUtilities.invokeLater(() -> {
			if (!verified || !officerSettingsEligible || !stillAuthorized.getAsBoolean())
			{
				return;
			}
			banDirectory = null;
			banDirectoryCachedAt = 0;
			banDirectoryLoading = false;
			cachedBanCounts = Collections.emptyMap();
			sortedBanEntries = Collections.emptyList();
			banDirectoryError = message;
			refresh();
		});
	}

	FederationBanDirectoryClient.Snapshot freshRecruitmentBanDirectory()
	{
		if (!verified || !officerSettingsEligible || !banCacheFresh())
		{
			return null;
		}
		return banDirectory;
	}

	void preloadBanDirectory()
	{
		SwingUtilities.invokeLater(() -> requestBanDirectory(false));
	}

	/** An equipment event can bypass the private cache TTL, but not officer auth. */
	void refreshPrivateBansOnVexillumEquip()
	{
		SwingUtilities.invokeLater(() -> requestBanDirectory(true));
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
		SwingUtilities.invokeLater(() -> {
			if (globalBanSearchEligible == eligible)
				return;
			globalBanSearchEligible = eligible;
			if (!eligible && !officerSettingsEligible && showingBans)
			{
				clearPrivateBanDirectory();
				showingAnnouncements = true;
			}
			if (verified)
				refresh();
		});
	}

	void setOfficerSettingsEligible(boolean eligible)
	{
		if (officerSettingsRequested == eligible)
		{
			return;
		}
		officerSettingsRequested = eligible;
		SwingUtilities.invokeLater(() -> {
			// An older queued grant must not restore officer controls after rank loss.
			if (officerSettingsEligible == officerSettingsRequested)
			{
				return;
			}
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
			if (verified)
			{
				refresh();
			}
			if (officerSettingsEligible && verified)
			{
				requestBanDirectory(false);
			}
		});
	}

	FederationBanRegistry banRegistry()
	{
		return banRegistry;
	}

	void clearOfficerEvidence()
	{
		SwingUtilities.invokeLater(() -> {
			adminVerificationStatus = null;
			banRegistry.clear();
			clearPrivateBanDirectory();
			if (verified)
			{
				refresh();
			}
		});
	}

	private static final int SEARCH_PREVIEW_LIMIT = 120;
	private final JTextField globalSearch = new JTextField();
	private final JTextField chapterSearch = new JTextField();
	private final JPanel content = new JPanel();
	private final JPanel headerCards = new JPanel(new CardLayout());
	private final JLabel chapterTitle = SwingTextSafety.plainLabel("");
	private final JLabel status = new JLabel("Log in to load Holy Empire.");
	private volatile boolean verified = false;
	private boolean provisionalMember;
	private boolean denied = false;
	private static final String DENIAL_MESSAGE =
		"Only verified members of the Holy Empire may access this plugin.";
	private static final String JOIN_URL = "https://discord.gg/w465";
	private static final String CLANFINDER_URL = "https://osrsclanfinder.com/clans/holy-empire";

	private Map<String, List<String>> members = Collections.emptyMap();
	private Map<String, List<WomDirectoryClient.ChapterMember>> chapters = Collections.emptyMap();
	private Map<String, Map<String, WomDirectoryClient.ChapterMember>> chapterRankIndex =
		Collections.emptyMap();
	private String emptyMessage = "Log in to load Holy Empire.";
	private boolean cachedStale = false;
	private String selectedChapter = null;

	public FederationPanel()
	{
		searchDebounceTimer.setRepeats(false);
		setLayout(new BorderLayout(0, 7));
		setBackground(HolyEmpireTheme.STEEL);
		content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
		content.setBackground(HolyEmpireTheme.STEEL);
		add(content, BorderLayout.CENTER);
		status.setForeground(HolyEmpireTheme.MUTED);
		status.setBackground(HolyEmpireTheme.STEEL);
		status.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(1, 0, 0, 0, HolyEmpireTheme.GOLD_EDGE),
			BorderFactory.createEmptyBorder(4, 6, 3, 4)));
		add(status, BorderLayout.SOUTH);
		DocumentListener refreshOnSearch = new DocumentListener()
		{
			public void insertUpdate(DocumentEvent e)
			{
				queueSearchRefresh();
			}
			public void removeUpdate(DocumentEvent e)
			{
				queueSearchRefresh();
			}
			public void changedUpdate(DocumentEvent e)
			{
				queueSearchRefresh();
			}
		};
		globalSearch.setName("holyEmpireGlobalSearch");
		globalSearch.putClientProperty("JTextField.placeholderText", "Search player names");
		globalSearch.getDocument().addDocumentListener(refreshOnSearch);
		chapterSearch.setName("holyEmpireChapterSearch");
		chapterSearch.putClientProperty("JTextField.placeholderText",
										"Search this chapter's roster");
		chapterSearch.getDocument().addDocumentListener(refreshOnSearch);
		banSearch.setName("holyEmpireBanGlobalSearch");
		banSearch.putClientProperty("JTextField.placeholderText", "Search all synchronized bans");
		banSearch.getDocument().addDocumentListener(refreshOnSearch);
		banChapterSearch.setName("holyEmpireBanChapterSearch");
		banChapterSearch.putClientProperty("JTextField.placeholderText",
										   "Search this chapter's bans");
		banChapterSearch.getDocument().addDocumentListener(refreshOnSearch);
		HolyEmpireTheme.styleSearch(globalSearch);
		HolyEmpireTheme.styleSearch(chapterSearch);
		HolyEmpireTheme.styleSearch(banSearch);
		HolyEmpireTheme.styleSearch(banChapterSearch);
		pointsSearchField.setName("holyEmpirePointsSearch");
		pointsSearchField.putClientProperty("JTextField.placeholderText", "Search member points");
		HolyEmpireTheme.styleSearch(pointsSearchField);
		pointsSearchTimer.setRepeats(false);
		pointsSearchField.getDocument().addDocumentListener(new DocumentListener()
		{
			public void insertUpdate(DocumentEvent e) { pointsSearchTimer.restart(); }
			public void removeUpdate(DocumentEvent e) { pointsSearchTimer.restart(); }
			public void changedUpdate(DocumentEvent e) { pointsSearchTimer.restart(); }
		});
		pointsMembersBox.setLayout(new BoxLayout(pointsMembersBox, BoxLayout.Y_AXIS));
		pointsMembersBox.setOpaque(false);
		pointsMembersBox.setAlignmentX(Component.LEFT_ALIGNMENT);
		HolyEmpireTheme.styleSearch(broadcastTitle);
		HolyEmpireTheme.styleSearch(announcementTitle);
		HolyEmpireTheme.styleSearch(announcementLink);
		announcementLink.setName("holyEmpireAdminAnnouncementDiscordLink");
		announcementLink.putClientProperty("JTextField.placeholderText",
										   "Optional Discord post link");
		((javax.swing.text.AbstractDocument)announcementBody.getDocument())
			.setDocumentFilter(new javax.swing.text.DocumentFilter()
			{
				private void apply(javax.swing.text.DocumentFilter.FilterBypass fb, int offset,
								   int length, String insert, javax.swing.text.AttributeSet attrs)
					throws javax.swing.text.BadLocationException
				{
					String incoming = insert == null ? "" : insert;
					int space = Math.max(0, 350 - (fb.getDocument().getLength() - length));
					if (incoming.length() > space)
						incoming = incoming.substring(0, space);
					fb.replace(offset, length, incoming, attrs);
				}
				@Override
				public void insertString(javax.swing.text.DocumentFilter.FilterBypass fb,
										 int offset, String text,
										 javax.swing.text.AttributeSet attrs)
					throws javax.swing.text.BadLocationException
				{
					apply(fb, offset, 0, text, attrs);
				}
				@Override
				public void replace(javax.swing.text.DocumentFilter.FilterBypass fb, int offset,
									int length, String text, javax.swing.text.AttributeSet attrs)
					throws javax.swing.text.BadLocationException
				{
					apply(fb, offset, length, text, attrs);
				}
			});
		announcementCounter.setName("holyEmpireAnnouncementCharacterCounter");
		announcementCounter.setForeground(HolyEmpireTheme.MUTED);
		announcementCounter.setHorizontalAlignment(SwingConstants.RIGHT);
		announcementBody.getDocument().addDocumentListener(
			new javax.swing.event.DocumentListener()
			{
				void count()
				{
					int size = announcementBody.getDocument().getLength();
					announcementCounter.setText(size + " / 350 characters" +
												(size >= 350 ? " · limit reached" : ""));
					announcementCounter.setForeground(size >= 350 ? HolyEmpireTheme.GOLD
																  : HolyEmpireTheme.MUTED);
				}
				@Override public void insertUpdate(javax.swing.event.DocumentEvent e)
				{
					count();
				}
				@Override public void removeUpdate(javax.swing.event.DocumentEvent e)
				{
					count();
				}
				@Override public void changedUpdate(javax.swing.event.DocumentEvent e)
				{
					count();
				}
			});
		enforcePublisherBodyLimit(broadcastBody, 200);
		enforcePublisherBodyLimit(emergencyBody, 200);
		watchPublisherLength(broadcastBody, broadcastCounter, 200);
		watchPublisherLength(emergencyBody, emergencyCounter, 200);
		HolyEmpireTheme.styleSearch(emergencyTitle);
		for (JTextArea editor : new JTextArea[] {broadcastBody, announcementBody, emergencyBody})
		{
			editor.setLineWrap(true);
			editor.setWrapStyleWord(true);
			editor.setBackground(HolyEmpireTheme.PANEL);
			editor.setForeground(HolyEmpireTheme.TEXT);
			editor.setCaretColor(HolyEmpireTheme.BLUE);
			editor.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(HolyEmpireTheme.GOLD_EDGE),
				BorderFactory.createEmptyBorder(5, 5, 5, 5)));
		}
		buildHeaders();
		headerCards.setName("holyEmpireHeaderCards");
		JPanel top = new JPanel();
		top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
		top.setBackground(HolyEmpireTheme.STEEL);
		top.setName("holyEmpireTop");
		top.add(buildSocialLinks());
		JLabel empireName = new JLabel("Holy Empire", SwingConstants.CENTER);
		empireName.setName("holyEmpireHeader");
		JPanel empireBanner = HolyEmpireTheme.banner(empireName, "For the Emperor!", false);
		// Increase only the permanent Empire brand, not shared banner styles
		// used for the Ban List or restricted-member screens.
		empireName.setFont(empireName.getFont().deriveFont(Font.BOLD, 20f));
		empireName.setMaximumSize(
			new Dimension(Integer.MAX_VALUE, empireName.getPreferredSize().height));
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
		discordVerifyButton.setToolTipText("Verify Discord for WOM-confirmed members; otherwise join the Empire.");
		discordVerifyButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 35));
		discordVerifyButton.setRequestFocusEnabled(false);
		discordVerifyButton.addActionListener(e -> joinTheEmpire());
		ButtonGroup group = new ButtonGroup();
		group.add(rosterTab);
		group.add(eventsTab);
		group.add(lfgTab);
		group.add(partyTab);
		group.add(banListTab);
		group.add(announcementsTab);
		group.add(adminTab);
		adminSections.setOpaque(false);
		adminSections.setLayout(new BoxLayout(adminSections, BoxLayout.Y_AXIS));
		adminSections.setName("holyEmpireAdminSubtabs");
		adminBroadcastsTab.setName("holyEmpireAdminBroadcastsSubtab");
		adminAnnouncementsTab.setName("holyEmpireAdminAnnouncementsSubtab");
		addHierarchyListener(e -> {
			if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0)
			{
				SwingUtilities.invokeLater(() -> {
					if (isPartyChatVisible() && partyChatViewedAction != null)
					{
						partyChatViewedAction.run();
					}
				});
			}
		});
		adminAttendanceTab.setName("holyEmpireAdminAttendanceSubtab");
		adminPointsTab.setName("holyEmpireAdminPointsSubtab");
		adminChapterConfigTab.setName("holyEmpireAdminChapterConfigSubtab");
		ButtonGroup adminGroup = new ButtonGroup();
		adminGroup.add(adminBroadcastsTab);
		adminGroup.add(adminAnnouncementsTab);
		adminGroup.add(adminAttendanceTab);
		adminGroup.add(adminPointsTab);
		adminGroup.add(adminChapterConfigTab);
		adminAttendanceTab.setSelected(true);
		adminBroadcastsTab.addActionListener(e -> {
			if (!viewingBroadcasts())
				return;
			showingAdminAnnouncements = false;
			showingAdminAttendance = false;
			showingAdminPoints = false;
			showingAdminChapterConfig = false;
			lastAdminSubtab = AdminSubtab.BROADCASTS;
			publishStatus = null;
			refresh();
		});
		adminAnnouncementsTab.addActionListener(e -> {
			showingAdminAnnouncements = true;
			showingAdminAttendance = false;
			showingAdminPoints = false;
			showingAdminChapterConfig = false;
			lastAdminSubtab = AdminSubtab.ANNOUNCEMENTS;
			publishStatus = null;
			refresh();
		});
		adminAttendanceTab.addActionListener(e -> {
			if (!viewingAttendance())
				return;
			showingAdminAttendance = true;
			showingAdminPoints = false;
			showingAdminAnnouncements = false;
			showingAdminChapterConfig = false;
			lastAdminSubtab = AdminSubtab.ATTENDANCE;
			publishStatus = null;
			refresh();
		});
		adminPointsTab.addActionListener(e -> {
			if (!viewingPoints())
				return;
			showingAdminPoints = true;
			showingAdminAttendance = false;
			showingAdminChapterConfig = false;
			showingAdminAnnouncements = false;
			lastAdminSubtab = AdminSubtab.POINTS;
			publishStatus = null;
			pointsVisibleLimit = 30;
			if (pointsOverview == null && !pointsLoading && pointsLoader != null)
			{
				pointsLoading = true;
				pointsLoader.accept("");
			}
			refresh();
		});
		adminChapterConfigTab.addActionListener(e -> {
			if (!viewingChapterConfig())
				return;
			chapterConfigScrollTopPending = true;
			showingAdminChapterConfig = true;
			showingAdminAttendance = false;
			showingAdminPoints = false;
			showingAdminAnnouncements = false;
			lastAdminSubtab = AdminSubtab.CHAPTER_CONFIG;
			publishStatus = null;
			chapterConfigStatus = "";
			if (chapterConfigData == null && !chapterConfigLoading && chapterConfigLoader != null)
			{
				chapterConfigLoading = true;
				chapterConfigLoader.run();
			}
			refresh();
		});
		// Stable preferred order: Attendance, Points, Chapter Config, Announcements, Broadcasts.
		for (JToggleButton subtab :
			 new JToggleButton[] {adminAttendanceTab, adminPointsTab, adminChapterConfigTab, adminAnnouncementsTab, adminBroadcastsTab})
		{
			subtab.setAlignmentX(LEFT_ALIGNMENT);
			subtab.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
			adminSections.add(subtab);
		}
		rosterTab.setSelected(true);
		rosterTab.addActionListener(e -> {
			showingLfg = false;
			showingParty = false;
			showingEvents = false;
			showingEventHistory = false;
			showingBans = false;
			showingAnnouncements = false;
			showingAdmin = false;
			selectedBanChapter = null;
			refresh();
		});
		eventsTab.addActionListener(e -> {
			showingLfg = false;
			showingParty = false;
			showingEvents = true;
			showingEventHistory = false;
			showingBans = false;
			showingAnnouncements = false;
			showingAdmin = false;
			selectedChapter = null;
			selectedBanChapter = null;
			refresh();
			requestEvents(false);
			requestChapterEvents();
		});
		banListTab.addActionListener(e -> {
			if (!viewingOfficer() || !viewingMember())
			{
				return;
			}
			showingBans = true;
			showingLfg = false;
			showingParty = false;
			showingEvents = false;
			showingEventHistory = false;
			showingAnnouncements = false;
			showingAdmin = false;
			selectedChapter = null;
			refresh();
			requestBanDirectory(false);
		});
		announcementsTab.addActionListener(e -> {
			showingLfg = false;
			showingParty = false;
			showingAnnouncements = true;
			announcementsNavigationResetPending = true;
			showingAdmin = false;
			showingEvents = false;
			showingBans = false;
			showingEventHistory = false;
			selectedChapter = null;
			selectedBanChapter = null;
			refresh();
		});
		adminTab.addActionListener(e -> {
			if ((!viewingEmpireOwner() && !viewingAttendance() && !viewingPoints() && !viewingChapterConfig()) || !viewingMember())
				return;
			boolean canAttendance = viewingAttendance();
			boolean canPoints = viewingPoints();
			boolean canChapterConfig = viewingChapterConfig();
			boolean canAnnouncements = viewingEmpireOwner();
			boolean canBroadcasts = canAnnouncements && viewingBroadcasts();
			AdminSubtab selected = lastAdminSubtab;
			if ((selected == AdminSubtab.ATTENDANCE && !canAttendance) ||
				(selected == AdminSubtab.POINTS && !canPoints) ||
				(selected == AdminSubtab.CHAPTER_CONFIG && !canChapterConfig) ||
				(selected == AdminSubtab.ANNOUNCEMENTS && !canAnnouncements) ||
				(selected == AdminSubtab.BROADCASTS && !canBroadcasts))
				selected = canAttendance	  ? AdminSubtab.ATTENDANCE
						   : canPoints        ? AdminSubtab.POINTS
						   : canChapterConfig ? AdminSubtab.CHAPTER_CONFIG
						   : canAnnouncements ? AdminSubtab.ANNOUNCEMENTS
											  : AdminSubtab.BROADCASTS;
			showingAdminAttendance = selected == AdminSubtab.ATTENDANCE;
			showingAdminPoints = selected == AdminSubtab.POINTS;
			showingAdminChapterConfig = selected == AdminSubtab.CHAPTER_CONFIG;
			showingAdminAnnouncements = selected == AdminSubtab.ANNOUNCEMENTS;
			if (showingAdminPoints && pointsOverview == null && !pointsLoading && pointsLoader != null)
			{
				pointsLoading = true;
				pointsLoader.accept("");
			}
			if (showingAdminChapterConfig && chapterConfigData == null && !chapterConfigLoading && chapterConfigLoader != null)
			{
				chapterConfigLoading = true;
				chapterConfigLoader.run();
			}
			publishStatus = null;
			showingAdmin = true;
			showingLfg = false;
			showingParty = false;
			showingAnnouncements = false;
			showingEvents = false;
			showingBans = false;
			showingEventHistory = false;
			selectedChapter = null;
			selectedBanChapter = null;
			refresh();
		});
		lfgTab.setName("holyEmpireLookingForGroupTab");
		lfgTab.setToolTipText("Browse Empire member activity queues.");
		lfgTab.addActionListener(e -> {
			if (!viewingMember()) return;
			showingLfg = true;
			lfgNavigationResetPending = true;
			showingParty = false;
			showingEvents = false;
			showingAnnouncements = false;
			showingBans = false;
			showingAdmin = false;
			selectedChapter = null;
			selectedBanChapter = null;
			selectedLfgActivity="";lfgSnapshot=null;lfgStatus="";
			refresh();
			if (lfgAction != null) lfgAction.accept("summary", "");
		});
		partyTab.setName("holyEmpirePartyTab");
		partyTab.setToolTipText("Form parties and send direct messages.");
		partyTab.addActionListener(e -> {
			if(!viewingMember())return;
			showingParty=true;
			partyNavigationResetPending=true;
			showingLfg=false;
			showingEvents=false;showingAnnouncements=false;showingBans=false;showingAdmin=false;
			selectedChapter=null;selectedBanChapter=null;
			if(partyChatViewedAction!=null)partyChatViewedAction.run();
			refresh();
			partyCommand("poll","","");
		});
		navigationTabs.setName("holyEmpireNavigationTabs");
		navigationTabs.setBackground(HolyEmpireTheme.STEEL);
		navigationTabs.setBorder(BorderFactory.createEmptyBorder(3, 5, 7, 5));
		navigationTabs.add(rosterTab);
		navigationTabs.add(eventsTab);
		navigationTabs.add(lfgTab);
		navigationTabs.add(partyTab);
		navigationTabs.add(banListTab);
		navigationTabs.add(announcementsTab);
		navigationTabs.add(adminTab);
		navigationTabs.add(discordVerifyButton);
		top.add(navigationTabs);
		top.add(headerCards);
		add(top, BorderLayout.NORTH);
		privateCacheTimer = new javax.swing.Timer(30_000, e -> {
			// One-hour bearer expiry can occur without a panel navigation;
			// update the verification control without rebuilding the page.
			boolean showVerify =
				(verified || discordOnboardingCandidate) && discordConnectAction != null &&
				(discordSessionReady == null || !discordSessionReady.getAsBoolean());
			if (discordVerifyButton.isVisible() != showVerify)
			{
				discordVerifyButton.setVisible(showVerify);
				navigationTabs.revalidate();
				navigationTabs.repaint();
			}
			if (banDirectory != null && !banCacheFresh())
			{
				banDirectory = null;
				banDirectoryCachedAt = 0;
				cachedBanCounts = Collections.emptyMap();
				sortedBanEntries = Collections.emptyList();
				if (verified && officerSettingsEligible )
				{
					requestBanDirectory(false);
				}
			}
			// A Discord bot announcement becomes visible in a member's Events
			// tab without having to leave and re-open it. No constant polling
			// when the tab is hidden or when Discord membership is unverified.
			if (verified && showingEvents)
			{
				java.time.Instant now = java.time.Instant.now();
				for (Map.Entry<JLabel, DiscordEventsClient.Event> clock :
					 activeEventClocks.entrySet())
				{
					DiscordEventsClient.Event ev = clock.getValue();
					String label = trackingEvent(ev.id)
									   ? "ONGOING · TRACKING"
									   : EventTimeDisplay.label(ev.start, ev.end, now,
																java.time.ZoneId.systemDefault());
					if (!label.equals(clock.getKey().getText()))
					{
						clock.getKey().setText(label);
					}
					clock.getKey().setForeground(eventTimeColor(label));
					CachedEventCard cached = eventCardCache.get(
						"next:" + ev.scope + ":" + ev.id);
					if (cached != null)
					{
						String compact = collapsedEventTime(ev.start, ev.end, now);
						if (!compact.equals(cached.compactTime.getText()))
						{
							cached.compactTime.setText(compact);
						}
						cached.compactTime.setForeground(eventTimeColor(compact));
					}
					// Keep both expanded and collapsed live states in sync as
					// the clock crosses the start/end boundary without a feed fetch.
					// The countdown must unlock the attendance control at one
					// hour even if no new Discord payload arrives.
					if (viewingAttendance() && attendanceStart != null)
					{
						JButton attendance = cached == null ? null : findRsvpControl(cached.panel,
							"holyEmpireEventAttendance:" + ev.id, JButton.class);
						if (attendance != null && !trackingEvent(ev.id))
						{
							boolean eligible = eventAttendanceWindow(ev.start, ev.end, now);
							attendance.setEnabled(eligible &&
								(attendanceReport == null || attendanceSaved));
							attendance.setToolTipText(!eligible
								? "Attendance tracking becomes available 1 hour before the event starts."
								: "Observe Holy Empire members within 15 tiles of the attendance host; all chapters count");
						}
					}
				}
				if (System.currentTimeMillis() - eventLastAttemptAt >= 300_000)
				{
					requestEvents(false);
				}
				if (eventMemberConnected &&
					System.currentTimeMillis() - chapterEventsLastAttemptAt >= 120_000)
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
		{
			searchDebounceTimer.restart();
		}
		else
		{
			searchDebounceTimer.stop();
			refresh();
		}
	}

	/** Always-visible shortcut row above the home, chapter and denied headers. */
	private JPanel buildSocialLinks()
	{
		JPanel links = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
		links.setName("holyEmpireSocialLinks");
		links.setOpaque(false);
		links.setBorder(BorderFactory.createEmptyBorder(2, 2, 3, 4));
		links.add(linkButton("holyEmpireDiscordLink", "Discord",
							 HolyEmpireAssets.socialIcon("discord"), JOIN_URL));
		links.add(linkButton("holyEmpireClanFinderLink", "ClanFinder",
							 HolyEmpireAssets.socialIcon("clanfinder"), CLANFINDER_URL));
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
						surface.setColor(HolyEmpireTheme.HOVER);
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
		button.setFocusPainted(false);
		button.setFocusable(false);
		button.setRolloverEnabled(true);
		button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
		button.setContentAreaFilled(false);
		button.setOpaque(false);
		button.putClientProperty("holyEmpireHover", Boolean.FALSE);
		button.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(HolyEmpireTheme.GOLD_EDGE),
			BorderFactory.createEmptyBorder(3, 3, 3, 3)));
		// Explicit hover styling works with RuneLite's dark Swing look-and-feel.
		button.addMouseListener(new java.awt.event.MouseAdapter()
		{
			private void hover(boolean active)
			{
				button.putClientProperty("holyEmpireHover", active);
				button.setBackground(active ? HolyEmpireTheme.HOVER : HolyEmpireTheme.STEEL);
				button.setBorder(BorderFactory.createCompoundBorder(
					BorderFactory.createLineBorder(active ? HolyEmpireTheme.GOLD
														  : HolyEmpireTheme.GOLD_EDGE),
					BorderFactory.createEmptyBorder(3, 3, 3, 3)));
				button.repaint();
			}
			@Override public void mouseEntered(java.awt.event.MouseEvent e)
			{
				hover(true);
			}
			@Override public void mouseExited(java.awt.event.MouseEvent e)
			{
				hover(false);
			}
		});
		button.setPreferredSize(new Dimension(31, 31));
		button.setMinimumSize(new Dimension(31, 31));
		button.addActionListener(e -> net.runelite.client.util.LinkBrowser.browse(url));
		return button;
	}

	private void buildHeaders()
	{
		// The persistent imperial banner lives above navigation, so these cards
		// contain only view-specific content and do not duplicate the header.
		JPanel home = new JPanel();
		home.setLayout(new BoxLayout(home, BoxLayout.Y_AXIS));
		home.setBackground(HolyEmpireTheme.STEEL);
		globalSearch.setAlignmentX(Component.CENTER_ALIGNMENT);
		globalSearch.setMaximumSize(
			new Dimension(Integer.MAX_VALUE, globalSearch.getPreferredSize().height));
		home.add(Box.createVerticalStrut(7));
		home.add(globalSearch);
		headerCards.add(home, "home");
		JPanel gatedHeader = new JPanel();
		gatedHeader.setOpaque(false);
		gatedHeader.setPreferredSize(new Dimension(0, 0));
		headerCards.add(gatedHeader, "status");

		JPanel chapter = new JPanel();
		chapter.setLayout(new BoxLayout(chapter, BoxLayout.Y_AXIS));
		chapter.setBackground(HolyEmpireTheme.STEEL);
		JButton back = HolyEmpireTheme.button("← Back to chapters", false);
		back.setName("holyEmpireChapterBack");
		back.setAlignmentX(LEFT_ALIGNMENT);
		back.setHorizontalAlignment(SwingConstants.LEFT);
		back.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
		back.addActionListener(e -> {
			selectedChapter = null;
			refresh();
		});
		chapter.add(back);
		chapterTitle.setAlignmentX(LEFT_ALIGNMENT);
		chapterTitle.setFont(chapterTitle.getFont().deriveFont(Font.BOLD, 15f));
		chapterTitle.setForeground(HolyEmpireTheme.GOLD);
		chapterTitle.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 1, 0, HolyEmpireTheme.GOLD_EDGE),
			BorderFactory.createEmptyBorder(8, 3, 5, 3)));
		chapter.add(chapterTitle);
		chapterSearch.setAlignmentX(LEFT_ALIGNMENT);
		chapterSearch.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
		chapter.add(chapterSearch);
		headerCards.add(chapter, "chapter");
		JPanel banHome = new JPanel();
		banHome.setLayout(new BoxLayout(banHome, BoxLayout.Y_AXIS));
		banHome.setBackground(HolyEmpireTheme.STEEL);
		JLabel banHeader = new JLabel("Chapter Ban-Lists", SwingConstants.CENTER);
		banHeader.setName("holyEmpireBanListHeader");
		banSearch.setAlignmentX(Component.CENTER_ALIGNMENT);
		banSearch.setMaximumSize(
			new Dimension(Integer.MAX_VALUE, banSearch.getPreferredSize().height));
		banHome.add(HolyEmpireTheme.banner(banHeader, "Restricted Chapter Records", true));
		banHome.add(Box.createVerticalStrut(7));
		banHome.add(banSearch);
		headerCards.add(banHome, "bans");
		JPanel chapterBans = new JPanel();
		chapterBans.setLayout(new BoxLayout(chapterBans, BoxLayout.Y_AXIS));
		chapterBans.setBackground(HolyEmpireTheme.STEEL);
		JButton backBans = HolyEmpireTheme.button("← Back to all bans", true);
		backBans.setName("holyEmpireBanChapterBack");
		backBans.setAlignmentX(LEFT_ALIGNMENT);
		backBans.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
		backBans.addActionListener(e -> {
			selectedBanChapter = null;
			refresh();
		});
		chapterBans.add(backBans);
		banChapterTitle.setAlignmentX(LEFT_ALIGNMENT);
		banChapterTitle.setFont(banChapterTitle.getFont().deriveFont(Font.BOLD, 17f));
		banChapterTitle.setForeground(HolyEmpireTheme.GOLD);
		banChapterTitle.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 1, 0, HolyEmpireTheme.CRIMSON_EDGE),
			BorderFactory.createEmptyBorder(8, 3, 5, 3)));
		chapterBans.add(banChapterTitle);
		banChapterSearch.setAlignmentX(LEFT_ALIGNMENT);
		banChapterSearch.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
		chapterBans.add(banChapterSearch);
		headerCards.add(chapterBans, "banChapter");
		JPanel eventsHeader = new JPanel();
		eventsHeader.setOpaque(false);
		eventsHeader.setPreferredSize(new Dimension(0, 0));
		headerCards.add(eventsHeader, "events");
	}

	public void showMessage(String message)
	{
		showMessage(message, () -> true);
	}

	public void showMessage(String message, java.util.function.BooleanSupplier stillCurrent)
	{
		SwingUtilities.invokeLater(() -> {
			if (!stillCurrent.getAsBoolean())
			{
				return;
			}
			verified = false;
			provisionalMember = false;
			denied = false;
			banRegistry.clear();
			clearPrivateBanDirectory();
			clearEvents();
			publicBanHashes = Collections.emptySet();
			members = Collections.emptyMap();
			chapters = Collections.emptyMap();
			chapterRankIndex = Collections.emptyMap();
			cachedStale = false;
			emptyMessage = message;
			selectedChapter = null;
			refresh();
		});
	}

	/** Called only after a complete WOM snapshot proves the active account is absent. */
	public void showNotVerified()
	{
		showNotVerified(() -> true);
	}

	public void showNotVerified(java.util.function.BooleanSupplier stillCurrent)
	{
		SwingUtilities.invokeLater(() -> {
			if (!stillCurrent.getAsBoolean())
			{
				return;
			}
			verified = false;
			provisionalMember = false;
			denied = true;
			banRegistry.clear();
			clearPrivateBanDirectory();
			clearEvents();
			publicBanHashes = Collections.emptySet();
			members = Collections.emptyMap();
			chapters = Collections.emptyMap();
			chapterRankIndex = Collections.emptyMap();
			cachedStale = false;
			selectedChapter = null;
			refresh();
		});
	}

	public void update(Map<String, List<String>> roster,
					   Map<String, List<WomDirectoryClient.ChapterMember>> chapterRosters)
	{
		update(roster, chapterRosters, false);
	}

	public void update(Map<String, List<String>> roster,
					   Map<String, List<WomDirectoryClient.ChapterMember>> chapterRosters,
					   boolean stale)
	{
		update(roster, chapterRosters, stale, () -> true);
	}

	public void update(Map<String, List<String>> roster,
					   Map<String, List<WomDirectoryClient.ChapterMember>> chapterRosters,
					   boolean stale, java.util.function.BooleanSupplier stillAuthorized)
	{
		update(roster, chapterRosters, stale, stillAuthorized, Collections.emptySet());
	}

	void update(Map<String, List<String>> roster,
				Map<String, List<WomDirectoryClient.ChapterMember>> chapterRosters, boolean stale,
				java.util.function.BooleanSupplier stillAuthorized, Set<String> publicWarningHashes)
	{
		Set<String> safeHashes = Collections.unmodifiableSet(new HashSet<>(publicWarningHashes));
		SwingUtilities.invokeLater(() -> {
			if (!stillAuthorized.getAsBoolean())
			{
				return;
			}
			verified = true;
			provisionalMember = false;
			denied = false;
			members = new HashMap<>(roster);
			chapters = new HashMap<>(chapterRosters);
			chapterRankIndex = HolyEmpireChapterRankIndex.build(chapters);
			publicBanHashes = safeHashes;
			cachedStale = stale;
			emptyMessage = "No roster loaded";
			refresh();
			if (officerSettingsEligible)
			{
				requestBanDirectory(false);
			}
		});
	}

	/**
	 * Server-confirmed Discord membership allows member-only features while
	 * WOM synchronization is pending. This is never an officer credential:
	 * native/WOM/admin capabilities remain independently enforced.
	 */
	void showProvisionalMember(java.util.function.BooleanSupplier stillCurrent)
	{
		SwingUtilities.invokeLater(() -> {
			if (!stillCurrent.getAsBoolean())
				return;
			verified = true;
			provisionalMember = true;
			denied = false;
			banRegistry.clear();
			clearPrivateBanDirectory();
			publicBanHashes = Collections.emptySet();
			members = Collections.emptyMap();
			chapters = Collections.emptyMap();
			chapterRankIndex = Collections.emptyMap();
			cachedStale = false;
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
	void refreshChapterImages(java.util.function.BooleanSupplier stillCurrent)
	{
		SwingUtilities.invokeLater(() -> {
			if (verified && stillCurrent.getAsBoolean())
			{
				refresh();
			}
		});
	}

	/** Existing roster cards switch to standard client rank art when sprites load. */
	void refreshRankImages(java.util.function.BooleanSupplier stillCurrent)
	{
		SwingUtilities.invokeLater(() -> {
			if (verified && stillCurrent.getAsBoolean() && !showingLfg && !showingParty
				&& !showingEvents && !showingAnnouncements && !showingAdmin && !showingBans)
			{
				refresh();
			}
		});
	}

	private void addAligned(JComponent item)
	{
		item.setAlignmentX(LEFT_ALIGNMENT);
		content.add(item);
	}

	private JTextArea wrappedCardHeader(String text)
	{
		JTextArea area = new JTextArea(text);
		area.setEditable(false);
		area.setFocusable(false);
		area.setOpaque(false);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		area.setFont(area.getFont().deriveFont(Font.BOLD, 12f));
		area.setForeground(HolyEmpireTheme.TEXT);
		area.setAlignmentX(Component.LEFT_ALIGNMENT);
		area.setBorder(BorderFactory.createEmptyBorder(0, 0, 2, 0));
		if (area.getCaret() instanceof javax.swing.text.DefaultCaret)
		{
			((javax.swing.text.DefaultCaret) area.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
		}
		area.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
		return area;
	}

	private JTextArea readableText(String message)
	{
		JTextArea area = new JTextArea(message);
		area.setEditable(false);
		area.setFocusable(false);
		if (area.getCaret() instanceof javax.swing.text.DefaultCaret)
		{
			((javax.swing.text.DefaultCaret) area.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
		}
		area.setOpaque(false);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		area.setColumns(20);
		// Allow longer wrapped notices to grow instead of silently clipping
		// them at the old nine-line maximum on narrower RuneLite sidebars.
		int lines = Math.min(30, Math.max(2, (message.length() + 15) / 16));
		area.setRows(lines);
		area.setMaximumSize(new Dimension(
			Integer.MAX_VALUE, area.getFontMetrics(area.getFont()).getHeight() * (lines + 1)));
		area.setAlignmentX(LEFT_ALIGNMENT);
		area.setForeground(HolyEmpireTheme.MUTED);
		return area;
	}

	private void heading(String text, int size)
	{
		JLabel label = SwingTextSafety.plainLabel(text);
		label.setFont(label.getFont().deriveFont(Font.BOLD, (float)size));
		HolyEmpireTheme.styleSection(label);
		label.setBorder(BorderFactory.createEmptyBorder(8, 3, 5, 3));
		addAligned(label);
	}

	/** Center section text within the entire RuneLite sidebar width. */
	private void centeredHeading(String text, int size, String name)
	{
		JLabel label = SwingTextSafety.plainLabel(text);
		label.setName(name);
		label.setFont(label.getFont().deriveFont(Font.BOLD, (float)size));
		HolyEmpireTheme.styleSection(label);
		label.setBorder(BorderFactory.createEmptyBorder(8, 3, 5, 3));
		label.setHorizontalAlignment(SwingConstants.CENTER);
		// In BoxLayout, CENTER on a label with only preferred text width
		// would have no visible effect. Stretch the label across its row.
		label.setMaximumSize(new Dimension(Integer.MAX_VALUE, label.getPreferredSize().height));
		addAligned(label);
	}

	/** Rank details come from the same verified chapter rosters as chapter rows. */
	private WomDirectoryClient.ChapterMember findRank(String player, String clan)
	{
		return HolyEmpireChapterRankIndex.find(chapterRankIndex, clan, player);
	}

	private void addGlobalResult(String name)
	{
		JPanel row = new JPanel();
		row.setLayout(new BoxLayout(row, BoxLayout.Y_AXIS));
		row.setName("holyEmpireGlobalRow:" + name);
		HolyEmpireTheme.styleRow(row, HolyEmpireRankDisplay.isEmperor(name), false);
		String altSubtitle = "";
		for (String clan : members.getOrDefault(name, Collections.emptyList()))
		{
			WomDirectoryClient.ChapterMember member = findRank(name, clan);
			if (member != null && member.alt)
			{
				String subtitle = member.altSubtitle();
				// Prefer the main-name label from an attested chapter over
				// an older cached roster that only provided an alt boolean.
				if (altSubtitle.isEmpty() || ("Alt".equals(altSubtitle) &&
						!"Alt".equals(subtitle)))
				{
					altSubtitle = subtitle;
				}
			}
		}
		JLabel rsn = SwingTextSafety.plainLabel(name);
		rsn.setFont(rsn.getFont().deriveFont(Font.BOLD));
		rsn.setForeground(HolyEmpireRankDisplay.isEmperor(name) ? HolyEmpireRankDisplay.GOLD
																: HolyEmpireTheme.TEXT);
		rsn.setAlignmentX(LEFT_ALIGNMENT);
		row.add(rsn);
		for (String clan : members.getOrDefault(name, Collections.emptyList()))
		{
			WomDirectoryClient.ChapterMember member = findRank(name, clan);
			JLabel rank = SwingTextSafety.plainLabel("");
			rank.setName("holyEmpireGlobalRank:" + name + ":" + clan);
			rank.setAlignmentX(LEFT_ALIGNMENT);
			if (member != null)
			{
				rank.setText(clan + " · " + HolyEmpireRankDisplay.title(member));
				rank.setIcon(HolyEmpireRankDisplay.icon(member));
				rank.setIconTextGap(5);
				rank.setForeground(HolyEmpireRankDisplay.titleColor(member));
			}
			else if (HolyEmpireRankDisplay.isEmperor(name))
			{
				rank.setText(clan + " · Emperor");
				rank.setIcon(HolyEmpireAssets.emperorIcon());
				rank.setForeground(HolyEmpireRankDisplay.GOLD);
			}
			else
			{
				rank.setText(clan + " · Rank unavailable");
				rank.setForeground(new Color(165, 165, 165));
			}
			rank.setFont(rank.getFont().deriveFont(11f));
			row.add(rank);
		}
		if (!altSubtitle.isEmpty())
		{
			JLabel alt = altSubtitleLabel(altSubtitle, "holyEmpireGlobalAltOf:" + name);
			row.add(alt);
		}
		row.setMaximumSize(new Dimension(
			Integer.MAX_VALUE,
			Math.max(49, 27 + members.getOrDefault(name, Collections.emptyList()).size() * 23
				+ (altSubtitle.isEmpty() ? 0 : 17))));
		addAligned(row);
	}

	private void setStatus(String fullText, String displayText)
	{
		status.putClientProperty("html.disable", Boolean.TRUE);
		status.setText(displayText);
		status.setToolTipText("<html>" + SwingTextSafety.escapeHtml(fullText) + "</html>");
	}

	/** Only call with trusted markup and escaped dynamic content. */
	private void setHtmlStatus(String fullText, String safeHtml)
	{
		status.putClientProperty("html.disable", Boolean.FALSE);
		status.setText(safeHtml);
		status.setToolTipText("<html>" + SwingTextSafety.escapeHtml(fullText) + "</html>");
	}

	private void showUnavailable()
	{
		if (denied)
		{
			JTextArea notice = new JTextArea(DENIAL_MESSAGE);
			notice.setName("holyEmpireAccessDenied");
			notice.setEditable(false);
			notice.setFocusable(false);
			notice.setOpaque(false);
			notice.setLineWrap(true);
			notice.setWrapStyleWord(true);
			notice.setFont(notice.getFont().deriveFont(Font.BOLD, 14f));
			notice.setBorder(BorderFactory.createEmptyBorder(18, 7, 16, 7));
			notice.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));
			addAligned(notice);
			// One Join button, shared behavior with the member navigation.
			// Clan chat present: verify Discord. No clan chat: open the
			// existing Discord invite; do not show duplicate instructions.
			JButton join = HolyEmpireTheme.button("Join The Empire", false);
			join.setName("holyEmpireJoinHere");
			join.setToolTipText(JOIN_URL);
			join.addActionListener(e -> joinTheEmpire());
			JPanel joinRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
			joinRow.setName("holyEmpireJoinButtonRow");
			joinRow.setOpaque(false);
			joinRow.add(join);
			joinRow.setMaximumSize(
				new Dimension(Integer.MAX_VALUE, join.getPreferredSize().height + 6));
			addAligned(joinRow);
			addAligned((JComponent) Box.createVerticalStrut(10));
			showGuestPartySection();
			setStatus("", "");
		}
		else
		{
			JTextArea notice = new JTextArea(emptyMessage);
			notice.setEditable(false);
			notice.setFocusable(false);
			notice.setOpaque(false);
			notice.setLineWrap(true);
			notice.setWrapStyleWord(true);
			notice.setBorder(BorderFactory.createEmptyBorder(12, 7, 8, 7));
			notice.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));
			addAligned(notice);
			setStatus(emptyMessage, emptyMessage);
		}
	}

	private javax.swing.Icon bellIcon(boolean active)
	{
		java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D g = img.createGraphics();
		g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(active ? HolyEmpireTheme.GOLD : HolyEmpireTheme.SILVER);
		g.fillOval(6, 1, 4, 3);
		g.fillArc(3, 3, 10, 10, 0, 180);
		g.fillRect(3, 8, 10, 3);
		g.fillRect(2, 11, 12, 2);
		g.fillOval(6, 13, 4, 2);
		g.dispose();
		return new ImageIcon(img);
	}

	private JButton lfgActivityButton(HolyEmpireLfgClient.Activity activity)
	{
		boolean listed = joinedQueues.contains(activity.id);
		boolean watching = watchedLfgActivities.contains(activity.id);
		JButton button = HolyEmpireTheme.lfgActivityButton(
			Integer.toString(queueCount(activity.id)), listed, watching);
		button.setName("holyEmpireLfgActivity:" + activity.id);
		button.setToolTipText(activity.title + (listed ? "\n(Listed)" : "")
			+ (watching ? "\n(Notifications on)" : ""));
		button.setPreferredSize(new Dimension(64, 48));
		button.setMargin(new java.awt.Insets(2, 2, 2, 2));
		if (!activity.difficulty().isEmpty())
		{
			String mode = activity.difficulty().equals("Challenge Mode") ? "CM" : activity.difficulty();
			button.setText("<html><center>" + queueCount(activity.id) + "<br>" + mode + "</center></html>");
			button.setFont(button.getFont().deriveFont(10f));
		}
		activityIcon(button, activity);
		button.addActionListener(e -> {
			selectedLfgActivity = activity.id;
			lfgNavigationResetPending = true;
			lfgSnapshot = null;
			lfgStatus = "Loading " + activity.title + " listings...";
			lfgStatusIsError = false;
			lfgErrorExpiresAtMs = 0L;
			refresh();
			if (lfgAction != null)
			{
				lfgAction.accept("list", activity.id);
			}
		});
		return button;
	}

	private void showLfg()
	{
		visibleQueue = selectedLfgActivity;
		JLabel lfgHeader = new JLabel("Looking for Group", SwingConstants.CENTER);
		lfgHeader.setFont(lfgHeader.getFont().deriveFont(Font.BOLD, 20f));
		lfgHeader.setForeground(HolyEmpireTheme.GOLD);
		lfgHeader.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
		addAligned(lfgHeader);
		if (partySnapshot != null && partySnapshot.totalPendingCount() > 0)
		{
			JButton pendingBtn = HolyEmpireTheme.button("Pending Invitations", false);
			pendingBtn.setIcon(inviteBadge(partySnapshot.totalPendingCount()));
			pendingBtn.setIconTextGap(6);
			pendingBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
			pendingBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
			pendingBtn.addActionListener(e -> partyTab.doClick());
			addAligned(pendingBtn);
			addAligned((JComponent) Box.createVerticalStrut(4));
		}
		setStatus("Selected activity", selectedLfgActivity.isEmpty() ? "Choose an activity" : queueCount(selectedLfgActivity) + " looking");
		if (selectedLfgActivity.isEmpty())
		{
			setStatus("Active listings", joinedQueues.size() + " / 5 active");

			// 1. Bossing
			heading("Bossing", 18);
			JPanel bossing = new JPanel(new GridLayout(0, 3, 3, 3));
			bossing.setOpaque(false);
			for (HolyEmpireLfgClient.Activity activity : HolyEmpireLfgClient.ACTIVITIES)
			{
				if ("Bossing".equals(activity.category()))
				{
					bossing.add(lfgActivityButton(activity));
				}
			}
			addAligned(bossing);
			addAligned((JComponent) Box.createVerticalStrut(6));

			// 2. Raids (explicit order: CoX, ToB, ToA, TFA; each row sorted Entry -> Normal -> Hard/Expert/CM)
			heading("Raids", 18);
			java.util.Map<String, java.util.List<HolyEmpireLfgClient.Activity>> raidRows = new java.util.LinkedHashMap<>();
			String[] raidOrder = {"chambers_of_xeric", "theatre_of_blood", "tombs_of_amascut", "the_fractured_archive"};
			for (String rk : raidOrder)
			{
				raidRows.put(rk, new java.util.ArrayList<>());
			}
			for (HolyEmpireLfgClient.Activity activity : HolyEmpireLfgClient.ACTIVITIES)
			{
				if ("Raids".equals(activity.category()))
				{
					raidRows.computeIfAbsent(activity.raidBase(), k -> new java.util.ArrayList<>()).add(activity);
				}
			}
			for (java.util.List<HolyEmpireLfgClient.Activity> variants : raidRows.values())
			{
				if (variants.isEmpty()) continue;
				variants.sort(java.util.Comparator.comparingInt(HolyEmpireLfgClient.Activity::difficultyOrder));
				JPanel row = new JPanel(new GridLayout(1, 3, 3, 3));
				row.setOpaque(false);
				for (HolyEmpireLfgClient.Activity variant : variants)
				{
					row.add(lfgActivityButton(variant));
				}
				for (int pad = variants.size(); pad < 3; pad++)
				{
					JLabel spacer = new JLabel();
					spacer.setOpaque(false);
					row.add(spacer);
				}
				addAligned(row);
				addAligned((JComponent) Box.createVerticalStrut(4));
			}

			// 3. Minigames
			heading("Minigames/Skilling Bosses", 18);
			JPanel minigames = new JPanel(new GridLayout(0, 3, 3, 3));
			minigames.setOpaque(false);
			for (HolyEmpireLfgClient.Activity activity : HolyEmpireLfgClient.ACTIVITIES)
			{
				if ("Minigames".equals(activity.category()))
				{
					minigames.add(lfgActivityButton(activity));
				}
			}
			addAligned(minigames);
			addAligned((JComponent) Box.createVerticalStrut(6));

			// 4. Quests
			heading("Quests", 18);
			JPanel quests = new JPanel(new GridLayout(0, 3, 3, 3));
			quests.setOpaque(false);
			for (String qid : new String[] {"shield_of_arrav", "heroes_quest"})
			{
				HolyEmpireLfgClient.Activity qa = HolyEmpireLfgClient.activity(qid);
				if (qa != null)
				{
					quests.add(lfgActivityButton(qa));
				}
			}
			JLabel questSpacer = new JLabel();
			questSpacer.setOpaque(false);
			quests.add(questSpacer);
			addAligned(quests);
			addAligned((JComponent) Box.createVerticalStrut(4));
			addAligned(readableText("Select an activity to find group members. Listing yourself shares your name, chapter, relevant stats and raid completions with other Empire members. You can list up to five activities."));
			addAligned(partyButton("Refresh counts", () -> {
				if (lfgAction != null)
				{
					lfgAction.accept("summary", "");
				}
			}));
			return;
		}
		addAligned(partyButton("Back to activities", () -> {
			selectedLfgActivity = "";
			lfgNavigationResetPending = true;
			lfgSnapshot = null;
			refresh();
			if (lfgAction != null)
			{
				lfgAction.accept("summary", "");
			}
		}));
		final String activityId = selectedLfgActivity;
		HolyEmpireLfgClient.Activity curActivity = HolyEmpireLfgClient.activity(activityId);
		JPanel actHeaderRow = new JPanel(new BorderLayout(4, 0));
		actHeaderRow.setOpaque(false);
		actHeaderRow.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
		JLabel actTitle = SwingTextSafety.plainLabel(curActivity != null ? curActivity.title : activityId);
		actTitle.setFont(actTitle.getFont().deriveFont(Font.BOLD, 15f));
		actTitle.setForeground(HolyEmpireTheme.GOLD);
		actHeaderRow.add(actTitle, BorderLayout.CENTER);
		boolean watching = watchedLfgActivities.contains(activityId);
		JButton bellBtn = HolyEmpireTheme.button("", watching);
		bellBtn.setIcon(bellIcon(watching));
		bellBtn.setPreferredSize(new Dimension(30, 28));
		bellBtn.setMargin(new java.awt.Insets(2, 2, 2, 2));
		bellBtn.setToolTipText(watching ? "Notifications ON: click to stop alerts for this activity" : "Notify me when someone joins this activity");
		bellBtn.addActionListener(e -> {
			if (lfgWatchAction != null)
			{
				lfgWatchAction.accept(activityId);
			}
		});
		actHeaderRow.add(bellBtn, BorderLayout.EAST);
		actHeaderRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
		addAligned(actHeaderRow);

		boolean ready = lfgSessionReady.getAsBoolean();
		final HolyEmpireLfgClient.Activity activeMeta = HolyEmpireLfgClient.activity(activityId);
		final boolean isQuest = activeMeta != null && activeMeta.isQuest();
		if (isQuest)
		{
			JPanel gangRow = new JPanel(new BorderLayout(4, 0));
			gangRow.setOpaque(false);
			JLabel gangLbl = SwingTextSafety.plainLabel("Gang:");
			gangLbl.setFont(gangLbl.getFont().deriveFont(Font.BOLD, 12f));
			gangLbl.setForeground(HolyEmpireTheme.SILVER);
			gangRow.add(gangLbl, BorderLayout.WEST);
			if (!detectedQuestGang.isEmpty())
			{
				JLabel detectedLbl = SwingTextSafety.plainLabel(detectedQuestGang + " (Detected)");
				detectedLbl.setFont(detectedLbl.getFont().deriveFont(Font.BOLD, 12f));
				detectedLbl.setForeground(HolyEmpireTheme.GOLD);
				gangRow.add(detectedLbl, BorderLayout.CENTER);
			}
			else
			{
				String[] gangOpts = {"Select Gang...", "Black Arm Gang", "Phoenix Gang"};
				javax.swing.JComboBox<String> gangBox = new javax.swing.JComboBox<>(gangOpts);
				if ("Black Arm Gang".equals(manualQuestGang)) gangBox.setSelectedIndex(1);
				else if ("Phoenix Gang".equals(manualQuestGang)) gangBox.setSelectedIndex(2);
				gangBox.addActionListener(e -> {
					int idx = gangBox.getSelectedIndex();
					manualQuestGang = idx == 1 ? "Black Arm Gang" : idx == 2 ? "Phoenix Gang" : "";
					refresh();
				});
				gangRow.add(gangBox, BorderLayout.CENTER);
			}
			gangRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
			addAligned(gangRow);
			addAligned((JComponent) Box.createVerticalStrut(4));
		}
		final boolean questGangReady = !isQuest || !selectedQuestGang().isEmpty();
		final String reqBlock = activityRequirementBlocks.getOrDefault(activityId, "");
		final boolean reqsMet = reqBlock.isEmpty();
		JPanel actions = new JPanel(new GridLayout(0, 1, 3, 4));
		actions.setOpaque(false);
		final boolean listed = joinedQueues.contains(activityId);
		final boolean inPartyForActivity = partySnapshot != null && partySnapshot.inParty() && activityId.equals(partySnapshot.activity);
		JButton membership = HolyEmpireTheme.button(
			listed ? "Remove Listing" : (inPartyForActivity ? "In Party for Activity" : (!reqsMet ? "Requirements Not Met" : "List Myself")), listed);
		membership.setEnabled(ready && lfgAction != null && (listed || (!inPartyForActivity && reqsMet && questGangReady && joinedQueues.size() < 5)));
		membership.addActionListener(e -> {
			if (!listed && !ensureTelemetryConsent())
			{
				return;
			}
			lfgStatus = listed ? "Removing listing..." : "Listing you...";
			lfgStatusIsError = false;
			lfgErrorExpiresAtMs = 0L;
			membership.setEnabled(false);
			lfgAction.accept(listed ? "leave" : "join", activityId);
		});
		actions.add(membership);
		JButton refreshButton = HolyEmpireTheme.button("Refresh", false);
		refreshButton.addActionListener(e -> {
			if (lfgAction != null)
			{
				lfgAction.accept("list", activityId);
			}
		});
		actions.add(refreshButton);
		actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, actions.getPreferredSize().height));
		addAligned(actions);
		if (!listed && !reqsMet)
		{
			JPanel reqBox = new JPanel(new BorderLayout());
			reqBox.setBackground(new Color(52, 22, 22));
			reqBox.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(new Color(215, 68, 68), 1),
				BorderFactory.createEmptyBorder(5, 7, 5, 7)));
			JTextArea reqText = readableText(reqBlock);
			reqText.setForeground(new Color(255, 110, 110));
			reqText.setFont(reqText.getFont().deriveFont(Font.BOLD, 14f));
			reqBox.add(reqText, BorderLayout.CENTER);
			reqBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 320));
			addAligned((JComponent) Box.createVerticalStrut(4));
			addAligned(reqBox);
		}
		else if (!listed && isQuest && !questGangReady)
		{
			addAligned(readableText("Select Black Arm Gang or Phoenix Gang above to list yourself."));
		}
		else if (!listed && joinedQueues.size() >= 5)
		{
			addAligned(readableText("You are listed in five activities. Remove any listing to choose another."));
		}
		if (!ready)
		{
			addAligned(readableText("Log in with an Empire roster member to use LFG; Discord verification is not required."));
			return;
		}
		if (lfgStatus != null && !lfgStatus.isEmpty())
		{
			if (lfgStatusIsError)
			{
				JPanel errBox = new JPanel(new BorderLayout());
				errBox.setBackground(new Color(52, 22, 22));
				errBox.setBorder(BorderFactory.createCompoundBorder(
					BorderFactory.createLineBorder(new Color(215, 68, 68), 1),
					BorderFactory.createEmptyBorder(6, 7, 6, 7)));
				JTextArea errText = readableText(lfgStatus);
				errText.setForeground(new Color(255, 110, 110));
				errText.setFont(errText.getFont().deriveFont(Font.BOLD, 12f));
				errBox.add(errText, BorderLayout.CENTER);
				errBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));
				addAligned((JComponent) Box.createVerticalStrut(4));
				addAligned(errBox);
				addAligned((JComponent) Box.createVerticalStrut(4));
			}
			else
			{
				addAligned(readableText(lfgStatus));
			}
		}
		if (lfgSnapshot == null || !selectedLfgActivity.equals(lfgSnapshot.activity.id))
		{
			return;
		}
		if (lfgSnapshot.parties != null && !lfgSnapshot.parties.isEmpty())
		{
			heading("Active Parties", 15);
			String primarySkillName = lfgSnapshot.activity.skills.isEmpty() ? "" : lfgSnapshot.activity.skills.get(0);
			net.runelite.api.Skill primarySkillEnum = null;
			if (!lfgSnapshot.activity.combat && !primarySkillName.isEmpty())
			{
				try { primarySkillEnum = net.runelite.api.Skill.valueOf(primarySkillName.toUpperCase(Locale.ROOT)); }
				catch (IllegalArgumentException ignored) {}
			}
			boolean viewerInAnyParty = partySnapshot != null && partySnapshot.inParty();
			for (HolyEmpireLfgClient.ActiveParty ap : lfgSnapshot.parties)
			{
				JPanel pCard = new JPanel();
				pCard.setLayout(new BoxLayout(pCard, BoxLayout.Y_AXIS));
				pCard.setBackground(HolyEmpireTheme.PANEL);
				pCard.setBorder(BorderFactory.createCompoundBorder(
					BorderFactory.createLineBorder(HolyEmpireTheme.GOLD_EDGE, 1),
					BorderFactory.createEmptyBorder(6, 7, 6, 7)));
				JLabel pTitle = SwingTextSafety.plainLabel(ap.leader + "'s Party (" + ap.members.size() + ")");
				pTitle.setFont(pTitle.getFont().deriveFont(Font.BOLD, 13f));
				pTitle.setForeground(HolyEmpireTheme.GOLD);
				pTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
				pCard.add(pTitle);
				pCard.add(Box.createVerticalStrut(3));
				for (HolyEmpireLfgClient.PartyMemberSummary pm : ap.members)
				{
					JPanel mRow = new JPanel(new BorderLayout(4, 0));
					mRow.setOpaque(false);
					mRow.setAlignmentX(Component.LEFT_ALIGNMENT);
					JLabel mName = SwingTextSafety.plainLabel(pm.name + (pm.leader ? " ★" : ""));
					mName.setFont(mName.getFont().deriveFont(12f));
					mName.setForeground(HolyEmpireTheme.TEXT);
					mRow.add(mName, BorderLayout.CENTER);
					if (lfgSnapshot.activity.combat)
					{
						JLabel stat = new JLabel(pm.combat != null ? "CB " + pm.combat : "CB —");
						stat.setFont(stat.getFont().deriveFont(Font.BOLD, 12f));
						stat.setForeground(HolyEmpireTheme.GOLD);
						mRow.add(stat, BorderLayout.EAST);
					}
					else if (primarySkillEnum != null)
					{
						JLabel stat = new JLabel(pm.primarySkill != null ? Integer.toString(pm.primarySkill) : "—",
							new ImageIcon(lfgIcons.getSkillImage(primarySkillEnum, true)), SwingConstants.RIGHT);
						stat.setFont(stat.getFont().deriveFont(Font.BOLD, 12f));
						stat.setForeground(HolyEmpireTheme.GOLD);
						stat.setToolTipText(primarySkillName);
						mRow.add(stat, BorderLayout.EAST);
					}
					pCard.add(mRow);
				}
				if (!ap.mine && !viewerInAnyParty && partyAction != null)
				{
					pCard.add(Box.createVerticalStrut(5));
					JButton reqBtn = HolyEmpireTheme.button(ap.requested ? "Request Sent" : "Request to Join", false);
					reqBtn.setEnabled(!ap.requested);
					reqBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
					reqBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
					reqBtn.addActionListener(e -> {
						reqBtn.setEnabled(false);
						reqBtn.setText("Request Sent");
						partyCommand("request_join", ap.id, lfgSnapshot.activity.id);
					});
					pCard.add(reqBtn);
				}
				pCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, pCard.getPreferredSize().height));
				addAligned(pCard);
				addAligned((JComponent) Box.createVerticalStrut(5));
			}
		}
		if (lfgSnapshot.members.isEmpty())
		{
			addAligned(readableText("No members currently looking for this activity."));
		}
		for (HolyEmpireLfgClient.Member member : lfgSnapshot.members)
		{
			JPanel card = new JPanel();
			card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
			card.setBackground(HolyEmpireTheme.PANEL);
			card.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(HolyEmpireTheme.SILVER, 1),
				BorderFactory.createEmptyBorder(7, 7, 7, 7)));
			JPanel top = new JPanel(new BorderLayout(4, 0));
			top.setOpaque(false);
			JLabel name = SwingTextSafety.plainLabel(member.rsn + (member.mine ? " (You)" : ""));
			name.setFont(name.getFont().deriveFont(Font.BOLD, 15f));
			name.setForeground(HolyEmpireTheme.TEXT);
			top.add(name, BorderLayout.CENTER);
			if (lfgSnapshot.activity.combat && member.combatLevel != null)
			{
				JLabel cb = new JLabel("CB " + member.combatLevel);
				cb.setFont(cb.getFont().deriveFont(Font.BOLD, 14f));
				cb.setForeground(HolyEmpireTheme.GOLD);
				cb.setToolTipText("Combat level");
				top.add(cb, BorderLayout.EAST);
			}
			top.setAlignmentX(Component.LEFT_ALIGNMENT);
			card.add(top);
			JLabel chapter = SwingTextSafety.plainLabel(member.chapter);
			chapter.setFont(chapter.getFont().deriveFont(13f));
			chapter.setForeground(HolyEmpireTheme.SILVER);
			chapter.setAlignmentX(Component.LEFT_ALIGNMENT);
			card.add(chapter);
			if (lfgSnapshot.activity.isQuest())
			{
				if (!member.gang.isEmpty())
				{
					card.add(Box.createVerticalStrut(4));
					JLabel gangBadge = SwingTextSafety.plainLabel("Gang: " + member.gang);
					gangBadge.setFont(gangBadge.getFont().deriveFont(Font.BOLD, 13f));
					gangBadge.setForeground("Phoenix Gang".equals(member.gang) ? new Color(255, 165, 70) : new Color(170, 195, 255));
					gangBadge.setAlignmentX(Component.LEFT_ALIGNMENT);
					card.add(gangBadge);
				}
			}
			else
			{
				card.add(Box.createVerticalStrut(5));
				JPanel skills = new JPanel(new GridLayout(0, 3, 4, 4));
				skills.setOpaque(false);
				for (String skill : lfgSnapshot.activity.skills)
				{
					Integer level = member.skills.get(skill);
					if (level == null) continue;
					net.runelite.api.Skill gameSkill = net.runelite.api.Skill.valueOf(skill.toUpperCase(Locale.ROOT));
					JLabel stat = new JLabel(Integer.toString(level),
						new ImageIcon(lfgIcons.getSkillImage(gameSkill, true)), SwingConstants.LEFT);
					stat.setFont(stat.getFont().deriveFont(Font.BOLD, 14f));
					stat.setForeground(HolyEmpireTheme.TEXT);
					stat.setToolTipText(skill + " " + level);
					skills.add(stat);
				}
				skills.setAlignmentX(Component.LEFT_ALIGNMENT);
				card.add(skills);
			}
			if (lfgSnapshot.activity.raid)
			{
				card.add(Box.createVerticalStrut(5));
				JLabel kcHeader = new JLabel("# of Completions:");
				kcHeader.setFont(kcHeader.getFont().deriveFont(Font.BOLD, 12f));
				kcHeader.setForeground(HolyEmpireTheme.SILVER);
				kcHeader.setAlignmentX(Component.LEFT_ALIGNMENT);
				card.add(kcHeader);
				for (String mode : lfgSnapshot.activity.modes())
				{
					String label = "cm".equals(mode) ? "CM" : Character.toUpperCase(mode.charAt(0)) + mode.substring(1);
					Integer count = member.raidModes.get(mode);
					JLabel row = new JLabel(label + " - " + (count == null ? "—" : String.format(Locale.US, "%,d", count)));
					row.setFont(row.getFont().deriveFont(Font.BOLD, 13f));
					row.setForeground(HolyEmpireTheme.GOLD);
					row.setToolTipText("Collection Log where available, otherwise ranked Hiscores. Dash means unavailable, not zero.");
					row.setAlignmentX(Component.LEFT_ALIGNMENT);
					card.add(row);
				}
			}
			if (!member.mine && !member.contactId.isEmpty() && partyAction != null)
			{
				JPanel buttons = new JPanel(new GridLayout(1, 1, 0, 0));
				buttons.setOpaque(false);
				buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
				JButton invite = HolyEmpireTheme.button(reqsMet ? "Invite to Party" : "Requirements Not Met", false);
				invite.setEnabled(reqsMet);
				if (!reqsMet) invite.setToolTipText(reqBlock);
				invite.addActionListener(e -> partyCommand("invite", member.contactId, lfgSnapshot.activity.id));
				buttons.add(invite);
				card.add(Box.createVerticalStrut(5));
				card.add(buttons);
			}
			card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
			addAligned(card);
			addAligned((JComponent) Box.createVerticalStrut(5));
		}
		addAligned(readableText("Your listing remains active until you remove it or close RuneLite. "
			+ "Usernames and skill levels are self-reported; all listings are confirmed Holy Empire members. "
			+ "Report toxic behavior to Admin staff."));
	}

	private JButton partyButton(String label, Runnable action)
	{
		JButton button = HolyEmpireTheme.button(label, false);
		button.setAlignmentX(Component.LEFT_ALIGNMENT);
		button.addActionListener(e -> action.run());
		return button;
	}

	private JPanel partyRow()
	{
		JPanel row = new JPanel(new GridLayout(1, 0, 3, 0));
		row.setOpaque(false);
		row.setAlignmentX(Component.LEFT_ALIGNMENT);
		return row;
	}

	private void showGuestPartySection()
	{
		HolyEmpirePartyClient.Snapshot snap = partySnapshot;
		heading("Guest Party", 15);
		if (!partyStatus.isEmpty())
		{
			addAligned(readableText(partyStatus));
		}
		if (!guestPartyReady.getAsBoolean())
		{
			addAligned(readableText("Log in to Old School RuneScape to join a Holy Empire party using a five-digit code."));
			return;
		}
		if (snap == null || !snap.inParty())
		{
			addAligned(readableText("Have a party code from a Holy Empire member? Join as a Guest below."));
			JButton joinBtn = partyButton("Join Party by Code", () -> {
				String code = JOptionPane.showInputDialog(this, "Enter five-digit party code", "Join Party", JOptionPane.PLAIN_MESSAGE);
				if (code != null && !code.trim().isEmpty())
				{
					partyCommand("join", code.trim(), "");
				}
			});
			JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
			btnRow.setOpaque(false);
			btnRow.add(joinBtn);
			btnRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, joinBtn.getPreferredSize().height + 6));
			addAligned(btnRow);
			return;
		}
		renderActivePartyBody(snap, true);
	}

	private void showParty()
	{
		if (isPartyChatVisible() && partyChatViewedAction != null)
		{
			partyChatViewedAction.run();
		}
		heading("Party", 16);
		HolyEmpirePartyClient.Snapshot snap = partySnapshot;
		setStatus("Current party members", (snap == null ? 0 : snap.members.size()) + " party members");
		if (snap != null && snap.totalPendingCount() > 0)
		{
			JLabel invHeader = new JLabel("Pending Invitations", inviteBadge(snap.totalPendingCount()), SwingConstants.LEFT);
			invHeader.setFont(invHeader.getFont().deriveFont(Font.BOLD, 14f));
			invHeader.setForeground(HolyEmpireTheme.GOLD);
			invHeader.setIconTextGap(6);
			addAligned(invHeader);
			for (HolyEmpirePartyClient.Person invite : snap.invites)
			{
				JPanel invCard = new JPanel();
				invCard.setLayout(new BoxLayout(invCard, BoxLayout.Y_AXIS));
				invCard.setBackground(HolyEmpireTheme.PANEL);
				invCard.setBorder(BorderFactory.createCompoundBorder(
					BorderFactory.createLineBorder(HolyEmpireTheme.GOLD_EDGE),
					BorderFactory.createEmptyBorder(6, 6, 6, 6)));
				String forAct = (invite.activity != null && !invite.activity.isEmpty()) ? " for " + invite.activity : "";
				invCard.add(wrappedCardHeader(invite.name + " invited you" + forAct));
				int mc = Math.max(1, invite.memberCount);
				JLabel sizeLabel = SwingTextSafety.plainLabel("Party size: " + mc + (mc == 1 ? " player" : " players"));
				sizeLabel.setFont(sizeLabel.getFont().deriveFont(11f));
				sizeLabel.setForeground(HolyEmpireTheme.SILVER);
				sizeLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
				invCard.add(sizeLabel);
				if (!invite.skills.isEmpty())
				{
					invCard.add(Box.createVerticalStrut(4));
					JPanel skGrid = new JPanel(new GridLayout(0, 3, 3, 3));
					skGrid.setOpaque(false);
					skGrid.setAlignmentX(Component.LEFT_ALIGNMENT);
					for (java.util.Map.Entry<String, Integer> entry : invite.skills.entrySet())
					{
						try
						{
							net.runelite.api.Skill gameSkill = net.runelite.api.Skill.valueOf(entry.getKey().toUpperCase(Locale.ROOT));
							JLabel stat = new JLabel(Integer.toString(entry.getValue()),
								new ImageIcon(lfgIcons.getSkillImage(gameSkill, true)), SwingConstants.LEFT);
							stat.setFont(stat.getFont().deriveFont(Font.BOLD, 12f));
							stat.setForeground(HolyEmpireTheme.TEXT);
							stat.setToolTipText(entry.getKey());
							skGrid.add(stat);
						}
						catch (IllegalArgumentException ignored) {}
					}
					invCard.add(skGrid);
				}
				invCard.add(Box.createVerticalStrut(5));
				JPanel row = partyRow();
				row.add(partyButton("Accept", () -> partyCommand("accept", invite.id, "")));
				row.add(partyButton("Decline", () -> partyCommand("decline", invite.id, "")));
				invCard.add(row);
				invCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, invCard.getPreferredSize().height));
				addAligned(invCard);
				addAligned((JComponent) Box.createVerticalStrut(4));
			}
			for (HolyEmpirePartyClient.Person req : snap.joinRequests)
			{
				JPanel reqCard = new JPanel();
				reqCard.setLayout(new BoxLayout(reqCard, BoxLayout.Y_AXIS));
				reqCard.setBackground(HolyEmpireTheme.PANEL);
				reqCard.setBorder(BorderFactory.createCompoundBorder(
					BorderFactory.createLineBorder(HolyEmpireTheme.GOLD_EDGE),
					BorderFactory.createEmptyBorder(6, 6, 6, 6)));
				String forAct = (req.activity != null && !req.activity.isEmpty()) ? " (" + req.activity + ")" : "";
				reqCard.add(wrappedCardHeader(req.name + " requested to join" + forAct));
				if (req.combat > 0)
				{
					JLabel cb = SwingTextSafety.plainLabel("Combat Level: " + req.combat);
					cb.setFont(cb.getFont().deriveFont(Font.BOLD, 11f));
					cb.setForeground(HolyEmpireTheme.GOLD);
					cb.setAlignmentX(Component.LEFT_ALIGNMENT);
					reqCard.add(cb);
				}
				if (!req.skills.isEmpty())
				{
					reqCard.add(Box.createVerticalStrut(4));
					JPanel skGrid = new JPanel(new GridLayout(0, 3, 3, 3));
					skGrid.setOpaque(false);
					skGrid.setAlignmentX(Component.LEFT_ALIGNMENT);
					for (java.util.Map.Entry<String, Integer> entry : req.skills.entrySet())
					{
						try
						{
							net.runelite.api.Skill gameSkill = net.runelite.api.Skill.valueOf(entry.getKey().toUpperCase(Locale.ROOT));
							JLabel stat = new JLabel(Integer.toString(entry.getValue()),
								new ImageIcon(lfgIcons.getSkillImage(gameSkill, true)), SwingConstants.LEFT);
							stat.setFont(stat.getFont().deriveFont(Font.BOLD, 12f));
							stat.setForeground(HolyEmpireTheme.TEXT);
							stat.setToolTipText(entry.getKey());
							skGrid.add(stat);
						}
						catch (IllegalArgumentException ignored) {}
					}
					reqCard.add(skGrid);
				}
				reqCard.add(Box.createVerticalStrut(5));
				JPanel row = partyRow();
				row.add(partyButton("Accept", () -> partyCommand("accept_request", req.id, "")));
				row.add(partyButton("Decline", () -> partyCommand("decline_request", req.id, "")));
				reqCard.add(row);
				if (req.requirementWarning != null && !req.requirementWarning.isEmpty())
				{
					reqCard.add(Box.createVerticalStrut(5));
					JTextArea warnNote = readableText(
						"Warning: Does not meet requirements (" + req.requirementWarning + ")");
					warnNote.setForeground(new Color(255, 110, 110));
					warnNote.setFont(warnNote.getFont().deriveFont(Font.BOLD, 11f));
					warnNote.setAlignmentX(Component.LEFT_ALIGNMENT);
					reqCard.add(warnNote);
				}
				reqCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, reqCard.getPreferredSize().height));
				addAligned(reqCard);
				addAligned((JComponent) Box.createVerticalStrut(4));
			}
		}
		if (!partyStatus.isEmpty())
		{
			addAligned(readableText(partyStatus));
		}
		if (!lfgSessionReady.getAsBoolean() && (snap == null || !snap.inParty()))
		{
			addAligned(readableText("Log in with a synchronized Empire account."));
			return;
		}
		if (snap == null || !snap.inParty())
		{
			JPanel controls = partyRow();
			controls.add(partyButton("Create Party", () -> partyCommand("create", "", "")));
			controls.add(partyButton("Join by Code", () -> {
				String code = JOptionPane.showInputDialog(this, "Enter five-digit party code", "Join Party", JOptionPane.PLAIN_MESSAGE);
				if (code != null && !code.trim().isEmpty())
				{
					partyCommand("join", code.trim(), "");
				}
			}));
			addAligned(controls);
		}
		else
		{
			renderActivePartyBody(snap, false);
		}
	}

	private void renderActivePartyBody(HolyEmpirePartyClient.Snapshot snap, boolean guestView)
	{
		if (isPartyChatVisible() && partyChatViewedAction != null)
		{
			partyChatViewedAction.run();
		}
		JLabel code = SwingTextSafety.plainLabel("Code: " + snap.code);
		code.setFont(code.getFont().deriveFont(Font.BOLD, 14f));
		code.setForeground(HolyEmpireTheme.GOLD);
		addAligned(code);
		JPanel controls = partyRow();
		controls.add(partyButton("Copy Code", () -> {
			try
			{
				java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
					new java.awt.datatransfer.StringSelection(snap.code), null);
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
		if (!guestView)
		{
			addAligned((JComponent) Box.createVerticalStrut(4));
			JPanel actRow = new JPanel(new BorderLayout(4, 0));
			actRow.setOpaque(false);
			JLabel actLbl = SwingTextSafety.plainLabel("Activity:");
			actLbl.setFont(actLbl.getFont().deriveFont(Font.BOLD, 11f));
			actLbl.setForeground(HolyEmpireTheme.SILVER);
			actRow.add(actLbl, BorderLayout.WEST);
			java.util.List<String> ids = new java.util.ArrayList<>();
			java.util.List<String> labels = new java.util.ArrayList<>();
			ids.add("");
			labels.add("None/Hidden");
			for (HolyEmpireLfgClient.Activity a : HolyEmpireLfgClient.ACTIVITIES)
			{
				ids.add(a.id);
				labels.add(a.title);
			}
			int selIdx = Math.max(0, ids.indexOf(snap.activity));
			javax.swing.JComboBox<String> actBox = new javax.swing.JComboBox<>(labels.toArray(new String[0]));
			actBox.setSelectedIndex(selIdx);
			actBox.setEnabled(snap.leader());
			actBox.setToolTipText(snap.leader() ? "Select LFG activity for this party (or None/Hidden)" : "Only the party leader can change the activity");
			if (snap.leader())
			{
				actBox.addActionListener(e -> {
					int idx = actBox.getSelectedIndex();
					if (idx >= 0 && idx < ids.size())
					{
						String chosenId = ids.get(idx);
						if (!chosenId.equals(snap.activity))
						{
							partyCommand("set_activity", chosenId, "");
						}
					}
				});
			}
			actRow.add(actBox, BorderLayout.CENTER);
			actRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
			addAligned(actRow);
		}
		addAligned((JComponent) Box.createVerticalStrut(4));
		int shownOthers = 0;
		for (HolyEmpirePartyClient.Person person : snap.members)
		{
			if (person.mine)
			{
				continue;
			}
			addAligned(buildPartyMemberCard(person, !guestView && snap.leader()));
			addAligned((JComponent) Box.createVerticalStrut(5));
			shownOthers++;
		}
		if (shownOthers == 0)
		{
			addAligned(readableText("Waiting for other party members to join. Share code " + snap.code + " or invite from LFG."));
		}
		heading("Party Chat", 14);
		JTextArea chat = new JTextArea(String.join("\n", snap.chat), 6, 20);
		partyChatHistory = chat;
		chat.setEditable(false);
		chat.setFocusable(false);
		if (chat.getCaret() instanceof javax.swing.text.DefaultCaret)
		{
			((javax.swing.text.DefaultCaret) chat.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
		}
		chat.setLineWrap(true);
		chat.setWrapStyleWord(true);
		JScrollPane chatScroll = new JScrollPane(chat);
		chatScroll.setPreferredSize(new Dimension(210, 115));
		chatScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 115));
		addAligned(chatScroll);
		SwingUtilities.invokeLater(() -> {
			javax.swing.JScrollBar bar = chatScroll.getVerticalScrollBar();
			if (bar != null) bar.setValue(bar.getMaximum());
		});
		JPanel send = new JPanel(new BorderLayout(3, 0));
		send.setOpaque(false);
		send.add(partyChatInput, BorderLayout.CENTER);
		Runnable sendMessage = () -> {
			String msg = partyChatInput.getText().trim();
			if (!msg.isEmpty() && msg.length() <= 300)
			{
				partyCommand("party_chat", "", msg);
			}
		};
		for (java.awt.event.ActionListener listener : partyChatInput.getActionListeners())
		{
			partyChatInput.removeActionListener(listener);
		}
		partyChatInput.addActionListener(e -> sendMessage.run());
		send.add(partyButton("Send", sendMessage), BorderLayout.EAST);
		addAligned(send);
	}

	private JLabel spriteBgLabel(int bgSpriteId, Dimension size)
	{
		JLabel label = new JLabel("", SwingConstants.CENTER)
		{
			@Override protected void paintComponent(java.awt.Graphics g)
			{
				java.awt.image.BufferedImage bg = cachedSprite(bgSpriteId, this::repaint);
				if (bg != null)
				{
					g.drawImage(bg, 0, 0, getWidth(), getHeight(), null);
				}
				super.paintComponent(g);
			}
		};
		label.setPreferredSize(size);
		label.setOpaque(false);
		cachedSprite(bgSpriteId, label::repaint);
		return label;
	}

	private JPanel buildPartyMemberCard(HolyEmpirePartyClient.Person person, boolean viewerIsLeader)
	{
		boolean collapsed = collapsedPartyMembers.contains(person.id);
		int activeTab = partyMemberTabs.getOrDefault(person.id, 0);
		JPanel card = new JPanel();
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
		card.setBackground(HolyEmpireTheme.PANEL);
		card.setBorder(BorderFactory.createLineBorder(HolyEmpireTheme.GOLD_EDGE, 1));

		// Hub Party Panel Banner (Chapter Icon | Name (level-XX) + World | Chevron + Spellbook Icon)
		JPanel banner = new JPanel();
		banner.setLayout(new BoxLayout(banner, BoxLayout.Y_AXIS));
		banner.setBackground(HolyEmpireTheme.STEEL);
		banner.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
		banner.setAlignmentX(Component.LEFT_ALIGNMENT);
		banner.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
		banner.addMouseListener(new java.awt.event.MouseAdapter()
		{
			@Override public void mouseClicked(java.awt.event.MouseEvent e)
			{
				if (collapsedPartyMembers.contains(person.id))
				{
					collapsedPartyMembers.remove(person.id);
				}
				else
				{
					collapsedPartyMembers.add(person.id);
				}
				refresh();
			}
		});

		JPanel headerRow = new JPanel(new BorderLayout(6, 0));
		headerRow.setOpaque(false);
		headerRow.setAlignmentX(Component.LEFT_ALIGNMENT);

		String chapSlug = person.chapter.toLowerCase(Locale.ROOT).replace(' ', '-');
		Icon memberIcon = "guest".equals(chapSlug) ? guestPartyIcon() : HolyEmpireAssets.chapterIcon(chapSlug);
		JLabel iconBox = new JLabel(memberIcon, SwingConstants.CENTER);
		iconBox.setPreferredSize(new Dimension(34, 34));
		iconBox.setOpaque(false);
		iconBox.setBorder(null);
		iconBox.setToolTipText(person.chapter);
		headerRow.add(iconBox, BorderLayout.WEST);

		JPanel identity = new JPanel();
		identity.setLayout(new BoxLayout(identity, BoxLayout.Y_AXIS));
		identity.setOpaque(false);
		int combat = person.state.has("combat") ? person.state.get("combat").getAsInt() : 0;
		String nameText = person.name + (combat > 0 ? " (level-" + combat + ")" : "") + (person.leader ? " ★" : "");
		JLabel nameLabel = SwingTextSafety.plainLabel(nameText);
		nameLabel.setFont(nameLabel.getFont().deriveFont(Font.BOLD, 12f));
		nameLabel.setForeground(HolyEmpireTheme.TEXT);
		nameLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
		identity.add(nameLabel);
		String worldText = person.state.has("world") ? "World " + person.state.get("world").getAsInt() : "World —";
		JLabel subLabel = SwingTextSafety.plainLabel(worldText + " · " + person.chapter);
		subLabel.setFont(subLabel.getFont().deriveFont(11f));
		subLabel.setForeground("Guest".equals(person.chapter) ? new Color(180, 195, 220) : HolyEmpireTheme.SILVER);
		subLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
		identity.add(subLabel);
		headerRow.add(identity, BorderLayout.CENTER);

		JPanel rightCol = new JPanel();
		rightCol.setLayout(new BoxLayout(rightCol, BoxLayout.Y_AXIS));
		rightCol.setOpaque(false);
		JLabel chevron = new JLabel(collapsed ? "▾" : "▴", SwingConstants.RIGHT);
		chevron.setFont(chevron.getFont().deriveFont(Font.BOLD, 13f));
		chevron.setForeground(HolyEmpireTheme.SILVER);
		chevron.setAlignmentX(Component.RIGHT_ALIGNMENT);
		rightCol.add(chevron);
		if (person.state.size() > 0)
		{
			int sb = person.state.has("spellbook") ? person.state.get("spellbook").getAsInt() : 0;
			int sbSprite = spellbookSpriteId(sb);
			String sbName = sb == 1 ? "Ancient Magicks" : sb == 2 ? "Lunar Spellbook" : sb == 3 ? "Arceuus Spellbook" : "Standard Spellbook";
			JLabel sbIcon = new JLabel("", SwingConstants.RIGHT);
			sbIcon.setToolTipText(sbName);
			sbIcon.setAlignmentX(Component.RIGHT_ALIGNMENT);
			applyCachedSprite(sbIcon, sbSprite, 18);
			rightCol.add(sbIcon);
		}
		headerRow.add(rightCol, BorderLayout.EAST);
		banner.add(headerRow);

		// Single horizontal 4-stat bar: Hitpoints | Prayer | Special Attack | Run Energy
		if (person.state.size() > 0)
		{
			com.google.gson.JsonObject sk = person.state.has("skills") ? person.state.getAsJsonObject("skills") : new com.google.gson.JsonObject();
			JPanel statRow = new JPanel(new GridLayout(1, 4, 2, 0));
			statRow.setOpaque(false);
			statRow.setAlignmentX(Component.LEFT_ALIGNMENT);
			statRow.setBorder(BorderFactory.createEmptyBorder(5, 0, 0, 0));
			statRow.add(partyOrbCurrentStat(sk, net.runelite.api.Skill.HITPOINTS, net.runelite.api.SpriteID.MINIMAP_ORB_HITPOINTS_ICON, "Hitpoints"));
			statRow.add(partyOrbCurrentStat(sk, net.runelite.api.Skill.PRAYER, net.runelite.api.SpriteID.MINIMAP_ORB_PRAYER_ICON, "Prayer"));
			int spec = person.state.has("spec") ? person.state.get("spec").getAsInt() : -1;
			statRow.add(partyOrbValueStat(spec >= 0 ? Integer.toString(spec) : "—", net.runelite.api.SpriteID.MINIMAP_ORB_SPECIAL_ICON, "Special Attack"));
			int run = person.state.has("run") ? person.state.get("run").getAsInt() : -1;
			statRow.add(partyOrbValueStat(run >= 0 ? Integer.toString(run) : "—", net.runelite.api.SpriteID.MINIMAP_ORB_RUN_ICON, "Run Energy"));
			banner.add(statRow);
		}
		card.add(banner);

		if (!collapsed)
		{
			// Hub Party Panel 4-icon tab bar with gold bottom underline on active tab
			JPanel tabBar = new JPanel(new GridLayout(1, 4, 4, 0));
			tabBar.setBackground(HolyEmpireTheme.PANEL);
			tabBar.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
			tabBar.setAlignmentX(Component.LEFT_ALIGNMENT);
			String[] tabNames = {"Inventory", "Equipment", "Prayers", "Skills"};
			int[] tabSprites = {
				net.runelite.api.SpriteID.TAB_INVENTORY,
				net.runelite.api.SpriteID.TAB_EQUIPMENT,
				net.runelite.api.SpriteID.TAB_PRAYER,
				net.runelite.api.SpriteID.TAB_STATS
			};
			for (int i = 0; i < 4; i++)
			{
				final int idx = i;
				JButton tab = new JButton();
				tab.setToolTipText(tabNames[i]);
				tab.setFocusPainted(false);
				tab.setOpaque(true);
				tab.setPreferredSize(new Dimension(44, 30));
				tab.setBackground(HolyEmpireTheme.STEEL);
				tab.setBorder(idx == activeTab
					? BorderFactory.createMatteBorder(0, 0, 2, 0, HolyEmpireTheme.GOLD)
					: BorderFactory.createMatteBorder(0, 0, 2, 0, HolyEmpireTheme.PANEL));
				tab.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
				applyCachedSprite(tab, tabSprites[i]);
				tab.addActionListener(e -> {
					partyMemberTabs.put(person.id, idx);
					refresh();
				});
				tabBar.add(tab);
			}
			card.add(tabBar);

			JPanel body = buildPartyTabContent(person, activeTab);
			body.setAlignmentX(Component.LEFT_ALIGNMENT);
			card.add(body);

			if (!person.mine && viewerIsLeader)
			{
				JPanel footer = new JPanel(new BorderLayout());
				footer.setOpaque(false);
				footer.setBorder(BorderFactory.createEmptyBorder(2, 6, 6, 6));
				footer.setAlignmentX(Component.LEFT_ALIGNMENT);
				footer.add(partyButton("Remove", () -> {
					if (JOptionPane.showConfirmDialog(this, "Remove " + person.name + " from the party?", "Remove member", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION)
					{
						partyCommand("kick", person.id, "");
					}
				}), BorderLayout.CENTER);
				card.add(footer);
			}
		}
		card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
		return card;
	}

	private static int spellbookSpriteId(int spellbook)
	{
		switch (spellbook)
		{
			case 1: return net.runelite.api.SpriteID.TAB_MAGIC_SPELLBOOK_ANCIENT_MAGICKS;
			case 2: return net.runelite.api.SpriteID.TAB_MAGIC_SPELLBOOK_LUNAR;
			case 3: return net.runelite.api.SpriteID.TAB_MAGIC_SPELLBOOK_ARCEUUS;
			default: return net.runelite.api.SpriteID.TAB_MAGIC;
		}
	}

	private JLabel partyOrbCurrentStat(com.google.gson.JsonObject sk, net.runelite.api.Skill skill, int orbSprite, String tooltip)
	{
		String text = "—";
		Color color = HolyEmpireTheme.TEXT;
		if (sk.has(skill.name()))
		{
			try
			{
				com.google.gson.JsonArray pair = sk.getAsJsonArray(skill.name());
				int real = pair.get(0).getAsInt();
				int boost = pair.get(1).getAsInt();
				text = Integer.toString(boost);
				if (boost > real) color = new Color(110, 210, 120);
				else if (boost < real) color = new Color(230, 100, 100);
			}
			catch (RuntimeException ignored) {}
		}
		JLabel label = new JLabel(text, SwingConstants.LEFT);
		label.setFont(net.runelite.client.ui.FontManager.getRunescapeSmallFont());
		label.setForeground(color);
		label.setToolTipText(tooltip);
		applyCachedSprite(label, orbSprite, 16);
		return label;
	}

	private JLabel partyOrbValueStat(String text, int spriteId, String tooltip)
	{
		JLabel label = new JLabel(text, SwingConstants.LEFT);
		label.setFont(net.runelite.client.ui.FontManager.getRunescapeSmallFont());
		label.setForeground(HolyEmpireTheme.TEXT);
		label.setToolTipText(tooltip);
		applyCachedSprite(label, spriteId, 16);
		return label;
	}

	private void applyItemTooltip(JLabel label, int id)
	{
		String cached = itemNameCache.get(id);
		if (cached != null)
		{
			label.setToolTipText(cached);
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
						SwingUtilities.invokeLater(() -> label.setToolTipText(name));
					}
				}
				catch (RuntimeException ignored) {}
			});
		}
	}

	private JLabel partyInventorySlot(com.google.gson.JsonArray slots, int slot)
	{
		JLabel item = new JLabel("", SwingConstants.CENTER);
		item.setPreferredSize(new Dimension(42, 36));
		item.setOpaque(false);
		item.setToolTipText(null);
		if (slot >= 0 && slot < slots.size())
		{
			com.google.gson.JsonArray pair = slots.get(slot).getAsJsonArray();
			int id = pair.get(0).getAsInt();
			int qty = pair.get(1).getAsInt();
			if (id >= 0 && partyItems != null)
			{
				partyItems.getImage(id, qty, qty > 1).addTo(item);
				applyItemTooltip(item, id);
			}
		}
		return item;
	}

	private JLabel partyEquipmentSlot(com.google.gson.JsonArray slots, int slot, String slotName, int emptyPlaceholderSprite)
	{
		JLabel item = spriteBgLabel(net.runelite.api.SpriteID.EQUIPMENT_SLOT_TILE, new Dimension(40, 40));
		item.setToolTipText(slotName);
		boolean hasItem = false;
		if (slot >= 0 && slot < slots.size())
		{
			com.google.gson.JsonArray pair = slots.get(slot).getAsJsonArray();
			int id = pair.get(0).getAsInt();
			int qty = pair.get(1).getAsInt();
			if (id >= 0 && partyItems != null)
			{
				hasItem = true;
				partyItems.getImage(id, qty, qty > 1).addTo(item);
				applyItemTooltip(item, id);
			}
		}
		if (!hasItem && emptyPlaceholderSprite >= 0)
		{
			applyCachedSprite(item, emptyPlaceholderSprite, 0);
		}
		return item;
	}

	private static int equipmentPlaceholderSprite(String slot)
	{
		switch (slot)
		{
			case "HEAD": return net.runelite.api.SpriteID.EQUIPMENT_SLOT_HEAD;
			case "CAPE": return net.runelite.api.SpriteID.EQUIPMENT_SLOT_CAPE;
			case "AMULET": return net.runelite.api.SpriteID.EQUIPMENT_SLOT_NECK;
			case "AMMO": return net.runelite.api.SpriteID.EQUIPMENT_SLOT_AMMUNITION;
			case "WEAPON": return net.runelite.api.SpriteID.EQUIPMENT_SLOT_WEAPON;
			case "BODY": return net.runelite.api.SpriteID.EQUIPMENT_SLOT_TORSO;
			case "SHIELD": return net.runelite.api.SpriteID.EQUIPMENT_SLOT_SHIELD;
			case "LEGS": return net.runelite.api.SpriteID.EQUIPMENT_SLOT_LEGS;
			case "GLOVES": return net.runelite.api.SpriteID.EQUIPMENT_SLOT_HANDS;
			case "BOOTS": return net.runelite.api.SpriteID.EQUIPMENT_SLOT_FEET;
			case "RING": return net.runelite.api.SpriteID.EQUIPMENT_SLOT_RING;
			default: return -1;
		}
	}

	private JPanel osrsSkillTile(net.runelite.api.Skill skill, int boost, int real)
	{
		final java.awt.image.BufferedImage skillImg = lfgIcons.getSkillImage(skill, false);
		JPanel tile = new JPanel()
		{
			@Override protected void paintComponent(java.awt.Graphics g)
			{
				super.paintComponent(g);
				java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
				int w = getWidth(), h = getHeight();
				int half = w / 2;
				java.awt.image.BufferedImage leftBg = cachedSprite(net.runelite.api.SpriteID.STATS_TILE_HALF_LEFT, this::repaint);
				java.awt.image.BufferedImage rightBg = cachedSprite(net.runelite.api.SpriteID.STATS_TILE_HALF_RIGHT_WITH_SLASH, this::repaint);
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
					int maxDim = Math.min(25, h - 6);
					double scale = Math.min(1.0, Math.min((double) maxDim / skillImg.getWidth(), (double) maxDim / skillImg.getHeight()));
					int iw = Math.max(1, (int) Math.round(skillImg.getWidth() * scale));
					int ih = Math.max(1, (int) Math.round(skillImg.getHeight() * scale));
					g2.drawImage(skillImg, Math.max(3, (half - iw) / 2 + 1), (h - ih) / 2, iw, ih, null);
				}
				g2.setFont(net.runelite.client.ui.FontManager.getRunescapeSmallFont());
				Color cTop = boost > real ? new Color(110, 210, 120) : boost < real ? new Color(230, 100, 100) : OSRS_YELLOW;
				String topStr = Integer.toString(boost);
				String botStr = Integer.toString(real);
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
		tile.setToolTipText(skill.name() + " " + boost + "/" + real);
		return tile;
	}

	private JPanel buildPartyTabContent(HolyEmpirePartyClient.Person person, int tabIndex)
	{
		JPanel wrapper = new JPanel(new BorderLayout());
		wrapper.setOpaque(false);
		wrapper.setBorder(BorderFactory.createEmptyBorder(2, 6, 6, 6));
		if (person.state.size() == 0)
		{
			wrapper.add(readableText("Waiting for player status..."), BorderLayout.CENTER);
			return wrapper;
		}

		if (tabIndex == 0)
		{
			// Combined Inventory panel matching Hub Party Panel
			JPanel grid = new JPanel(new GridLayout(7, 4, 0, 0));
			grid.setOpaque(true);
			grid.setBackground(OSRS_BAG_BG);
			grid.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(HolyEmpireTheme.SILVER_EDGE, 1),
				BorderFactory.createEmptyBorder(4, 4, 4, 4)));
			com.google.gson.JsonArray slots = person.state.has("inventory") ? person.state.getAsJsonArray("inventory") : new com.google.gson.JsonArray();
			for (int i = 0; i < 28; i++)
			{
				grid.add(partyInventorySlot(slots, i));
			}
			wrapper.add(grid, BorderLayout.CENTER);
		}
		else if (tabIndex == 1)
		{
			// Equipment: Hub Party Panel 3x5 paper-doll on OSRS_BAG_BG with dark metallic connecting bars
			JPanel grid = new JPanel(new GridLayout(5, 3, 12, 8))
			{
				@Override protected void paintComponent(java.awt.Graphics g)
				{
					super.paintComponent(g);
					java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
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
						// Dark outline bars
						g2.setColor(new Color(28, 25, 22));
						g2.fillRect(col1 - 4, r0, 8, r4 - r0);
						g2.fillRect(col0, r1 - 4, col2 - col0, 8);
						g2.fillRect(col0, r2 - 4, col2 - col0, 8);
						g2.fillRect(col0 - 4, r2, 8, r4 - r2);
						g2.fillRect(col2 - 4, r2, 8, r4 - r2);
						// Inner metallic bars
						g2.setColor(new Color(58, 53, 47));
						g2.fillRect(col1 - 2, r0, 4, r4 - r0);
						g2.fillRect(col0, r1 - 2, col2 - col0, 4);
						g2.fillRect(col0, r2 - 2, col2 - col0, 4);
						g2.fillRect(col0 - 2, r2, 4, r4 - r2);
						g2.fillRect(col2 - 2, r2, 4, r4 - r2);
					}
					g2.dispose();
				}
			};
			grid.setOpaque(true);
			grid.setBackground(OSRS_BAG_BG);
			grid.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(HolyEmpireTheme.SILVER_EDGE, 1),
				BorderFactory.createEmptyBorder(10, 18, 10, 18)));
			com.google.gson.JsonArray slots = person.state.has("equipment") ? person.state.getAsJsonArray("equipment") : new com.google.gson.JsonArray();
			String[] layout = {"", "HEAD", "", "CAPE", "AMULET", "AMMO", "WEAPON", "BODY", "SHIELD", "", "LEGS", "", "GLOVES", "BOOTS", "RING"};
			for (String slot : layout)
			{
				if (slot.isEmpty())
				{
					grid.add(new JLabel());
					continue;
				}
				net.runelite.api.EquipmentInventorySlot e = net.runelite.api.EquipmentInventorySlot.valueOf(slot);
				String niceName = slot.substring(0, 1) + slot.substring(1).toLowerCase(Locale.ROOT);
				grid.add(partyEquipmentSlot(slots, e.getSlotIdx(), niceName, equipmentPlaceholderSprite(slot)));
			}
			wrapper.add(grid, BorderLayout.CENTER);
		}
		else if (tabIndex == 2)
		{
			// Prayers: OSRS_BAG_BG 5-column prayer book + bottom Prayer orb current/base footer
			JPanel box = new JPanel(new BorderLayout(0, 4));
			box.setOpaque(true);
			box.setBackground(OSRS_BAG_BG);
			box.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(HolyEmpireTheme.SILVER_EDGE, 1),
				BorderFactory.createEmptyBorder(6, 4, 6, 4)));
			JPanel grid = new JPanel(new GridLayout(0, 5, 2, 2));
			grid.setOpaque(false);
			java.util.Set<String> active = new java.util.HashSet<>();
			if (person.state.has("prayers"))
			{
				for (com.google.gson.JsonElement p : person.state.getAsJsonArray("prayers"))
				{
					active.add(p.getAsString());
				}
			}
			java.util.Set<String> unlocked = new java.util.HashSet<>();
			boolean hasUnlockedList = person.state.has("unlocked_prayers");
			if (hasUnlockedList)
			{
				for (com.google.gson.JsonElement p : person.state.getAsJsonArray("unlocked_prayers"))
				{
					unlocked.add(p.getAsString());
				}
			}
			int prayerReal = 1, prayerBoost = 1;
			if (person.state.has("skills") && person.state.getAsJsonObject("skills").has("PRAYER"))
			{
				try
				{
					com.google.gson.JsonArray pair = person.state.getAsJsonObject("skills").getAsJsonArray("PRAYER");
					prayerReal = pair.get(0).getAsInt();
					prayerBoost = pair.get(1).getAsInt();
				}
				catch (RuntimeException ignored) {}
			}
			Object[][] standardPrayers = {
				{"THICK_SKIN", 1}, {"BURST_OF_STRENGTH", 4}, {"CLARITY_OF_THOUGHT", 7}, {"SHARP_EYE", 8}, {"MYSTIC_WILL", 9},
				{"ROCK_SKIN", 10}, {"SUPERHUMAN_STRENGTH", 13}, {"IMPROVED_REFLEXES", 16}, {"RAPID_RESTORE", 19}, {"RAPID_HEAL", 22},
				{"PROTECT_ITEM", 25}, {"HAWK_EYE", 26}, {"MYSTIC_LORE", 27}, {"STEEL_SKIN", 28}, {"ULTIMATE_STRENGTH", 31},
				{"INCREDIBLE_REFLEXES", 34}, {"PROTECT_FROM_MAGIC", 37}, {"PROTECT_FROM_MISSILES", 40}, {"PROTECT_FROM_MELEE", 43}, {"EAGLE_EYE", 44},
				{"MYSTIC_MIGHT", 45}, {"RETRIBUTION", 46}, {"REDEMPTION", 49}, {"SMITE", 52}, {"PRESERVE", 55},
				{"CHIVALRY", 60}, {"DEADEYE", 62}, {"MYSTIC_VIGOUR", 63}, {"PIETY", 70}, {"RIGOUR", 74}, {"AUGURY", 77}
			};
			for (Object[] entry : standardPrayers)
			{
				String prayerName = (String) entry[0];
				int reqLvl = (Integer) entry[1];
				boolean on = active.contains(prayerName);
				boolean usable = on || (hasUnlockedList ? unlocked.contains(prayerName) : prayerReal >= reqLvl);
				String labelText = prayerName.replace('_', ' ');
				JLabel cell = spriteBgLabel(on ? net.runelite.api.SpriteID.ACTIVATED_PRAYER_BACKGROUND : -1, new Dimension(34, 34));
				cell.setToolTipText(labelText + (on ? " (Active)" : usable ? "" : " (Locked)"));
				int sprite = prayerSpriteId(prayerName, usable);
				if (sprite >= 0)
				{
					applyCachedSprite(cell, sprite, 0);
				}
				else
				{
					cell.setText(labelText.substring(0, Math.min(4, labelText.length())));
					cell.setFont(cell.getFont().deriveFont(9f));
				}
				grid.add(cell);
			}
			box.add(grid, BorderLayout.CENTER);
			JLabel prayFooter = new JLabel(prayerBoost + "/" + prayerReal, SwingConstants.CENTER);
			prayFooter.setFont(net.runelite.client.ui.FontManager.getRunescapeSmallFont());
			prayFooter.setForeground(OSRS_YELLOW);
			prayFooter.setToolTipText("Prayer");
			applyCachedSprite(prayFooter, net.runelite.api.SpriteID.MINIMAP_ORB_PRAYER_ICON, 16);
			box.add(prayFooter, BorderLayout.SOUTH);
			wrapper.add(box, BorderLayout.CENTER);
		}
		else
		{
			// Skills: Hub Party Panel OSRS 3-column split-tile grid + full-width black Total level bar
			JPanel box = new JPanel(new BorderLayout(0, 4));
			box.setOpaque(true);
			box.setBackground(OSRS_BAG_BG);
			box.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(HolyEmpireTheme.SILVER_EDGE, 1),
				BorderFactory.createEmptyBorder(4, 4, 4, 4)));
			JPanel grid = new JPanel(new GridLayout(0, 3, 2, 2));
			grid.setOpaque(false);
			com.google.gson.JsonObject sk = person.state.has("skills") ? person.state.getAsJsonObject("skills") : new com.google.gson.JsonObject();
			net.runelite.api.Skill[] order = {
				net.runelite.api.Skill.ATTACK, net.runelite.api.Skill.HITPOINTS, net.runelite.api.Skill.MINING,
				net.runelite.api.Skill.STRENGTH, net.runelite.api.Skill.AGILITY, net.runelite.api.Skill.SMITHING,
				net.runelite.api.Skill.DEFENCE, net.runelite.api.Skill.HERBLORE, net.runelite.api.Skill.FISHING,
				net.runelite.api.Skill.RANGED, net.runelite.api.Skill.THIEVING, net.runelite.api.Skill.COOKING,
				net.runelite.api.Skill.PRAYER, net.runelite.api.Skill.CRAFTING, net.runelite.api.Skill.FIREMAKING,
				net.runelite.api.Skill.MAGIC, net.runelite.api.Skill.FLETCHING, net.runelite.api.Skill.WOODCUTTING,
				net.runelite.api.Skill.RUNECRAFT, net.runelite.api.Skill.SLAYER, net.runelite.api.Skill.FARMING,
				net.runelite.api.Skill.CONSTRUCTION, net.runelite.api.Skill.HUNTER, net.runelite.api.Skill.SAILING
			};
			int total = 0;
			for (net.runelite.api.Skill skill : order)
			{
				if (!sk.has(skill.name())) continue;
				try
				{
					com.google.gson.JsonArray pair = sk.getAsJsonArray(skill.name());
					int real = pair.get(0).getAsInt();
					int boost = pair.get(1).getAsInt();
					total += real;
					grid.add(osrsSkillTile(skill, boost, real));
				}
				catch (RuntimeException ignored) {}
			}
			box.add(grid, BorderLayout.CENTER);
			JLabel totalBar = new JLabel("Total level: " + total, SwingConstants.CENTER);
			totalBar.setFont(net.runelite.client.ui.FontManager.getRunescapeSmallFont());
			totalBar.setForeground(OSRS_YELLOW);
			totalBar.setOpaque(true);
			totalBar.setBackground(Color.BLACK);
			totalBar.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(new Color(85, 80, 72), 1),
				BorderFactory.createEmptyBorder(4, 4, 4, 4)));
			box.add(totalBar, BorderLayout.SOUTH);
			wrapper.add(box, BorderLayout.CENTER);
		}
		return wrapper;
	}

	private static int prayerSpriteId(String prayerName, boolean enabled)
	{
		if (prayerName == null)
		{
			return -1;
		}
		switch (prayerName)
		{
			case "THICK_SKIN": return enabled ? net.runelite.api.SpriteID.PRAYER_THICK_SKIN : net.runelite.api.SpriteID.PRAYER_THICK_SKIN_DISABLED;
			case "BURST_OF_STRENGTH": return enabled ? net.runelite.api.SpriteID.PRAYER_BURST_OF_STRENGTH : net.runelite.api.SpriteID.PRAYER_BURST_OF_STRENGTH_DISABLED;
			case "CLARITY_OF_THOUGHT": return enabled ? net.runelite.api.SpriteID.PRAYER_CLARITY_OF_THOUGHT : net.runelite.api.SpriteID.PRAYER_CLARITY_OF_THOUGHT_DISABLED;
			case "SHARP_EYE": return enabled ? net.runelite.api.SpriteID.PRAYER_SHARP_EYE : net.runelite.api.SpriteID.PRAYER_SHARP_EYE_DISABLED;
			case "MYSTIC_WILL": return enabled ? net.runelite.api.SpriteID.PRAYER_MYSTIC_WILL : net.runelite.api.SpriteID.PRAYER_MYSTIC_WILL_DISABLED;
			case "ROCK_SKIN": return enabled ? net.runelite.api.SpriteID.PRAYER_ROCK_SKIN : net.runelite.api.SpriteID.PRAYER_ROCK_SKIN_DISABLED;
			case "SUPERHUMAN_STRENGTH": return enabled ? net.runelite.api.SpriteID.PRAYER_SUPERHUMAN_STRENGTH : net.runelite.api.SpriteID.PRAYER_SUPERHUMAN_STRENGTH_DISABLED;
			case "IMPROVED_REFLEXES": return enabled ? net.runelite.api.SpriteID.PRAYER_IMPROVED_REFLEXES : net.runelite.api.SpriteID.PRAYER_IMPROVED_REFLEXES_DISABLED;
			case "RAPID_RESTORE": return enabled ? net.runelite.api.SpriteID.PRAYER_RAPID_RESTORE : net.runelite.api.SpriteID.PRAYER_RAPID_RESTORE_DISABLED;
			case "RAPID_HEAL": return enabled ? net.runelite.api.SpriteID.PRAYER_RAPID_HEAL : net.runelite.api.SpriteID.PRAYER_RAPID_HEAL_DISABLED;
			case "PROTECT_ITEM": return enabled ? net.runelite.api.SpriteID.PRAYER_PROTECT_ITEM : net.runelite.api.SpriteID.PRAYER_PROTECT_ITEM_DISABLED;
			case "HAWK_EYE": return enabled ? net.runelite.api.SpriteID.PRAYER_HAWK_EYE : net.runelite.api.SpriteID.PRAYER_HAWK_EYE_DISABLED;
			case "MYSTIC_LORE": return enabled ? net.runelite.api.SpriteID.PRAYER_MYSTIC_LORE : net.runelite.api.SpriteID.PRAYER_MYSTIC_LORE_DISABLED;
			case "STEEL_SKIN": return enabled ? net.runelite.api.SpriteID.PRAYER_STEEL_SKIN : net.runelite.api.SpriteID.PRAYER_STEEL_SKIN_DISABLED;
			case "ULTIMATE_STRENGTH": return enabled ? net.runelite.api.SpriteID.PRAYER_ULTIMATE_STRENGTH : net.runelite.api.SpriteID.PRAYER_ULTIMATE_STRENGTH_DISABLED;
			case "INCREDIBLE_REFLEXES": return enabled ? net.runelite.api.SpriteID.PRAYER_INCREDIBLE_REFLEXES : net.runelite.api.SpriteID.PRAYER_INCREDIBLE_REFLEXES_DISABLED;
			case "PROTECT_FROM_MAGIC": return enabled ? net.runelite.api.SpriteID.PRAYER_PROTECT_FROM_MAGIC : net.runelite.api.SpriteID.PRAYER_PROTECT_FROM_MAGIC_DISABLED;
			case "PROTECT_FROM_MISSILES": return enabled ? net.runelite.api.SpriteID.PRAYER_PROTECT_FROM_MISSILES : net.runelite.api.SpriteID.PRAYER_PROTECT_FROM_MISSILES_DISABLED;
			case "PROTECT_FROM_MELEE": return enabled ? net.runelite.api.SpriteID.PRAYER_PROTECT_FROM_MELEE : net.runelite.api.SpriteID.PRAYER_PROTECT_FROM_MELEE_DISABLED;
			case "EAGLE_EYE": return enabled ? net.runelite.api.SpriteID.PRAYER_EAGLE_EYE : net.runelite.api.SpriteID.PRAYER_EAGLE_EYE_DISABLED;
			case "MYSTIC_MIGHT": return enabled ? net.runelite.api.SpriteID.PRAYER_MYSTIC_MIGHT : net.runelite.api.SpriteID.PRAYER_MYSTIC_MIGHT_DISABLED;
			case "RETRIBUTION": return enabled ? net.runelite.api.SpriteID.PRAYER_RETRIBUTION : net.runelite.api.SpriteID.PRAYER_RETRIBUTION_DISABLED;
			case "REDEMPTION": return enabled ? net.runelite.api.SpriteID.PRAYER_REDEMPTION : net.runelite.api.SpriteID.PRAYER_REDEMPTION_DISABLED;
			case "SMITE": return enabled ? net.runelite.api.SpriteID.PRAYER_SMITE : net.runelite.api.SpriteID.PRAYER_SMITE_DISABLED;
			case "CHIVALRY": return enabled ? net.runelite.api.SpriteID.PRAYER_CHIVALRY : net.runelite.api.SpriteID.PRAYER_CHIVALRY_DISABLED;
			case "DEADEYE": return enabled ? net.runelite.api.SpriteID.PRAYER_DEADEYE : net.runelite.api.SpriteID.PRAYER_DEADEYE_DISABLED;
			case "MYSTIC_VIGOUR": return enabled ? net.runelite.api.SpriteID.PRAYER_MYSTIC_VIGOUR : net.runelite.api.SpriteID.PRAYER_MYSTIC_VIGOUR_DISABLED;
			case "PIETY": return enabled ? net.runelite.api.SpriteID.PRAYER_PIETY : net.runelite.api.SpriteID.PRAYER_PIETY_DISABLED;
			case "PRESERVE": return enabled ? net.runelite.api.SpriteID.PRAYER_PRESERVE : net.runelite.api.SpriteID.PRAYER_PRESERVE_DISABLED;
			case "RIGOUR": return enabled ? net.runelite.api.SpriteID.PRAYER_RIGOUR : net.runelite.api.SpriteID.PRAYER_RIGOUR_DISABLED;
			case "AUGURY": return enabled ? net.runelite.api.SpriteID.PRAYER_AUGURY : net.runelite.api.SpriteID.PRAYER_AUGURY_DISABLED;
			default: return -1;
		}
	}

	private void showHome()
	{
		String query = WomDirectoryClient.normalize(globalSearch.getText());
		String target = globalSearch.getText().trim();
		List<String> privateMatches =
			officerSettingsEligible && banCacheFresh()
				? FederationRecruitmentGuard.matchingChapters(banDirectory, target)
				: Collections.emptyList();
		boolean rostered = members.containsKey(WomDirectoryClient.normalize(target));
		List<String> localMatches =
			rostered ? Collections.emptyList() : banRegistry.matches(target);
		boolean publicMatch = FederationPublicBanWarnings.matches(target, publicBanHashes, members);
		String warningText =
			!privateMatches.isEmpty()
				? FederationRecruitmentGuard.warningText(target, privateMatches, true)
			: !localMatches.isEmpty()
				? FederationRecruitmentGuard.warningText(target, localMatches, true)
			: publicMatch ? FederationPublicBanWarnings.publicWarningText(target)
						  : null;
		if (warningText != null)
		{
			JTextArea warning = new JTextArea(warningText);
			warning.setName("holyEmpireRecruitWarning");
			warning.setEditable(false);
			warning.setFocusable(false);
			warning.setOpaque(false);
			warning.setLineWrap(true);
			warning.setWrapStyleWord(true);
			warning.setForeground(new Color(240, 100, 100));
			warning.setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));
			warning.setMaximumSize(new Dimension(Integer.MAX_VALUE, 105));
			addAligned(warning);
		}
		if (!query.isEmpty() && !members.isEmpty())
		{
			List<String> matches = HolyEmpireRosterIndex.searchLinked(members, chapters, query);
			heading("Global results · " + matches.size(), 12);
			for (int i = 0; i < Math.min(matches.size(), SEARCH_PREVIEW_LIMIT); i++)
			{
				addGlobalResult(matches.get(i));
			}
			if (matches.isEmpty())
			{
				addAligned(new JLabel("No matching members or chapters."));
			}
			if (matches.size() > SEARCH_PREVIEW_LIMIT)
			{
				addAligned(
					new JLabel("Showing " + SEARCH_PREVIEW_LIMIT + "; refine search for more."));
			}
		}
		heading("Chapters of the Holy Empire", 13);
		for (HolyEmpireChapterCatalog.Chapter info : HolyEmpireChapterCatalog.ORDERED)
		{
			final String clan = info.name;
			List<WomDirectoryClient.ChapterMember> roster =
				chapters.getOrDefault(clan, Collections.emptyList());
			JButton chapter = HolyEmpireTheme.button("", false);
			chapter.setName("holyEmpireChapter:" + clan);
			chapter.setLayout(new BorderLayout(7, 0));
			chapter.setFocusPainted(false);
			chapter.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));
			chapter.setPreferredSize(new Dimension(210, 58));
			chapter.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(HolyEmpireTheme.GOLD_EDGE),
				BorderFactory.createEmptyBorder(6, 7, 6, 7)));

			JLabel chapterIcon =
				new JLabel(HolyEmpireAssets.chapterIcon(info.iconKey, info.iconSha256));
			chapterIcon.setName("holyEmpireChapterIcon:" + clan);
			chapter.add(chapterIcon, BorderLayout.WEST);

			JPanel lines = new JPanel();
			lines.setOpaque(false);
			lines.setLayout(new BoxLayout(lines, BoxLayout.Y_AXIS));
			JLabel title = SwingTextSafety.plainLabel(clan);
			title.setName("holyEmpireChapterTitle:" + clan);
			title.setFont(
				title.getFont().deriveFont(Font.BOLD, HolyEmpireTheme.CHAPTER_NAME_FONT_SIZE_PT));
			title.setAlignmentX(LEFT_ALIGNMENT);
			JLabel subtitle = SwingTextSafety.plainLabel(info.subtitle());
			subtitle.setName("holyEmpireChapterDescription:" + clan);
			subtitle.setForeground(HolyEmpireTheme.MUTED);
			subtitle.setFont(subtitle.getFont().deriveFont(14f));
			subtitle.setAlignmentX(LEFT_ALIGNMENT);
			lines.add(title);
			lines.add(Box.createVerticalStrut(3));
			lines.add(subtitle);
			chapter.add(lines, BorderLayout.CENTER);

			JLabel count = new JLabel(info.hasWomRoster() ? Integer.toString(roster.size()) : "—");
			count.setForeground(HolyEmpireTheme.GOLD);
			count.setName("holyEmpireChapterCount:" + clan);
			chapter.add(count, BorderLayout.EAST);
			if (!info.hasWomRoster())
			{
				chapter.setToolTipText("No Wise Old Man group configured for " + clan);
			}
			else
			{
				chapter.setToolTipText(clan + " · " + roster.size() + " members");
			}
			chapter.addActionListener(e -> {
				selectedChapter = clan;
				chapterSearch.setText("");
				refresh();
			});
			addAligned(chapter);
			content.add(Box.createVerticalStrut(5));
		}
		String total = String.format(Locale.ROOT, "%,d", members.size());
		String full = total + " players · " + HolyEmpireChapterCatalog.ORDERED.size() +
					  " chapters · " + chapters.size() + " WOM rosters" +
					  (cachedStale ? " · WOM cached" : "");
		setHtmlStatus(full, "<html>" + total + " players · " +
								HolyEmpireChapterCatalog.ORDERED.size() + " chapters<br>" +
								chapters.size() + " WOM rosters" +
								(cachedStale ? " · WOM cached" : "") + "</html>");
	}

	private static JLabel altSubtitleLabel(String label, String componentName)
	{
		JLabel alt = SwingTextSafety.plainLabel(label);
		alt.setName(componentName);
		alt.setForeground(HolyEmpireTheme.MUTED);
		alt.setFont(alt.getFont().deriveFont(10f));
		alt.setAlignmentX(LEFT_ALIGNMENT);
		return alt;
	}

	private void addRankRow(WomDirectoryClient.ChapterMember member)
	{
		JPanel row = new JPanel(new BorderLayout(5, 1));
		row.setName("holyEmpireRosterRow:" + member.name);
		HolyEmpireTheme.styleRow(row, HolyEmpireRankDisplay.isEmperor(member.name), false);
		JLabel name = SwingTextSafety.plainLabel(member.name);
		name.setFont(name.getFont().deriveFont(Font.BOLD));
		name.setForeground(HolyEmpireRankDisplay.isEmperor(member.name) ? HolyEmpireRankDisplay.GOLD
																		: HolyEmpireTheme.TEXT);
		JLabel rank = SwingTextSafety.plainLabel(HolyEmpireRankDisplay.title(member));
		rank.setName("holyEmpireRank:" + member.name);
		rank.setIcon(HolyEmpireRankDisplay.icon(member));
		rank.setIconTextGap(4);
		rank.setForeground(HolyEmpireRankDisplay.titleColor(member));
		// Keep the existing name and rank components directly on the row:
		// accessibility and plugin UI consumers depend on that structure.
		row.add(name, BorderLayout.WEST);
		row.add(rank, BorderLayout.EAST);
		if (member.alt)
		{
			JLabel alt = altSubtitleLabel(member.altSubtitle(),
				"holyEmpireRosterAltOf:" + member.name);
			alt.setBorder(BorderFactory.createEmptyBorder(0, 2, 1, 0));
			row.add(alt, BorderLayout.SOUTH);
		}
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, member.alt ? 48 : 31));
		addAligned(row);
	}

	private void showChapter()
	{
		String clan = selectedChapter;
		HolyEmpireChapterCatalog.Chapter info = HolyEmpireChapterCatalog.get(clan);
		chapterTitle.setText(clan);
		chapterTitle.setIcon(
			info == null ? null : HolyEmpireAssets.chapterIcon(info.iconKey, info.iconSha256));
		chapterTitle.setIconTextGap(7);
		if (info != null && !info.hasWomRoster())
		{
			heading("Roster unavailable", 12);
			addAligned(new JLabel("Wise Old Man group not configured."));
			setHtmlStatus(clan + " · awaiting WOM group ID",
						  "<html>" + SwingTextSafety.escapeHtml(clan) +
							  "<br>Awaiting WOM group ID</html>");
			return;
		}
		List<WomDirectoryClient.ChapterMember> all =
			chapters.getOrDefault(clan, Collections.emptyList());
		List<WomDirectoryClient.ChapterMember> sorted = new ArrayList<>(all);
		// Also reorder central/cached rosters that were produced before this override.
		sorted.sort(Comparator.comparingInt(m -> HolyEmpireRankDisplay.isEmperor(m.name) ? 0 : 1));
		List<WomDirectoryClient.ChapterMember> filtered =
			HolyEmpireRosterIndex.searchChapter(sorted, chapterSearch.getText(), members, chapters);
		heading("Roster · " + filtered.size() + " / " + all.size(), 12);
		if (filtered.isEmpty())
		{
			addAligned(new JLabel("No matching members."));
		}
		for (WomDirectoryClient.ChapterMember member : filtered)
		{
			addRankRow(member);
		}
		setHtmlStatus(clan + " · WOM rank order" + (cachedStale ? " · cached" : ""),
					  "<html>" + SwingTextSafety.escapeHtml(clan) + "<br>WOM rank order" +
						  (cachedStale ? " · cached" : "") + "</html>");
	}

	private static boolean banNameMatches(String name, String query)
	{
		return WomDirectoryClient.normalize(name).contains(WomDirectoryClient.normalize(query));
	}

	private List<FederationBanDirectoryClient.Entry> filteredBans(String chapter, String query)
	{
		if (banDirectory == null)
		{
			return Collections.emptyList();
		}
		List<FederationBanDirectoryClient.Entry> selected = new ArrayList<>();
		for (FederationBanDirectoryClient.Entry entry : sortedBanEntries)
		{
			if ((chapter == null || chapter.equals(entry.chapter)) &&
				banNameMatches(entry.name, query))
			{
				selected.add(entry);
			}
		}
		// Cached entries are sorted once, not on every search keystroke.
		return selected;
	}

	private void addBanEntry(FederationBanDirectoryClient.Entry entry, boolean showChapter)
	{
		JPanel row = new JPanel(new BorderLayout(4, 1));
		row.setName("holyEmpireBanEntry");
		HolyEmpireTheme.styleRow(row, false, true);
		JLabel name = SwingTextSafety.plainLabel(entry.name);
		name.setFont(name.getFont().deriveFont(Font.BOLD));
		name.setForeground(HolyEmpireTheme.TEXT);
		row.add(name, BorderLayout.WEST);
		JLabel details = SwingTextSafety.plainLabel(
			(showChapter ? entry.chapter + " · " : "") +
			(entry.identityStatus.equals("tracked") ? "WOM tracked" : "Name not yet tracked"));
		details.setFont(details.getFont().deriveFont(10f));
		details.setForeground(HolyEmpireTheme.MUTED);
		JPanel metadata = new JPanel();
		metadata.setOpaque(false);
		metadata.setLayout(new BoxLayout(metadata, BoxLayout.Y_AXIS));
		metadata.add(details);
		if (!entry.category.isEmpty())
		{
			String summary = entry.reason.replace('\n', ' ').replace('\t',' ').trim();
			if (summary.length() > 95)
				summary = summary.substring(0, 95) + "…";
			JLabel explanation = SwingTextSafety.plainLabel(
				"Reason: " + entry.category +
				(entry.reason.isEmpty() ? "" : " — " + summary));
			explanation.setName("holyEmpireBanReason:" + entry.name);
			explanation.setForeground(HolyEmpireTheme.GOLD);
			explanation.setFont(explanation.getFont().deriveFont(11f));
			explanation.setToolTipText("Category: " + entry.category +
				"\nReason: " + (entry.reason.isEmpty() ? "Not specified" : entry.reason) +
				(entry.discordPosted ? "\nPosted by Servo-Skull in #ban-list" :
				 "\nPrivate staff record"));
			metadata.add(explanation);
		}
		row.add(metadata, BorderLayout.SOUTH);
		// Only the matching chapter's currently authorized officer may clear.
		// The entry stays banned; this only removes private annotation fields.
		if (verified && officerSettingsEligible &&
			banDirectory != null && banReasonClearAction != null &&
			!entry.category.isEmpty() && banReasonClearAuthorized.test(entry))
		{
			FederationBanDirectoryClient.Chapter chapter =
				banDirectory.chapters.get(entry.chapter);
			if (chapter != null)
			{
				JButton clear = HolyEmpireTheme.button("Clear", false);
				clear.setName("holyEmpireClearBanReason:" + entry.chapter + ":" + entry.name);
				clear.setFont(clear.getFont().deriveFont(10f));
				clear.setToolTipText("Clear saved category and reason. Does not unban this player.");
				clear.addActionListener(e -> banReasonClearAction.accept(entry, chapter.revision));
				row.add(clear, BorderLayout.EAST);
			}
		}
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE,
			entry.category.isEmpty() ? 46 : 70));
		addAligned(row);
	}

	private static String eventDate(java.time.Instant date)
	{
		return java.time.format.DateTimeFormatter
			.ofPattern("EEE, MMM d · h:mm a z", Locale.getDefault())
			.withZone(java.time.ZoneId.systemDefault())
			.format(date);
	}

	/** Collapsed cards retain the regular date unless the event is actually live. */
	static String collapsedEventTime(java.time.Instant start, java.time.Instant end,
		java.time.Instant now)
	{
		String state = EventTimeDisplay.label(start, end, now,
			java.time.ZoneId.systemDefault());
		return "HAPPENING NOW".equals(state) ? state :
			start == null ? "Date unavailable" : eventDate(start);
	}

	static Color eventTimeColor(String state)
	{
		return "HAPPENING NOW".equals(state) ? HolyEmpireTheme.RSVP_GOING_EDGE :
			HolyEmpireTheme.MUTED;
	}

	/** Mix only public Empire events with the privately authenticated native chapter. */
	private void showEvents()
	{
		activeEventClocks.clear();
		centeredHeading(showingEventHistory ? "Event History" : "Events", 17,
						"holyEmpireEventsHeading");
		JButton historyButton = HolyEmpireTheme.button(
			showingEventHistory ? "Back to Upcoming Events" : "Event History", false);
		historyButton.setName(showingEventHistory ? "holyEmpireEventsHistoryBack"
												  : "holyEmpireEventsHistoryOpen");
		historyButton.setRequestFocusEnabled(false);
		historyButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
		historyButton.addActionListener(e -> {
			showingEventHistory = !showingEventHistory;
			if (showingEventHistory)
			{
				// The report index is authoritative, not the existence of a past
				// Discord event. Clear old results while requesting fresh ones.
				eventAttendanceNumbers = java.util.Collections.emptyMap();
				if (attendanceHistoryLoader != null)
					attendanceHistoryLoader.run();
			}
			refresh();
		});
		addAligned(historyButton);
		content.add(Box.createVerticalStrut(6));
		if (showingEventHistory)
		{
			showEventHistory();
			return;
		}
		JButton refreshButton = HolyEmpireTheme.button("Refresh Events", false);
		refreshButton.setName("holyEmpireEventsRefresh");
		// Clicking must not steal keyboard focus and scroll the viewport to a
		// replacement component when the Events panel is rebuilt.
		refreshButton.setRequestFocusEnabled(false);
		refreshButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
		refreshButton.addActionListener(e -> {
			requestEvents(true);
			requestChapterEvents();
		});
		addAligned(refreshButton);
		content.add(Box.createVerticalStrut(6));
		// Manual attendance belongs exclusively to Admin Controls, not
		// the public Events tab, whether tracking or already finished.
		if (attendanceReport != null && !"manual".equals(attendanceReport.scope) &&
			(viewingAttendance() || viewingEventAttendance()))
		{
			heading("Attendance", 14);
			showAttendanceReport();
			content.add(Box.createVerticalStrut(10));
		}

		if (eventsLoading)
		{
			JLabel loading = SwingTextSafety.plainLabel("Loading Empire events...");
			loading.setName("holyEmpireEventsLoading");
			addAligned(loading);
		}
		else if (eventsError != null)
		{
			JLabel failure =
				SwingTextSafety.plainLabel("Empire events unavailable. Use Refresh to retry.");
			failure.setName("holyEmpireEventsError");
			addAligned(failure);
		}
		else if (eventFeed == null)
		{
			addAligned(SwingTextSafety.plainLabel("Empire calendar not loaded."));
		}

		if (activeEventChapter.isEmpty())
		{
			addAligned(SwingTextSafety.plainLabel(
				"Join your recognized chapter to view private chapter events."));
		}
		else
		{
			if (chapterEventsLoading)
			{
				JLabel loading = SwingTextSafety.plainLabel("Loading your chapter events...");
				loading.setName("holyEmpireChapterEventsLoading");
				addAligned(loading);
			}
			if (chapterEventsError != null)
			{
				JTextArea error = readableText(chapterEventsError);
				error.setName("holyEmpireChapterEventsError");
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
				JTextArea result = readableText(rsvpResultMessage);
				result.setName("holyEmpireRsvpStatus");
				result.setForeground(HolyEmpireTheme.MUTED);
				addAligned(result);
			}
		}
		content.add(Box.createVerticalStrut(6));

		List<DiscordEventsClient.Event> entries = new ArrayList<>();
		if (eventFeed != null)
		{
			// Discord's official scheduled-event list is always Empire-wide.
			for (DiscordEventsClient.Event event : eventFeed.events)
			{
				if ("empire".equals(event.scope))
				{
					entries.add(event);
				}
			}
		}
		if (eventMemberConnected)
		{
			for (DiscordEventsClient.Event event : chapterEventFeed)
			{
				if ("chapter".equals(event.scope) &&
					("*".equals(activeEventChapter) || activeEventChapter.equals(event.chapter)))
				{
					entries.add(event);
				}
			}
		}
		supplementRememberedEvents(entries);
		java.time.Instant now = java.time.Instant.now();
		List<DiscordEventsClient.Event> upcoming = EventHistory.current(entries, now);
		for (DiscordEventsClient.Event event : entries)
		{
			if (trackingEvent(event.id) &&
				upcoming.stream().noneMatch(item -> item.id.equals(event.id)))
				upcoming.add(event);
		}
		if (attendanceReport != null && attendanceReport.running &&
			trackedAttendanceEvent != null &&
			!pruneAbsentEvent(trackedAttendanceEvent) &&
			attendanceReport.eventId.equals(trackedAttendanceEvent.id) &&
			upcoming.stream().noneMatch(e -> e.id.equals(trackedAttendanceEvent.id)))
			upcoming.add(trackedAttendanceEvent);
		List<DiscordEventsClient.Event> history = EventHistory.past(entries, now, eventHistoryDays);
		history.removeIf(event -> trackingEvent(event.id));
		if (upcoming.isEmpty() && !eventsLoading && !chapterEventsLoading)
		{
			addAligned(SwingTextSafety.plainLabel("No upcoming events loaded."));
		}
		for (DiscordEventsClient.Event event : upcoming)
		{
			addEventCard(event, false);
		}
		setStatus("Displayed upcoming Empire and chapter events", upcoming.size() + " upcoming");
	}

	private void showEventHistory()
	{
		JTextArea window =
			readableText("Past " + eventHistoryDays + (eventHistoryDays == 1 ? " day" : " days") +
						 " · Change under Holy Empire settings");
		window.setName("holyEmpireEventHistoryWindow");
		addAligned(window);
		content.add(Box.createVerticalStrut(6));
		List<DiscordEventsClient.Event> entries = new ArrayList<>();
		if (eventFeed != null)
		{
			for (DiscordEventsClient.Event event : eventFeed.events)
			{
				if ("empire".equals(event.scope))
				{
					entries.add(event);
				}
			}
		}
		if (eventMemberConnected)
		{
			for (DiscordEventsClient.Event event : chapterEventFeed)
			{
				if ("chapter".equals(event.scope) &&
					("*".equals(activeEventChapter) || activeEventChapter.equals(event.chapter)))
				{
					entries.add(event);
				}
			}
		}
		supplementRememberedEvents(entries);
		List<DiscordEventsClient.Event> history =
			EventHistory.past(entries, java.time.Instant.now(), eventHistoryDays);
		history.removeIf(event -> trackingEvent(event.id));
		if (history.isEmpty() && !eventsLoading && !chapterEventsLoading)
		{
			JLabel empty = SwingTextSafety.plainLabel("No events in this history window.");
			empty.setName("holyEmpireEventHistoryEmpty");
			addAligned(empty);
		}
		else if (history.isEmpty())
		{
			addAligned(SwingTextSafety.plainLabel("Loading past events..."));
		}
		for (DiscordEventsClient.Event event : history)
		{
			addEventCard(event, true);
		}
		setStatus("Displayed Empire and chapter history", history.size() + " historical events");
	}

	/** Fit an event image across the card's content area without distortion. */
	static ImageIcon fitEventCardImage(ImageIcon source, int targetWidth)
	{
		if (source == null || source.getIconWidth() < 1 || source.getIconHeight() < 1)
			return null;
		int width = Math.max(1, Math.min(580, targetWidth));
		int height = Math.max(
			1, Math.round(source.getIconHeight() * (width / (float)source.getIconWidth())));
		Image resized = source.getImage().getScaledInstance(width, height, java.awt.Image.SCALE_SMOOTH);
		return new ImageIcon(resized);
	}

	static boolean eventAttendanceWindow(
		java.time.Instant start, java.time.Instant end, java.time.Instant now)
	{
		return start != null && now != null &&
			!now.isBefore(start.minusSeconds(3600)) &&
			(end == null || now.isBefore(end));
	}

	private void addEventCard(DiscordEventsClient.Event event, boolean historical)
	{
		String cacheKey = (historical ? "past:" : "next:") + event.scope + ":" + event.id;
		String collapseKey = event.scope + ":" + event.id;
		boolean initiallyCollapsed = collapsedEventIds.contains(collapseKey);
		List<Object> signature = new ArrayList<>(eventSignature(event));
		// RSVP permission is part of the card's visible state even when
		// its Discord event payload is unchanged.
		signature.add(!historical && "chapter".equals(event.scope) &&
					  chapterRsvpAuthorized != null && chapterRsvpHandler != null &&
					  chapterRsvpAuthorized.getAsBoolean());
		signature.add(!historical && viewingAttendance());
		signature.add(attendanceReport == null ? "" : attendanceReport.eventId);
		signature.add(attendanceReport != null && attendanceReport.running);
		signature.add(attendanceServerStates.containsKey(event.id)
						  ? attendanceServerStates.get(event.id).activeCount
						  : 0);
		signature.add(attendanceSaved);
		signature.add(historical ? eventAttendanceNumbers.get(event.id) : null);
		CachedEventCard old = eventCardCache.get(cacheKey);
		if (old != null && old.signature.equals(signature))
		{
			if (!historical)
				activeEventClocks.put(old.time, event);
			addAligned(old.panel);
			content.add(Box.createVerticalStrut(8));
			return;
		}
		JPanel card = new JPanel();
		card.setName((historical ? "holyEmpireHistoryEvent:" : "holyEmpireEvent:") + event.id);
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
		card.setOpaque(true);
		card.setBackground(HolyEmpireTheme.PANEL);
		boolean chapter = "chapter".equals(event.scope);
		card.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(chapter ? HolyEmpireTheme.SILVER_EDGE
												   : HolyEmpireTheme.GOLD_EDGE),
			BorderFactory.createEmptyBorder(7, 8, 7, 8)));
		JLabel scope = SwingTextSafety.plainLabel(chapter ? "CHAPTER EVENT" : "EMPIRE EVENT");
		scope.setName("holyEmpireEventScope:" + event.id);
		scope.setForeground(chapter ? HolyEmpireTheme.SILVER : HolyEmpireTheme.GOLD);
		scope.setFont(scope.getFont().deriveFont(Font.BOLD, 13f));
		scope.setAlignmentX(LEFT_ALIGNMENT);
		JPanel scopeStack = new JPanel();
		scopeStack.setLayout(new BoxLayout(scopeStack, BoxLayout.Y_AXIS));
		scopeStack.setOpaque(false);
		scopeStack.add(scope);
		int headerTextHeight = scope.getPreferredSize().height;
		if (chapter)
		{
			JLabel chapterHeading = SwingTextSafety.plainLabel(event.chapter);
			chapterHeading.setName("holyEmpireEventChapterHeading:" + event.id);
			chapterHeading.setForeground(HolyEmpireTheme.SILVER);
			chapterHeading.setFont(chapterHeading.getFont().deriveFont(Font.BOLD, 12f));
			chapterHeading.setAlignmentX(LEFT_ALIGNMENT);
			scopeStack.add(chapterHeading);
			headerTextHeight += chapterHeading.getPreferredSize().height;
		}
		// Separate the text and right-hand controls to prevent overlap.
		JPanel headerRow = new JPanel(new BorderLayout(6, 0));
		headerRow.setOpaque(false);
		headerRow.setAlignmentX(LEFT_ALIGNMENT);
		JButton collapse = HolyEmpireTheme.button(initiallyCollapsed ? "Expand ▾" : "Collapse ▴", false);
		collapse.setName("holyEmpireEventCollapse:" + event.id);
		collapse.setToolTipText("Toggle this event's details. Your choice is remembered between sessions.");
		collapse.setRequestFocusEnabled(false);
		collapse.setFont(collapse.getFont().deriveFont(10f));
		JPanel collapseRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
		collapseRow.setOpaque(false);
		collapseRow.add(collapse);
		headerRow.add(scopeStack, BorderLayout.CENTER);
		headerRow.add(collapseRow, BorderLayout.EAST);
		headerRow.setMaximumSize(new Dimension(Integer.MAX_VALUE,
			Math.max(headerTextHeight, collapse.getPreferredSize().height) + 3));
		JLabel interested = SwingTextSafety.plainLabel(
			"Interested: " +
			(event.interestedCount >= 0 ? Integer.toString(event.interestedCount) : "—"));
		interested.setName("holyEmpireEventInterested:" + event.id);
		interested.setToolTipText(chapter ? "Going and Maybe RSVPs combined"
										  : "Discord scheduled-event subscribers");
		interested.setForeground(chapter ? HolyEmpireTheme.SILVER : HolyEmpireTheme.GOLD);
		interested.setFont(interested.getFont().deriveFont(Font.PLAIN, 12f));
		interested.setHorizontalAlignment(SwingConstants.RIGHT);
		card.add(headerRow);
		JTextArea name = readableText(event.name);
		name.setName("holyEmpireEventName:" + event.id);
		name.setForeground(chapter ? HolyEmpireTheme.SILVER : HolyEmpireTheme.GOLD);
		name.setToolTipText(null);
		name.setFont(name.getFont().deriveFont(Font.BOLD, 18f));
		int titleWidth = Math.max(140, content.getWidth() > 0 ? content.getWidth() - 35 : 210);
		fitEventText(name, titleWidth);
		name.setAlignmentX(LEFT_ALIGNMENT);
		card.add(name);
		String compactTime = historical ? eventDate(event.start) :
			collapsedEventTime(event.start, event.end, java.time.Instant.now());
		JLabel compactDate = SwingTextSafety.plainLabel(compactTime);
		compactDate.setName("holyEmpireEventCompactDate:" + event.id);
		compactDate.setForeground(eventTimeColor(compactTime));
		compactDate.setAlignmentX(LEFT_ALIGNMENT);
		compactDate.setVisible(initiallyCollapsed);
		JLabel rsvpMark = SwingTextSafety.plainLabel("");
		rsvpMark.setName("holyEmpireEventPersonalRsvp:" + event.id);
		rsvpMark.setFont(rsvpMark.getFont().deriveFont(Font.BOLD, 18f));
		stylePersonalEventRsvp(rsvpMark,
			"empire".equals(event.scope) && historical ? "" :
			"empire".equals(event.scope) && !"going".equals(event.myRsvp)
				? "" : event.myRsvp);
		rsvpMark.setVisible(initiallyCollapsed && !rsvpMark.getText().isEmpty());
		rsvpMark.setPreferredSize(new Dimension(25, 25));
		rsvpMark.setHorizontalAlignment(SwingConstants.RIGHT);
		JPanel compactFooter = new JPanel(new BorderLayout(8, 0));
		compactFooter.setName("holyEmpireEventCompactFooter:" + event.id);
		compactFooter.setAlignmentX(LEFT_ALIGNMENT);
		compactFooter.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
		compactFooter.setOpaque(false);
		compactFooter.add(compactDate, BorderLayout.CENTER);
		compactFooter.add(rsvpMark, BorderLayout.EAST);
		compactFooter.setVisible(initiallyCollapsed);
		card.add(compactFooter);
		JPanel details = new JPanel();
		details.setName("holyEmpireEventExpanded:" + event.id);
		details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
		details.setBackground(HolyEmpireTheme.PANEL);
		details.setOpaque(false);
		details.setAlignmentX(LEFT_ALIGNMENT);
		// Keep the image between the title and the event details. Use a
		// full-width centered JLabel so a resized image stays centered.
		if (!historical && !event.imageUrl.isEmpty())
		{
			JLabel preview = SwingTextSafety.plainLabel("Loading event image...");
			preview.setName("holyEmpireEventImagePreview:" + event.id);
			preview.setForeground(HolyEmpireTheme.MUTED);
			preview.setFont(preview.getFont().deriveFont(preview.getFont().getSize2D() + 2f));
			preview.setAlignmentX(LEFT_ALIGNMENT);
			preview.setHorizontalAlignment(SwingConstants.CENTER);
			preview.setMaximumSize(
				new Dimension(Integer.MAX_VALUE, preview.getPreferredSize().height));
			details.add(Box.createVerticalStrut(5));
			details.add(preview);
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
							Math.max(180, content.getWidth() - margin.left - margin.right - 10);
					}
					usable = Math.min(580, Math.max(1, usable));
					if (usable == fittedWidth[0])
						return;
					ImageIcon scaled = fitEventCardImage(original[0], usable);
					if (scaled == null)
						return;
					fittedWidth[0] = usable;
					preview.setIcon(scaled);
					preview.setText("");
					preview.setMaximumSize(
						new Dimension(Integer.MAX_VALUE, scaled.getIconHeight()));
					preview.setPreferredSize(new Dimension(usable, scaled.getIconHeight()));
					preview.revalidate();
					fitEventCardHeight(card);
					card.revalidate();
					card.repaint();
				};
				card.addComponentListener(new java.awt.event.ComponentAdapter()
				{
					@Override public void componentResized(java.awt.event.ComponentEvent event)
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
							"Image preview unavailable. Open the Discord post to view it."));
						preview.setMaximumSize(
							new Dimension(Integer.MAX_VALUE, preview.getPreferredSize().height));
						preview.revalidate();
						card.revalidate();
					}
				});
			}
		}
		boolean inAttendance = trackingEvent(event.id);
		String when = inAttendance ? "ONGOING · TRACKING"
					  : historical
						  ? eventDate(event.start)
						  : EventTimeDisplay.label(event.start, event.end, java.time.Instant.now(),
												   java.time.ZoneId.systemDefault());
		JLabel time = SwingTextSafety.plainLabel(when);
		time.setName("holyEmpireEventTime:" + event.id);
		time.setForeground(eventTimeColor(when));
		time.setFont(time.getFont().deriveFont(time.getFont().getSize2D() + 2f));
		time.setAlignmentX(LEFT_ALIGNMENT);
		details.add(time);
		if (!historical)
		{
			activeEventClocks.put(time, event);
		}
		if (!event.location.isEmpty())
		{
			JTextArea location = readableText("Location: " + event.location);
			location.setName("holyEmpireEventLocation:" + event.id);
			location.setForeground(HolyEmpireTheme.MUTED);
			location.setFont(location.getFont().deriveFont(location.getFont().getSize2D() + 2f));
			// JTextArea defaults can indent text compared to JLabel.
			// Clear both margin and border so Location and date share x=0.
			location.setMargin(new java.awt.Insets(0, 0, 0, 0));
			location.setBorder(BorderFactory.createEmptyBorder());
			fitEventText(location, titleWidth);
			location.setAlignmentX(LEFT_ALIGNMENT);
			details.add(location);
		}
		if (!event.description.isEmpty())
		{
			// All event text stays visible; the user can collapse the card.
			JTextArea description = new JTextArea(event.description);
			description.setName("holyEmpireEventDescription:" + event.id);
			description.setEditable(false);
			description.setToolTipText(null);
			description.setFocusable(false);
			description.setOpaque(false);
			description.setLineWrap(true);
			description.setWrapStyleWord(true);
			description.setFont(
				description.getFont().deriveFont(description.getFont().getSize2D() + 2f));
			fitEventText(description, titleWidth);
			description.setForeground(HolyEmpireTheme.TEXT);
			description.setAlignmentX(LEFT_ALIGNMENT);
			details.add(description);
		}
		// Keep the RSVP total on its own full-width row ABOVE actions, not
		// beside potentially long chapter names.
		if (!historical)
		{
			JPanel countRow = new JPanel(new BorderLayout());
			countRow.setOpaque(false);
			countRow.setAlignmentX(LEFT_ALIGNMENT);
			countRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
			countRow.add(interested, BorderLayout.EAST);
			details.add(Box.createVerticalStrut(5));
			details.add(countRow);
		}
		// Past Empire events are informational only: no RSVP link or bell.
		// Chapter history retains its read-only View Discord Post shortcut.
		if (!event.url.isEmpty() && (!historical || chapter))
		{
			JButton link = HolyEmpireTheme.button(
				chapter ? "View Discord Post" : "Event Details / RSVP", false);
			link.setName((chapter ? "holyEmpireEventDiscordPost:" : "holyEmpireEventRSVP:") +
						 event.id);
			link.putClientProperty("holyEmpireEventURL", event.url);
			link.setToolTipText(chapter ? "Open the announcement in its chapter's Discord channel"
										: "Open the official Discord scheduled event to RSVP");
			link.addActionListener(e -> net.runelite.client.util.LinkBrowser.browse(event.url));
			details.add(Box.createVerticalStrut(5));
			if (chapter)
			{
				JPanel centered = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
				centered.setName("holyEmpireEventDiscordPostRow:" + event.id);
				centered.setOpaque(false);
				centered.setAlignmentX(LEFT_ALIGNMENT);
				centered.setMaximumSize(
					new Dimension(Integer.MAX_VALUE, link.getPreferredSize().height));
				centered.add(link);
				details.add(centered);
			}
			else
			{
				// Keep the official Discord RSVP link and personal bell status
				// side-by-side. The status box never sends an RSVP.
				JPanel actionRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
				actionRow.setName("holyEmpireEventDiscordActionRow:" + event.id);
				actionRow.setOpaque(false);
				actionRow.setAlignmentX(LEFT_ALIGNMENT);
				actionRow.setMaximumSize(new Dimension(Integer.MAX_VALUE,
					link.getPreferredSize().height));
				actionRow.add(link);
				actionRow.add(empireEventBellStatus(
					event.id, event.myRsvp, link.getPreferredSize().height));
				details.add(actionRow);
			}
		}
		if (chapter && !historical && !event.url.isEmpty())
		{
			boolean authenticated = chapterRsvpAuthorized != null &&
									chapterRsvpAuthorized.getAsBoolean() &&
									chapterRsvpHandler != null;
			String currentRsvp = event.myRsvp.isEmpty()
									 ? ""
									 : " · " + ("declined".equals(event.myRsvp) ? "Can't Go"
												: "maybe".equals(event.myRsvp)  ? "Maybe"
																				  : "Going");
			String collapsedLabel = "RSVP" + currentRsvp;
			JButton toggle = HolyEmpireTheme.button(collapsedLabel + " ▼", false);
			toggle.setName("holyEmpireEventRsvpOpen:" + event.id);
			if ("going".equals(event.myRsvp))
			{
				HolyEmpireTheme.accentBorder(toggle, HolyEmpireTheme.RSVP_GOING_EDGE);
			}
			else if ("declined".equals(event.myRsvp))
			{
				HolyEmpireTheme.accentBorder(toggle, HolyEmpireTheme.RSVP_DECLINED_EDGE);
			}
			toggle.setToolTipText("View chapter RSVP choices");
			toggle.setAlignmentX(LEFT_ALIGNMENT);
			toggle.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
			details.add(Box.createVerticalStrut(6));
			details.add(toggle);
			JPanel actions = new JPanel(new java.awt.GridLayout(2, 2, 3, 3));
			actions.setName("holyEmpireEventRsvpOptions:" + event.id);
			actions.setOpaque(false);
			String[] choices = {"going", "maybe", "declined", "clear"};
			String[] labels = {"Going", "Maybe", "Can't Go", "Clear RSVP"};
			for (int i = 0; i < choices.length; i++)
			{
				final String choice = choices[i];
				JButton action = HolyEmpireTheme.button(labels[i], false);
				action.setName("holyEmpireEventRsvp:" + choice + ":" + event.id);
				action.setEnabled(authenticated);
				action.setToolTipText(authenticated
										  ? "Save your chapter RSVP to Discord and RuneLite"
										  : "Connect your Discord chapter account to RSVP");
				action.addActionListener(e -> {
					if (chapterRsvpHandler != null && chapterRsvpAuthorized != null &&
						chapterRsvpAuthorized.getAsBoolean())
					{
						rsvpResultMessage = "Saving RSVP...";
						for (java.awt.Component item : actions.getComponents())
							item.setEnabled(false);
						toggle.setText("RSVP · Saving...");
						chapterRsvpHandler.accept(event.id, choice);
					}
				});
				actions.add(action);
			}
			actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 68));
			actions.setAlignmentX(LEFT_ALIGNMENT);
			actions.setVisible(false);
			toggle.addActionListener(e -> {
				boolean expanded = !actions.isVisible();
				actions.setVisible(expanded);
				toggle.setText(toggle.getText().replaceFirst(" [▲▼]$", "") +
					(expanded ? " ▲" : " ▼"));
				fitEventCardHeight(card);
				card.revalidate();
				card.repaint();
			});
			details.add(actions);
		}
		// No new event attendance session may start until one hour before its
		// scheduled start. An already running tracker may always be stopped.
		boolean trackingThisEvent = attendanceReport != null && attendanceReport.running &&
			event.id.equals(attendanceReport.eventId);
		boolean attendanceWindow = eventAttendanceWindow(
			event.start, event.end, java.time.Instant.now());
		if (!historical && viewingAttendance() && attendanceStart != null)
		{
			boolean trackingThis = attendanceReport != null && attendanceReport.running &&
								   event.id.equals(attendanceReport.eventId);
			JButton attendance = HolyEmpireTheme.button(
				trackingThis ? "Stop Attendance" : "Track Attendance", false);
			attendance.setName("holyEmpireEventAttendance:" + event.id);
			attendance.setAlignmentX(LEFT_ALIGNMENT);
			attendance.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
			attendance.setEnabled((trackingThis || attendanceWindow) &&
								  (trackingThis || attendanceReport == null || attendanceSaved));
			attendance.setToolTipText(!trackingThis && !attendanceWindow
				? "Attendance tracking becomes available 1 hour before the event starts."
				: "Observe Holy Empire members within 15 tiles of the attendance host; all chapters count");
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
					// Headless tests cannot display the production modal dialog.
					if (java.awt.GraphicsEnvironment.isHeadless())
					{
						attendanceMinimumMinutes.setValue(10);
						trackedAttendanceEvent = event;
						attendanceStart.start(event.id, event.scope, event.chapter, event.name);
						return;
					}
					JSpinner minimumInput = new JSpinner(attendanceMinimumModel());
					minimumInput.setName("holyEmpireEventAttendanceMinimumDialog");
					JPanel prompt = new JPanel(new BorderLayout(0, 6));
					prompt.add(SwingTextSafety.plainLabel(
						"Minimum observed attendance (0-120 minutes):"), BorderLayout.NORTH);
					prompt.add(minimumInput, BorderLayout.CENTER);
					if (JOptionPane.showConfirmDialog(this, prompt,
						"Start Event Attendance", JOptionPane.OK_CANCEL_OPTION,
						JOptionPane.QUESTION_MESSAGE) != JOptionPane.OK_OPTION)
						return;
					try { minimumInput.commitEdit(); }
					catch (java.text.ParseException invalid) { return; }
					int minutes = ((Number)minimumInput.getValue()).intValue();
					if (minutes < 0 || minutes > 120) return;
					attendanceMinimumMinutes.setValue(minutes);
					trackedAttendanceEvent = event;
					attendanceStart.start(event.id, event.scope, event.chapter, event.name);
				}
			});
			details.add(Box.createVerticalStrut(5));
			details.add(attendance);
		}
		if (historical && attendanceHistoryAction != null &&
			(viewingAttendance() || viewingEventAttendance()))
		{
			Integer number = eventAttendanceNumbers.get(event.id);
			if (number != null && number > 0)
			{
				JLabel label = SwingTextSafety.plainLabel("Attendance #" + number);
				label.setName("holyEmpireEventAttendanceNumber:" + event.id);
				label.setFont(label.getFont().deriveFont(label.getFont().getSize2D() + 2f));
				label.setForeground(HolyEmpireTheme.GOLD);
				label.setAlignmentX(LEFT_ALIGNMENT);
				details.add(label);
			}
			JButton copyHistory = HolyEmpireTheme.button("Copy Event Attendance", false);
			copyHistory.setName("holyEmpireEventCopyAttendance:" + event.id);
			copyHistory.setAlignmentX(LEFT_ALIGNMENT);
			boolean hasRecordedAttendance = number != null && number > 0;
			copyHistory.setEnabled(hasRecordedAttendance);
			if (!hasRecordedAttendance)
				copyHistory.setToolTipText(
					"No event attendance recorded, check manual attendance records.");
			copyHistory.addActionListener(e -> {
				if (hasRecordedAttendance)
					attendanceHistoryAction.copy(event.id);
			});
			JPanel copyRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
			copyRow.setName("holyEmpireEventCopyAttendanceRow:" + event.id);
			copyRow.setOpaque(false);
			copyRow.setAlignmentX(LEFT_ALIGNMENT);
			copyRow.setMaximumSize(new Dimension(Integer.MAX_VALUE,
				copyHistory.getPreferredSize().height + 2));
			copyRow.add(copyHistory);
			details.add(Box.createVerticalStrut(5));
			details.add(copyRow);
		}
		// Refit the cards when RuneLite's sidebar is resized.
		final int[] lastTextWidth = {-1};
		card.addComponentListener(new java.awt.event.ComponentAdapter()
		{
			@Override public void componentResized(java.awt.event.ComponentEvent e)
			{
				Insets insets = card.getInsets();
				int width = card.getWidth() - insets.left - insets.right;
				if (width < 100 || Math.abs(width - lastTextWidth[0]) < 2)
					return;
				lastTextWidth[0] = width;
				fitEventText(name, width);
				for (java.awt.Component child : details.getComponents())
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
		eventCardCache.put(cacheKey, new CachedEventCard(card, time, compactDate, signature));
		if (eventCardCache.size() > 200)
		{
			String oldest = eventCardCache.keySet().iterator().next();
			eventCardCache.remove(oldest);
		}
		addAligned(card);
		content.add(Box.createVerticalStrut(8));
	}

	private void showAnnouncements()
	{
		// The achievement spotlight leads the page; announcements follow it.
		// Keep it visible while the official notices load or are unavailable.
		showWomAchievements();
		centeredHeading("Announcements", 18, "holyEmpireAnnouncementsHeading");
		if (publishStatus != null && !publishStatus.isEmpty() && discordSessionReady != null &&
			discordSessionReady.getAsBoolean())
		{
			JTextArea feedback = readableText(publishStatus);
			feedback.setName("holyEmpireAnnouncementManageStatus");
			feedback.setForeground(HolyEmpireTheme.GOLD);
			addAligned(feedback);
		}
		if (communicationsError != null)
		{
			JTextArea unavailable =
				readableText("Feed unavailable. Existing announcements may be outdated.");
			unavailable.setName("holyEmpireAnnouncementsFeedUnavailable");
			unavailable.setForeground(HolyEmpireTheme.CRIMSON);
			addAligned(unavailable);
		}
		if (communications == null)
		{
			String message = communicationsError == null
								 ? "Loading announcements..."
								 : "Empire announcements are temporarily unavailable.";
			addAligned(readableText(message));
			setStatus(message, "Announcements unavailable");
			return;
		}
		if (communications.announcements.isEmpty())
		{
			addAligned(SwingTextSafety.plainLabel("No Empire announcements yet."));
		}
		for (EmpireCommunicationsClient.Notice notice : communications.announcements)
		{
			JPanel card = new JPanel();
			card.setName("holyEmpireAnnouncement:" + notice.id);
			card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
			card.setOpaque(true);
			card.setBackground(HolyEmpireTheme.PANEL);
			card.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(HolyEmpireTheme.GOLD_EDGE),
				BorderFactory.createEmptyBorder(7, 8, 7, 8)));
			JTextArea title = new JTextArea(notice.title);
			title.setName("holyEmpireAnnouncementTitle:" + notice.id);
			title.setEditable(false);
			title.setFocusable(false);
			title.setOpaque(false);
			title.setLineWrap(true);
			title.setWrapStyleWord(true);
			title.setMargin(new Insets(0, 0, 0, 0));
			title.setBorder(BorderFactory.createEmptyBorder());
			title.setFont(title.getFont().deriveFont(Font.BOLD, 16f));
			title.setForeground(HolyEmpireTheme.GOLD);
			title.setToolTipText(SwingTextSafety.boxedPlainTooltip(notice.title));
			int titleWidth = Math.max(150, content.getWidth() > 0 ? content.getWidth() - 38 : 185);
			int titlePixels = title.getFontMetrics(title.getFont()).stringWidth(notice.title);
			int titleRows = Math.max(2, (titlePixels + titleWidth - 1) / titleWidth + 2);
			title.setRows(titleRows);
			title.setColumns(22);
			title.setMaximumSize(new Dimension(Integer.MAX_VALUE,
				title.getFontMetrics(title.getFont()).getHeight() * titleRows + 10));
			title.setAlignmentX(LEFT_ALIGNMENT);
			card.add(title);
			String date = java.time.format.DateTimeFormatter
							  .ofPattern("MMM d, yyyy · h:mm a z", Locale.getDefault())
							  .withZone(java.time.ZoneId.systemDefault())
							  .format(java.time.Instant.ofEpochSecond(notice.createdAt));
			JLabel when = SwingTextSafety.plainLabel(date);
			when.setForeground(HolyEmpireTheme.MUTED);
			when.setAlignmentX(LEFT_ALIGNMENT);
			card.add(when);
			JTextArea message = new JTextArea(notice.body);
			message.setName("holyEmpireAnnouncementBody:" + notice.id);
			message.setToolTipText(SwingTextSafety.boxedPlainTooltip(notice.body));
			message.setEditable(false);
			message.setFocusable(false);
			message.setOpaque(false);
			message.setLineWrap(true);
			message.setWrapStyleWord(true);
			message.setForeground(HolyEmpireTheme.TEXT);
			message.setBorder(BorderFactory.createEmptyBorder(6, 0, 2, 0));
			message.setAlignmentX(LEFT_ALIGNMENT);
			int visibleChars = 22;
			int wrappedLines = 0;
			for (String line : notice.body.split("\n", -1))
				wrappedLines += Math.max(1, (line.length() + visibleChars - 1) / visibleChars);
			message.setRows(Math.max(2, wrappedLines + 3));
			message.setColumns(22);
			message.setMaximumSize(new Dimension(Integer.MAX_VALUE,
				message.getPreferredSize().height + 12));
			card.add(message);
			if (!notice.discordUrl.isEmpty() &&
				EmpireCommunicationsClient.isDiscordPostUrl(notice.discordUrl))
			{
				JButton open = HolyEmpireTheme.button("View Discord Post", false);
				open.setName("holyEmpireAnnouncementDiscordPost:" + notice.id);
				open.setAlignmentX(LEFT_ALIGNMENT);
				open.addActionListener(
					e -> net.runelite.client.util.LinkBrowser.browse(notice.discordUrl));
				card.add(open);
			}
			JLabel author = SwingTextSafety.plainLabel("Posted by " + notice.postedBy);
			author.setName("holyEmpireAnnouncementPoster:" + notice.id);
			author.setFont(author.getFont().deriveFont(Font.PLAIN, 10f));
			author.setForeground(HolyEmpireTheme.MUTED);
			author.setAlignmentX(LEFT_ALIGNMENT);
			author.setBorder(BorderFactory.createEmptyBorder(5, 0, 1, 0));
			card.add(author);
			if (notice.canManage && discordSessionReady != null &&
				discordSessionReady.getAsBoolean())
				addInlineAnnouncementControls(card, notice);
			card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
			addAligned(card);
			content.add(Box.createVerticalStrut(7));
		}
		setStatus("Empire announcements", "Announcements · " + communications.announcements.size());
	}

	private void addInlineAnnouncementControls(JPanel card,
											   EmpireCommunicationsClient.Notice notice)
	{
		JPanel controls = new JPanel();
		controls.setName("holyEmpireAnnouncementControls:" + notice.id);
		controls.setBackground(HolyEmpireTheme.STEEL);
		controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
		controls.setAlignmentX(LEFT_ALIGNMENT);
		controls.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(HolyEmpireTheme.GOLD_EDGE),
			BorderFactory.createEmptyBorder(5, 6, 5, 6)));
		JLabel heading = SwingTextSafety.plainLabel("Manage Announcement");
		heading.setForeground(HolyEmpireTheme.GOLD);
		heading.setFont(heading.getFont().deriveFont(Font.BOLD, 12f));
		heading.setAlignmentX(LEFT_ALIGNMENT);
		controls.add(heading);
		JPanel buttons = new JPanel(new java.awt.GridLayout(1, 2, 5, 0));
		buttons.setOpaque(false);
		JButton edit = HolyEmpireTheme.button("Edit", false);
		edit.setName("holyEmpireAnnouncementEdit:" + notice.id);
		edit.addActionListener(e -> editAnnouncement(notice));
		JButton remove = HolyEmpireTheme.button("Remove", true);
		remove.setName("holyEmpireAnnouncementRemove:" + notice.id);
		remove.addActionListener(e -> removeAnnouncement(notice));
		buttons.add(edit);
		buttons.add(remove);
		buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
		controls.add(buttons);
		card.add(Box.createVerticalStrut(6));
		card.add(controls);
	}

	private void showWomAchievements()
	{
		JLabel heading = SwingTextSafety.plainLabel("Today\u0027s Achievements");
		heading.setName("holyEmpireAchievementsHeading");
		heading.setForeground(HolyEmpireTheme.GOLD);
		heading.setFont(heading.getFont().deriveFont(Font.BOLD, 14f));
		heading.setBorder(BorderFactory.createEmptyBorder(7, 3, 5, 3));
		heading.setHorizontalAlignment(SwingConstants.CENTER);
		heading.setMaximumSize(new Dimension(Integer.MAX_VALUE, heading.getPreferredSize().height));
		addAligned(heading);
		// The footer still labels the rolling 24-hour time window.
		addAligned(womRotator);
		content.add(Box.createVerticalStrut(9));
	}

	private static void enforcePublisherBodyLimit(JTextArea field, int cap)
	{
		((javax.swing.text.AbstractDocument)field.getDocument()).setDocumentFilter(
			new javax.swing.text.DocumentFilter()
			{
				@Override public void insertString(FilterBypass fb, int offset, String text,
					javax.swing.text.AttributeSet attrs) throws javax.swing.text.BadLocationException
				{
					replace(fb, offset, 0, text, attrs);
				}
				@Override public void replace(FilterBypass fb, int offset, int length,
					String text, javax.swing.text.AttributeSet attrs)
					throws javax.swing.text.BadLocationException
				{
					String insert = text == null ? "" : text;
					int space = Math.max(0, cap - fb.getDocument().getLength() + length);
					fb.replace(offset, length, insert.substring(0, Math.min(space, insert.length())), attrs);
				}
			});
	}

	private static void watchPublisherLength(JTextArea field, JLabel counter, int limit)
	{
		counter.setHorizontalAlignment(SwingConstants.RIGHT);
		counter.setForeground(HolyEmpireTheme.MUTED);
		field.getDocument().addDocumentListener(new DocumentListener()
		{
			private void update()
			{
				int count = field.getDocument().getLength();
				counter.setText(count + " / " + limit + " characters" +
					(count == limit ? " · limit reached" : ""));
				counter.setForeground(count == limit ? HolyEmpireTheme.GOLD : HolyEmpireTheme.MUTED);
			}
			@Override public void insertUpdate(DocumentEvent e) { update(); }
			@Override public void removeUpdate(DocumentEvent e) { update(); }
			@Override public void changedUpdate(DocumentEvent e) { update(); }
		});
	}

	private void addPublisher(String heading, String kind, JTextField title, JTextArea message,
							  String submitLabel)
	{
		JLabel label = SwingTextSafety.plainLabel(heading);
		label.setForeground("emergency".equals(kind) ? HolyEmpireTheme.CRIMSON
													   : HolyEmpireTheme.GOLD);
		label.setFont(label.getFont().deriveFont(Font.BOLD, 16f));
		label.setAlignmentX(LEFT_ALIGNMENT);
		addAligned(label);
		title.setName("holyEmpireAdminTitle:" + kind);
		title.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
		title.setAlignmentX(LEFT_ALIGNMENT);
		addAligned(title);
		message.setName("holyEmpireAdminBody:" + kind);
		message.setMaximumSize(
			new Dimension(Integer.MAX_VALUE, "announcement".equals(kind) ? 130 : 87));
		message.setAlignmentX(LEFT_ALIGNMENT);
		{
			// Every editor scrolls inside a bounded area.
			JPanel editor = new JPanel(new BorderLayout(0, 2));
			editor.setOpaque(false);
			editor.setAlignmentX(LEFT_ALIGNMENT);
			editor.setMaximumSize(new Dimension(Integer.MAX_VALUE, "announcement".equals(kind) ? 170 : 135));
			JScrollPane bounded = new JScrollPane(message, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
												  JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
			int editorHeight = "announcement".equals(kind) ? 130 : 96;
			bounded.setPreferredSize(new Dimension(230, editorHeight));
			bounded.setMaximumSize(new Dimension(Integer.MAX_VALUE, editorHeight));
			editor.add(bounded, BorderLayout.CENTER);
			editor.add("announcement".equals(kind) ? announcementCounter :
				"broadcast".equals(kind) ? broadcastCounter : emergencyCounter, BorderLayout.SOUTH);
			addAligned(editor);
		}
		if ("broadcast".equals(kind))
		{
			JLabel recipients = SwingTextSafety.plainLabel("Target Recipients:");
			recipients.setName("holyEmpireBroadcastAudienceLabel");
			recipients.setFont(recipients.getFont().deriveFont(Font.BOLD, 16f));
			recipients.setForeground(HolyEmpireTheme.GOLD);
			recipients.setAlignmentX(LEFT_ALIGNMENT);
			recipients.setBorder(BorderFactory.createEmptyBorder(8, 2, 6, 2));
			addAligned(recipients);
			broadcastAudience.setName("holyEmpireBroadcastAudience");
			broadcastAudience.setToolTipText(
				"Chapter Command: all verified Primarchs and Chapter Masters; "
				+ "All Admins: all chapter administrators; Empire-Wide: all members");
			broadcastAudience.setFont(broadcastAudience.getFont().deriveFont(Font.BOLD, 16f));
			broadcastAudience.setBackground(HolyEmpireTheme.SELECTED);
			broadcastAudience.setForeground(HolyEmpireTheme.TEXT);
			broadcastAudience.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(HolyEmpireTheme.GOLD_EDGE, 2),
				BorderFactory.createEmptyBorder(5, 5, 5, 5)));
			broadcastAudience.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
			broadcastAudience.setAlignmentX(LEFT_ALIGNMENT);
			addAligned(broadcastAudience);
			content.add(Box.createVerticalStrut(6));
		}
		if ("announcement".equals(kind))
		{
			announcementLink.setAlignmentX(LEFT_ALIGNMENT);
			announcementLink.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
			addAligned(announcementLink);
		}
		JButton submit = HolyEmpireTheme.button(submitLabel, "emergency".equals(kind));
		submit.setName("holyEmpireAdminPublish:" + kind);
		submit.setMaximumSize(new Dimension(Integer.MAX_VALUE, 35));
		submit.setAlignmentX(LEFT_ALIGNMENT);
		java.util.function.BooleanSupplier canPublish =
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
					"Send an EMERGENCY warning and chatbox broadcast to all "
						+ "online Holy Empire plugin users?",
					"Confirm Empire Emergency", JOptionPane.YES_NO_OPTION,
					JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION)
			{
				return;
			}
			publishStatus = "Sending " + heading.toLowerCase(Locale.ROOT) + "...";
			refresh();
			if ("announcement".equals(kind) && publishWithLinkAction != null)
				publishWithLinkAction.send(kind, subject, text, announcementLink.getText().trim());
			else if ("broadcast".equals(kind) && scopedBroadcastAction != null)
				scopedBroadcastAction.send(
					kind, subject, text,
					new String[] {"chapter_command", "all_admins",
								  "empire"}[Math.max(0, broadcastAudience.getSelectedIndex())]);
			else
				publishAction.send(kind, subject, text);
		});
		addAligned(submit);
		// Publication feedback belongs beside the action that produced it,
		// not above the Admin Controls tabs.
		if ("announcement".equals(kind))
			showAdminPublishFeedback();
		content.add(Box.createVerticalStrut(16));
	}

	private void editAnnouncement(EmpireCommunicationsClient.Notice notice)
	{
		if (manageAnnouncementAction == null || !notice.canManage ||
			discordSessionReady == null || !discordSessionReady.getAsBoolean())
			return;
		JTextField title = new JTextField(notice.title);
		JTextArea body = new JTextArea(notice.body, 6, 24);
		body.setLineWrap(true);
		body.setWrapStyleWord(true);
		JTextField url = new JTextField(notice.discordUrl);
		JPanel fields = new JPanel();
		fields.setLayout(new BoxLayout(fields, BoxLayout.Y_AXIS));
		fields.add(SwingTextSafety.plainLabel("Announcement title"));
		fields.add(title);
		fields.add(SwingTextSafety.plainLabel("Message"));
		fields.add(new JScrollPane(body));
		fields.add(SwingTextSafety.plainLabel("Discord message link (optional)"));
		fields.add(url);
		int result =
			JOptionPane.showConfirmDialog(this, fields, "Edit Empire Announcement",
										  JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
		if (result != JOptionPane.OK_OPTION)
			return;
		String subject = title.getText().trim();
		String message = body.getText().trim();
		String link = url.getText().trim();
		if (subject.isEmpty() || message.isEmpty() ||
			(!link.isEmpty() && !EmpireCommunicationsClient.isDiscordPostUrl(link)))
		{
			showPublishStatus("Enter a title and message, plus a valid Discord post link.",
							  () -> true);
			return;
		}
		publishStatus = "Updating announcement...";
		refresh();
		manageAnnouncementAction.send("edit", notice.id, subject, message, link);
	}

	private void removeAnnouncement(EmpireCommunicationsClient.Notice notice)
	{
		if (manageAnnouncementAction == null || !notice.canManage ||
			discordSessionReady == null || !discordSessionReady.getAsBoolean())
			return;
		if (JOptionPane.showConfirmDialog(
				this, "Remove announcement: " + notice.title + " for every plugin user?",
				"Confirm Announcement Removal", JOptionPane.YES_NO_OPTION,
				JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION)
			return;
		publishStatus = "Removing announcement...";
		refresh();
		manageAnnouncementAction.send("remove", notice.id, "", "", "");
	}

	private void showEmergencyManagement()
	{
		if (communications == null || communications.emergency == null)
			return;
		heading("Active Emergency", 16);
		JTextArea warning =
			readableText(communications.emergency.title + ": " + communications.emergency.body);
		warning.setName("holyEmpireActiveEmergency");
		warning.setForeground(HolyEmpireTheme.CRIMSON);
		addAligned(warning);
		// Full-width vertically stacked actions avoid truncated text in RuneLite's
		// narrow sidebar, even when large fonts or scaling are enabled.
		JPanel actions = new JPanel();
		actions.setLayout(new BoxLayout(actions, BoxLayout.Y_AXIS));
		actions.setOpaque(false);
		actions.setAlignmentX(LEFT_ALIGNMENT);
		actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 86));
		boolean enabled = broadcastSessionReady != null &&
						  broadcastSessionReady.getAsBoolean() && emergencyAction != null;
		JButton end = HolyEmpireTheme.button("End Emergency", true);
		end.setName("holyEmpireEndEmergency");
		end.setEnabled(enabled);
		end.addActionListener(e -> {
			if (JOptionPane.showConfirmDialog(
					this, "End this emergency and broadcast that it is over?", "End Emergency",
					JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION)
				return;
			publishStatus = "Ending emergency and notifying members...";
			refresh();
			emergencyAction.accept("end");
		});
		JButton cancel = HolyEmpireTheme.button("Cancel Quietly", false);
		cancel.setName("holyEmpireCancelEmergency");
		cancel.setEnabled(enabled);
		cancel.addActionListener(e -> {
			if (JOptionPane.showConfirmDialog(
					this, "Cancel this emergency without notifying members?", "Cancel Emergency",
					JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION)
				return;
			publishStatus = "Quietly cancelling emergency...";
			refresh();
			emergencyAction.accept("cancel");
		});
		end.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
		cancel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
		end.setAlignmentX(LEFT_ALIGNMENT);
		cancel.setAlignmentX(LEFT_ALIGNMENT);
		actions.add(end);
		actions.add(Box.createVerticalStrut(6));
		actions.add(cancel);
		addAligned(actions);
		content.add(Box.createVerticalStrut(12));
	}

	static boolean meetsAttendanceMinimum(HolyEmpireAttendanceTracker.Entry entry, int minutes)
	{
		return entry.ticks * HolyEmpireAttendanceTracker.GAME_TICK_MILLIS >= (long)Math.max(0, minutes) * 60_000L;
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
		catch (java.text.ParseException invalid)
		{
			// Keep the last valid value rather than accepting an invalid duration.
		}
		return ((Number)attendanceMinimumMinutes.getValue()).intValue();
	}

	void setAttendanceMinimumAction(java.util.function.IntConsumer action)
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
				if (attendanceReport != null) refresh();
			});
		}
		JLabel title = SwingTextSafety.plainLabel("Minimum time present (minutes)");
		title.setName("holyEmpireAttendanceMinimumLabel");
		addAligned(title);
		attendanceMinimumMinutes.setName("holyEmpireAttendanceMinimumMinutes");
		attendanceMinimumMinutes.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
		attendanceMinimumMinutes.setToolTipText("Enter any whole number from 0 to 120 minutes. Zero disables the requirement; only observed game ticks count.");
		addAligned(attendanceMinimumMinutes);
	}

	private void showAttendanceControls()
	{
		heading("Manual Attendance", 18);
		// The second argument to Theme.tab controls restricted styling, not
		// selection. Both buttons belong to Admin Controls, and the chosen
		// view must remain visibly pressed across each panel rebuild.
		JToggleButton currentTab = HolyEmpireTheme.tab("Tracker", true);
		JToggleButton historyTab = HolyEmpireTheme.tab("History", true);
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
		javax.swing.ButtonGroup attendanceViews = new javax.swing.ButtonGroup();
		attendanceViews.add(currentTab);
		attendanceViews.add(historyTab);
		JPanel attendanceTabs = new JPanel(new java.awt.GridLayout(1, 2, 6, 0));
		attendanceTabs.setName("holyEmpireManualAttendanceTabs");
		attendanceTabs.setOpaque(false);
		attendanceTabs.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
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
			JLabel saved = SwingTextSafety.plainLabel("Saved · Report #" + lastManualReportNumber);
			saved.setName("holyEmpireManualAttendanceSavedId");
			addAligned(saved);
			final int number = lastManualReportNumber;
			JButton copy = HolyEmpireTheme.button("Copy Report ID", false);
			copy.setName("holyEmpireManualAttendanceSavedCopy");
			copy.addActionListener(e -> copyAttendanceText(Integer.toString(number)));
			addAligned(copy);
		}
		JTextArea note =
			readableText("Manual proximity tracking · 15 tiles · all verified chapters");
		note.setForeground(HolyEmpireTheme.MUTED);
		note.setMaximumSize(new Dimension(Integer.MAX_VALUE, 55));
		addAligned(note);
		content.add(Box.createVerticalStrut(7));
		showAttendanceMinimum();
		content.add(Box.createVerticalStrut(7));
		if (attendanceReport == null || !attendanceReport.running)
		{
			heading("New attendance session", 13);
			attendanceTitle.setName("holyEmpireAttendanceManualTitle");
			attendanceTitle.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
			addAligned(attendanceTitle);
			JButton begin = HolyEmpireTheme.button("Start Attendance", false);
			begin.setName("holyEmpireAttendanceStartManual");
			begin.setEnabled(attendanceStart != null && viewingAttendance() && (attendanceReport == null || !attendanceReport.running));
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
				JTextArea warning = readableText(attendanceTitleError);
				warning.setName("holyEmpireAttendanceNameError");
				warning.setForeground(HolyEmpireTheme.CRIMSON);
				addAligned(warning);
			}
		}
		showAttendanceReport();
	}

	private void requestManualAttendanceHistory()
	{
		// A new account may share a Discord session with an alt. Never show
		// cached history from the previous in-game account while loading.
		manualAttendanceHistory = java.util.Collections.emptyList();
		manualAttendanceHistoryStatus = "Loading saved manual attendance...";
		if (manualAttendanceHistoryLoader != null)
			manualAttendanceHistoryLoader.run();
		else
			manualAttendanceHistoryStatus = "Manual attendance history unavailable.";
		refresh();
	}

	private void showManualAttendanceHistory()
	{
		if (manualAttendanceHistoryStatus != null)
			addAligned(readableText(manualAttendanceHistoryStatus));
		if (attendanceCopyStatus != null)
			addAligned(readableText(attendanceCopyStatus));
		if (manualAttendanceHistory.isEmpty() && manualAttendanceHistoryStatus == null)
			addAligned(readableText("No attendance logged in history."));
		for (HolyEmpireAttendanceReportClient.ManualEntry entry : manualAttendanceHistory)
		{
			heading("#" + entry.number + " · " + entry.title, 14);
			String date = java.time.format.DateTimeFormatter.ofPattern("MMM d, uuuu HH:mm")
				.withZone(java.time.ZoneId.systemDefault())
				.format(java.time.Instant.ofEpochSecond(entry.endedAt));
			addAligned(readableText("Taken by: " + entry.host + " · " + date));
			JButton copyId = HolyEmpireTheme.button("Copy Report ID", false);
			copyId.setName("holyEmpireManualAttendanceCopy:" + entry.number);
			copyId.addActionListener(e -> copyAttendanceText(Integer.toString(entry.number)));
			addAligned(copyId);
			JButton copyReport = HolyEmpireTheme.button("Copy Attendance List", false);
			copyReport.setEnabled(attendanceHistoryAction != null);
			copyReport.addActionListener(e -> attendanceHistoryAction.copy(entry.eventId));
			addAligned(copyReport);
			content.add(Box.createVerticalStrut(7));
		}
	}

	private void showAttendanceReport()
	{
		HolyEmpireAttendanceTracker.Report report = attendanceReport;
		if (report == null)
		{
			// No report yet: place any start error below the start control.
			if (attendanceArchiveStatus != null && !attendanceArchiveStatus.isEmpty())
				addAttendanceArchiveFeedback();
			return;
		}
		content.add(Box.createVerticalStrut(8));
		heading(report.title, 14);
		int minimum = report.running ? attendanceMinimum() : report.minimumMinutes;
		HolyEmpireAttendanceCumulative.Previous prior =
			attendancePrior != null && attendancePrior.eventId.equals(report.eventId)
				? attendancePrior : null;
		java.util.List<HolyEmpireAttendanceCumulative.Member> members =
			HolyEmpireAttendanceCumulative.forDisplay(prior, report);
		int qualified = 0;
		long totalSeconds = 0;
		for (HolyEmpireAttendanceCumulative.Member item : members)
		{
			if (item.meets(minimum)) qualified++;
			totalSeconds += item.seconds();
		}
		if (prior != null)
		{
			JTextArea continuing = readableText("Continuing attendance #" +
				prior.number + " · " + prior.sourceSessions +
				" archived session(s) + current observations. Final totals merge on Discord.");
			continuing.setName("holyEmpireAttendanceCumulative");
			continuing.setForeground(HolyEmpireTheme.SILVER);
			continuing.setMaximumSize(new Dimension(Integer.MAX_VALUE, 85));
			addAligned(continuing);
		}
		JTextArea summary =
			readableText((report.running	? report.paused ? "PAUSED" : "TRACKING"
						  : attendanceSaved ? "SAVED"
											: archiveStatusLabel(attendanceArchiveStatus)) +
						 " · " + qualified + " met minimum · " + (members.size() - qualified) + " below minimum · " +
						 totalSeconds + " combined observed seconds");
		summary.setName("holyEmpireAttendanceSummary");
		summary.setMaximumSize(new Dimension(Integer.MAX_VALUE, 65));
		addAligned(summary);
		JButton action = HolyEmpireTheme.button(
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
			JButton pause = HolyEmpireTheme.button(
				report.paused ? "Resume Attendance" : "Pause Attendance", false);
			pause.setName(report.paused ? "holyEmpireAttendanceResume"
										: "holyEmpireAttendancePause");
			pause.setEnabled(attendancePause != null);
			pause.addActionListener(e -> attendancePause.run());
			addAligned(pause);
		}
		// Save/automatic-retry feedback appears immediately under Save,
		// or under the active controls before the member list.
		if (attendanceArchiveStatus != null && !attendanceArchiveStatus.isEmpty())
			addAttendanceArchiveFeedback();
		int shown = 0;
		for (int section = 0; section < 2; section++)
		{
			boolean met = section == 0;
			int count = met ? qualified : members.size() - qualified;
			heading((met ? "Met minimum" : "Below minimum") + " (" + count + ")", 13);
			String chapterName = "";
			for (HolyEmpireAttendanceCumulative.Member entry : members)
			{
				if (entry.meets(minimum) != met) continue;
				if (shown++ >= 100)
				{
					addAligned(SwingTextSafety.plainLabel("More attendees included in the saved report."));
					break;
				}
				if (!chapterName.equals(entry.chapter))
				{
					chapterName = entry.chapter;
					heading(chapterName, 12);
				}
				JLabel line = SwingTextSafety.plainLabel(entry.name + " · " +
					entry.seconds() / 60 + "m " + entry.seconds() % 60 + "s");
				line.setName("holyEmpireAttendanceMember:" + entry.name);
				addAligned(line);
			}
			if (shown >= 100) break;
		}
		if (!report.running)
		{
			JLabel id = SwingTextSafety.plainLabel(attendanceNumber > 0
													   ? "Attendance #" + attendanceNumber
													   : "Attendance report pending archive");
			id.setName("holyEmpireAttendanceReportId");
			id.setForeground(HolyEmpireTheme.MUTED);
			addAligned(id);
			if (attendanceNumber > 0)
			{
				JButton copyId = HolyEmpireTheme.button("Copy Report Number", false);
				copyId.setName("holyEmpireAttendanceCopyReportNumber");
				copyId.addActionListener(
					e -> copyAttendanceText(Integer.toString(attendanceNumber)));
				addAligned(copyId);
			}
			JButton copyList = HolyEmpireTheme.button(
					prior == null ? "Copy List" : "Copy Current Session", false);
			copyList.setName("holyEmpireAttendanceCopyList");
			copyList.addActionListener(
				e
				-> copyAttendanceList(
					HolyEmpireAttendanceReportClient.formatLocal(report, attendanceNumber)));
			addAligned(copyList);
			if (attendanceCopyStatus != null && !attendanceCopyStatus.isEmpty())
			{
				JTextArea copied = readableText(attendanceCopyStatus);
				copied.setName("holyEmpireAttendanceCopyStatus");
				copied.setMaximumSize(new Dimension(Integer.MAX_VALUE, 85));
				addAligned(copied);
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
		JTextArea feedback = readableText(attendanceArchiveStatus);
		feedback.setName("holyEmpireAttendanceStatus");
		feedback.setMaximumSize(new Dimension(Integer.MAX_VALUE, 100));
		addAligned(feedback);
	}

	private void showAdminPublishFeedback()
	{
		if (publishStatus == null || publishStatus.isEmpty())
			return;
		JTextArea feedback = readableText(publishStatus);
		feedback.setName("holyEmpireAdminPublishStatus");
		feedback.setForeground(HolyEmpireTheme.SILVER);
		feedback.setMaximumSize(new Dimension(Integer.MAX_VALUE, 70));
		addAligned(feedback);
	}

	private void showAdminControls()
	{
		if (!viewingEmpireOwner() && !viewingAttendance() && !viewingPoints() && !viewingChapterConfig())
		{
			showingAdmin = false;
			showHome();
			return;
		}
		heading("Admin Controls", 17);
		adminSections.setAlignmentX(LEFT_ALIGNMENT);
		boolean attendanceAllowed = viewingAttendance();
		boolean pointsAllowed = viewingPoints();
		boolean chapterConfigAllowed = viewingChapterConfig();
		boolean announcementAllowed = viewingEmpireOwner();
		boolean broadcastsAllowed = announcementAllowed && viewingBroadcasts();
		adminAttendanceTab.setVisible(attendanceAllowed);
		adminPointsTab.setVisible(pointsAllowed);
		adminChapterConfigTab.setVisible(chapterConfigAllowed);
		adminAnnouncementsTab.setVisible(announcementAllowed);
		adminBroadcastsTab.setVisible(broadcastsAllowed);
		int available = (attendanceAllowed ? 1 : 0) + (pointsAllowed ? 1 : 0) +
						(chapterConfigAllowed ? 1 : 0) + (announcementAllowed ? 1 : 0) +
						(broadcastsAllowed ? 1 : 0);
		adminSections.setMaximumSize(
			new Dimension(Integer.MAX_VALUE, available * 38 + Math.max(0, available - 1) * 6));
		if (showingAdminAttendance && !attendanceAllowed) showingAdminAttendance = false;
		if (showingAdminPoints && !pointsAllowed) showingAdminPoints = false;
		if (showingAdminChapterConfig && !chapterConfigAllowed) showingAdminChapterConfig = false;
		if (showingAdminAnnouncements && !announcementAllowed) showingAdminAnnouncements = false;
		if (!showingAdminAttendance && !showingAdminPoints && !showingAdminChapterConfig && !showingAdminAnnouncements && !broadcastsAllowed)
		{
			if (attendanceAllowed) showingAdminAttendance = true;
			else if (pointsAllowed) showingAdminPoints = true;
			else if (chapterConfigAllowed) showingAdminChapterConfig = true;
			else if (announcementAllowed) showingAdminAnnouncements = true;
		}
		adminBroadcastsTab.setSelected(broadcastsAllowed && !showingAdminAttendance && !showingAdminPoints &&
									   !showingAdminChapterConfig && !showingAdminAnnouncements);
		adminAnnouncementsTab.setSelected(announcementAllowed && !showingAdminAttendance && !showingAdminPoints &&
										  !showingAdminChapterConfig && showingAdminAnnouncements);
		adminChapterConfigTab.setSelected(chapterConfigAllowed && showingAdminChapterConfig);
		adminPointsTab.setSelected(pointsAllowed && showingAdminPoints);
		adminAttendanceTab.setSelected(attendanceAllowed && showingAdminAttendance);
		addAligned(adminSections);
		content.add(Box.createVerticalStrut(11));
		if (showingAdminAttendance)
		{
			showAttendanceControls();
		}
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

	private void showPointsControls()
	{
		HolyEmpirePointsClient.Overview ov = pointsOverview;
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
		if (pointsStatus != null && !pointsStatus.isEmpty())
		{
			addAligned((JComponent) Box.createVerticalStrut(4));
			JTextArea st = readableText(pointsStatus);
			st.setForeground(HolyEmpireTheme.GOLD);
			addAligned(st);
		}
		if (ov == null)
		{
			addAligned(readableText(pointsLoading ? "Loading synchronized chapter points..." : "Click Refresh Points to load chapter ledger."));
			return;
		}
		if (ov.pendingCount > 0)
		{
			addAligned((JComponent) Box.createVerticalStrut(5));
			JPanel promoBanner = new JPanel(new BorderLayout());
			promoBanner.setBackground(new Color(66, 52, 20));
			promoBanner.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(HolyEmpireTheme.GOLD, 1),
				BorderFactory.createEmptyBorder(5, 7, 5, 7)));
			JLabel promoLbl = SwingTextSafety.plainLabel("★ " + ov.pendingCount + " member(s) pending promotion");
			promoLbl.setFont(promoLbl.getFont().deriveFont(Font.BOLD, 12f));
			promoLbl.setForeground(HolyEmpireTheme.GOLD);
			promoBanner.add(promoLbl, BorderLayout.CENTER);
			promoBanner.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
			addAligned(promoBanner);
		}

		// Award Points from Attendance Report
		addAligned((JComponent) Box.createVerticalStrut(8));
		heading("Award Attendance Points", 14);
		if (ov.reports.isEmpty())
		{
			addAligned(readableText("No recent archived attendance reports found for your chapter."));
		}
		else
		{
			String[] reportLabels = new String[ov.reports.size()];
			for (int i = 0; i < ov.reports.size(); i++)
			{
				HolyEmpirePointsClient.ReportEntry r = ov.reports.get(i);
				reportLabels[i] = "#" + r.number + " " + r.title + " (" + r.attendees + ")" + (r.awarded ? " [Awarded]" : "");
			}
			javax.swing.JComboBox<String> reportBox = new javax.swing.JComboBox<>(reportLabels);
			reportBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
			reportBox.setAlignmentX(Component.LEFT_ALIGNMENT);
			addAligned(reportBox);
			addAligned((JComponent) Box.createVerticalStrut(3));
			JPanel awardRow = new JPanel(new BorderLayout(4, 0));
			awardRow.setOpaque(false);
			JLabel ptsLbl = SwingTextSafety.plainLabel("Pts:");
			ptsLbl.setForeground(HolyEmpireTheme.SILVER);
			awardRow.add(ptsLbl, BorderLayout.WEST);
			pointsAwardAmountField.setPreferredSize(new Dimension(48, 26));
			awardRow.add(pointsAwardAmountField, BorderLayout.CENTER);
			awardRow.add(partyButton("Award", () -> {
				int idx = reportBox.getSelectedIndex();
				if (idx < 0 || idx >= ov.reports.size() || pointsAttendanceAwarder == null) return;
				int amt;
				try { amt = Integer.parseInt(pointsAwardAmountField.getText().trim()); }
				catch (NumberFormatException ex) { failPointsOverview("Enter a valid point amount (1-10000)."); return; }
				if (amt < 1 || amt > 10000) { failPointsOverview("Point amount must be 1-10000."); return; }
				HolyEmpirePointsClient.ReportEntry chosen = ov.reports.get(idx);
				pointsLoading = true;
				pointsStatus = "Awarding " + amt + " pts for Report #" + chosen.number + "...";
				refresh();
				pointsAttendanceAwarder.award(chosen.number, amt, "");
			}), BorderLayout.EAST);
			awardRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
			addAligned(awardRow);
		}

		// Member Search & Ledger (dynamic client-side filter like clan roster)
		addAligned((JComponent) Box.createVerticalStrut(8));
		pointsCountHeading.setFont(pointsCountHeading.getFont().deriveFont(Font.BOLD, 14f));
		pointsCountHeading.setForeground(HolyEmpireTheme.GOLD);
		pointsCountHeading.setAlignmentX(Component.LEFT_ALIGNMENT);
		addAligned(pointsCountHeading);
		addAligned((JComponent) Box.createVerticalStrut(4));
		pointsSearchField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
		pointsSearchField.setAlignmentX(Component.LEFT_ALIGNMENT);
		addAligned(pointsSearchField);
		addAligned((JComponent) Box.createVerticalStrut(5));
		rebuildPointsMemberCards();
		addAligned(pointsMembersBox);
	}

	private void rebuildPointsMemberCards()
	{
		pointsMembersBox.removeAll();
		HolyEmpirePointsClient.Overview ov = pointsOverview;
		if (ov == null)
		{
			pointsCountHeading.setText("Member Points");
			pointsMembersBox.revalidate();
			pointsMembersBox.repaint();
			return;
		}
		// Build quick lookup of WOM chapter members for alt attribution
		java.util.Map<String, WomDirectoryClient.ChapterMember> chapterRosterByKey = new java.util.HashMap<>();
		for (WomDirectoryClient.ChapterMember cm : chapters.getOrDefault(ov.chapter, Collections.emptyList()))
		{
			chapterRosterByKey.put(WomDirectoryClient.normalize(cm.name), cm);
		}
		String rawQuery = pointsSearchField.getText();
		String needle = WomDirectoryClient.normalize(rawQuery);
		java.util.Set<String> linkedMatches = null;
		if (!needle.isEmpty())
		{
			linkedMatches = new java.util.HashSet<>();
			for (String linkedName : HolyEmpireRosterIndex.searchLinked(members, chapters, rawQuery))
			{
				linkedMatches.add(WomDirectoryClient.normalize(linkedName));
			}
		}
		java.util.List<HolyEmpirePointsClient.MemberEntry> filtered = new java.util.ArrayList<>();
		for (HolyEmpirePointsClient.MemberEntry m : ov.members)
		{
			if (needle.isEmpty())
			{
				filtered.add(m);
				continue;
			}
			String key = WomDirectoryClient.normalize(m.rsn);
			WomDirectoryClient.ChapterMember cm = chapterRosterByKey.get(key);
			boolean matchesAltOf = cm != null && cm.alt && !cm.altOf.isEmpty()
				&& WomDirectoryClient.normalize(cm.altOf).contains(needle);
			if (key.contains(needle) || (linkedMatches != null && linkedMatches.contains(key)) || matchesAltOf)
			{
				filtered.add(m);
			}
		}
		pointsCountHeading.setText("Member Points · " + filtered.size() + " / " + ov.members.size());
		if (filtered.isEmpty())
		{
			pointsMembersBox.add(readableText("No matching chapter members found."));
			pointsMembersBox.revalidate();
			pointsMembersBox.repaint();
			return;
		}
		int limit = Math.min(filtered.size(), Math.max(pointsVisibleLimit, ov.pendingCount));
		for (int i = 0; i < limit; i++)
		{
			HolyEmpirePointsClient.MemberEntry m = filtered.get(i);
			WomDirectoryClient.ChapterMember cm = chapterRosterByKey.get(WomDirectoryClient.normalize(m.rsn));
			JPanel card = new JPanel();
			card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
			card.setBackground(m.promote ? new Color(62, 50, 22) : HolyEmpireTheme.PANEL);
			card.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(m.promote ? HolyEmpireTheme.GOLD : HolyEmpireTheme.SILVER_EDGE, 1),
				BorderFactory.createEmptyBorder(5, 6, 5, 6)));
			card.setAlignmentX(Component.LEFT_ALIGNMENT);
			JPanel topRow = new JPanel(new BorderLayout(4, 0));
			topRow.setOpaque(false);
			topRow.setAlignmentX(Component.LEFT_ALIGNMENT);
			javax.swing.Icon rankIc = HolyEmpireRankDisplay.isEmperor(m.rsn)
				? HolyEmpireAssets.emperorIcon()
				: HolyEmpireAssets.rankIcon(m.rawRank);
			JLabel nameLbl = SwingTextSafety.plainLabel(m.rsn);
			nameLbl.setFont(nameLbl.getFont().deriveFont(Font.BOLD, 12f));
			nameLbl.setForeground(m.promote ? HolyEmpireTheme.GOLD : HolyEmpireTheme.TEXT);
			if (rankIc != null)
			{
				nameLbl.setIcon(rankIc);
				nameLbl.setIconTextGap(5);
			}
			topRow.add(nameLbl, BorderLayout.CENTER);
			JLabel ptsBadge = SwingTextSafety.plainLabel(m.points + " pts");
			ptsBadge.setFont(ptsBadge.getFont().deriveFont(Font.BOLD, 12f));
			ptsBadge.setForeground(HolyEmpireTheme.GOLD);
			topRow.add(ptsBadge, BorderLayout.EAST);
			card.add(topRow);
			if (cm != null && cm.alt)
			{
				JLabel altLbl = altSubtitleLabel(cm.altSubtitle(), "holyEmpirePointsAltOf:" + m.rsn);
				altLbl.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
				card.add(altLbl);
			}
			String rankLine = m.promote
				? "PROMOTION READY: " + m.currentRank + " → " + m.eligibleRank
				: "Rank: " + m.currentRank;
			JLabel rkLbl = SwingTextSafety.plainLabel(rankLine);
			rkLbl.setFont(rkLbl.getFont().deriveFont(m.promote ? Font.BOLD : Font.PLAIN, 11f));
			rkLbl.setForeground(m.promote ? new Color(255, 220, 100) : HolyEmpireTheme.SILVER);
			rkLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
			card.add(rkLbl);
			card.add(Box.createVerticalStrut(4));
			JPanel btnRow = new JPanel(new GridLayout(1, 2, 4, 0));
			btnRow.setOpaque(false);
			btnRow.setAlignmentX(Component.LEFT_ALIGNMENT);
			btnRow.add(partyButton("+ Add", () -> promptPointChange("add", m.rsn)));
			btnRow.add(partyButton("- Subtract", () -> promptPointChange("subtract", m.rsn)));
			card.add(btnRow);
			card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
			pointsMembersBox.add(card);
			pointsMembersBox.add(Box.createVerticalStrut(4));
		}
		if (limit < filtered.size())
		{
			int remaining = filtered.size() - limit;
			pointsMembersBox.add(partyButton("Show more (" + remaining + " remaining)", () -> {
				pointsVisibleLimit += 40;
				rebuildPointsMemberCards();
			}));
		}
		pointsMembersBox.revalidate();
		pointsMembersBox.repaint();
	}

	private void promptPointChange(String action, String rsn)
	{
		if (pointsAdjuster == null) return;
		String verb = "add".equals(action) ? "Add points to " : "Subtract points from ";
		String raw = JOptionPane.showInputDialog(this, verb + rsn + " (1-10000):", "Chapter Points", JOptionPane.PLAIN_MESSAGE);
		if (raw == null || raw.trim().isEmpty()) return;
		int amt;
		try { amt = Integer.parseInt(raw.trim()); }
		catch (NumberFormatException ex) { failPointsOverview("Enter a valid whole number."); return; }
		if (amt < 1 || amt > 10000) { failPointsOverview("Point adjustment must be 1-10000."); return; }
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
		if (chapterConfigStatus != null && !chapterConfigStatus.isEmpty())
		{
			addAligned((JComponent) Box.createVerticalStrut(4));
			JTextArea st = readableText(chapterConfigStatus);
			st.setForeground(HolyEmpireTheme.GOLD);
			addAligned(st);
		}
		if (chapterConfigLoading && chapterConfigData == null)
		{
			addAligned(readableText("Loading your chapter configuration..."));
			return;
		}

		// --- Section 1: Points System ---
		addAligned((JComponent) Box.createVerticalStrut(6));
		heading("Points System", 15);
		cfgPointsOptIn.setOpaque(false);
		cfgPointsOptIn.setForeground(HolyEmpireTheme.TEXT);
		cfgPointsOptIn.setAlignmentX(Component.LEFT_ALIGNMENT);
		addAligned(cfgPointsOptIn);

		addAligned(SwingTextSafety.plainLabel("Default Rank (new members):"));
		cfgDefaultRank.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
		cfgDefaultRank.setAlignmentX(Component.LEFT_ALIGNMENT);
		addAligned(cfgDefaultRank);

		addAligned(SwingTextSafety.plainLabel("Discord Join Rank (optional):"));
		cfgDiscordJoinRank.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
		cfgDiscordJoinRank.setAlignmentX(Component.LEFT_ALIGNMENT);
		addAligned(cfgDiscordJoinRank);

		addAligned((JComponent) Box.createVerticalStrut(4));
		addAligned(SwingTextSafety.plainLabel("Rank-Up Thresholds (Rank | Min Points):"));
		for (int i = 0; i < cfgRankRows.size(); i++)
		{
			final int rowIdx = i;
			JTextField[] pair = cfgRankRows.get(i);
			JPanel rowPanel = new JPanel(new BorderLayout(3, 0));
			rowPanel.setOpaque(false);
			rowPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
			JPanel fields = new JPanel(new GridLayout(1, 2, 3, 0));
			fields.setOpaque(false);
			fields.add(pair[0]);
			fields.add(pair[1]);
			rowPanel.add(fields, BorderLayout.CENTER);
			JButton del = HolyEmpireTheme.button("×", false);
			del.setPreferredSize(new Dimension(26, 26));
			del.setMargin(new Insets(0, 0, 0, 0));
			del.addActionListener(e -> {
				cfgRankRows.remove(rowIdx);
				refresh();
			});
			rowPanel.add(del, BorderLayout.EAST);
			addAligned(rowPanel);
			addAligned((JComponent) Box.createVerticalStrut(2));
		}
		JPanel rankBtns = partyRow();
		rankBtns.add(partyButton("+ Add Rank", () -> {
			cfgRankRows.add(new JTextField[] {new JTextField(""), new JTextField("0")});
			refresh();
		}));
		rankBtns.add(partyButton("Save Points", () -> {
			if (chapterPointsSaver == null) return;
			java.util.List<HolyEmpireChapterConfigClient.RankThreshold> prog = new java.util.ArrayList<>();
			for (JTextField[] pair : cfgRankRows)
			{
				String rk = pair[0].getText().trim();
				if (rk.isEmpty()) continue;
				int pts;
				try { pts = Integer.parseInt(pair[1].getText().trim()); }
				catch (NumberFormatException ex) { failChapterConfig("Invalid point threshold for " + rk); return; }
				prog.add(new HolyEmpireChapterConfigClient.RankThreshold(rk, pts));
			}
			chapterConfigStatus = "Saving Points System...";
			refresh();
			chapterPointsSaver.save(cfgPointsOptIn.isSelected(), cfgDefaultRank.getText().trim(),
				cfgDiscordJoinRank.getText().trim(), prog);
		}));
		addAligned(rankBtns);

		// --- Section 2: Recruitment Tracking ---
		addAligned((JComponent) Box.createVerticalStrut(10));
		heading("Recruitment Tracking", 15);
		addAligned(readableText("Discord Channel ID where recruitment posts for your chapter are sent (leave blank to disable)."));
		cfgRecruitmentChannel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
		cfgRecruitmentChannel.setAlignmentX(Component.LEFT_ALIGNMENT);
		addAligned(cfgRecruitmentChannel);
		addAligned((JComponent) Box.createVerticalStrut(3));
		addAligned(partyButton("Save Recruitment Channel", () -> {
			if (chapterRecruitmentSaver == null) return;
			chapterConfigStatus = "Saving recruitment channel...";
			refresh();
			chapterRecruitmentSaver.accept(cfgRecruitmentChannel.getText().trim());
		}));

		// --- Section 3: Attendance Tracking ---
		addAligned((JComponent) Box.createVerticalStrut(10));
		heading("Attendance Tracking", 15);
		addAligned(readableText("Discord Channel ID for automatic chapter attendance reports on Empire and Chapter events (not manual attendance). Posts only when your chapter has members meeting the minimum time."));
		cfgAttendanceChannel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
		cfgAttendanceChannel.setAlignmentX(Component.LEFT_ALIGNMENT);
		addAligned(cfgAttendanceChannel);
		addAligned((JComponent) Box.createVerticalStrut(3));
		addAligned(partyButton("Save Attendance Channel", () -> {
			if (chapterAttendanceSaver == null) return;
			chapterConfigStatus = "Saving attendance channel...";
			refresh();
			chapterAttendanceSaver.accept(cfgAttendanceChannel.getText().trim());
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
			JTextField query = new JTextField();
			query.setName("holyEmpireGlobalBanSearch");
			query.putClientProperty("JTextField.placeholderText", "Search the global ban list");
			query.setEnabled(false);
			HolyEmpireTheme.styleSearch(query);
			query.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
			addAligned(query);
			addAligned(readableText("Chapter Admins can search the global ban index. Individual "
									+ "chapter ban lists, full exports, and ban synchronization "
									+ "are restricted. A server-authorized search-only connection "
									+ "is required; individual chapter records are never loaded."));
			setStatus("Chapter Admin",
					  "Global ban search only");
			return;
		}
		JButton refreshBans = HolyEmpireTheme.button(
			banDirectoryLoading ? "Loading bans..." : "Refresh ban list", true);
		refreshBans.setName("holyEmpireBanRefresh");
		refreshBans.setEnabled(!banDirectoryLoading);
		refreshBans.setAlignmentX(LEFT_ALIGNMENT);
		refreshBans.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
		refreshBans.addActionListener(e -> requestBanDirectory(true));
		addAligned(refreshBans);
		content.add(Box.createVerticalStrut(5));
		if (!banCacheFresh())
		{
			addAligned(new JLabel(banDirectoryLoading ? "Loading authorized ban lists..."
													  : "Private ban list not loaded."));
			if (banDirectoryError != null)
			{
				JTextArea error = new JTextArea(banDirectoryError);
				error.setEditable(false);
				error.setOpaque(false);
				error.setLineWrap(true);
				error.setWrapStyleWord(true);
				error.setForeground(new Color(220, 155, 130));
				error.setMaximumSize(new Dimension(Integer.MAX_VALUE, 85));
				addAligned(error);
			}
			setStatus("Authorized officer access required", "Private ban list unavailable");
			return;
		}
		String search = banSearch.getText().trim();
		if (!search.isEmpty())
		{
			List<FederationBanDirectoryClient.Entry> matches = filteredBans(null, search);
			heading("Combined results · " + matches.size(), 12);
			if (matches.isEmpty())
			{
				addAligned(new JLabel("No matches in synchronized ban lists."));
			}
			for (int i = 0; i < Math.min(matches.size(), SEARCH_PREVIEW_LIMIT); i++)
			{
				addBanEntry(matches.get(i), true);
			}
			if (matches.size() > SEARCH_PREVIEW_LIMIT)
			{
				addAligned(
					new JLabel("Showing " + SEARCH_PREVIEW_LIMIT + "; refine search for more."));
			}
		}
		else
		{
			heading("Combined chapter ban lists", 15);
			for (HolyEmpireChapterCatalog.Chapter info : HolyEmpireChapterCatalog.ORDERED)
			{
				final String chapter = info.name;
				FederationBanDirectoryClient.Chapter snapshot = banDirectory.chapters.get(chapter);
				int count = cachedBanCounts.getOrDefault(chapter, 0);
				JButton chapterButton = HolyEmpireTheme.button("", true);
				chapterButton.setName("holyEmpireBanChapter:" + chapter);
				chapterButton.setLayout(new BorderLayout(7, 0));
				chapterButton.setFocusPainted(false);
				chapterButton.setPreferredSize(new Dimension(210, 58));
				chapterButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));
				chapterButton.setBorder(BorderFactory.createCompoundBorder(
					BorderFactory.createLineBorder(HolyEmpireTheme.GOLD_EDGE),
					BorderFactory.createEmptyBorder(6, 7, 6, 7)));
				chapterButton.add(
					new JLabel(HolyEmpireAssets.chapterIcon(info.iconKey, info.iconSha256)),
					BorderLayout.WEST);
				JPanel desc = new JPanel();
				desc.setOpaque(false);
				desc.setLayout(new BoxLayout(desc, BoxLayout.Y_AXIS));
				JLabel name = SwingTextSafety.plainLabel(chapter);
				name.setFont(name.getFont().deriveFont(Font.BOLD, 12f));
				JLabel secondary = new JLabel(snapshot == null ? "Not synchronized yet"
											  : count == 0	   ? "Synchronized - No Bans"
															   : (count + " synchronized bans"));
				secondary.setName("holyEmpireBanChapterStatus:" + chapter);
				secondary.setFont(secondary.getFont().deriveFont(10f));
				secondary.setForeground(HolyEmpireTheme.MUTED);
				name.setForeground(HolyEmpireTheme.TEXT);
				desc.add(name);
				desc.add(secondary);
				chapterButton.add(desc, BorderLayout.CENTER);
				JLabel total = new JLabel(snapshot == null ? "—" : Integer.toString(count));
				total.setName("holyEmpireBanChapterCount:" + chapter);
				total.setForeground(HolyEmpireTheme.GOLD);
				chapterButton.add(total, BorderLayout.EAST);
				chapterButton.addActionListener(e -> {
					selectedBanChapter = chapter;
					banChapterSearch.setText("");
					refresh();
				});
				addAligned(chapterButton);
				content.add(Box.createVerticalStrut(5));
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
		HolyEmpireChapterCatalog.Chapter info = HolyEmpireChapterCatalog.get(chapter);
		banChapterTitle.setText(chapter);
		banChapterTitle.setIcon(
			info == null ? null : HolyEmpireAssets.chapterIcon(info.iconKey, info.iconSha256));
		FederationBanDirectoryClient.Chapter capture = banDirectory.chapters.get(chapter);
		if (capture == null)
		{
			heading("Not synchronized", 12);
			addAligned(readableText("This chapter has not uploaded a ban list yet."));
			setStatus("No synchronized ban list for " + chapter, "Not synchronized");
			return;
		}
		List<FederationBanDirectoryClient.Entry> entries =
			filteredBans(chapter, banChapterSearch.getText());
		int total = cachedBanCounts.getOrDefault(chapter, 0);
		heading("Ban list · " + entries.size() + " / " + total, 12);
		if (entries.isEmpty())
		{
			addAligned(new JLabel(total == 0 && banChapterSearch.getText().isEmpty()
									  ? "Synchronized - No Bans"
									  : "No matching bans."));
		}
		for (int i = 0; i < Math.min(entries.size(), SEARCH_PREVIEW_LIMIT); i++)
		{
			addBanEntry(entries.get(i), false);
		}
		if (entries.size() > SEARCH_PREVIEW_LIMIT)
		{
			addAligned(new JLabel("Showing " + SEARCH_PREVIEW_LIMIT + "; refine search for more."));
		}
		setStatus(chapter + " · revision " + capture.revision + " · authorized private cache",
				  chapter + " · " + total + " bans");
	}

	/** Give all Holy Empire tooltips a consistent, boxed multiline format. */
	private static void formatHolyEmpireTooltips(java.awt.Component root)
	{
		if (root instanceof JComponent)
		{
			JComponent control = (JComponent)root;
			String tooltip = control.getToolTipText();
			if (tooltip != null && !tooltip.isEmpty() &&
				!tooltip.startsWith("<html><table width='280'"))
				control.setToolTipText(SwingTextSafety.boxedTooltip(tooltip));
		}
		if (root instanceof java.awt.Container)
			for (java.awt.Component child : ((java.awt.Container)root).getComponents())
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
		if (showingEvents) return "events";
		if (showingAnnouncements) return "announcements";
		if (showingBans) return "bans:" + (selectedBanChapter == null ? "" : selectedBanChapter);
		if (showingLfg) return "lfg:" + (selectedLfgActivity == null ? "" : selectedLfgActivity);
		if (showingParty) return "party";
		if (selectedChapter != null) return "chapter:" + selectedChapter;
		return "home";
	}

	private void refresh()
	{
		final String pageKey = currentPageKey();
		final boolean pageChanged = !pageKey.equals(lastRenderedPageKey);
		lastRenderedPageKey = pageKey;
		final JViewport genericViewport = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, this);
		final Point genericScrollPosition = genericViewport == null ? null
			: (pageChanged || (showingAdmin && showingAdminChapterConfig && chapterConfigScrollTopPending))
				? new Point(0, 0) : new Point(genericViewport.getViewPosition());
		// The Events page is rebuilt when a request starts and when either feed
		// completes. Preserve the user's viewport between those rebuilds.
		// This is deliberately scoped to Events; switching tabs can scroll
		// normally, and the user can still scroll while requests are running.
		final JViewport viewport =
			showingEvents ? (JViewport)SwingUtilities.getAncestorOfClass(JViewport.class, this)
						  : null;
		final Point eventScrollPosition = attendanceArchiveScrollPosition != null && showingEvents
			? new Point(attendanceArchiveScrollPosition)
			: viewport == null ? null : viewport.getViewPosition();
		// A new page must not inherit the scroll position of the preceding
		// page. Subsequent feed redraws, however, should not yank a reader
		// away from the announcement they were viewing.
		final boolean announcementsOpenAtTop =
			showingAnnouncements && announcementsNavigationResetPending;
		announcementsNavigationResetPending = false;
		final JViewport announcementsViewport = showingAnnouncements
			? (JViewport)SwingUtilities.getAncestorOfClass(JViewport.class, this)
			: null;
		final Point announcementsScrollPosition = announcementsViewport == null
			? null
			: announcementsOpenAtTop ? new Point(0, 0)
				: new Point(announcementsViewport.getViewPosition());
		// Manual history can add dozens of rows in one refresh. Its tab action
		// rebuilds the whole panel, so preserve the viewport just like Events:
		// otherwise Swing focuses the replacement control and jumps to the end.
		final JViewport manualViewport = showingAdmin && showingAdminAttendance
			? (JViewport)SwingUtilities.getAncestorOfClass(JViewport.class, this) : null;
		final Point manualScrollPosition = manualViewport == null ? null
			: new Point(manualViewport.getViewPosition());
		final boolean partyOpenAtTop = showingParty && partyNavigationResetPending;
		partyNavigationResetPending = false;
		final boolean partyViewportActive = showingParty || (!viewingMember() && partySnapshot != null && partySnapshot.inParty());
		final JViewport partyViewport = partyViewportActive
			? (JViewport)SwingUtilities.getAncestorOfClass(JViewport.class, this) : null;
		final Point partyScrollPosition = partyViewport == null ? null
			: partyOpenAtTop ? new Point(0, 0) : new Point(partyViewport.getViewPosition());
		final boolean lfgOpenAtTop = showingLfg && lfgNavigationResetPending;
		lfgNavigationResetPending = false;
		final JViewport lfgViewport = showingLfg
			? (JViewport)SwingUtilities.getAncestorOfClass(JViewport.class, this) : null;
		final Point lfgScrollPosition = lfgViewport == null ? null
			: lfgOpenAtTop ? new Point(0, 0) : new Point(lfgViewport.getViewPosition());
		content.removeAll();
		updateEmergencyTickerVisibility();
		boolean unverified = !viewingMember();
		if (unverified)
		{
			lfgSnapshot = null;
			lfgTab.setIcon(null);
			joinedQueues.clear();
			queueCounts = new com.google.gson.JsonObject();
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
		{
			clearPrivateBanDirectory();
		}
		navigationTabs.setVisible(!unverified);
		boolean showOfficerTab = viewingOfficer() && !unverified;
		boolean showOwnerTab = (viewingEmpireOwner() || viewingAttendance() || viewingPoints() || viewingChapterConfig()) && !unverified;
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
		// Announcement first, then Events | Roster, then Admin | Ban List.
		GridBagLayout tabGrid = (GridBagLayout)navigationTabs.getLayout();
		GridBagConstraints announcementsLayout = new GridBagConstraints();
		announcementsLayout.gridx = 0;
		announcementsLayout.gridy = 0;
		announcementsLayout.gridwidth = 2;
		announcementsLayout.weightx = 1.0;
		announcementsLayout.fill = GridBagConstraints.HORIZONTAL;
		announcementsLayout.insets = new Insets(0, 0, 3, 0);
		tabGrid.setConstraints(announcementsTab, announcementsLayout);
		JToggleButton[] primary = {eventsTab, rosterTab};
		for (int i = 0; i < primary.length; i++)
		{
			GridBagConstraints g = new GridBagConstraints();
			g.gridx = i;
			g.gridy = 1;
			g.weightx = 1.0;
			g.fill = GridBagConstraints.HORIZONTAL;
			g.insets = new Insets(0, i == 0 ? 0 : 2, 2, i == 0 ? 2 : 0);
			tabGrid.setConstraints(primary[i], g);
		}
		GridBagConstraints adminLayout = new GridBagConstraints();
		adminLayout.gridx = 0;
		adminLayout.gridy = 3;
		adminLayout.weightx = 1.0;
		adminLayout.fill = GridBagConstraints.HORIZONTAL;
		adminLayout.insets = new Insets(1, 0, 2, 2);
		tabGrid.setConstraints(adminTab, adminLayout);
		GridBagConstraints bansLayout = new GridBagConstraints();
		bansLayout.gridx = 1;
		bansLayout.gridy = 3;
		bansLayout.weightx = 1.0;
		bansLayout.fill = GridBagConstraints.HORIZONTAL;
		bansLayout.insets = new Insets(1, 2, 2, 0);
		tabGrid.setConstraints(banListTab, bansLayout);
		GridBagConstraints lfgLayout = new GridBagConstraints();
		lfgLayout.gridx = 0;
		lfgLayout.gridy = 2;
		lfgLayout.gridwidth = 1;
		lfgLayout.weightx = 1.0;
		lfgLayout.fill = GridBagConstraints.HORIZONTAL;
		lfgLayout.insets = new Insets(1, 0, 2, 2);
		tabGrid.setConstraints(lfgTab, lfgLayout);
		GridBagConstraints partyLayout = (GridBagConstraints) lfgLayout.clone();
		partyLayout.gridx = 1;
		partyLayout.insets = new Insets(1, 2, 2, 0);
		tabGrid.setConstraints(partyTab, partyLayout);
		// The sole verification control is located below every navigation tab.
		// WOM access is independent of Discord role approval. The member
		// action connects private Discord features, never invites again.
		discordVerifyButton.setText(unverified ? "Join The Empire" : "Verify Discord");
		boolean showVerify = (!unverified || discordOnboardingCandidate) &&
							 discordConnectAction != null &&
							 (discordSessionReady == null || !discordSessionReady.getAsBoolean());
		discordVerifyButton.setVisible(showVerify);
		GridBagConstraints verificationLayout = new GridBagConstraints();
		verificationLayout.gridx = 0;
		verificationLayout.gridy = 4;
		verificationLayout.gridwidth = 2;
		verificationLayout.weightx = 1.0;
		verificationLayout.fill = GridBagConstraints.HORIZONTAL;
		verificationLayout.insets = new Insets(2, 0, 0, 0);
		tabGrid.setConstraints(discordVerifyButton, verificationLayout);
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
		// Keep header height limited to the active tab, rather than the deepest view.
		int headerIndex = unverified												? 1
						  : (showingEvents || showingAnnouncements || showingAdmin || showingLfg || showingParty) ? 5
						  : showingBans				? (selectedBanChapter == null ? 3 : 4)
						  : selectedChapter == null ? 0
													: 2;
		int activeHeight = headerCards.getComponent(headerIndex).getPreferredSize().height;
		headerCards.setPreferredSize(new Dimension(0, activeHeight));
		// While membership is being checked, the main content already contains
		// the loading text. Showing the footer would duplicate that message.
		status.setVisible(viewingMember() && !denied  );
		if (unverified)
		{
			showUnavailable();
		}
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
			addAligned(readableText("Your Discord membership is active. Your chapter roster "
				+ "will appear after WOM synchronizes. Event access remains available."));
		}
		else if (selectedChapter == null)
		{
			showHome();
		}
		else
		{
			showChapter();
		}
		formatHolyEmpireTooltips(this);
		content.revalidate();
		content.repaint();
		revalidate();
		repaint();
		if (eventScrollPosition != null)
		{
			SwingUtilities.invokeLater(() -> {
				if (!showingEvents || !isDescendingFromViewport(viewport))
				{
					return;
				}
				int maxX =
					Math.max(0, viewport.getViewSize().width - viewport.getExtentSize().width);
				int maxY =
					Math.max(0, viewport.getViewSize().height - viewport.getExtentSize().height);
				viewport.setViewPosition(new Point(Math.min(eventScrollPosition.x, maxX),
												   Math.min(eventScrollPosition.y, maxY)));
			});
		}
		if (announcementsScrollPosition != null)
		{
			SwingUtilities.invokeLater(() -> {
				if (!showingAnnouncements || !isDescendingFromViewport(announcementsViewport))
					return;
				announcementsViewport.revalidate();
				int maxX = Math.max(0, announcementsViewport.getViewSize().width
					- announcementsViewport.getExtentSize().width);
				int maxY = Math.max(0, announcementsViewport.getViewSize().height
					- announcementsViewport.getExtentSize().height);
				announcementsViewport.setViewPosition(new Point(
					Math.max(0, Math.min(announcementsScrollPosition.x, maxX)),
					Math.max(0, Math.min(announcementsScrollPosition.y, maxY))));
			});
		}
		if (partyScrollPosition != null)
		{
			SwingUtilities.invokeLater(() -> {
				if (!isDescendingFromViewport(partyViewport))
					return;
				partyViewport.revalidate();
				int maxX = Math.max(0, partyViewport.getViewSize().width - partyViewport.getExtentSize().width);
				int maxY = Math.max(0, partyViewport.getViewSize().height - partyViewport.getExtentSize().height);
				partyViewport.setViewPosition(new Point(
					Math.max(0, Math.min(partyScrollPosition.x, maxX)),
					Math.max(0, Math.min(partyScrollPosition.y, maxY))));
			});
		}
		if (lfgScrollPosition != null)
		{
			SwingUtilities.invokeLater(() -> {
				if (!showingLfg || !isDescendingFromViewport(lfgViewport))
					return;
				lfgViewport.revalidate();
				int maxX = Math.max(0, lfgViewport.getViewSize().width - lfgViewport.getExtentSize().width);
				int maxY = Math.max(0, lfgViewport.getViewSize().height - lfgViewport.getExtentSize().height);
				lfgViewport.setViewPosition(new Point(
					Math.max(0, Math.min(lfgScrollPosition.x, maxX)),
					Math.max(0, Math.min(lfgScrollPosition.y, maxY))));
			});
		}
		if (manualScrollPosition != null)
		{
			SwingUtilities.invokeLater(() -> {
				if (!showingAdmin || !showingAdminAttendance ||
					!isDescendingFromViewport(manualViewport))
					return;
				manualViewport.revalidate();
				int maxX = Math.max(0, manualViewport.getViewSize().width -
					manualViewport.getExtentSize().width);
				int maxY = Math.max(0, manualViewport.getViewSize().height -
					manualViewport.getExtentSize().height);
				manualViewport.setViewPosition(new Point(
					Math.max(0, Math.min(manualScrollPosition.x, maxX)),
					Math.max(0, Math.min(manualScrollPosition.y, maxY))));
			});
		}
		if (genericScrollPosition != null && eventScrollPosition == null && announcementsScrollPosition == null
			&& partyScrollPosition == null && lfgScrollPosition == null && manualScrollPosition == null)
		{
			final boolean resetTop = pageChanged || (showingAdmin && showingAdminChapterConfig && chapterConfigScrollTopPending);
			Runnable applyScroll = () -> {
				if (!isDescendingFromViewport(genericViewport)) return;
				genericViewport.revalidate();
				if (resetTop)
				{
					genericViewport.setViewPosition(new Point(0, 0));
				}
				else
				{
					int maxX = Math.max(0, genericViewport.getViewSize().width - genericViewport.getExtentSize().width);
					int maxY = Math.max(0, genericViewport.getViewSize().height - genericViewport.getExtentSize().height);
					genericViewport.setViewPosition(new Point(
						Math.max(0, Math.min(genericScrollPosition.x, maxX)),
						Math.max(0, Math.min(genericScrollPosition.y, maxY))));
				}
			};
			SwingUtilities.invokeLater(() -> {
				applyScroll.run();
				if (resetTop) SwingUtilities.invokeLater(applyScroll);
			});
		}
	}

	private boolean isDescendingFromViewport(JViewport viewport)
	{
		return SwingUtilities.getAncestorOfClass(JViewport.class, this) == viewport;
	}
}
