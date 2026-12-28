/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;
import com.google.inject.Provides;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.awt.image.BufferedImage;
import net.runelite.client.game.ChatIconManager;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import okhttp3.OkHttpClient;
import java.time.Instant;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.events.MenuOpened;
import net.runelite.client.events.ConfigChanged;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.party.PartyService;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig;
import net.runelite.client.ui.overlay.OverlayManager;

@PluginDescriptor(name = "Holy Empire", internalName = "holy-empire",
				  legacyDataDirectory = "holy-empire-officers",
				  description = "The Official Plugin for the Holy Empire Megaclan on W465.")
public class FederationPlugin extends Plugin
{
	@Inject private Client client;
	@Inject private OverlayManager overlayManager;
	@Inject private PluginManager pluginManager;
	@Inject private PartyService runeLiteParty;
	@Inject private ClientToolbar toolbar;
	@Inject private ChatIconManager chatIconManager;
	@Inject private Notifier notifier;
	@Inject private net.runelite.client.chat.ChatMessageManager chatMessageManager;
	@Inject private net.runelite.client.ui.overlay.infobox.InfoBoxManager inviteBoxes;
	@Inject private net.runelite.client.game.SpriteManager partySprites;
	@Inject private net.runelite.client.game.ItemManager partyItems;
	@Inject private net.runelite.client.audio.AudioPlayer audioPlayer;
	private net.runelite.client.ui.overlay.infobox.InfoBox inviteBox;
	private final Set<String> seenInvites=new HashSet<>();
	private int displayedInvites=0;
	private volatile boolean partySharing;
	private volatile HolyEmpirePartyIndicators partyIndicators = HolyEmpirePartyIndicators.EMPTY;
	private boolean minigameIconsLoaded;
	private volatile com.google.gson.JsonObject partyState;
	private final java.util.Set<String> watchedLfgActivities = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private final java.util.Map<String, Integer> lastLfgCounts = new java.util.concurrent.ConcurrentHashMap<>();
	private final java.util.Set<String> lastMineLfg = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private volatile String currentLoggedInRsn = "";
	private volatile String lastSentPartyStateJson = "";
	private volatile long lastPartyPollMs = 0L;

	private void toggleLfgWatch(String activityId)
	{
		if (activityId == null || activityId.isEmpty()) return;
		if (!watchedLfgActivities.remove(activityId))
		{
			watchedLfgActivities.add(activityId);
		}
		if (panel != null)
		{
			panel.setWatchedLfgActivities(new java.util.HashSet<>(watchedLfgActivities));
		}
	}

	private void checkWatchedActivityCounts(com.google.gson.JsonObject counts, java.util.Set<String> mine)
	{
		if (counts == null) return;
		for (java.util.Map.Entry<String, com.google.gson.JsonElement> entry : counts.entrySet())
		{
			String id = entry.getKey();
			int count = entry.getValue().getAsInt();
			Integer prev = lastLfgCounts.put(id, count);
			boolean wasMine = lastMineLfg.contains(id);
			boolean isMine = mine != null && mine.contains(id);
			if (isMine) lastMineLfg.add(id); else lastMineLfg.remove(id);
			int selfDelta = (!wasMine && isMine) ? 1 : 0;
			if (prev != null && (count - prev - selfDelta) > 0 && watchedLfgActivities.contains(id))
			{
				HolyEmpireLfgClient.Activity act = HolyEmpireLfgClient.activity(id);
				String title = act != null ? act.title : id;
				String msg = "New user in " + title + " LFG";
				if (notifier != null) notifier.notify(msg);
				clientThread.invoke(() -> chatMessageManager.queue(EmpireChatText.coloredGameMessage(msg, new java.awt.Color(0x800020))));
			}
		}
	}

	private net.runelite.client.ui.overlay.infobox.InfoBox partyChatBox;
	private long lastSeenPartyChatId = -1L;
	private int unreadPartyChatCount = 0;

	private String displayRsn(String account)
	{
		String raw = currentLoggedInRsn;
		if (raw != null && !raw.isEmpty() && (account == null || account.isEmpty() || raw.equalsIgnoreCase(account)))
		{
			return raw;
		}
		return account == null ? "" : account;
	}

	private static volatile byte[] cachedPartyChatWav;

	private static byte[] buildPartyChatWav()
	{
		if (cachedPartyChatWav != null) return cachedPartyChatWav;
		int sampleRate = 44100;
		int ms = 220;
		int numSamples = (sampleRate * ms) / 1000;
		int dataSize = numSamples * 2;
		byte[] wav = new byte[44 + dataSize];
		// RIFF/WAVE header (16-bit signed PCM mono 44.1 kHz)
		wav[0] = 'R'; wav[1] = 'I'; wav[2] = 'F'; wav[3] = 'F';
		int chunkSize = 36 + dataSize;
		wav[4] = (byte) (chunkSize & 0xFF); wav[5] = (byte) ((chunkSize >> 8) & 0xFF);
		wav[6] = (byte) ((chunkSize >> 16) & 0xFF); wav[7] = (byte) ((chunkSize >> 24) & 0xFF);
		wav[8] = 'W'; wav[9] = 'A'; wav[10] = 'V'; wav[11] = 'E';
		wav[12] = 'f'; wav[13] = 'm'; wav[14] = 't'; wav[15] = ' ';
		wav[16] = 16; wav[20] = 1; wav[22] = 1;
		wav[24] = (byte) (sampleRate & 0xFF); wav[25] = (byte) ((sampleRate >> 8) & 0xFF);
		wav[26] = (byte) ((sampleRate >> 16) & 0xFF); wav[27] = (byte) ((sampleRate >> 24) & 0xFF);
		int byteRate = sampleRate * 2;
		wav[28] = (byte) (byteRate & 0xFF); wav[29] = (byte) ((byteRate >> 8) & 0xFF);
		wav[30] = (byte) ((byteRate >> 16) & 0xFF); wav[31] = (byte) ((byteRate >> 24) & 0xFF);
		wav[32] = 2; wav[34] = 16;
		wav[36] = 'd'; wav[37] = 'a'; wav[38] = 't'; wav[39] = 'a';
		wav[40] = (byte) (dataSize & 0xFF); wav[41] = (byte) ((dataSize >> 8) & 0xFF);
		wav[42] = (byte) ((dataSize >> 16) & 0xFF); wav[43] = (byte) ((dataSize >> 24) & 0xFF);
		int half = numSamples / 2;
		for (int i = 0; i < numSamples; i++)
		{
			int local = i < half ? i : (i - half);
			double env = Math.sin(Math.PI * local / half);
			double freq = i < half ? 880.0 : 1174.66;
			short sample = (short) (Math.sin(2.0 * Math.PI * freq * i / sampleRate) * 14000.0 * env);
			wav[44 + i * 2] = (byte) (sample & 0xFF);
			wav[44 + i * 2 + 1] = (byte) ((sample >> 8) & 0xFF);
		}
		cachedPartyChatWav = wav;
		return wav;
	}

	static final long MAX_CUSTOM_SOUND_BYTES = 10L * 1024L * 1024L;
	static final String CUSTOM_PARTY_SOUND_FILE = "party-notification.wav";
	private volatile net.runelite.client.util.Filepath customPartySoundPath;

	static byte[] readPartySoundBytes(net.runelite.client.util.Filepath path)
	{
		if (path == null || !path.isFile())
		{
			return null;
		}
		try
		{
			long size = path.size();
			if (size <= 0L || size > MAX_CUSTOM_SOUND_BYTES)
			{
				return null;
			}
			try (java.io.InputStream in = path.openInputStream();
				java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream((int) size))
			{
				byte[] buf = new byte[8192];
				int read;
				long total = 0L;
				while ((read = in.read(buf)) != -1)
				{
					total += read;
					if (total > MAX_CUSTOM_SOUND_BYTES)
					{
						return null;
					}
					out.write(buf, 0, read);
				}
				return total > 0L ? out.toByteArray() : null;
			}
		}
		catch (java.io.IOException ignored)
		{
			return null;
		}
	}

	private void playPartyChatChime(byte[] customWav)
	{
		java.util.concurrent.ExecutorService soundWorker = partySoundWorker;
		if (soundWorker == null || soundWorker.isShutdown())
		{
			return;
		}
		final byte[] wav = buildPartyChatWav();
		soundWorker.execute(() -> {
			if (customWav != null && customWav.length > 0)
			{
				try
				{
					if (audioPlayer != null)
					{
						audioPlayer.play(new java.io.ByteArrayInputStream(customWav), 0.0f);
						return;
					}
				}
				catch (Exception ignored)
				{
				}
				try (javax.sound.sampled.AudioInputStream ais =
					javax.sound.sampled.AudioSystem.getAudioInputStream(new java.io.ByteArrayInputStream(customWav)))
				{
					javax.sound.sampled.Clip clip = javax.sound.sampled.AudioSystem.getClip();
					clip.open(ais);
					clip.start();
					long waitMs = Math.min(5000L, Math.max(250L, clip.getMicrosecondLength() / 1000L + 50L));
					Thread.sleep(waitMs);
					clip.close();
					return;
				}
				catch (Exception ignored)
				{
				}
			}
			try
			{
				if (audioPlayer != null)
				{
					audioPlayer.play(new java.io.ByteArrayInputStream(wav), 0.0f);
					return;
				}
			}
			catch (Exception ignored)
			{
			}
			try (javax.sound.sampled.AudioInputStream ais =
				javax.sound.sampled.AudioSystem.getAudioInputStream(new java.io.ByteArrayInputStream(wav)))
			{
				javax.sound.sampled.Clip clip = javax.sound.sampled.AudioSystem.getClip();
				clip.open(ais);
				clip.start();
				Thread.sleep(260);
				clip.close();
			}
			catch (Exception ignored)
			{
				try
				{
					java.awt.Toolkit.getDefaultToolkit().beep();
				}
				catch (Exception ignored2)
				{
				}
			}
		});
	}

	private void clearPartyChatNotice()
	{
		unreadPartyChatCount = 0;
		clientThread.invoke(() -> {
			if (partyChatBox != null)
			{
				inviteBoxes.removeInfoBox(partyChatBox);
				partyChatBox = null;
			}
		});
	}

	private void partyChatNotice(HolyEmpirePartyClient.Snapshot result)
	{
		if (!result.inParty())
		{
			lastSeenPartyChatId = -1L;
			clearPartyChatNotice();
			return;
		}
		long maxId = lastSeenPartyChatId;
		int newlyReceived = 0;
		for (HolyEmpirePartyClient.ChatLine line : result.chatLines)
		{
			if (line.id > maxId)
			{
				if (lastSeenPartyChatId >= 0L && !line.mine)
				{
					newlyReceived++;
				}
				maxId = line.id;
			}
		}
		lastSeenPartyChatId = maxId;
		if (newlyReceived <= 0) return;
		boolean soundEnabled = config == null || config.partyMessageSound();
		if (soundEnabled)
		{
			boolean hasCustomLabel = config != null && config.partyMessageSoundFile() != null
				&& !config.partyMessageSoundFile().trim().isEmpty();
			byte[] customSound = hasCustomLabel ? readPartySoundBytes(customPartySoundPath) : null;
			playPartyChatChime(customSound);
			if (customSound == null)
			{
				clientThread.invoke(() -> {
					if (client.getGameState() == GameState.LOGGED_IN)
					{
						client.playSoundEffect(net.runelite.api.SoundEffectID.UI_BOOP);
					}
				});
			}
		}
		boolean infoboxEnabled = config == null || config.showPartyMessageInfobox();
		boolean visible = panel != null && panel.isPartyChatVisible();
		if (visible || !infoboxEnabled)
		{
			clearPartyChatNotice();
			return;
		}
		unreadPartyChatCount += newlyReceived;
		final int count = unreadPartyChatCount;
		clientThread.invoke(() -> {
			if (partyChatBox != null)
			{
				inviteBoxes.removeInfoBox(partyChatBox);
				partyChatBox = null;
			}
			java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
			java.awt.Graphics2D g = img.createGraphics();
			g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
			g.setColor(new java.awt.Color(42, 66, 98));
			g.fillRoundRect(3, 5, 26, 18, 6, 6);
			g.setColor(HolyEmpireTheme.GOLD);
			g.drawRoundRect(3, 5, 25, 17, 6, 6);
			g.fillPolygon(new int[]{9, 15, 8}, new int[]{22, 22, 29}, 3);
			g.setColor(java.awt.Color.WHITE);
			g.fillRect(8, 10, 15, 2);
			g.fillRect(8, 15, 11, 2);
			g.dispose();
			partyChatBox = new net.runelite.client.ui.overlay.infobox.InfoBox(img, this)
			{
				@Override public String getText() { return Integer.toString(count); }
				@Override public java.awt.Color getTextColor() { return HolyEmpireTheme.GOLD; }
			};
			partyChatBox.setTooltip("Holy Empire: " + count + " unread party chat message(s)");
			inviteBoxes.addInfoBox(partyChatBox);
		});
	}

	private void invitationNotice(HolyEmpirePartyClient.Snapshot result)
	{
		clientThread.invoke(()->{
			for(HolyEmpirePartyClient.Person i:result.invites)if(seenInvites.add("inv:"+i.id))
			{
				String forAct=(i.activity!=null&&!i.activity.isEmpty())?" for "+i.activity:"";
				chatMessageManager.queue(EmpireChatText.coloredGameMessage("Party invitation from "+i.name+forAct+". Open the Holy Empire plugin to respond.",java.awt.Color.RED));
			}
			for(HolyEmpirePartyClient.Person r:result.joinRequests)if(seenInvites.add("req:"+r.id))
			{
				String forAct=(r.activity!=null&&!r.activity.isEmpty())?" for "+r.activity:"";
				chatMessageManager.queue(EmpireChatText.coloredGameMessage("Party join request from "+r.name+forAct+". Open the Holy Empire plugin to respond.",java.awt.Color.RED));
			}
			int totalPending=result.totalPendingCount();
			if(displayedInvites==totalPending)return;
			displayedInvites=totalPending;
			if(inviteBox!=null){inviteBoxes.removeInfoBox(inviteBox);inviteBox=null;}
			if(totalPending>0)
			{
				java.awt.image.BufferedImage img=new java.awt.image.BufferedImage(32,32,java.awt.image.BufferedImage.TYPE_INT_ARGB);
				java.awt.Graphics2D g=img.createGraphics();
				g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
				g.setColor(new java.awt.Color(42, 66, 98));
				g.fillRoundRect(3, 7, 26, 18, 4, 4);
				g.setColor(HolyEmpireTheme.GOLD);
				g.drawRoundRect(3, 7, 25, 17, 4, 4);
				g.setColor(java.awt.Color.WHITE);
				g.setStroke(new java.awt.BasicStroke(1.6f));
				g.drawLine(5, 9, 16, 17);
				g.drawLine(27, 9, 16, 17);
				g.setColor(new java.awt.Color(210, 220, 235));
				g.setStroke(new java.awt.BasicStroke(1.1f));
				g.drawLine(5, 23, 12, 16);
				g.drawLine(27, 23, 20, 16);
				g.dispose();
				int count=totalPending;
				inviteBox = new net.runelite.client.ui.overlay.infobox.InfoBox(img, this)
				{
					@Override public String getText(){return "";}
					@Override public java.awt.Color getTextColor(){return HolyEmpireTheme.GOLD;}
				};
				inviteBox.setTooltip("Holy Empire: "+count+" pending party invitation(s)");
				inviteBoxes.addInfoBox(inviteBox);
			}
		});
	}
	private void capturePartyState()
	{
		if(!partySharing||client.getGameState()!=GameState.LOGGED_IN){partyState=null;return;}
		com.google.gson.JsonObject state=new com.google.gson.JsonObject();
		state.addProperty("world",client.getWorld());
		net.runelite.api.InventoryID[] partyContainers =
			new net.runelite.api.InventoryID[]{net.runelite.api.InventoryID.INVENTORY, net.runelite.api.InventoryID.EQUIPMENT};
		for (net.runelite.api.InventoryID id : partyContainers)
		{
			com.google.gson.JsonArray slots=new com.google.gson.JsonArray();
			net.runelite.api.ItemContainer container=client.getItemContainer(id);
			if(container!=null)
			{
				net.runelite.api.Item[] items=container.getItems();
				int limit=id==net.runelite.api.InventoryID.INVENTORY?28:14;
				for(int j=0;j<Math.min(limit,items.length);j++){net.runelite.api.Item item=items[j];com.google.gson.JsonArray pair=new com.google.gson.JsonArray();pair.add(item==null?-1:item.getId());pair.add(item==null?0:Math.max(0,item.getQuantity()));slots.add(pair);}
			}
			state.add(id==net.runelite.api.InventoryID.INVENTORY?"inventory":"equipment",slots);
		}
		com.google.gson.JsonArray prayers=new com.google.gson.JsonArray();
		for(net.runelite.api.Prayer prayer:net.runelite.api.Prayer.values())if(client.isPrayerActive(prayer))prayers.add(prayer.name());
		state.add("prayers",prayers);
		com.google.gson.JsonObject skills=new com.google.gson.JsonObject();
		for(net.runelite.api.Skill skill:net.runelite.api.Skill.values())
		{
			if("OVERALL".equals(skill.name()))continue;
			com.google.gson.JsonArray pair=new com.google.gson.JsonArray();pair.add(client.getRealSkillLevel(skill));pair.add(client.getBoostedSkillLevel(skill));skills.add(skill.name(),pair);
		}
		state.add("skills",skills);
		int specPct=Math.max(0,Math.min(100,client.getVarpValue(net.runelite.api.VarPlayer.SPECIAL_ATTACK_PERCENT)/10));
		int rawEnergy=client.getEnergy();
		int rawRunPct=Math.max(0,Math.min(100,rawEnergy>100?rawEnergy/100:rawEnergy));
		int runPct=(rawRunPct/10)*10;
		int spellbook=Math.max(0,Math.min(3,client.getVarbitValue(net.runelite.api.Varbits.SPELLBOOK)));
		state.addProperty("spec",specPct);
		state.addProperty("run",runPct);
		state.addProperty("spellbook",spellbook);
		Player localP = client.getLocalPlayer();
		if (localP != null && localP.getCombatLevel() > 0)
		{
			state.addProperty("combat", localP.getCombatLevel());
		}
		int prayerLvl = client.getRealSkillLevel(net.runelite.api.Skill.PRAYER);
		int defLvl = client.getRealSkillLevel(net.runelite.api.Skill.DEFENCE);
		boolean knightWaves = client.getVarbitValue(net.runelite.api.gameval.VarbitID.KR_KNIGHTWAVES_STATE) >= 8;
		boolean preserveUnlocked = client.getVarbitValue(net.runelite.api.gameval.VarbitID.PRAYER_PRESERVE_UNLOCKED) == 1;
		boolean rigourUnlocked = client.getVarbitValue(net.runelite.api.gameval.VarbitID.PRAYER_RIGOUR_UNLOCKED) == 1;
		boolean auguryUnlocked = client.getVarbitValue(net.runelite.api.gameval.VarbitID.PRAYER_AUGURY_UNLOCKED) == 1;
		boolean deadeyeUnlocked = client.getVarbitValue(net.runelite.api.gameval.VarbitID.PRAYER_DEADEYE_UNLOCKED) == 1;
		boolean vigourUnlocked = client.getVarbitValue(net.runelite.api.gameval.VarbitID.PRAYER_MYSTIC_VIGOUR_UNLOCKED) == 1;
		com.google.gson.JsonArray unlocked = new com.google.gson.JsonArray();
		Object[][] reqs = {
			{"THICK_SKIN", 1}, {"BURST_OF_STRENGTH", 4}, {"CLARITY_OF_THOUGHT", 7},
			{"SHARP_EYE", 8}, {"MYSTIC_WILL", 9}, {"ROCK_SKIN", 10},
			{"SUPERHUMAN_STRENGTH", 13}, {"IMPROVED_REFLEXES", 16}, {"RAPID_RESTORE", 19},
			{"RAPID_HEAL", 22}, {"PROTECT_ITEM", 25}, {"HAWK_EYE", 26},
			{"MYSTIC_LORE", 27}, {"STEEL_SKIN", 28}, {"ULTIMATE_STRENGTH", 31},
			{"INCREDIBLE_REFLEXES", 34}, {"PROTECT_FROM_MAGIC", 37}, {"PROTECT_FROM_MISSILES", 40},
			{"PROTECT_FROM_MELEE", 43}, {"EAGLE_EYE", 44}, {"MYSTIC_MIGHT", 45},
			{"RETRIBUTION", 46}, {"REDEMPTION", 49}, {"SMITE", 52}
		};
		for (Object[] r : reqs)
		{
			if (prayerLvl >= (Integer) r[1]) unlocked.add((String) r[0]);
		}
		if (prayerLvl >= 55 && preserveUnlocked) unlocked.add("PRESERVE");
		if (prayerLvl >= 60 && defLvl >= 65 && knightWaves) unlocked.add("CHIVALRY");
		if (prayerLvl >= 62 && deadeyeUnlocked) unlocked.add("DEADEYE");
		if (prayerLvl >= 63 && vigourUnlocked) unlocked.add("MYSTIC_VIGOUR");
		if (prayerLvl >= 70 && defLvl >= 70 && knightWaves) unlocked.add("PIETY");
		if (prayerLvl >= 74 && defLvl >= 70 && rigourUnlocked) unlocked.add("RIGOUR");
		if (prayerLvl >= 77 && defLvl >= 70 && auguryUnlocked) unlocked.add("AUGURY");
		state.add("unlocked_prayers", unlocked);
		partyState=state;
		String serialized = state.toString();
		long nowMs = System.currentTimeMillis();
		if (partySharing && !serialized.equals(lastSentPartyStateJson) && (nowMs - lastPartyPollMs) >= 1200L)
		{
			String account = partyAccount;
			java.util.concurrent.ScheduledExecutorService worker = lfgWorker;
			if (account != null && !account.isEmpty() && worker != null && !worker.isShutdown())
			{
				lastPartyPollMs = nowMs;
				lastSentPartyStateJson = serialized;
				long gen = session.generation();
				boolean isMember = session.eligibleFor(account, gen);
				worker.execute(() -> performParty("poll", "", "", account, gen, false, isMember, null));
			}
		}
	}
	@Inject private ClientThread clientThread;
	@Inject private net.runelite.client.hiscore.HiscoreClient lfgHiscores;
	private final HolyEmpireLfgRaidCounts lfgRaidCounts = new HolyEmpireLfgRaidCounts();
	private final EmpireEventReminders eventReminders = new EmpireEventReminders();
	private final EmpireCommunicationsInbox communicationsInbox = new EmpireCommunicationsInbox();
	private final HolyEmpireAttendanceTracker attendanceTracker = new HolyEmpireAttendanceTracker();
	private volatile boolean attendanceSaved;
	private volatile String attendanceFeedback;
	private int attendanceUiTicks;
	private final java.util.concurrent.atomic.AtomicBoolean attendanceStartPending =
		new java.util.concurrent.atomic.AtomicBoolean(false);
	private int attendanceLeaseFailures;
	private volatile long attendanceEventEndMillis;
	private volatile boolean attendanceEndReminderSent;
	private volatile long attendanceManualReminderSlot;
	private HolyEmpireAttendanceRecoveryStore attendanceRecovery;
	private java.util.concurrent.ScheduledExecutorService attendanceRecoveryWorker;
	private final java.util.concurrent.atomic.AtomicBoolean attendanceCheckpointPending =
		new java.util.concurrent.atomic.AtomicBoolean(false);
	private volatile long attendanceUploadRetryAfter;

	private java.util.concurrent.ScheduledExecutorService communicationsWorker;
	// On a CDN/backend outage, avoid synchronized retry storms across clients.
	// These fields are used by the single communications worker.
	private int communicationsFailures;
	private long communicationsRetryAfter;
	// Achievement downloads must never queue behind broadcast / emergency polls.
	private java.util.concurrent.ScheduledExecutorService achievementWorker;
	private net.runelite.client.util.Filepath achievementCachePath;
	private boolean achievementCacheLoaded;
	private long nextNativeRankImagesRefresh;
	private boolean nativeRankImagesReady;
	private final Map<String, Integer> customRankIconIds = new HashMap<>();
	private final Set<Integer> renderedRankIconIndexes = new HashSet<>();
	// Associate previously emitted labels with the canonical WOM chapters.
	// This lets live settings changes replace old tags without duplicates.
	private final Map<String, Set<String>> priorMenuTagLabels = new HashMap<>();
	@Inject private FederationMinimapOverlay overlay;
	@Inject private HolyEmpireNamesOverlay namesOverlay;
	@Inject private FederationApplicantOverlay applicantOverlay;
	@Inject private HolyEmpireHouseAdvertisementOverlay houseAdvertisementOverlay;
	@Inject private HolyEmpireBannerCountOverlay bannerCountOverlay;
	private volatile java.util.Set<String> enemyClanMembers = java.util.Collections.emptySet();
	@Inject private FederationConfig config;
	@Inject private ConfigManager configManager;
	@Inject private OkHttpClient httpClient;
	private volatile boolean officerAuthorized;
	// This one-hour member bearer stays in process memory, never in RuneLite
	// syncable settings, the public roster or the officer credential store.
	private volatile ChapterEventsClient.MemberSession chapterEventMemberSession;
	// A capability snapshot is bound to one live Discord session token.
	// On reconnect, stale snapshots never authorize the next session.
	private volatile Set<String> liveAdminCapabilities = java.util.Collections.emptySet();
	private volatile String liveAdminSessionToken = "";
	private EmpireCommunicationsClient.Snapshot previousCommsSnapshot;
	private String previousCommsToken = "";
	private final java.util.concurrent.atomic.AtomicBoolean discordVerificationInProgress =
		new java.util.concurrent.atomic.AtomicBoolean(false);
	private volatile java.util.concurrent.ScheduledFuture<?> discordPollFuture;
	// Closing the browser must not invalidate an outstanding OAuth ticket.
	// Keep the authorization URL in memory only for same-character retry.
	private volatile DiscordOAuthWindow discordOAuthWindow;

	static final class DiscordOAuthWindow
	{
		final String account;
		final String chapter;
		final long generation;
		final boolean admin;
		final ChapterEventsClient.OAuthAttempt request;
		// The Discord OAuth state is one-time; NEVER reopen its URL after the
		// backend accepted it, even when chapter onboarding is still pending.
		volatile String completedStatus = "";
		final java.util.concurrent.atomic.AtomicBoolean retryCheckInProgress =
			new java.util.concurrent.atomic.AtomicBoolean(false);

		DiscordOAuthWindow(String account, String chapter, long generation,
			boolean admin, ChapterEventsClient.OAuthAttempt request)
		{
			this.account = account;
			this.chapter = chapter;
			this.generation = generation;
			this.admin = admin;
			this.request = request;
		}

		boolean mayReopen(String currentAccount, String currentChapter,
			long currentGeneration, boolean requireAdminRole, long now)
		{
			return completedStatus.isEmpty() &&
				account.equals(currentAccount) && chapter.equals(currentChapter) &&
				generation == currentGeneration && admin == requireAdminRole &&
				request != null && request.browserUrl != null &&
				!request.browserUrl.isEmpty() && request.expiresAt > now + 5L;
		}
	}
	private final FederationSession session = new FederationSession();
	private final EmpireEventLoginRefreshGate eventLoginRefresh =
		new EmpireEventLoginRefreshGate();
	private java.util.concurrent.ScheduledFuture<?> attendanceRefreshAfterEvents;
	// A world hop briefly clears the native session but does not constitute a
	// new login for sidebar navigation. Reset on real login screen/RSN change.
	private String lastUiCharacter = "";
	private boolean newUiLogin = true;
	private boolean worldHopInProgress;
	// Local per-RSN, per-environment rotating Discord credential; never ConfigManager.
	private FederationOfficerCredentialStore rememberedDiscord;
	private FederationDiscordPendingStore pendingDiscord;
	private final java.util.concurrent.atomic.AtomicBoolean discordRestoreInProgress =
		new java.util.concurrent.atomic.AtomicBoolean(false);
	private volatile long discordRestoreRetryAt;
	private String lastVerifiedRankAccount = "";
	private Integer verifiedClanRank;
	private java.util.concurrent.ScheduledExecutorService scheduler;
	private java.util.concurrent.ExecutorService chapterImageWorker;
	private RemoteChapterImages chapterImages;
	private FederationPanel panel;
	private NavigationButton button;
	private EmpireHighlightOrderSettings inlineHighlightSettings;
	private FederationInGameBanSyncButton inGameBanSyncButton;
	private volatile boolean banUploadInProgress;
	private final FederationBanResyncReminder banResyncReminder = new FederationBanResyncReminder();
	private final FederationBanLoginReminder banLoginReminder = new FederationBanLoginReminder();
	private long nextBanResyncCheckMillis;
	private long lastNativeModerationReminderAt;
	private final Map<String, Long> recruitmentAlertTimes = new HashMap<>();
	private final FederationApplicantOneTimeBypass applicantBypass =
		new FederationApplicantOneTimeBypass();
	private final ClanVexillumEquipTrigger vexillumRefreshTrigger = new ClanVexillumEquipTrigger();
	private boolean pendingVexillumBanRefresh;
	// LFG is tied to the RuneLite login and synchronized WOM roster, not Discord.
	// This per-client random key is kept in memory and never persisted.
	private final String lfgClientKey = generateLfgClientKey();
	private final java.util.Set<String> lfgJoinedActivities =
		java.util.concurrent.ConcurrentHashMap.newKeySet();
	private volatile String lfgQueuedAccount = "";
	private volatile String partyAccount = "";
	private java.util.concurrent.ScheduledExecutorService lfgWorker;
	private java.util.concurrent.ExecutorService partySoundWorker;

	private static String generateLfgClientKey()
	{
		byte[] random = new byte[32];
		new java.security.SecureRandom().nextBytes(random);
		StringBuilder result = new StringBuilder(64);
		for (byte b : random)
		{
			result.append(Character.forDigit((b >>> 4) & 15, 16));
			result.append(Character.forDigit(b & 15, 16));
		}
		return result.toString();
	}

	@Provides FederationConfig provideConfig(net.runelite.client.config.ConfigManager c)
	{
		return c.getConfig(FederationConfig.class);
	}

	@Override protected void startUp() throws Exception
	{
		// RuneLite migrates the legacy local key directory on first access.
		// Neither the public roster cache nor private keys can escape this root.
		net.runelite.client.util.Filepath pluginData = getPluginDirectory();
		pluginData.createDirectories();
		rememberedDiscord = new FederationOfficerCredentialStore(
			pluginData.joinSegment("discord-remembered"));
		pendingDiscord = new FederationDiscordPendingStore(
			new FederationOfficerCredentialStore(pluginData.joinSegment("discord-pending")));
		WomDirectoryClient.usePluginCache(pluginData.joinSegment("wom-rosters.json"));
		attendanceRecovery = new HolyEmpireAttendanceRecoveryStore(pluginData);
		attendanceRecoveryWorker = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread worker = new Thread(task, "holy-empire-attendance-recovery");
			worker.setDaemon(true);
			return worker;
		});
		attendanceRecoveryWorker.scheduleWithFixedDelay(this::retryPendingAttendance, 20, 60,
														TimeUnit.SECONDS);
		achievementCachePath = pluginData.joinSegment("wom-achievements.json");
		achievementCacheLoaded = false;
		chapterImages =
			new RemoteChapterImages(httpClient, pluginData.joinSegment("chapter-image-cache"));
		HolyEmpireAssets.useRemoteChapterImages(chapterImages);
		chapterImageWorker = Executors.newSingleThreadExecutor(task -> {
			Thread thread = new Thread(task, "holy-empire-chapter-images");
			thread.setDaemon(true);
			return thread;
		});
		// The old syncable ConfigManager key must never retain a bearer secret.
		if (config.banSyncToken() != null && !config.banSyncToken().isEmpty())
		{
			configManager.unsetConfiguration("holyEmpireFederation", "banSyncToken");
		}
		overlayManager.add(overlay);
		overlayManager.add(namesOverlay);
		overlayManager.add(applicantOverlay);
		overlayManager.add(houseAdvertisementOverlay);
		overlayManager.add(bannerCountOverlay);
		panel = new FederationPanel();
		panel.setEventCollapsePersistence(
			configManager.getConfiguration("holyEmpireFederation", "collapsedEventIds"),
			value -> configManager.setConfiguration("holyEmpireFederation", "collapsedEventIds", value));
		panel.setEventImageLoader(
			new EventImageLoader(httpClient, () -> chapterEventMemberSession));
		panel.setEventHistoryDays(config.eventHistoryDays());
		panel.setEmergencyTickerEnabled(config.receiveEmergencyBroadcasts());
		customPartySoundPath = pluginData.join(CUSTOM_PARTY_SOUND_FILE);
		inlineHighlightSettings = new EmpireHighlightOrderSettings(configManager, customPartySoundPath);
		inlineHighlightSettings.start();
		panel.setOfficerSettingsOpener(() -> {
			final String account = session.account();
			final long generation = session.generation();
			if (!officerAuthorized || !session.eligibleFor(account, generation))
			{
				return;
			}
			beginDiscordOAuth(null, true);
		});
		panel.setBanDirectoryLoader(this::loadCombinedBans);
		panel.setBanReasonClearAction(this::clearSavedBanReason, this::canClearSavedBanReason);
		panel.setEventsLoader(this::loadDiscordEvents);
		panel.setChapterEventsHandlers(this::redeemChapterEventCode,
									   this::loadPrivateChapterEvents);
		panel.setLfgAction(this::submitLfg, this::lfgConnected);
		panel.setPartyAction(this::submitParty);
		panel.setTelemetryConsentHandlers(this::hasTelemetryConsent, this::recordTelemetryConsent);
		panel.setLfgWatchAction(this::toggleLfgWatch);
		panel.setGuestPartyReady(() -> !currentLoggedInRsn.isEmpty() || !partyAccount.isEmpty());
		panel.setPartyChatViewedAction(this::clearPartyChatNotice);
		panel.setPartyAssets(partySprites,partyItems,clientThread);
		panel.setChapterRsvpHandler(this::submitChapterRsvp, this::chapterRsvpAuthorized);
		panel.setDiscordConnector(() -> {
			final String account = session.account();
			final long generation = session.generation();
			beginDiscordOAuth(message -> {
				if (panel == null || message == null || message.isEmpty() ||
					message.startsWith("Authorize Holy Empire in Discord") ||
					message.startsWith("Discord verified") ||
					message.startsWith("Empire Owner verified") ||
					(message.startsWith("Discord role ") && message.contains(" verified for ")))
					return;
				panel.showDiscordVerificationError(message,
					() -> !account.isEmpty() && account.equals(session.account()) &&
						session.generation() == generation);
			});
		});
		panel.setDiscordAuthorization(this::chapterRsvpAuthorized);
		panel.setAdminPublishing(this::publishEmpireNotice, this::announcementSessionReady,
								 this::broadcastSessionReady, this::beginOwnerVerification);
		panel.setAnnouncementActions(this::publishLinkedEmpireNotice,
									 this::manageEmpireAnnouncement);
		panel.setBroadcastScopePublisher(this::publishScopedEmpireNotice);
		panel.setEmergencyActions(this::manageEmpireEmergency);
		panel.setAttendanceActions(this::startAttendance, this::stopAttendance,
								   this::saveAttendance, this::pauseAttendance);
		panel.setChapterConfigHandlers(this::loadChapterConfig, this::saveChapterPointsConfig,
			this::saveChapterRecruitmentConfig, this::saveChapterAttendanceConfig);
		panel.setPointsHandlers(this::loadPointsOverview, this::adjustMemberPoints, this::awardAttendancePoints);
		panel.setAttendanceMinimumAction(minutes -> {
			HolyEmpireAttendanceTracker.Report updated = attendanceTracker.updateMinimum(minutes);
			if (updated != null) checkpointAttendanceOnWorker(updated);
		});
		panel.setAttendanceHistoryAction(this::copyArchivedAttendance);
		panel.setAttendanceHistoryLoader(this::loadArchivedAttendanceNumbers);
		panel.setManualAttendanceHistoryLoader(this::loadManualAttendanceHistory);

		inGameBanSyncButton = new FederationInGameBanSyncButton(this::syncBanListFromGame);
		java.awt.image.BufferedImage sourceIcon;
		try (java.io.InputStream stream = getClass().getResourceAsStream("/holy-empire-icon.png"))
		{
			if (stream == null)
			{
				throw new IllegalStateException("Federation icon missing");
			}
			sourceIcon = javax.imageio.ImageIO.read(stream);
		}
		catch (java.io.IOException e)
		{
			throw new IllegalStateException("Failed to load Federation icon", e);
		}
		java.awt.image.BufferedImage image =
			new java.awt.image.BufferedImage(16, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D graphics = image.createGraphics();
		graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
								  java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		graphics.drawImage(sourceIcon, 0, 0, 16, 32, null);
		graphics.dispose();
		button = NavigationButton.builder()
					 .tooltip("Holy Empire")
					 .icon(image)
					 .priority(7)
					 .panel(panel)
					 .build();
		toolbar.addNavigation(button);
		scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, "holy-empire-wom-sync");
			thread.setDaemon(true);
			return thread;
		});
		// The persistent thirty-minute WOM cache ensures login events never repeat a
		// full download while a fresh snapshot exists.
		scheduler.scheduleWithFixedDelay(this::sync, 0, 15, TimeUnit.MINUTES);
		// One public WOM group request per refresh, never per visible player.
		scheduler.scheduleWithFixedDelay(this::refreshEnemyDirectory, 1, 15, TimeUnit.MINUTES);
		// Poll the authorized feeds independently of whether Events is open.
		// Local one-minute checks give precise reminders without minute-by-minute
		// network calls; polls are paced to limit backend usage.
		scheduler.scheduleWithFixedDelay(this::refreshReminderFeeds, 1, 5, TimeUnit.MINUTES);
		scheduler.scheduleWithFixedDelay(this::checkEventReminderTimes, 1, 1, TimeUnit.MINUTES);
		// One ownership heartbeat every 40 seconds, never per game tick.
		scheduler.scheduleWithFixedDelay(this::renewAttendanceLease, 40, 40, TimeUnit.SECONDS);
		scheduler.scheduleWithFixedDelay(this::pollAttendanceEventStates, 12, 45, TimeUnit.SECONDS);
		communicationsWorker = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread worker = new Thread(task, "holy-empire-communications");
			worker.setDaemon(true);
			return worker;
		});
		communicationsWorker.scheduleWithFixedDelay(
			this::pollEmpireCommunications,
			java.util.concurrent.ThreadLocalRandom.current().nextInt(2, 17), 15, TimeUnit.SECONDS);
		// Every plugin reads the same cached 24-hour achievement feed.
		// Only the server-side collector contacts WOM (at most twice hourly).
		achievementWorker = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread worker = new Thread(task, "holy-empire-achievements");
			worker.setDaemon(true);
			return worker;
		});
		// Prime the spotlight immediately, concurrently with communications.
		// The first pass also restores a recent validated local snapshot.
		achievementWorker.scheduleWithFixedDelay(this::pollWomAchievements, 0, 5, TimeUnit.MINUTES);
		// Recheck successful connections approximately every 15 minutes;
		// transient Discord outages are retried automatically within a minute.
		scheduler.scheduleWithFixedDelay(this::restoreRememberedDiscord, 1, 1, TimeUnit.MINUTES);
		lfgWorker = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, "holy-empire-lfg");
			thread.setDaemon(true);
			return thread;
		});
		partySoundWorker = Executors.newSingleThreadExecutor(task -> {
			Thread thread = new Thread(task, "holy-empire-chat-sound");
			thread.setDaemon(true);
			return thread;
		});
		// There is no maximum queue age while RuneLite stays open: the server
		// only removes entries if shutdown/Leave is sent or heartbeats stop.
		lfgWorker.scheduleWithFixedDelay(this::heartbeatLfg, 15, 15, TimeUnit.SECONDS);
		lfgWorker.scheduleWithFixedDelay(this::pollParty, 10, 10, TimeUnit.SECONDS);
		lfgWorker.scheduleWithFixedDelay(this::fastPartyPoll, 2, 2, TimeUnit.SECONDS);
	}

	private EmpireEventReminders.Slot[] configuredReminders()
	{
		return new EmpireEventReminders.Slot[] {
			new EmpireEventReminders.Slot(config.eventReminderFourHoursMinutes(),
										  config.eventReminderFourHours()),
			new EmpireEventReminders.Slot(config.eventReminderOneHourMinutes(),
										  config.eventReminderOneHour()),
			new EmpireEventReminders.Slot(config.eventReminderFifteenMinutesMinutes(),
										  config.eventReminderFifteenMinutes())};
	}

	private boolean anyEventReminderEnabled()
	{
		if (config.eventStartingNotification().isEnabled())
		{
			return true;
		}
		for (EmpireEventReminders.Slot slot : configuredReminders())
		{
			if (slot.notification != null && slot.notification.isEnabled())
			{
				return true;
			}
		}
		return false;
	}

	/** Invoked on the existing daemon worker; no polling on the game thread. */
	private void refreshReminderFeeds()
	{
		if (!session.isEligible() || !anyEventReminderEnabled())
		{
			eventReminders.clearFeeds();
			return;
		}
		String account = session.account();
		long generation = session.generation();
		try
		{
			DiscordEventsClient.Snapshot events = DiscordEventsClient.fetch(httpClient);
			if (session.eligibleFor(account, generation))
			{
				eventReminders.publish(account, true, events.events);
			}
		}
		catch (Exception unavailable)
		{
			// A failed feed must not trigger stale or canceled event reminders.
			eventReminders.clearFeed(true);
		}
		if (!session.eligibleFor(account, generation))
		{
			return;
		}
		try
		{
			List<DiscordEventsClient.Event> events =
				ChapterEventsClient.readRoster(account, httpClient);
			if (session.eligibleFor(account, generation))
			{
				eventReminders.publish(account, false, events);
			}
		}
		catch (Exception unavailable)
		{
			eventReminders.clearFeed(false);
		}
		if (session.eligibleFor(account, generation))
		{
			checkEventReminderTimes();
		}
	}

	private void checkEventReminderTimes()
	{
		checkAttendanceReminderTimes();
		if (!session.isEligible())
		{
			eventReminders.clearFeeds();
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		for (EmpireEventReminders.Alert alert : eventReminders.due(
				 account, Instant.now(), config.eventStartingNotification(), configuredReminders()))
		{
			clientThread.invoke(() -> {
				if (session.eligibleFor(account, generation) && alert.notification.isEnabled())
				{
					if (alert.notification.isOverride())
					{
						// User explicitly customized this notification; honor
						// their selected RuneLite channels and focus behavior.
						notifier.notify(alert.notification, alert.text);
					}
					else
					{
						// Defaults always go into the in-game chatbox, even
						// while RuneLite is focused or desktop alerts are off.
						chatMessageManager.queue(EmpireEventChatMessages.build(alert));
					}
				}
			});
		}
	}

	private void checkAttendanceReminderTimes()
	{
		HolyEmpireAttendanceTracker.Report report = attendanceTracker.report();
		if (report == null || !report.running || !session.isEligible())
			return;
		long now = System.currentTimeMillis();
		String notice = null;
		if ("manual".equals(report.scope))
		{
			long slot = HolyEmpireAttendanceReminderPolicy.nextManualSlot(
				report.startedAt, now, attendanceManualReminderSlot);
			if (slot > 0)
			{
				attendanceManualReminderSlot = slot;
				notice = "Holy Empire attendance for " + report.title + " is still running (" +
						 (slot * 30) + " minutes). "
						 + "Stop tracking when the event is complete.";
			}
		}
		else if (HolyEmpireAttendanceReminderPolicy.eventReminderDue(attendanceEventEndMillis, now,
																	 attendanceEndReminderSent))
		{
			attendanceEndReminderSent = true;
			notice = "The scheduled event " + report.title +
					 " ended 30 minutes ago. Your Holy Empire attendance tracker "
					 + "is still running; stop it when finished.";
		}
		if (notice == null)
			return;
		final String message = notice;
		final String account = session.account();
		final long generation = session.generation();
		clientThread.invoke(() -> {
			HolyEmpireAttendanceTracker.Report current = attendanceTracker.report();
			if (!session.eligibleFor(account, generation) || current == null || !current.running ||
				!current.reportId.equals(report.reportId))
				return;
			// Default behavior is always a game-chat reminder; no popup or
			// browser OAuth is required for routine attendance tracking.
			chatMessageManager.queue(
				EmpireChatText.coloredGameMessage(message, java.awt.Color.RED));
		});
	}

	private void loadArchivedAttendanceNumbers()
	{
		if (!session.isEligible() || scheduler == null || scheduler.isShutdown())
			return;
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (member == null || !member.valid(member.chapter))
			return;
		final String account = session.account();
		final long generation = session.generation();
		scheduler.execute(() -> {
			try
			{
				java.util.Map<String, Integer> index =
					HolyEmpireAttendanceReportClient.fetchIndex(member, httpClient);
				if (session.eligibleFor(account, generation) && panel != null)
					panel.displayAttendanceHistoryNumbers(index);
			}
			catch (Exception problem)
			{
				if (session.eligibleFor(account, generation) && panel != null)
					panel.setAttendanceHistoryStatus(
						"Attendance report numbers unavailable. Use Refresh to retry.");
			}
		});
	}

	private void loadManualAttendanceHistory()
	{
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (!session.isEligible() || !attendanceAuthority() || scheduler == null ||
			scheduler.isShutdown() || member == null || !member.valid(member.chapter))
		{
			if (panel != null) panel.setManualAttendanceHistoryStatus("Verify Discord and retry.");
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		scheduler.execute(() -> {
			try
			{
				java.util.List<HolyEmpireAttendanceReportClient.ManualEntry> reports =
					HolyEmpireAttendanceReportClient.fetchManualHistory(member, httpClient, account);
				if (session.eligibleFor(account, generation) && attendanceAuthority() &&
					chapterEventMemberSession == member && panel != null)
					panel.displayManualAttendanceHistory(reports);
			}
			catch (Exception error)
			{
				if (session.eligibleFor(account, generation) && attendanceAuthority() &&
					chapterEventMemberSession == member && panel != null)
					panel.setManualAttendanceHistoryStatus("Manual attendance history unavailable. Refresh to retry.");
			}
		});
	}

	private void copyArchivedAttendance(String eventId)
	{
		if (!session.isEligible() || scheduler == null || scheduler.isShutdown())
			return;
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (member == null || !member.valid(member.chapter))
		{
			if (panel != null)
				panel.setAttendanceHistoryStatus(
					"Discord verification is refreshing. Try again shortly.");
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		if (panel != null)
			panel.setAttendanceHistoryStatus("Loading saved attendance...");
		scheduler.execute(() -> {
			try
			{
				HolyEmpireAttendanceReportClient.Saved saved =
					HolyEmpireAttendanceReportClient.fetch(eventId, member, httpClient);
				if (session.eligibleFor(account, generation) && panel != null)
					panel.copyArchivedAttendanceText(saved.text);
			}
			catch (Exception problem)
			{
				if (session.eligibleFor(account, generation) && panel != null)
					panel.setAttendanceHistoryStatus(
						"Event attendance unavailable: " +
						(problem.getMessage() == null ? "Try again later." : problem.getMessage()));
			}
		});
	}

	/** Public, account-independent events request. No Jagex/Discord identity is sent. */
	private boolean ownerPageAllowed()
	{
		if (!session.isEligible())
			return false;
		String account = WomDirectoryClient.normalize(session.account());
		if ("erhva".equals(account) || "not needed".equals(account) || "ærhva".equals(account))
		{
			// Display exception only. Server-owned Discord identities are
			// separately allowlisted before any publishing.
			return true;
		}
		net.runelite.api.clan.ClanRank rank = FederationInGameBanSyncButton.ownRank(client);
		return rank != null && rank.getRank() == net.runelite.api.clan.ClanRank.OWNER.getRank();
	}

	private boolean liveAdminCapability(String capability)
	{
		ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		return session.isEligible() && member != null && member.valid(rsvpChapter()) &&
			member.token.equals(liveAdminSessionToken) &&
			liveAdminCapabilities.contains(capability);
	}

	/** Private ban requests use the current verified Discord session only. */
	private String currentBanBearer(String account)
	{
		return verifiedBanBearer(session, account, officerAuthorized, chapterEventMemberSession,
			liveAdminSessionToken, liveAdminCapabilities);
	}

	static String verifiedBanBearer(FederationSession session, String account, boolean officer,
		ChapterEventsClient.MemberSession member, String capabilityToken, Set<String> capabilities)
	{
		String chapter = session.nativeChapter();
		return officer && session.isEligible() && account.equals(session.account()) &&
			!chapter.isEmpty() && member != null && member.valid(chapter) &&
			member.token.equals(capabilityToken) && capabilities.contains("bans.sync") &&
			capabilities.contains("bans.directory.view")
			? member.token : "";
	}

	private boolean announcementSessionReady()
	{
		return liveAdminCapability("announcements.publish");
	}

	private boolean broadcastSessionReady()
	{
		return liveAdminCapability("broadcasts.publish");
	}

	private boolean globalBanSearchSessionReady()
	{
		return liveAdminCapability("bans.search.global");
	}

	private boolean chapterConfigSessionReady()
	{
		return liveAdminCapability("bans.sync") || announcementSessionReady();
	}

	private void loadChapterConfig()
	{
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (!session.isEligible() || !chapterConfigSessionReady() || scheduler == null ||
			scheduler.isShutdown() || member == null || !member.valid(member.chapter))
		{
			if (panel != null) panel.failChapterConfig("Verify Discord as a Key Member first.");
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		scheduler.execute(() -> {
			try
			{
				HolyEmpireChapterConfigClient.Config cfg = HolyEmpireChapterConfigClient.fetch(member, httpClient);
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.displayChapterConfig(cfg, null);
				}
			}
			catch (Exception error)
			{
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.failChapterConfig(error.getMessage() == null ? "Failed to load chapter configuration." : error.getMessage());
				}
			}
		});
	}

	private void saveChapterPointsConfig(boolean optedIn, String defaultRank, String discordJoinRank,
		java.util.List<HolyEmpireChapterConfigClient.RankThreshold> progression)
	{
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (!session.isEligible() || !chapterConfigSessionReady() || scheduler == null ||
			scheduler.isShutdown() || member == null || !member.valid(member.chapter))
		{
			if (panel != null) panel.failChapterConfig("Verify Discord as a Key Member first.");
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		scheduler.execute(() -> {
			try
			{
				HolyEmpireChapterConfigClient.Config cfg = HolyEmpireChapterConfigClient.savePoints(
					member, optedIn, defaultRank, discordJoinRank, progression, httpClient);
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.displayChapterConfig(cfg, "Points System settings saved.");
				}
			}
			catch (Exception error)
			{
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.failChapterConfig(error.getMessage() == null ? "Failed to save Points System settings." : error.getMessage());
				}
			}
		});
	}

	private void saveChapterRecruitmentConfig(String channelId)
	{
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (!session.isEligible() || !chapterConfigSessionReady() || scheduler == null ||
			scheduler.isShutdown() || member == null || !member.valid(member.chapter))
		{
			if (panel != null) panel.failChapterConfig("Verify Discord as a Key Member first.");
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		scheduler.execute(() -> {
			try
			{
				HolyEmpireChapterConfigClient.Config cfg = HolyEmpireChapterConfigClient.saveRecruitment(
					member, channelId, httpClient);
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.displayChapterConfig(cfg, "Recruitment channel saved.");
				}
			}
			catch (Exception error)
			{
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.failChapterConfig(error.getMessage() == null ? "Failed to save recruitment channel." : error.getMessage());
				}
			}
		});
	}

	private void saveChapterAttendanceConfig(String channelId)
	{
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (!session.isEligible() || !chapterConfigSessionReady() || scheduler == null ||
			scheduler.isShutdown() || member == null || !member.valid(member.chapter))
		{
			if (panel != null) panel.failChapterConfig("Verify Discord as a Key Member first.");
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		scheduler.execute(() -> {
			try
			{
				HolyEmpireChapterConfigClient.Config cfg = HolyEmpireChapterConfigClient.saveAttendance(
					member, channelId, httpClient);
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.displayChapterConfig(cfg, "Attendance report channel saved.");
				}
			}
			catch (Exception error)
			{
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.failChapterConfig(error.getMessage() == null ? "Failed to save attendance channel." : error.getMessage());
				}
			}
		});
	}

	private volatile String lastPointsProbeToken = "";
	private volatile long lastPointsProbeAtMs;

	private void probePointsEligibility()
	{
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (!session.isEligible() || !attendanceAuthority())
		{
			lastPointsProbeToken = "";
			lastPointsProbeAtMs = 0L;
			if (panel != null) panel.setPointsEligible(false);
			return;
		}
		if (scheduler == null || scheduler.isShutdown() || member == null || !member.valid(member.chapter))
		{
			return;
		}
		long now = System.currentTimeMillis();
		if (member.token != null && member.token.equals(lastPointsProbeToken) && (now - lastPointsProbeAtMs) < 120_000L)
		{
			return;
		}
		lastPointsProbeToken = member.token == null ? "" : member.token;
		lastPointsProbeAtMs = now;
		final String account = session.account();
		final long generation = session.generation();
		scheduler.execute(() -> {
			try
			{
				HolyEmpirePointsClient.Overview ov = HolyEmpirePointsClient.fetchOverview(member, "", httpClient);
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.setPointsEligible(ov.enabled);
					if (ov.enabled) panel.displayPointsOverview(ov);
				}
			}
			catch (Exception ignored)
			{
				// Allow retry on next cycle without hiding an already-enabled Points tab
				lastPointsProbeAtMs = 0L;
			}
		});
	}

	private void loadPointsOverview(String query)
	{
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (!session.isEligible() || !attendanceAuthority() || scheduler == null ||
			scheduler.isShutdown() || member == null || !member.valid(member.chapter))
		{
			if (panel != null) panel.failPointsOverview("Verify Discord as a chapter admin first.");
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		scheduler.execute(() -> {
			try
			{
				HolyEmpirePointsClient.Overview ov = HolyEmpirePointsClient.fetchOverview(member, query, httpClient);
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.setPointsEligible(ov.enabled);
					panel.displayPointsOverview(ov);
				}
			}
			catch (Exception error)
			{
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.failPointsOverview(error.getMessage() == null ? "Failed to load chapter points." : error.getMessage());
				}
			}
		});
	}

	private void adjustMemberPoints(String action, String rsn, int amount, String query)
	{
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (!session.isEligible() || !attendanceAuthority() || scheduler == null ||
			scheduler.isShutdown() || member == null || !member.valid(member.chapter))
		{
			if (panel != null) panel.failPointsOverview("Verify Discord as a chapter admin first.");
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		scheduler.execute(() -> {
			try
			{
				HolyEmpirePointsClient.Overview ov = HolyEmpirePointsClient.adjustPoints(member, action, rsn, amount, query, httpClient);
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.displayPointsOverview(ov);
				}
			}
			catch (Exception error)
			{
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.failPointsOverview(error.getMessage() == null ? "Failed to update points." : error.getMessage());
				}
			}
		});
	}

	private void awardAttendancePoints(String reportNumber, int amount, String query)
	{
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (!session.isEligible() || !attendanceAuthority() || scheduler == null ||
			scheduler.isShutdown() || member == null || !member.valid(member.chapter))
		{
			if (panel != null) panel.failPointsOverview("Verify Discord as a chapter admin first.");
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		scheduler.execute(() -> {
			try
			{
				HolyEmpirePointsClient.Overview ov = HolyEmpirePointsClient.awardAttendance(member, reportNumber, amount, query, httpClient);
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.displayPointsOverview(ov);
				}
			}
			catch (Exception error)
			{
				if (session.eligibleFor(account, generation) && panel != null)
				{
					panel.failPointsOverview(error.getMessage() == null ? "Failed to award attendance points." : error.getMessage());
				}
			}
		});
	}

	private void beginOwnerVerification()
	{
		if (!ownerPageAllowed())
			return;
		if (announcementSessionReady() && broadcastSessionReady())
		{
			if (panel != null)
				panel.showPublishStatus(
					"Discord verified. Your server-authorized publishing permissions are active.",
					this::ownerPageAllowed);
			return;
		}
		beginDiscordOAuth(message -> {
			if (panel != null)
			{
				panel.showPublishStatus(message, this::ownerPageAllowed);
			}
		});
	}

	private void publishEmpireNotice(String kind, String title, String message)
	{
		publishLinkedEmpireNotice(kind, title, message, "");
	}

	private void publishLinkedEmpireNotice(String kind, String title, String message,
										   String discordUrl)
	{
		publishScopedEmpireNotice(kind, title, message, discordUrl, "empire");
	}

	private void publishScopedEmpireNotice(String kind, String title, String message,
										   String audience)
	{
		publishScopedEmpireNotice(kind, title, message, "", audience);
	}

	private void publishScopedEmpireNotice(String kind, String title, String message,
										   String discordUrl, String audience)
	{
		final boolean announcement = "announcement".equals(kind);
		final java.util.function.BooleanSupplier permission =
			announcement ? this::announcementSessionReady : this::broadcastSessionReady;
		if (!permission.getAsBoolean() || communicationsWorker == null ||
			communicationsWorker.isShutdown())
		{
			if (panel != null)
				panel.showPublishStatus("Your verified rank cannot publish this notice.",
										session::isEligible);
			return;
		}
		final ChapterEventsClient.MemberSession owner = chapterEventMemberSession;
		final String chapter = owner.chapter;
		final String account = session.account();
		final long generation = session.generation();
		final java.util.function.BooleanSupplier stillCurrent =
			() -> session.eligibleFor(account, generation) && permission.getAsBoolean();
		communicationsWorker.execute(() -> {
			if (!stillCurrent.getAsBoolean())
				return;
			try
			{
				EmpireCommunicationsClient.Notice posted = EmpireCommunicationsClient.publish(
					httpClient, owner, chapter, kind, title, message, discordUrl, audience);
				if (stillCurrent.getAsBoolean())
				{
					if (panel != null)
					{
						panel.showPublishStatus("Published " + posted.kind + " #" + posted.id + ".",
												stillCurrent);
					}
					pollEmpireCommunications();
				}
			}
			catch (Exception error)
			{
				if (panel != null)
				{
					panel.showPublishStatus("Publishing failed: " +
												communicationsErrorDetail(error),
											() -> session.eligibleFor(account, generation));
				}
			}
		});
	}

	private void manageEmpireEmergency(String action)
	{
		if (!broadcastSessionReady() || communicationsWorker == null ||
			communicationsWorker.isShutdown())
			return;
		final ChapterEventsClient.MemberSession owner = chapterEventMemberSession;
		final String chapter = owner.chapter;
		final String account = session.account();
		final long generation = session.generation();
		communicationsWorker.execute(() -> {
			if (!session.eligibleFor(account, generation) || !broadcastSessionReady())
				return;
			try
			{
				EmpireCommunicationsClient.emergencyAction(httpClient, owner, chapter, action);
				if (session.eligibleFor(account, generation))
				{
					if (panel != null)
						panel.showPublishStatus("end".equals(action)
													? "Emergency ended; members have been notified."
													: "Emergency quietly cancelled.",
												() -> session.eligibleFor(account, generation));
					pollEmpireCommunications();
				}
			}
			catch (Exception error)
			{
				if (panel != null)
					panel.showPublishStatus("Emergency action failed: " +
												communicationsErrorDetail(error),
											() -> session.eligibleFor(account, generation));
			}
		});
	}

	private static String communicationsErrorDetail(Exception error)
	{
		String message = error.getMessage();
		if (message == null || message.isEmpty() || message.length() > 200 ||
			!message.matches("[A-Za-z0-9 ,.;:!?'()/-]+"))
			return "Network error. Please try again.";
		return message;
	}

	private void manageEmpireAnnouncement(String action, long id, String title, String message,
										  String discordUrl)
	{
		if (!announcementSessionReady() || communicationsWorker == null ||
			communicationsWorker.isShutdown())
			return;
		final ChapterEventsClient.MemberSession owner = chapterEventMemberSession;
		final String chapter = owner.chapter;
		final String account = session.account();
		final long generation = session.generation();
		communicationsWorker.execute(() -> {
			if (!session.eligibleFor(account, generation) || !announcementSessionReady())
				return;
			try
			{
				EmpireCommunicationsClient.manage(httpClient, owner, chapter, action, id, title,
												  message, discordUrl);
				if (session.eligibleFor(account, generation))
				{
					if (panel != null)
						panel.showPublishStatus("remove".equals(action) ? "Announcement removed."
																		  : "Announcement updated.",
												() -> session.eligibleFor(account, generation));
					pollEmpireCommunications();
				}
			}
			catch (Exception error)
			{
				if (panel != null)
					panel.showPublishStatus("Announcement change failed: " +
												communicationsErrorDetail(error),
											() -> session.eligibleFor(account, generation));
			}
		});
	}

	private void pollWomAchievements()
	{
		// The first load should not wait for a remote HTTP request. The
		// snapshot is public and time-validated, never used for permissions.
		if (!achievementCacheLoaded)
		{
			achievementCacheLoaded = true;
			try
			{
				WomAchievementsClient.Snapshot cached =
					WomAchievementsClient.readCached(achievementCachePath);
				if (cached != null && panel != null)
					panel.displayWomAchievements(cached, () -> true);
			}
			catch (Exception ignored)
			{
				// Corrupt or stale cached news is simply ignored.
			}
		}
		try
		{
			WomAchievementsClient.Snapshot feed =
				WomAchievementsClient.fetch(httpClient, achievementCachePath);
			if (panel != null)
				panel.displayWomAchievements(feed, () -> true);
		}
		catch (Exception error)
		{
			if (panel != null)
				panel.failWomAchievements(() -> true);
		}
	}

	/**
	 * A temporary Empire feed outage does not revoke permissions previously
	 * granted for the same still-live Discord bearer. The server rechecks
	 * every write. Explicit authorization denial, expired sessions and
	 * identity changes still fail closed.
	 */
	static boolean revokeCapabilitiesAfterCommunicationsFailure(String message,
																boolean sameVerifiedSession)
	{
		return !sameVerifiedSession || (message != null && (message.startsWith("HTTP 401:") ||
															message.startsWith("HTTP 403:") ||
															message.startsWith("HTTP 410:")));
	}

	/**
	 * Carry server-issued capabilities only across a successful silent
	 * renewal of the same remembered Discord identity and role. The
	 * backend still verifies the new bearer on every privileged write.
	 */
	static boolean sameRenewedDiscordAuthority(ChapterEventsClient.MemberSession oldMember,
											   ChapterEventsClient.MemberSession renewed)
	{
		return oldMember != null && renewed != null && oldMember.valid(oldMember.chapter) &&
			renewed.valid(renewed.chapter) && oldMember.chapter.equals(renewed.chapter) &&
			oldMember.discordAdmin == renewed.discordAdmin &&
			oldMember.empireOwner == renewed.empireOwner &&
			java.util.Objects.equals(oldMember.discordRole, renewed.discordRole);
	}

	static boolean currentCommunicationsRequest(ChapterEventsClient.MemberSession requested,
												String requestedChapter,
												ChapterEventsClient.MemberSession current,
												String currentChapter)
	{
		return requested == current && java.util.Objects.equals(requestedChapter, currentChapter);
	}

	private void pollEmpireCommunications()
	{
		if (System.currentTimeMillis() < communicationsRetryAfter)
		{
			return;
		}
		// The emergency notice is only fetched for a currently logged-in,
		// roster-confirmed Holy Empire member. Rank previews cannot bypass it.
		// The game thread updates FederationSession on logout, login and
		// account switch. Never read Client game state from this HTTP worker.
		if (!session.isEligible())
		{
			if (panel != null)
				panel.setMembershipConfirmed(false);
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		final java.util.function.BooleanSupplier stillConfirmed =
			() -> session.eligibleFor(account, generation);
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		final String chapter = rsvpChapter();
		try
		{
			String token = (member != null && member.valid(chapter)) ? member.token : "";
			EmpireCommunicationsClient.Snapshot previous =
				previousCommsToken.equals(token) ? previousCommsSnapshot : null;
			EmpireCommunicationsClient.Snapshot snapshot =
				EmpireCommunicationsClient.fetch(httpClient, member, chapter, previous);
			// A silent Discord renewal may finish while this HTTP request
			// is in flight. A response for the OLD bearer must never clear
			// or overwrite the NEW bearer's verified capabilities.
			if (!stillConfirmed.getAsBoolean() ||
				!currentCommunicationsRequest(member, chapter, chapterEventMemberSession,
											  rsvpChapter()))
				return;
			previousCommsSnapshot = snapshot;
			previousCommsToken = token;
			communicationsFailures = 0;
			communicationsRetryAfter = 0;
			if (member != null && member == chapterEventMemberSession && member.valid(chapter))
			{
				liveAdminCapabilities = snapshot.capabilities;
				liveAdminSessionToken = member.token;
			}
			else
			{
				liveAdminCapabilities = java.util.Collections.emptySet();
				liveAdminSessionToken = "";
			}
			if (panel != null)
			{
				panel.displayCommunications(snapshot, stillConfirmed);
				clientThread.invoke(() -> {
					if (stillConfirmed.getAsBoolean() && panel != null)
					{
						panel.setAdminEligible(announcementSessionReady());
						panel.setBroadcastEligible(broadcastSessionReady());
						panel.setAttendanceEligible(attendanceAuthority());
						panel.setGlobalBanSearchEligible(globalBanSearchSessionReady());
						panel.setChapterConfigEligible(chapterConfigSessionReady());
						probePointsEligibility();
					}
				});
			}
			List<EmpireCommunicationsClient.Notice> newMessages =
				communicationsInbox.newMessages(snapshot, Instant.now());
			for (EmpireCommunicationsClient.Notice item : newMessages)
			{
				if ("emergency".equals(item.kind) && !config.receiveEmergencyBroadcasts())
					continue;
				if ("broadcast".equals(item.kind) && !config.receiveEmpireBroadcasts())
					continue;
				clientThread.invoke(() -> {
					if (stillConfirmed.getAsBoolean())
					{
						chatMessageManager.queue(EmpireCommunicationsChatMessages.build(
							item, config.broadcastChatColor(), config.emergencyChatColor()));
					}
				});
			}
		}
		catch (Exception unavailable)
		{
			// A 403 or network exception from an old bearer must not revoke a
			// different, newly rotated bearer. Fresh requests are queued by
			// the renewal handler below.
			if (!stillConfirmed.getAsBoolean() ||
				!currentCommunicationsRequest(member, chapter, chapterEventMemberSession,
											  rsvpChapter()))
				return;
			// Retry at 30s, 60s, and then at most 120s while unreachable.
			// This is a backoff on transport failure, not admin authorization.
			communicationsFailures = Math.min(3, communicationsFailures + 1);
			long backoff = Math.min(120_000L, 15_000L * (1L << communicationsFailures));
			communicationsRetryAfter =
				System.currentTimeMillis() + backoff +
				java.util.concurrent.ThreadLocalRandom.current().nextLong(0, 5001);
			ChapterEventsClient.MemberSession authenticated = chapterEventMemberSession;
			boolean sameVerifiedSession = authenticated != null &&
										  authenticated.valid(rsvpChapter()) &&
										  authenticated.token.equals(liveAdminSessionToken);
			boolean revoke = revokeCapabilitiesAfterCommunicationsFailure(unavailable.getMessage(),
																		  sameVerifiedSession);
			if (revoke)
			{
				liveAdminCapabilities = java.util.Collections.emptySet();
				liveAdminSessionToken = "";
				previousCommsSnapshot = null;
				previousCommsToken = "";
			}
			if (panel != null)
			{
				panel.failCommunications("Empire communications unavailable", stillConfirmed);
				if (revoke)
				{
					clientThread.invoke(() -> {
						if (stillConfirmed.getAsBoolean() && panel != null)
						{
							panel.setAdminEligible(false);
							panel.setBroadcastEligible(false);
							panel.setAttendanceEligible(false);
							panel.setGlobalBanSearchEligible(false);
							panel.setChapterConfigEligible(false);
							lastPointsProbeToken = ""; lastPointsProbeAtMs = 0L; panel.setPointsEligible(false);
						}
					});
				}
			}
		}
	}

	/**
	 * Event cards are populated on the Swing thread. Schedule the initial
	 * attendance-state read only after that update, so the backend sees the
	 * current event IDs rather than an empty list from the prior session.
	 */
	private void refreshAttendanceAfterEventLoad(
		java.util.function.BooleanSupplier stillCurrent,
		ChapterEventsClient.MemberSession verified)
	{
		if (verified == null || !verified.valid(verified.chapter))
			return;
		javax.swing.SwingUtilities.invokeLater(() -> {
			if (!stillCurrent.getAsBoolean() || verified != chapterEventMemberSession ||
				scheduler == null || scheduler.isShutdown())
				return;
			// Empire and chapter feeds can finish together on login. A brief
			// debounce polls both sets of event IDs once instead of producing
			// multiple network reads and repeated UI redraws.
			if (attendanceRefreshAfterEvents != null &&
				!attendanceRefreshAfterEvents.isDone())
				attendanceRefreshAfterEvents.cancel(false);
			attendanceRefreshAfterEvents = scheduler.schedule(
				this::pollAttendanceEventStates, 750, TimeUnit.MILLISECONDS);
		});
	}

	/** Member-only provisional access requires a live server-issued Discord bearer. */
	private boolean provisionalDiscordMember()
	{
		ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		return !session.isEligible() && !session.account().isEmpty() &&
			member != null && member.valid(member.chapter);
	}

	private boolean memberViewingFor(String account, long generation)
	{
		return account.equals(session.account()) && session.generation() == generation &&
			(session.isEligible() || provisionalDiscordMember());
	}

	private void loadDiscordEvents()
	{
		if (scheduler == null || scheduler.isShutdown() || (!session.isEligible() && !provisionalDiscordMember()))
		{
			if (panel != null)
			{
				panel.failEvents(
					"Events unavailable until your Holy Empire roster session is ready.",
					() -> true);
			}
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		scheduler.execute(() -> {
			java.util.function.BooleanSupplier stillMember =
				() -> memberViewingFor(account, generation);
			try
			{
				DiscordEventsClient.Snapshot feed = DiscordEventsClient.fetch(httpClient);
				if (stillMember.getAsBoolean())
				{
					eventReminders.publish(account, true, feed.events);
					checkEventReminderTimes();
				}
				// Personal RSVPs are requested only with a verified Discord bearer;
				// never include them in the public feed or reminder cache.
				DiscordEventsClient.Snapshot personal = feed;
				ChapterEventsClient.MemberSession connected = chapterEventMemberSession;
				boolean lookupTemporarilyUnavailable = false;
				if (connected != null && connected.valid(connected.chapter))
				{
					try
					{
						java.util.Set<String> interested =
							ChapterEventsClient.empireInterest(feed.events, connected, httpClient);
						if (stillMember.getAsBoolean() && connected == chapterEventMemberSession)
						{
							personal = DiscordEventsClient.withPersonalEmpireInterest(feed, interested);
							eventLoginRefresh.interestSucceeded(account, generation);
						}
					}
					catch (java.io.IOException problem)
					{
						// A temporary HTTP error must not erase a last-confirmed
						// Interest result for this still-authorized Discord session.
						lookupTemporarilyUnavailable = true;
						// This used to silently leave every personal checkmark blank
						// after the cold-cache request timed out at login. Retry
						// automatically, but never treat failure as "Interested".
						if (stillMember.getAsBoolean() && connected == chapterEventMemberSession)
						{
							int delay = eventLoginRefresh.interestFailed(account, generation);
							if (delay > 0 && scheduler != null && !scheduler.isShutdown())
							{
								int attempt = eventLoginRefresh.failureCount(account, generation);
								org.slf4j.LoggerFactory.getLogger(FederationPlugin.class)
									.warn("Discord event interest unavailable ({}); retry in {}s",
										problem.getClass().getSimpleName(), delay);
								scheduler.schedule(() -> {
									if (stillMember.getAsBoolean() &&
										connected == chapterEventMemberSession &&
										eventLoginRefresh.retryPending(account, generation, attempt))
										loadDiscordEvents();
								}, delay, TimeUnit.SECONDS);
							}
							else
							{
								org.slf4j.LoggerFactory.getLogger(FederationPlugin.class)
									.warn("Discord event interest unavailable after retries ({})",
										problem.getClass().getSimpleName());
							}
						}
					}
				}
				// A response started for a previous Discord bearer must not
				// replace the new session's event indicators.
				if (connected != chapterEventMemberSession)
					return;
				if (panel != null)
				{
					panel.displayEvents(personal, stillMember,
						lookupTemporarilyUnavailable && connected != null &&
						connected.valid(connected.chapter));
					refreshAttendanceAfterEventLoad(stillMember, connected);
				}
			}
			catch (Exception error)
			{
				if (panel != null)
				{
					panel.failEvents("Events feed unavailable (" +
										 error.getClass().getSimpleName() + ")",
									 stillMember);
				}
			}
		});
	}

	private String eventViewerChapter()
	{
		// An eligible account sees the chapters returned by the roster-scoped
		// backend; the isolated Test backend only returns its sandbox chapter.
		ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		return session.isEligible() ? "*" :
			member != null && member.valid(member.chapter) ? member.chapter : "";
	}

	private void stopDiscordVerification()
	{
		java.util.concurrent.ScheduledFuture<?> pending = discordPollFuture;
		discordPollFuture = null;
		if (pending != null)
		{
			pending.cancel(false);
		}
		discordOAuthWindow = null;
		discordVerificationInProgress.set(false);
	}

	private void discordVerificationMessage(String message,
											java.util.function.BooleanSupplier current,
											java.util.function.Consumer<String> feedback)
	{
		if (panel != null)
		{
			panel.rsvpResult(message, current);
		}
		if (feedback != null)
		{
			feedback.accept(message);
		}
	}

	static long discordRenewalDelay(ChapterEventsClient.MemberSession member)
	{
		// A verified elevated Discord session lasts only ten minutes on the
		// server. Schedule the silent rotate with ample margin, not at 14m.
		if (member == null)
			return 60_000L;
		boolean elevated =
			member.discordAdmin || member.empireOwner || !member.discordRole.isEmpty();
		long remaining = member.expiresAt * 1000L - System.currentTimeMillis();
		long desired = elevated ? 4 * 60_000L : 14 * 60_000L;
		return Math.max(15_000L, Math.min(desired, Math.max(15_000L, remaining / 2)));
	}

	private void restoreRememberedDiscord()
	{
		if (rememberedDiscord == null || session.account().isEmpty() ||
			discordVerificationInProgress.get() ||
			System.currentTimeMillis() < discordRestoreRetryAt ||
			!discordRestoreInProgress.compareAndSet(false, true))
			return;
		String account = session.account();
		long generation = session.generation();
		String chapter = rsvpChapter();
		boolean restored = false;
		try
		{
			if (chapter == null)
				return;
			String saved = rememberedDiscord.read(account);
			if (saved.isEmpty())
				return;
			ChapterEventsClient.OAuthResult connected =
				ChapterEventsClient.resume(saved, chapter, httpClient);
			if (connected.member == null || connected.remembered.isEmpty())
				throw new java.io.IOException("Missing rotated Discord credential");
			// The server rotates the remembered token BEFORE sending this result.
			// Persist it before checking the current RuneScape generation: a
			// world hop, login transition or account switch must not discard the
			// only usable token. Do not overwrite a newer manual OAuth login.
			if (!rememberedDiscord.replaceIfUnchanged(account, saved,
				connected.remembered.toCharArray()))
				return;
			if (!account.equals(session.account()) || session.generation() != generation ||
				(!chapter.isEmpty() && !chapter.equals(rsvpChapter())) ||
				discordVerificationInProgress.get())
				return;
			restored = true;
			ChapterEventsClient.MemberSession priorMember = chapterEventMemberSession;
			boolean sameAuthority = sameRenewedDiscordAuthority(priorMember, connected.member);
			boolean keepCapabilities = sameAuthority &&
									   priorMember.token.equals(liveAdminSessionToken);
			if (keepCapabilities)
			{
				// Same account, same chapter and same Discord role:
				// avoid a menu flicker until the fresh feed is received.
				liveAdminSessionToken = connected.member.token;
			}
			else
			{
				// Role / chapter change, expiration or unknown prior bearer.
				// Discard the old authority immediately.
				liveAdminCapabilities = java.util.Collections.emptySet();
				liveAdminSessionToken = "";
			}
			chapterEventMemberSession = connected.member;
			if (!session.isEligible() && panel != null)
				panel.showProvisionalMember(() -> memberViewingFor(account, generation));
			if (panel != null)
				panel.setChapterEventsScope(eventViewerChapter());
			previousCommsSnapshot = null;
			previousCommsToken = "";
			communicationsRetryAfter = 0;
			// Refresh capabilities immediately instead of waiting up to
			// fifteen seconds for the next scheduled communications poll.
			if (communicationsWorker != null && !communicationsWorker.isShutdown())
				communicationsWorker.execute(this::pollEmpireCommunications);
			if (panel != null)
				panel.chapterEventsConnected(
					() -> memberViewingFor(account, generation), sameAuthority);
			// Populate both feeds immediately after silent Discord restoration,
			// even when Announcements is the current landing tab.
			loadDiscordEvents();
			loadPrivateChapterEvents();
		}
		catch (java.io.IOException problem)
		{
			if (account.equals(session.account()) && session.generation() == generation)
			{
				// A definitive Discord role revocation requires a fresh OAuth.
				// Timeouts/5xx must not deauthorize a still-valid in-memory
				// bearer or discard the securely remembered credential.
				boolean revoked =
					problem.getMessage() != null && problem.getMessage().contains("(HTTP 403)");
				if (revoked)
				{
					chapterEventMemberSession = null;
					try
					{
						rememberedDiscord.clear(account);
					}
					catch (java.io.IOException ignored)
					{
					}
					if (panel != null)
						panel.chapterEventsExpired(() -> session.generation() == generation);
					if (!session.isEligible() && panel != null)
						panel.showNotVerified(() -> session.generation() == generation);
				}
			}
		}
		finally
		{
			ChapterEventsClient.MemberSession role = chapterEventMemberSession;
			boolean elevated = role != null && (role.discordAdmin || role.empireOwner ||
												!role.discordRole.isEmpty());
			// Even after intermittent connectivity loss, keep the current
			// bearer until it actually expires; a background retry restores
			// the verified role without requiring another OAuth browser popup.
			discordRestoreRetryAt =
				System.currentTimeMillis() + (restored ? discordRenewalDelay(role) : 45_000L);
			discordRestoreInProgress.set(false);
		}
	}

	private void scheduleDiscordOnboardingPoll(
		ChapterEventsClient.OAuthAttempt request, String chapter, String account,
		java.util.function.BooleanSupplier current, boolean requireAdminRole,
		java.util.function.Consumer<String> resultSink)
	{
		java.util.concurrent.atomic.AtomicInteger failures =
			new java.util.concurrent.atomic.AtomicInteger();
		java.util.concurrent.atomic.AtomicLong nextPollAt =
			new java.util.concurrent.atomic.AtomicLong();
		java.util.concurrent.atomic.AtomicReference<String> lastStatus =
			new java.util.concurrent.atomic.AtomicReference<>();
		discordPollFuture = scheduler.scheduleWithFixedDelay(() -> {
			// Stale polls must not complete or expire a subsequent attempt.
			if (discordOAuthWindow == null ||
				discordOAuthWindow.request != request)
				return;
			if (!current.getAsBoolean() ||
				java.time.Instant.now().getEpochSecond() >= request.expiresAt)
			{
				stopDiscordVerification();
				if (pendingDiscord != null && current.getAsBoolean())
					pendingDiscord.clear(account);
				if (current.getAsBoolean())
				{
					discordVerificationMessage(
						"Discord authorization expired. Click Join The Empire to try again.",
						current, resultSink);
				}
				return;
			}
			try
			{
				if (System.currentTimeMillis() < nextPollAt.get())
					return;
				ChapterEventsClient.OAuthResult status =
					ChapterEventsClient.pollOAuth(request, chapter, httpClient);
				if (discordOAuthWindow == null ||
					discordOAuthWindow.request != request)
					return;
				if ("pending".equals(status.status))
				{
					failures.set(0);
					return;
				}
				if ("onboarding".equals(status.status) ||
					"screening".equals(status.status) ||
					"join-instructions".equals(status.status) ||
					"awaiting-ownership".equals(status.status) ||
					"awaiting-approval".equals(status.status))
				{
					// OAuth completed; only the role/approval poll remains.
					// Do not allow the old authorization URL to be opened again.
					discordOAuthWindow.completedStatus = status.status;
					failures.set(0);
					nextPollAt.set(System.currentTimeMillis() + 15_000L);
					if (status.status.equals(lastStatus.getAndSet(status.status)))
						return;
					String note = ("onboarding".equals(status.status) ||
						"screening".equals(status.status) ||
						"join-instructions".equals(status.status))
						? "Complete Discord server onboarding and choose your chapter."
						: "awaiting-ownership".equals(status.status)
						? "Discord connected. Character ownership awaits verification."
						: "Discord connected. Your chapter approval is pending.";
					discordVerificationMessage(note, current, resultSink);
					return;
				}
				stopDiscordVerification();
				if (pendingDiscord != null)
					pendingDiscord.clear(account);
				if ("cancelled".equals(status.status))
				{
					discordVerificationMessage(
						"Discord authorization canceled. Click Join The Empire to try again.",
						current,resultSink);
					return;
				}
				if ("verified".equals(status.status) && status.member != null &&
					current.getAsBoolean())
				{
					if (rememberedDiscord != null && !status.remembered.isEmpty())
					{
						try
						{
							rememberedDiscord.save(account,
												   status.remembered.toCharArray());
						}
						catch (java.io.IOException ignored)
						{
							discordVerificationMessage(
								"Discord connected; this device could not save the "
									+ "remembered login.",
								current, resultSink);
						}
					}
					chapterEventMemberSession = status.member;
					if (!session.isEligible() && panel != null)
						panel.showProvisionalMember(current);
					if (panel != null)
						panel.setChapterEventsScope(eventViewerChapter());
					discordRestoreRetryAt =
						System.currentTimeMillis() + discordRenewalDelay(status.member);
					if (panel != null)
						panel.chapterEventsConnected(current);
					loadDiscordEvents();
					String role = !status.member.discordRole.isEmpty()
									  ? status.member.discordRole
								  : status.member.discordAdmin ? "chapter administrator"
															   : "chapter member";
					String message =
						requireAdminRole
							? status.member.discordAdmin
								  ? "Discord role " + role + " verified for " + chapter +
										". Sensitive officer permissions still require "
										+ "an approved RuneScape-bound credential."
								  : "Your Discord account is a chapter member, but it "
										+ "does not have the administrator role."
						: resultSink != null
							? "Discord verified as " + role +
								  ". Publishing permissions follow your server-approved "
								  + "capabilities and are checked independently."
							: null;
					// Membership/RSVP authorization is represented by
					// the removed Verify button, not a persistent
					// confirmation banner in the Events list.
					if (message != null)
						discordVerificationMessage(message, current, resultSink);
					loadPrivateChapterEvents();
					return;
				}
				discordVerificationMessage(
					"Discord role verification was denied or expired.", current,
					resultSink);
			}
			catch (Exception error)
			{
				if (discordOAuthWindow == null ||
					discordOAuthWindow.request != request)
					return;
				if (failures.incrementAndGet() == 3)
					discordVerificationMessage(
						"Discord temporarily unavailable. Your pending request is saved.",
						current, resultSink);
				nextPollAt.set(System.currentTimeMillis() + 30_000L);
			}
		}, 1, 2, TimeUnit.SECONDS);
	}

	private void restorePendingDiscord(String account, String chapter, long generation)
	{
		if (pendingDiscord == null || scheduler == null || scheduler.isShutdown() ||
			chapter == null ||
			!discordVerificationInProgress.compareAndSet(false, true))
			return;
		ChapterEventsClient.OAuthAttempt pending = pendingDiscord.read(account, chapter);
		if (pending == null)
		{
			stopDiscordVerification();
			return;
		}
		java.util.function.BooleanSupplier current =
			() -> account.equals(session.account()) &&
				(chapter.isEmpty() || chapter.equals(rsvpChapter())) &&
				session.generation() == generation &&
				!session.account().isEmpty();
		if (!current.getAsBoolean())
		{
			stopDiscordVerification();
			return;
		}
		// A restored ticket has only its poll claim, not the browser URL.
		// The user's next click starts a replacement authorization.
		discordOAuthWindow = new DiscordOAuthWindow(
			account, chapter, generation, false, pending);
		scheduleDiscordOnboardingPoll(pending, chapter, account, current, false, null);
	}

	private void beginDiscordOAuth(java.util.function.Consumer<String> feedback)
	{
		beginDiscordOAuth(feedback, false);
	}

	private void beginDiscordOAuth(java.util.function.Consumer<String> feedback,
								   boolean requireAdminRole)
	{
		if (scheduler == null || scheduler.isShutdown() ||
			(!session.isEligible() &&
			 (requireAdminRole || session.account().isEmpty())))
		{
			if (feedback != null)
				feedback.accept("Log in with a recognized Holy Empire clan character.");
			return;
		}
		// On a multi-chapter Discord account the connected event scope may
		// be an older clan. Verification must use the *current* native CC.
		final String chapter = !session.nativeChapter().isEmpty()
			? session.nativeChapter() : rsvpChapter();
		final String account = session.account();
		final long generation = session.generation();
		if (chapter == null)
		{
			if (feedback != null)
				feedback.accept("A recognized in-game chapter is required.");
			return;
		}
		java.util.function.BooleanSupplier current =
			() -> session.generation() == generation &&
				account.equals(session.account()) &&
				(chapter.isEmpty() || chapter.equals(session.nativeChapter()) ||
				 chapter.equals(rsvpChapter())) &&
				!session.account().isEmpty();
		if (requireAdminRole && !officerAuthorized)
		{
			return;
		}
		java.util.function.Consumer<String> resultSink = requireAdminRole ? msg ->
		{
			if (panel != null)
			{
				panel.showAdminVerificationStatus(
					msg, () -> current.getAsBoolean() && officerAuthorized);
			}
		} : feedback;
		if (discordVerificationInProgress.get())
		{
			DiscordOAuthWindow existing = discordOAuthWindow;
			if (existing != null && !existing.completedStatus.isEmpty())
			{
				String note = "awaiting-approval".equals(existing.completedStatus)
					? "Your chapter selection is awaiting officer approval. No new Discord authorization is needed."
					: "Discord is connected. Finish server onboarding and select your chapter. No new authorization is needed.";
				discordVerificationMessage(note,current,resultSink);
				return;
			}
			if (existing != null &&
				existing.mayReopen(account, chapter, generation, requireAdminRole,
					java.time.Instant.now().getEpochSecond()))
			{
				// The callback may have already consumed the one-time state
				// between two clicks. Check the server before reopening its URL.
				if (!existing.retryCheckInProgress.compareAndSet(false,true))
					return;
				scheduler.execute(() -> {
					try
					{
						ChapterEventsClient.OAuthResult status =
							ChapterEventsClient.pollOAuth(existing.request,chapter,httpClient);
						if (discordOAuthWindow != existing || !current.getAsBoolean())
							return;
						if ("pending".equals(status.status) &&
							existing.mayReopen(account,chapter,generation,requireAdminRole,
								java.time.Instant.now().getEpochSecond()))
						{
							javax.swing.SwingUtilities.invokeLater(() -> {
								if (current.getAsBoolean() && discordOAuthWindow == existing)
									net.runelite.client.util.LinkBrowser.browse(
										existing.request.browserUrl);
							});
						}
						else if ("onboarding".equals(status.status) ||
								"awaiting-approval".equals(status.status))
						{
							existing.completedStatus = status.status;
							discordVerificationMessage(
								"Discord already connected. Finish Discord chapter selection or await officer approval.",
								current,resultSink);
						}
						else if ("cancelled".equals(status.status) ||
								"denied".equals(status.status) ||
								"expired".equals(status.status))
						{
							stopDiscordVerification();
							if (pendingDiscord != null)
								pendingDiscord.clear(account);
							beginDiscordOAuth(feedback);
						}
					}
					catch (Exception error)
					{
						discordVerificationMessage(
							"Discord verification status is temporarily unavailable; retry shortly.",
							current,resultSink);
					}
					finally
					{
						existing.retryCheckInProgress.set(false);
					}
				});
				return;
			}
			if (existing == null)
			{
				// A start request is in flight; its first response will open
				// the browser. Avoid creating duplicate pending tickets.
				discordVerificationMessage(
					"Opening Discord authorization; retry shortly.",
					current, resultSink);
				return;
			}
			if (existing.request.browserUrl.isEmpty() &&
				existing.request.expiresAt > java.time.Instant.now().getEpochSecond())
			{
				// A restored ticket may already have completed OAuth before the
				// RuneLite process was restarted. Check server status before retry.
				scheduler.execute(() -> {
					try
					{
						ChapterEventsClient.OAuthResult result =
							ChapterEventsClient.pollOAuth(existing.request,chapter,httpClient);
						if (discordOAuthWindow != existing || !current.getAsBoolean())
							return;
						if ("onboarding".equals(result.status) ||
							"awaiting-approval".equals(result.status) ||
							"screening".equals(result.status))
						{
							existing.completedStatus = result.status;
							discordVerificationMessage(
								"Discord is already connected. Complete server chapter selection or await officer approval.",
								current,resultSink);
							return;
						}
						if ("pending".equals(result.status) ||
							"denied".equals(result.status) ||
							"cancelled".equals(result.status) ||
							"expired".equals(result.status))
						{
							stopDiscordVerification();
							if (pendingDiscord != null)
								pendingDiscord.clear(account);
							beginDiscordOAuth(feedback);
						}
					}
					catch (Exception ignored)
					{
						discordVerificationMessage(
							"Discord verification status unavailable; try again shortly.",
							current,resultSink);
					}
				});
				return;
			}
			// Expired tickets may be safely replaced by a fresh authorization.
			stopDiscordVerification();
			if (!requireAdminRole && pendingDiscord != null)
				pendingDiscord.clear(account);
		}
		if (!discordVerificationInProgress.compareAndSet(false, true))
		{
			discordVerificationMessage("Opening Discord authorization; retry shortly.",
				current, resultSink);
			return;
		}
		scheduler.execute(() -> {
			try
			{
				ChapterEventsClient.OAuthAttempt request =
					ChapterEventsClient.beginOAuth(chapter, account,
						!session.nativeChapter().isEmpty(), httpClient);
				if (!requireAdminRole && pendingDiscord != null)
					pendingDiscord.save(account, chapter, request);
				if (!current.getAsBoolean())
				{
					stopDiscordVerification();
					return;
				}
				discordOAuthWindow = new DiscordOAuthWindow(
					account, chapter, generation, requireAdminRole, request);
				javax.swing.SwingUtilities.invokeLater(() -> {
					if (current.getAsBoolean())
					{
						net.runelite.client.util.LinkBrowser.browse(request.browserUrl);
					}
				});
				discordVerificationMessage(
					"Authorize Holy Empire in Discord; RuneLite will connect automatically.",
					current, resultSink);
				scheduleDiscordOnboardingPoll(request, chapter, account, current,
					requireAdminRole, resultSink);
			}
			catch (Exception error)
			{
				stopDiscordVerification();
				discordVerificationMessage(
					error.getMessage() != null && error.getMessage().contains("HTTP 404")
						? "Discord verification unavailable (HTTP 404): production verification "
							  + "endpoint is not enabled."
						: "Discord authorization unavailable. Click Join The Empire to retry.",
					current, resultSink);
			}
		});
	}

	private boolean attendanceAuthority()
	{
		// The live server grants or revokes attendance.manage. Do not
		// duplicate its role matrix in client code: roles can change without
		// changing the Plugin Hub commit.
		return liveAdminCapability("attendance.manage");
	}

	private void showAttendanceStatus(String message)
	{
		attendanceFeedback = message;
		if (panel != null)
		{
			panel.displayAttendance(attendanceTracker.report(), message, attendanceSaved);
		}
	}

	private boolean attendanceMayOperate(String scope)
	{
		// The same server-issued capability is mandatory for manual and
		// event-scoped attendance. A verified ordinary member cannot start
		// tracking by invoking a hidden UI callback.
		if (!attendanceAuthority())
			return false;
		if ("manual".equals(scope))
			return true;
		ChapterEventsClient.MemberSession verified = chapterEventMemberSession;
		return verified != null && verified.valid(verified.chapter) &&
			("chapter".equals(scope) || "empire".equals(scope));
	}

	private void startAttendance(String eventId, String scope, String chapter, String title)
	{
		if (!attendanceMayOperate(scope))
		{
			showAttendanceStatus("Discord is verified only for recognized members. "
								 + "Connect a verified Discord session to take event attendance.");
			return;
		}
		HolyEmpireAttendanceTracker.Report previous = attendanceTracker.report();
		if (previous != null && previous.running)
		{
			showAttendanceStatus("Attendance is already running for " + previous.title +
								 ". Stop it first.");
			return;
		}
		final int minimum = panel == null ? 10 : panel.attendanceMinimum();
		if ("manual".equals(scope))
		{
			clientThread.invoke(() -> beginLocalAttendance(eventId, scope, chapter, title, false, minimum));
			return;
		}
		if (scheduler == null || scheduler.isShutdown() ||
			!attendanceStartPending.compareAndSet(false, true))
		{
			showAttendanceStatus("An attendance request is already in progress.");
			return;
		}
		final ChapterEventsClient.MemberSession verified = chapterEventMemberSession;
		final long generation = session.generation();
		final String account = session.account();
		showAttendanceStatus("Checking event attendance permissions...");
		scheduler.execute(() -> {
			boolean accepted = false;
			try
			{
				HolyEmpireAttendanceSessionClient.Result started =
					HolyEmpireAttendanceSessionClient.send("start", eventId, scope, chapter,
														   verified, httpClient);
				if (!started.ownSession ||
					!("started".equals(started.status) || "active".equals(started.status)))
					throw new java.io.IOException("Attendance session could not be claimed");
				accepted = true;
				if (!session.eligibleFor(account, generation))
					throw new java.io.IOException(
						"RuneScape session changed during attendance authorization");
				clientThread.invoke(
					() -> beginLocalAttendance(eventId, scope, chapter, title, true, minimum));
				accepted = false; // Local client-thread callback now owns cleanup.
			}
			catch (Exception error)
			{
				showAttendanceStatus(error.getMessage() == null
										 ? "Attendance authorization is unavailable; try again."
										 : error.getMessage());
			}
			finally
			{
				if (accepted)
				{
					try
					{
						HolyEmpireAttendanceSessionClient.send("finish", eventId, scope, chapter,
															   verified, httpClient);
					}
					catch (Exception ignored)
					{
					}
				}
				attendanceStartPending.set(false);
			}
		});
	}

	private void beginLocalAttendance(String eventId, String scope, String chapter, String title,
									  boolean serverClaimed, int minimum)
	{
		try
		{
			String account = session.account();
			if (client.getGameState() != GameState.LOGGED_IN || !attendanceMayOperate(scope))
				throw new IllegalStateException(
					"A verified, logged-in Holy Empire member is required");
			HolyEmpireAttendanceTracker.Report previous = attendanceTracker.report();
			if (previous != null && previous.running)
				throw new IllegalStateException("Stop the previous attendance session first");
			// Finishing attendance is the completion boundary. An upload
			// outage must not prevent the next session, provided the previous
			// immutable report is durably retained in the local recovery outbox.
			if (previous != null && !attendanceSaved)
			{
				if (attendanceRecovery == null)
					throw new IllegalStateException(
						"Previous attendance has not been saved locally. "
						+ "Save it before starting a new session.");
				try
				{
					attendanceRecovery.checkpoint(previous, System.currentTimeMillis());
				}
				catch (java.io.IOException error)
				{
					throw new IllegalStateException(
						"Previous attendance could not be saved locally. "
						+ "Retry saving before starting another session.");
				}
				if (attendanceRecoveryWorker != null && !attendanceRecoveryWorker.isShutdown())
					attendanceRecoveryWorker.execute(this::retryPendingAttendance);
			}
			if (previous != null)
				attendanceTracker.clear();
			attendanceTracker.start(eventId, scope, chapter, title, account,
									session.rosterFor(account), System.currentTimeMillis(), minimum);
			attendanceSaved = false;
			try
			{
				if (attendanceRecovery != null)
					attendanceRecovery.checkpoint(attendanceTracker.report(),
												  System.currentTimeMillis());
			}
			catch (java.io.IOException error)
			{
				showAttendanceStatus(
					"Local attendance recovery unavailable; "
					+ "tracking is still active, but this report is not crash-protected.");
			}
			attendanceUiTicks = 0;
			attendanceLeaseFailures = 0;
			attendanceEventEndMillis = "manual".equals(scope) || panel == null
										   ? 0L
										   : panel.attendanceEventEndMillis(eventId);
			attendanceEndReminderSent = false;
			attendanceManualReminderSlot = 0L;
			showAttendanceStatus("Recording nearby rostered members across all chapters.");
			if (!"manual".equals(scope) && scheduler != null && !scheduler.isShutdown())
			{
				// Load existing event totals only for display. A new session
				// keeps its own UUID and uploads only newly observed ticks.
				final String newReportId = attendanceTracker.report().reportId;
				final long generation = session.generation();
				final ChapterEventsClient.MemberSession verified = chapterEventMemberSession;
				scheduler.execute(() -> {
					try
					{
						HolyEmpireAttendanceReportClient.Saved saved =
							HolyEmpireAttendanceReportClient.fetch(eventId, verified, httpClient);
						if (session.eligibleFor(account, generation) && panel != null)
							panel.displayAttendancePrior(newReportId, saved.previous);
					}
					catch (Exception noEarlierAttendance)
					{
						// New events have no archived report yet. Do not
						// interrupt ongoing proximity tracking.
					}
				});
			}
		}
		catch (IllegalArgumentException | IllegalStateException error)
		{
			showAttendanceStatus(error.getMessage());
			if (serverClaimed && scheduler != null && !scheduler.isShutdown())
			{
				final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
				scheduler.execute(() -> {
					try
					{
						HolyEmpireAttendanceSessionClient.send("finish", eventId, scope, chapter,
															   member, httpClient);
					}
					catch (Exception ignored)
					{
					}
				});
			}
		}
	}

	private void pollAttendanceEventStates()
	{
		if (panel == null || !session.isEligible())
			return;
		java.util.List<String> ids = panel.attendanceVisibleEventIds();
		if (ids == null)
			return; // Also fetch active events outside the Discord feed.
		ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (member == null || !member.valid(member.chapter))
			return;
		String account = session.account();
		long generation = session.generation();
		try
		{
			java.util.Map<String, HolyEmpireAttendanceEventStatusClient.State> states =
				HolyEmpireAttendanceEventStatusClient.fetch(ids, member, httpClient);
			if (session.eligibleFor(account, generation) && panel != null)
				panel.displayAttendanceServerStates(states);
		}
		catch (Exception error)
		{
			// A failing background status read is not grounds to revoke the
			// user's otherwise valid Discord verification or stop tracking.
		}
	}

	private void renewAttendanceLease()
	{
		HolyEmpireAttendanceTracker.Report report = attendanceTracker.report();
		if (report == null || !report.running || "manual".equals(report.scope))
			return;
		try
		{
			HolyEmpireAttendanceSessionClient.Result result =
				HolyEmpireAttendanceSessionClient.send("heartbeat", report.eventId, report.scope,
													   report.chapter, chapterEventMemberSession,
													   httpClient);
			if (!"active".equals(result.status) || !result.ownSession)
				throw new HolyEmpireAttendanceSessionClient.Rejected(
					409, "Your attendance session is no longer active.");
			attendanceLeaseFailures = 0;
		}
		catch (Exception error)
		{
			boolean lost = error instanceof HolyEmpireAttendanceSessionClient.Rejected &&
						   (((HolyEmpireAttendanceSessionClient.Rejected)error).code == 409 ||
							((HolyEmpireAttendanceSessionClient.Rejected)error).code == 403);
			if (lost || ++attendanceLeaseFailures >= 3)
			{
				String message = lost ? "Attendance authorization changed. Tracking stopped; "
											+ "your recorded report is still available."
									  : "Attendance server unavailable; tracking stopped to "
											+ "protect the recorded report.";
				clientThread.invoke(() -> {
					HolyEmpireAttendanceTracker.Report current = attendanceTracker.report();
					if (current != null && current.running &&
						current.reportId.equals(report.reportId))
					{
						attendanceTracker.finish(System.currentTimeMillis());
						showAttendanceStatus(message);
					}
				});
			}
		}
	}

	private void pauseAttendance()
	{
		clientThread.invoke(() -> {
			HolyEmpireAttendanceTracker.Report current = attendanceTracker.report();
			if (current == null || !current.running)
				return;
			if (attendanceTracker.paused())
			{
				attendanceTracker.resume();
				showAttendanceStatus("Attendance resumed. Proximity tracking is active.");
			}
			else
			{
				attendanceTracker.pause();
				checkpointAttendanceOnWorker(attendanceTracker.report());
				showAttendanceStatus("Attendance paused. No observation time is "
									 + "counted until tracking resumes.");
			}
		});
	}

	private void stopAttendance()
	{
		clientThread.invoke(() -> {
			if (!attendanceTracker.active())
				return;
			HolyEmpireAttendanceTracker.Report completed =
				attendanceTracker.finish(System.currentTimeMillis());
			attendanceSaved = false;
			try
			{
				if (attendanceRecovery != null)
					attendanceRecovery.checkpoint(completed, System.currentTimeMillis());
			}
			catch (java.io.IOException error)
			{
				showAttendanceStatus("Could not persist attendance locally; "
									 + "keep RuneLite open and retry archiving.");
			}
			showAttendanceStatus("Attendance stopped. Saving to the private Discord archive...");
			if (!"manual".equals(completed.scope) && scheduler != null && !scheduler.isShutdown())
			{
				final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
				scheduler.execute(() -> {
					try
					{
						HolyEmpireAttendanceSessionClient.send("finish", completed.eventId,
															   completed.scope, completed.chapter,
															   member, httpClient);
					}
					catch (Exception ignored)
					{
					}
				});
			}
			saveAttendance();
		});
	}

	private void saveAttendance()
	{
		HolyEmpireAttendanceTracker.Report report = attendanceTracker.report();
		if (report == null || report.running || attendanceRecoveryWorker == null ||
			attendanceRecoveryWorker.isShutdown())
		{
			showAttendanceStatus("Finish attendance before saving the report.");
			return;
		}
		if (attendanceSaved)
		{
			showAttendanceStatus("Success: this attendance report is already archived" +
								 (panel != null ? " in Discord." : "."));
			return;
		}
		// Persist the immutable report before any network attempt; this
		// survives a failed upload, RuneLite restart or browser authorization.
		try
		{
			if (attendanceRecovery == null)
				throw new java.io.IOException("Attendance recovery unavailable");
			attendanceRecovery.checkpoint(report, System.currentTimeMillis());
		}
		catch (java.io.IOException error)
		{
			showAttendanceStatus("Attendance could not be saved locally. "
								 +
								 "Keep RuneLite running and retry; the report is still in memory.");
			return;
		}
		showAttendanceStatus("Attendance queued for the private Discord archive.");
		attendanceRecoveryWorker.execute(this::retryPendingAttendance);
	}

	static String attendanceArchiveInstructions(int number)
	{
		return "Attendance saved as report " + number +
			"\n\nIn Holy Empire Discord, type /attendance and select report>" + number +
			"\n\nAdditional commands:" +
			"\nevent - Searches based on event ID's" +
			"\nchapter - Select the specific chapter attendance you would like to retrieve for the event" +
			"\npost - Select whether you would like the report posted for everyone in the channel or a private message" +
			"\npage - View a single page of the attendance report";
	}

	private void showFirstAttendanceArchiveHelp(int number)
	{
		if (!config.showAttendanceArchiveHelp() ||
			Boolean.parseBoolean(configManager.getConfiguration(
				"holyEmpireFederation", "attendanceArchiveHelpShown")))
			return;
		configManager.setConfiguration("holyEmpireFederation", "attendanceArchiveHelpShown", true);
		javax.swing.SwingUtilities.invokeLater(() -> {
			if (panel == null || java.awt.GraphicsEnvironment.isHeadless()) return;
			javax.swing.JPanel instructions = new javax.swing.JPanel(new java.awt.BorderLayout(0, 12));
			javax.swing.JTextArea text = new javax.swing.JTextArea(attendanceArchiveInstructions(number));
			text.setEditable(false);
			text.setLineWrap(true);
			text.setWrapStyleWord(true);
			text.setOpaque(false);
			text.setColumns(48);
			text.setRows(12);
			javax.swing.JScrollPane instructionsScroll = new javax.swing.JScrollPane(text);
			instructionsScroll.setBorder(null);
			instructionsScroll.setPreferredSize(new java.awt.Dimension(540, 330));
			instructions.add(instructionsScroll, java.awt.BorderLayout.CENTER);
			javax.swing.JCheckBox hide = new javax.swing.JCheckBox("Don't show this again");
			instructions.add(hide, java.awt.BorderLayout.SOUTH);
			javax.swing.JOptionPane option = new javax.swing.JOptionPane(instructions,
				javax.swing.JOptionPane.INFORMATION_MESSAGE);
			javax.swing.JDialog dialog = option.createDialog(panel,
				"Retrieving Attendance from Discord");
			java.awt.Window owner = javax.swing.SwingUtilities.getWindowAncestor(panel);
			java.awt.GraphicsConfiguration screen = owner == null
				? java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
					.getDefaultScreenDevice().getDefaultConfiguration()
				: owner.getGraphicsConfiguration();
			java.awt.Rectangle bounds = screen.getBounds();
			dialog.setLocation(bounds.x + Math.max(0,(bounds.width-dialog.getWidth())/2),
				bounds.y + Math.max(0,(bounds.height-dialog.getHeight())/2));
			dialog.setVisible(true);
			dialog.dispose();
			if (hide.isSelected())
				configManager.setConfiguration("holyEmpireFederation",
					"showAttendanceArchiveHelp", false);
		});
	}

	private void checkpointAttendanceOnWorker(HolyEmpireAttendanceTracker.Report report)
	{
		if (report == null || attendanceRecovery == null || attendanceRecoveryWorker == null ||
			attendanceRecoveryWorker.isShutdown() ||
			!attendanceCheckpointPending.compareAndSet(false, true))
			return;
		attendanceRecoveryWorker.execute(() -> {
			try
			{
				attendanceRecovery.checkpoint(report, System.currentTimeMillis());
			}
			catch (java.io.IOException ignored)
			{
				// Next scheduled checkpoint/stop retries. Never write names,
				// tokens or private attendance bodies into RuneLite logs.
			}
			finally
			{
				attendanceCheckpointPending.set(false);
			}
		});
	}

	private void retryPendingAttendance()
	{
		if (attendanceRecovery == null || System.currentTimeMillis() < attendanceUploadRetryAfter)
			return;
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		if (!session.isEligible() || member == null || !member.valid(member.chapter))
			return;
		final String account = session.account();
		final long generation = session.generation();
		try
		{
			java.util.List<HolyEmpireAttendanceRecoveryStore.Pending> records =
				attendanceRecovery.pendingFor(account);
			HolyEmpireAttendanceTracker.Report current = attendanceTracker.report();
			String activeId = current != null && current.running ? current.reportId : "";
			int attempts = 0;
			for (HolyEmpireAttendanceRecoveryStore.Pending pending : records)
			{
				if (!session.eligibleFor(account, generation) || attempts >= 6)
					break;
				if (pending.reportId.equals(activeId))
					continue;
				attempts++;
				try
				{
					HolyEmpireAttendanceArchiveClient.Confirmation confirmation =
						HolyEmpireAttendanceArchiveClient.saveEncodedWithNumber(pending.payload,
																				member, httpClient);
					if (!pending.reportId.equals(confirmation.uuid))
						throw new java.io.IOException("Attendance archive ID mismatch");
					attendanceRecovery.acknowledge(pending.reportId);
					current = attendanceTracker.report();
					if (current != null && current.reportId.equals(confirmation.uuid) &&
						!current.running)
					{
						attendanceSaved = true;
						if (panel != null)
							panel.setAttendanceNumber(confirmation.uuid, confirmation.number);
						showAttendanceStatus("Attendance archived for Discord. "
											 + "Report #" + confirmation.number);

						final String savedId = confirmation.uuid;
						final boolean eventStarted = !"manual".equals(current.scope);
						clientThread.invoke(() -> {
							HolyEmpireAttendanceTracker.Report latest = attendanceTracker.report();
							if (latest != null && !latest.running && savedId.equals(latest.reportId))
							{
								attendanceTracker.clear();
								attendanceSaved = false;
								if (panel != null)
									panel.attendanceArchivedAndReset(eventStarted, confirmation.number);
							}
						});
						showFirstAttendanceArchiveHelp(confirmation.number);
					}
					else if (panel != null && (current == null || !current.running))
					{
						showAttendanceStatus("Recovered attendance uploaded: report #" +
											 confirmation.number + ".");
					}
				}
				catch (Exception upload)
				{
					attendanceUploadRetryAfter = System.currentTimeMillis() + 60_000L;
					current = attendanceTracker.report();
					if (current != null && current.reportId.equals(pending.reportId))
						showAttendanceStatus("Attendance is saved locally. "
											 + "Automatic archive retry is scheduled.");
					break; // Don't hammer the Discord backend during outages.
				}
			}
		}
		catch (java.io.IOException ignored)
		{
			attendanceUploadRetryAfter = System.currentTimeMillis() + 60_000L;
		}
	}

	private void observeAttendance(String name, Player local)
	{
		HolyEmpireAttendanceTracker.Report report = attendanceTracker.report();
		if (report == null)
			return;
		if (!name.isEmpty() && !name.equals(report.host))
		{
			if (attendanceTracker.active())
				attendanceTracker.finish(System.currentTimeMillis());
			if (attendanceRecovery != null)
			{
				try
				{
					attendanceRecovery.checkpoint(attendanceTracker.report(),
												  System.currentTimeMillis());
				}
				catch (java.io.IOException ignored)
				{
				}
			}
			attendanceTracker.clear();
			attendanceSaved = false;
			showAttendanceStatus("The previous account's attendance was kept "
								 + "in its private local outbox for later automatic upload.");
			return;
		}
		if (!attendanceTracker.active() || attendanceTracker.paused() || local == null ||
			client.getGameState() != GameState.LOGGED_IN ||
			!session.eligibleFor(report.host, session.generation()))
		{
			return;
		}
		net.runelite.api.coords.WorldPoint origin = local.getWorldLocation();
		if (origin == null)
			return;
		Set<String> nearby = new HashSet<>();
		for (Player player : client.getTopLevelWorldView().players())
		{
			if (player == null || player.getName() == null || player.getWorldLocation() == null)
				continue;
			net.runelite.api.coords.WorldPoint point = player.getWorldLocation();
			if (origin.getPlane() != point.getPlane() ||
				origin.distanceTo(point) > HolyEmpireAttendanceTracker.RADIUS_TILES)
				continue;
			nearby.add(player.getName());
		}
		nearby.add(local.getName());
		attendanceTracker.observe(nearby, System.currentTimeMillis());
		if (++attendanceUiTicks >= 15)
		{
			attendanceUiTicks = 0;
			HolyEmpireAttendanceTracker.Report checkpoint = attendanceTracker.report();
			checkpointAttendanceOnWorker(checkpoint);
			if (panel != null)
				panel.displayAttendance(checkpoint, attendanceFeedback, attendanceSaved);
		}
	}

	private String rsvpChapter()
	{
		// Discord's verified session is chapter-scoped by the server.
		// On multi-chapter accounts it need not match the active native CC.
		ChapterEventsClient.MemberSession verified = chapterEventMemberSession;
		if (verified != null && verified.valid(verified.chapter))
		{
			return verified.chapter;
		}
		return session.nativeChapter();
	}

	private boolean chapterRsvpAuthorized()
	{
		String chapter = rsvpChapter();
		ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		return (session.isEligible() || provisionalDiscordMember()) && chapter != null && !chapter.isEmpty() && member != null &&
			member.valid(chapter);
	}

	private boolean lfgConnected()
	{
		return session.isEligible();
	}

	private void submitLfg(String action, String activityId)
	{
		final HolyEmpireLfgClient.Activity activity = HolyEmpireLfgClient.activity(activityId);
		final String account = session.account();
		final long generation = session.generation();
		final String nativeChapter = session.nativeChapter();
		if ((activity == null && !"summary".equals(action)) || lfgWorker == null || lfgWorker.isShutdown() ||
			!session.eligibleFor(account, generation))
		{
			if (panel != null)
			{
				panel.failLfg("Log in with a roster-synchronized Empire account to use LFG.");
			}
			return;
		}
		partyAccount=account;
		if("summary".equals(action)){lfgWorker.execute(()->performParty("poll","","",account,generation,true));return;}
		if ("join".equals(action))
		{
			final String manualGang = panel == null ? "" : panel.selectedQuestGang();
			// RuneLite skill and local-player data must be obtained on the
			// client thread, never on the Swing or network worker thread.
			clientThread.invoke(() -> {
				Player local = client.getLocalPlayer();
				String rsn = local == null ? null : local.getName();
				if (client.getGameState() != GameState.LOGGED_IN || rsn == null ||
					!account.equals(WomDirectoryClient.normalize(rsn)) ||
					!session.eligibleFor(account, generation))
				{
					if (panel != null) panel.failLfg("Your active RuneScape account changed.");
					return;
				}
				java.util.List<String> missingReqs = HolyEmpireLfgRequirements.missingRequirements(client, activity.id);
				String reqMsg = HolyEmpireLfgRequirements.formatMissing(missingReqs);
				if (panel != null) panel.setActivityRequirementBlock(activity.id, reqMsg);
				if (!reqMsg.isEmpty())
				{
					if (panel != null) panel.failLfg(reqMsg);
					return;
				}
				String detectedGang = detectQuestGang();
				if (panel != null) panel.setDetectedQuestGang(detectedGang);
				String gangToSend = null;
				if (activity.isQuest())
				{
					gangToSend = !detectedGang.isEmpty() ? detectedGang : manualGang;
					if (gangToSend == null || gangToSend.isEmpty())
					{
						if (panel != null) panel.failLfg("Select Black Arm Gang or Phoenix Gang before listing.");
						return;
					}
				}
				Map<String, Integer> skills = HolyEmpireLfgClient.skillLevels(client, activity);
				Integer combatLevel = activity.combat ? local.getCombatLevel() : null;
				HolyEmpireLfgRaidCounts.Count count = activity.raid ?
					lfgRaidCounts.cached(account, activity.raidBase()) : null;
				final String finalGang = gangToSend;
				java.util.concurrent.ScheduledExecutorService worker = lfgWorker;
				if (worker != null && !worker.isShutdown())
				{
					worker.execute(() -> performLfg(action, activity, rsn, skills,
						nativeChapter, account, generation, combatLevel, count, finalGang));
				}
			});
		}
		else if ("list".equals(action) || "leave".equals(action))
		{
			if ("list".equals(action))
			{
				clientThread.invoke(() -> {
					if (client.getGameState() == GameState.LOGGED_IN && panel != null)
					{
						String reqMsg = HolyEmpireLfgRequirements.formatMissing(
							HolyEmpireLfgRequirements.missingRequirements(client, activity.id));
						panel.setActivityRequirementBlock(activity.id, reqMsg);
						if (activity.isQuest())
						{
							panel.setDetectedQuestGang(detectQuestGang());
						}
					}
				});
			}
			lfgWorker.execute(() -> performLfg(action, activity, displayRsn(account), null,
				nativeChapter, account, generation, null, null, null));
		}
	}

	private String detectQuestGang()
	{
		if (client == null || client.getGameState() != GameState.LOGGED_IN)
		{
			return "";
		}
		int phoenix = client.getVarpValue(net.runelite.api.gameval.VarPlayerID.PHOENIXGANG);
		int blackArm = client.getVarpValue(net.runelite.api.gameval.VarPlayerID.BLACKARMGANG);
		if (phoenix >= 4)
		{
			return "Phoenix Gang";
		}
		if (blackArm >= 1)
		{
			return "Black Arm Gang";
		}
		return "";
	}

	private void performLfg(String action, HolyEmpireLfgClient.Activity activity,
		String rsn, Map<String, Integer> skills, String nativeChapter,
		String account, long generation, Integer combatLevel, HolyEmpireLfgRaidCounts.Count count, String gang)
	{
		if (!session.eligibleFor(account, generation))
		{
			return;
		}
		try
		{
			if ("join".equals(action) && activity.raid && (count == null || count.modes.size() < activity.modes().size()))
			{
				HolyEmpireLfgRaidCounts.Count fallback=HolyEmpireLfgRaidCounts.hiscores(lfgHiscores,rsn,activity.raidBase());
				if(count==null)count=fallback;
				else if(fallback!=null)
				{
					Map<String,Integer> merged=new HashMap<>(fallback.modes);
					merged.putAll(count.modes);
					int total=merged.values().stream().mapToInt(Integer::intValue).sum();
					count=new HolyEmpireLfgRaidCounts.Count(Math.max(total,count.value),count.source,merged);
				}
			}
			if (!session.eligibleFor(account, generation)) return;
			HolyEmpireLfgClient.Snapshot listing = HolyEmpireLfgClient.request(
				activity, action, rsn, skills, nativeChapter, lfgClientKey, combatLevel,
				count == null ? null : count.value, count == null ? null : count.source,
				count == null ? null : count.modes, gang, httpClient);
			if (session.eligibleFor(account, generation))
			{
				if(listing.joinedIds!=null)
				{
					lfgJoinedActivities.clear();lfgJoinedActivities.addAll(listing.joinedIds);lfgQueuedAccount=lfgJoinedActivities.isEmpty()?"":account;
				}
				else if ("join".equals(action) || listing.joined())
				{
					lfgJoinedActivities.add(activity.id);
					lfgQueuedAccount = account;
				}
				else
				{
					lfgJoinedActivities.remove(activity.id);
					if (lfgJoinedActivities.isEmpty()) lfgQueuedAccount = "";
				}
				if (panel != null) panel.displayLfg(listing);
				performParty("poll","","",account,generation,false);
			}
			else if ("join".equals(action))
			{
				// A logout raced an in-flight request: ensure the newly
				// created entry is removed even after session generation changed.
				try
				{
					HolyEmpireLfgClient.lifecycle("leave_all", account, lfgClientKey, httpClient);
				}
				catch (java.io.IOException unavailable)
				{
					// The server's lost-heartbeat cleanup is the fallback.
				}
			}
		}
		catch (Exception error)
		{
			if (session.eligibleFor(account, generation) && panel != null)
			{
				String message = error.getMessage();
				panel.failLfg(message != null && message.length() < 140
					? message : "LFG is temporarily unavailable. Try Refresh.");
			}
		}
	}

	private boolean isGuestAllowedAction(String action)
	{
		return "join".equals(action) || "poll".equals(action) || "leave".equals(action)
			|| "disconnect".equals(action) || "party_chat".equals(action)
			|| "block".equals(action) || "message".equals(action);
	}

	private void submitParty(String action,String value,String text)
	{
		String memberAccount = session.account();
		long generation = session.generation();
		boolean isMember = session.eligibleFor(memberAccount, generation);
		String account = isMember ? memberAccount : (!currentLoggedInRsn.isEmpty() ? currentLoggedInRsn : partyAccount);
		java.util.concurrent.ScheduledExecutorService worker = lfgWorker;
		if (worker == null || worker.isShutdown() || account.isEmpty() || (!isMember && !isGuestAllowedAction(action)))
		{
			if (panel != null) panel.failParty(isMember ? "Party service unavailable." : "Log in to join a party by code.");
			return;
		}
		partyAccount = account;
		if (("invite".equals(action) || "request_join".equals(action)) && text != null && !text.isEmpty())
		{
			HolyEmpireLfgClient.Activity act = HolyEmpireLfgClient.activity(text);
			if (act != null)
			{
				clientThread.invoke(() -> {
					if ("invite".equals(action))
					{
						if (client.getGameState() != GameState.LOGGED_IN)
						{
							if (panel != null) panel.failLfg("Log in to invite players for this activity.");
							return;
						}
						String reqMsg = HolyEmpireLfgRequirements.formatMissing(
							HolyEmpireLfgRequirements.missingRequirements(client, act.id));
						if (panel != null) panel.setActivityRequirementBlock(act.id, reqMsg);
						if (!reqMsg.isEmpty())
						{
							if (panel != null) panel.failLfg(reqMsg);
							return;
						}
					}
					String reqWarning = "";
					if ("request_join".equals(action) && client.getGameState() == GameState.LOGGED_IN)
					{
						java.util.List<String> missing = HolyEmpireLfgRequirements.missingRequirements(client, act.id);
						if (!missing.isEmpty())
						{
							reqWarning = String.join(", ", missing);
							if (reqWarning.length() > 300)
							{
								reqWarning = reqWarning.substring(0, 297) + "...";
							}
						}
					}
					final String finalReqWarning = reqWarning;
					Map<String, Integer> skills = client.getGameState() == GameState.LOGGED_IN
						? HolyEmpireLfgClient.skillLevels(client, act)
						: java.util.Collections.emptyMap();
					Player lp = client.getLocalPlayer();
					int cb = (client.getGameState() == GameState.LOGGED_IN && lp != null) ? lp.getCombatLevel() : 0;
					worker.execute(() -> performParty(action, value, act.title, account, generation, true, isMember, skills, cb, finalReqWarning));
				});
				return;
			}
		}
		worker.execute(() -> performParty(action, value, text, account, generation, true, isMember, null, 0));
	}

	private void fastPartyPoll()
	{
		if (!partySharing) return;
		String account = partyAccount;
		if (account == null || account.isEmpty()) return;
		long nowMs = System.currentTimeMillis();
		if ((nowMs - lastPartyPollMs) < 1800L) return;
		lastPartyPollMs = nowMs;
		if (partyState != null) lastSentPartyStateJson = partyState.toString();
		long generation = session.generation();
		boolean isMember = session.eligibleFor(account, generation);
		performParty("poll", "", "", account, generation, false, isMember, null);
	}

	private void pollParty()
	{
		String account = partyAccount;
		if (account.isEmpty()) return;
		long generation = session.generation();
		boolean isMember = session.eligibleFor(account, generation);
		if (isMember || partySharing)
		{
			performParty("poll", "", "", account, generation, false, isMember);
			if (isMember)
			{
				String selected = panel == null ? "" : panel.visibleQueue();
				HolyEmpireLfgClient.Activity activity = HolyEmpireLfgClient.activity(selected);
				if (activity != null && session.eligibleFor(account, generation))
				{
					try
					{
						HolyEmpireLfgClient.Snapshot listing = HolyEmpireLfgClient.request(activity, "list", displayRsn(account), null, "", lfgClientKey, null, null, null, null, httpClient);
						if (panel != null && session.eligibleFor(account, generation)) panel.displayLfg(listing);
					}
					catch (java.io.IOException unavailable) {}
				}
			}
		}
	}

	private void performParty(String action,String value,String text,String account,long generation,boolean explicit)
	{
		performParty(action, value, text, account, generation, explicit, session.eligibleFor(account, generation));
	}

	private void performParty(String action,String value,String text,String account,long generation,boolean explicit,boolean isMember)
	{
		performParty(action, value, text, account, generation, explicit, isMember, null, 0);
	}

	private void performParty(String action,String value,String text,String account,long generation,boolean explicit,boolean isMember,Map<String,Integer> inviteSkills)
	{
		performParty(action, value, text, account, generation, explicit, isMember, inviteSkills, 0);
	}

	static boolean hasAccountConsent(String savedCsv, String account)
	{
		String key = WomDirectoryClient.normalize(account);
		if (key.isEmpty() || savedCsv == null || savedCsv.isEmpty())
		{
			return false;
		}
		for (String part : savedCsv.split(","))
		{
			if (key.equals(WomDirectoryClient.normalize(part)))
			{
				return true;
			}
		}
		return false;
	}

	static String addAccountConsent(String savedCsv, String account)
	{
		String key = WomDirectoryClient.normalize(account);
		if (key.isEmpty())
		{
			return savedCsv == null ? "" : savedCsv;
		}
		java.util.LinkedHashSet<String> accounts = new java.util.LinkedHashSet<>();
		if (savedCsv != null && !savedCsv.isEmpty())
		{
			for (String part : savedCsv.split(","))
			{
				String norm = WomDirectoryClient.normalize(part);
				if (!norm.isEmpty())
				{
					accounts.add(norm);
				}
			}
		}
		accounts.add(key);
		return String.join(",", accounts);
	}

	private String activeConsentAccount()
	{
		String memberAccount = session.account();
		if (memberAccount != null && !memberAccount.isEmpty())
		{
			return memberAccount;
		}
		if (currentLoggedInRsn != null && !currentLoggedInRsn.isEmpty())
		{
			return currentLoggedInRsn;
		}
		return partyAccount == null ? "" : partyAccount;
	}

	private boolean hasTelemetryConsent()
	{
		String acct = activeConsentAccount();
		if (acct.isEmpty() || configManager == null)
		{
			return false;
		}
		return hasAccountConsent(
			configManager.getConfiguration("holyEmpireFederation", "telemetryConsentAccounts"), acct);
	}

	private void recordTelemetryConsent()
	{
		String acct = activeConsentAccount();
		if (acct.isEmpty() || configManager == null)
		{
			return;
		}
		String existing = configManager.getConfiguration("holyEmpireFederation", "telemetryConsentAccounts");
		configManager.setConfiguration("holyEmpireFederation", "telemetryConsentAccounts",
			addAccountConsent(existing, acct));
	}

	boolean isEmpirePartyMember(String localName, String targetName)
	{
		return partyIndicators.contains(localName, targetName, System.currentTimeMillis());
	}

	private void performParty(String action,String value,String text,String account,long generation,boolean explicit,boolean isMember,Map<String,Integer> inviteSkills,int combatLevel)
	{
		performParty(action, value, text, account, generation, explicit, isMember, inviteSkills, combatLevel, "");
	}

	private void performParty(String action,String value,String text,String account,long generation,boolean explicit,boolean isMember,Map<String,Integer> inviteSkills,int combatLevel,String requirementWarning)
	{
		if (account.isEmpty() || (!isMember && !account.equals(partyAccount))) return;
		try
		{
			com.google.gson.JsonObject stateToSend = (partySharing && client.getGameState() == GameState.LOGGED_IN) ? partyState : null;
			HolyEmpirePartyClient.Snapshot result = HolyEmpirePartyClient.call(action, value, text, displayRsn(account), lfgClientKey, httpClient, stateToSend, inviteSkills, combatLevel, requirementWarning);
			if (account.equals(partyAccount))
			{
				partySharing = result.inParty();
				partyIndicators = HolyEmpirePartyIndicators.from(account, result, System.currentTimeMillis());
				if (!partySharing) partyState = null;
				partyChatNotice(result);
				if (isMember)
				{
					lfgJoinedActivities.clear();
					lfgJoinedActivities.addAll(result.joined);
					lfgQueuedAccount = result.joined.isEmpty() ? "" : account;
					checkWatchedActivityCounts(result.counts, result.joined);
					invitationNotice(result);
				}
			}
			if (panel != null)
			{
				panel.displayParty(result, explicit ? action : "", () -> account.equals(partyAccount) || session.eligibleFor(account, generation));
			}
		} catch (Exception error)
		{
			if (explicit && panel != null && (account.equals(partyAccount) || session.eligibleFor(account, generation)))
			{
				String msg = error.getMessage() == null ? "Party request failed." : error.getMessage();
				if ("invite".equals(action) || "request_join".equals(action))
				{
					panel.failLfg(msg);
				}
				else
				{
					panel.failParty(msg);
				}
			}
		}
	}

	private void disconnectParty(String account)
	{
		if(!account.equals(partyAccount)||account.isEmpty()) return;
		partyAccount="";partySharing=false;partyState=null;
		partyIndicators=HolyEmpirePartyIndicators.EMPTY;
		clientThread.invoke(()->{seenInvites.clear();displayedInvites=0;if(inviteBox!=null){inviteBoxes.removeInfoBox(inviteBox);inviteBox=null;}if(partyChatBox!=null){inviteBoxes.removeInfoBox(partyChatBox);partyChatBox=null;}unreadPartyChatCount=0;lastSeenPartyChatId=-1L;});
		if(panel!=null)panel.clearParty();
		if(lfgWorker!=null&&!lfgWorker.isShutdown())
			lfgWorker.execute(() -> {
				try {HolyEmpirePartyClient.call("disconnect","","",account,lfgClientKey,httpClient);}
				catch(Exception unavailable) {}
			});
	}

	private void heartbeatLfg()
	{
		String account = lfgQueuedAccount;
		if (account.isEmpty() || lfgJoinedActivities.isEmpty() ||
			!session.isEligible() || !account.equals(session.account()))
		{
			return;
		}
		try
		{
			HolyEmpireLfgClient.lifecycle("heartbeat", account, lfgClientKey, httpClient);
		}
		catch (java.io.IOException unavailable)
		{
			// Continue heartbeats without extending a disconnected queue
			// indefinitely. The server cleans up after five missed minutes.
		}
	}

	private void leaveLfgOnCharacterChange(String oldAccount, String newAccount)
	{
		if (oldAccount != null && newAccount != null && !newAccount.isEmpty() && !oldAccount.equals(newAccount))
		{
			disconnectParty(oldAccount);
		}
		if (lfgWorker == null || lfgWorker.isShutdown() ||
			oldAccount == null || oldAccount.isEmpty() ||
			!oldAccount.equals(lfgQueuedAccount))
		{
			return;
		}
		lfgJoinedActivities.clear();
		lfgQueuedAccount = "";
		lfgWorker.execute(() -> {
			try
			{
				HolyEmpireLfgClient.lifecycle("leave_all", oldAccount, lfgClientKey, httpClient);
			}
			catch (java.io.IOException unavailable)
			{
				// Eventual cleanup after missing heartbeats.
			}
		});
	}

	private void stopLfgWorker()
	{
		if (lfgWorker == null) return;
		disconnectParty(partyAccount);
		String account = lfgQueuedAccount;
		if (!account.isEmpty() && !lfgJoinedActivities.isEmpty())
		{
			lfgWorker.execute(() -> {
				try
				{
					HolyEmpireLfgClient.lifecycle("leave_all", account, lfgClientKey, httpClient);
				}
				catch (java.io.IOException unavailable)
				{
					// Unexpected network loss expires after missed heartbeats.
				}
			});
		}
		lfgWorker.shutdown();
		try
		{
			if (!lfgWorker.awaitTermination(5000, TimeUnit.MILLISECONDS))
			{
				lfgWorker.shutdownNow();
			}
		}
		catch (InterruptedException interrupted)
		{
			Thread.currentThread().interrupt();
			lfgWorker.shutdownNow();
		}
		lfgWorker = null;
		lfgJoinedActivities.clear();
		lfgQueuedAccount = "";
	}

	private void submitChapterRsvp(String eventId, String response)
	{
		if (scheduler == null || scheduler.isShutdown() || !chapterRsvpAuthorized())
		{
			if (panel != null)
			{
				panel.rsvpResult("Connect Discord before saving an RSVP.", () -> true);
			}
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		final String chapter = rsvpChapter();
		final ChapterEventsClient.MemberSession member = chapterEventMemberSession;
		java.util.function.BooleanSupplier current =
			() -> memberViewingFor(account, generation) && chapter.equals(rsvpChapter());
		scheduler.execute(() -> {
			try
			{
				ChapterEventsClient.rsvp(eventId, response, chapter, member, httpClient);
				if (current.getAsBoolean())
				{
					if (panel != null)
						panel.rsvpResult("Your RSVP was saved.", current);
					loadPrivateChapterEvents();
				}
			}
			catch (Exception ex)
			{
				if (panel != null)
				{
					panel.rsvpResult(
						"RSVP could not be saved. Check your Discord connection and retry.",
						current);
				}
			}
		});
	}

	private void redeemChapterEventCode(String code)
	{
		if (scheduler == null || scheduler.isShutdown() || !session.isEligible())
		{
			return;
		}
		final String account = session.account();
		final String chapter = rsvpChapter();
		final long generation = session.generation();
		if (chapter == null || chapter.isEmpty())
		{
			return;
		}
		scheduler.execute(() -> {
			java.util.function.BooleanSupplier current =
				() -> session.eligibleFor(account, generation) && chapter.equals(rsvpChapter());
			try
			{
				ChapterEventsClient.MemberSession verified =
					ChapterEventsClient.redeem(code, chapter, httpClient);
				if (current.getAsBoolean() && panel != null)
				{
					chapterEventMemberSession = verified;
					panel.chapterEventsConnected(current);
				}
			}
			catch (Exception ex)
			{
				if (panel != null)
				{
					panel.failChapterEvents(
						"Chapter verification failed; check the one-time code and "
							+ "Discord chapter role.",
						current);
				}
			}
		});
	}

	private void loadPrivateChapterEvents()
	{
		if (scheduler == null || scheduler.isShutdown() || (!session.isEligible() && !provisionalDiscordMember()))
		{
			if (panel != null)
			{
				panel.failChapterEvents(
					"Chapter events unavailable until your Holy Empire roster session is ready.",
					() -> true);
			}
			return;
		}
		final String account = session.account();
		final String chapterScope = eventViewerChapter();
		final long generation = session.generation();
		java.util.function.BooleanSupplier current = ()
			-> memberViewingFor(account, generation) &&
				   chapterScope.equals(eventViewerChapter());
		scheduler.execute(() -> {
			try
			{
				ChapterEventsClient.MemberSession member = chapterEventMemberSession;
				String nativeScope = rsvpChapter();
				List<DiscordEventsClient.Event> events;
				if (member != null && nativeScope != null && member.valid(nativeScope))
				{
					// Private production chapter events are derived from the redeemed
					// Discord session, not an unverified RuneScape name.
					events = ChapterEventsClient.read(nativeScope, member, httpClient);
				}
				else
				{
					if (panel != null)
						panel.failChapterEvents("Join The Empire to connect Discord for private chapter events.",
												current);
					return;
				}
				if (current.getAsBoolean())
				{
					eventReminders.publish(account, false, events);
					checkEventReminderTimes();
				}
				if (panel != null)
				{
					panel.displayChapterEvents(events, nativeScope, current);
					refreshAttendanceAfterEventLoad(current, member);
				}
			}
			catch (Exception error)
			{
				if (panel != null)
				{
					panel.failChapterEvents(error.getMessage() != null &&
													error.getMessage().contains("HTTP 404")
												? "Chapter event sync is not yet enabled on the "
													  + "production API (HTTP 404)."
												: "Synced chapter events unavailable. Try Refresh.",
											current);
				}
			}
		});
	}

	@Override protected void shutDown()
	{
		stopLfgWorker();
		if (partySoundWorker != null)
		{
			partySoundWorker.shutdownNow();
			partySoundWorker = null;
		}
		if (attendanceRecovery != null)
		{
			try
			{
				HolyEmpireAttendanceTracker.Report pending = attendanceTracker.report();
				if (pending != null && (pending.running || !attendanceSaved))
					attendanceRecovery.checkpoint(pending, System.currentTimeMillis());
			}
			catch (java.io.IOException ignored)
			{
			}
		}
		if (attendanceRecoveryWorker != null)
		{
			attendanceRecoveryWorker.shutdownNow();
			attendanceRecoveryWorker = null;
		}
		if (inlineHighlightSettings != null)
		{
			inlineHighlightSettings.stop();
			inlineHighlightSettings = null;
		}
		if (panel != null)
		{
			panel.closeEventImageLoader();
		}
		if (inGameBanSyncButton != null)
		{
			inGameBanSyncButton.clear(client);
		}
		inGameBanSyncButton = null;
		overlayManager.remove(overlay);
		overlayManager.remove(namesOverlay);
		overlayManager.remove(applicantOverlay);
		overlayManager.remove(houseAdvertisementOverlay);
		overlayManager.remove(bannerCountOverlay);
		enemyClanMembers = java.util.Collections.emptySet();
		if (button != null)
		{
			toolbar.removeNavigation(button);
		}
		if (scheduler != null)
		{
			scheduler.shutdownNow();
		}
		if (chapterImageWorker != null)
		{
			chapterImageWorker.shutdownNow();
		}
		HolyEmpireAssets.useRemoteChapterImages(null);
		HolyEmpireAssets.useNativeRankImages(java.util.Collections.emptyMap());
		nativeRankImagesReady = false;
		nextNativeRankImagesRefresh = 0L;
		stopDiscordVerification();
		if (communicationsWorker != null)
		{
			communicationsWorker.shutdownNow();
			communicationsWorker = null;
		}
		if (achievementWorker != null)
		{
			achievementWorker.shutdownNow();
			achievementWorker = null;
		}
		achievementCachePath = null;
		achievementCacheLoaded = false;
		communicationsFailures = 0;
		communicationsRetryAfter = 0;
		liveAdminCapabilities = java.util.Collections.emptySet();
		liveAdminSessionToken = "";
		previousCommsSnapshot = null;
		previousCommsToken = "";
		chapterEventMemberSession = null;
		discordRestoreRetryAt = 0;
		session.observe("", "");
		eventReminders.clearFeeds();
		officerAuthorized = false;
		if (panel != null)
		{
			panel.setOfficerSettingsEligible(false);
			panel.setAdminEligible(false);
			panel.setBroadcastEligible(false);
			panel.setAttendanceEligible(false);
			panel.setGlobalBanSearchEligible(false);
							panel.setChapterConfigEligible(false);
							lastPointsProbeToken = ""; lastPointsProbeAtMs = 0L; panel.setPointsEligible(false);
			panel.stopPrivateCacheTimer();
		}
		customRankIconIds.clear();
		renderedRankIconIndexes.clear();
		priorMenuTagLabels.clear();
		recruitmentAlertTimes.clear();
		applicantBypass.clear();
		vexillumRefreshTrigger.reset();
		pendingVexillumBanRefresh = false;
		if (panel != null)
		{
			panel.showMessage("Holy Empire disconnected.");
		}
	}

	private String currentAccount()
	{
		return session.account();
	}

	@Subscribe public void onConfigChanged(ConfigChanged event)
	{
		if (panel != null && "holyEmpireFederation".equals(event.getGroup()) &&
			"receiveEmergencyBroadcasts".equals(event.getKey()))
			panel.setEmergencyTickerEnabled(config.receiveEmergencyBroadcasts());
		if ("holyEmpireFederation".equals(event.getGroup()) &&
			"showAttendanceArchiveHelp".equals(event.getKey()) &&
			config.showAttendanceArchiveHelp())
			configManager.unsetConfiguration("holyEmpireFederation", "attendanceArchiveHelpShown");
		if (panel != null && "holyEmpireFederation".equals(event.getGroup()) &&
			"eventHistoryDays".equals(event.getKey()))
		{
			panel.setEventHistoryDays(config.eventHistoryDays());
		}
		if ("holyEmpireFederation".equals(event.getGroup()) &&
			"showPartyMessageInfobox".equals(event.getKey()) &&
			!config.showPartyMessageInfobox())
		{
			clearPartyChatNotice();
		}
	}

	@Subscribe public void onGameTick(GameTick event)
	{
		Player local = client.getLocalPlayer();
		String rawName = client.getGameState() == GameState.LOGGED_IN && local != null && local.getName() != null
						  ? local.getName().trim()
						  : "";
		if (!rawName.isEmpty())
		{
			if (!currentLoggedInRsn.isEmpty() && !currentLoggedInRsn.equalsIgnoreCase(rawName) && !partyAccount.isEmpty() && !partyAccount.equalsIgnoreCase(rawName))
			{
				disconnectParty(partyAccount);
			}
			currentLoggedInRsn = rawName;
		}
		String name = !rawName.isEmpty() ? WomDirectoryClient.normalize(rawName) : "";
		if (!name.isEmpty())
		{
			refreshNativeRankImages();
		}
		lfgRaidCounts.observe(client, name);
		capturePartyState();
		if(panel!=null&&!name.isEmpty()&&!minigameIconsLoaded)
		{
			try
			{
				Object[] ba=client.getDBTableField(net.runelite.api.gameval.DBTableID.MinigameTeleport.Row.MINIGAME_BARBARIAN_ASSAULT, net.runelite.api.gameval.DBTableID.MinigameTeleport.COL_MINIGAME_ICON,0);
				Object[] pc=client.getDBTableField(net.runelite.api.gameval.DBTableID.MinigameTeleport.Row.MINIGAME_PEST_CONTROL, net.runelite.api.gameval.DBTableID.MinigameTeleport.COL_MINIGAME_ICON,0);
				if(ba.length>0&&pc.length>0&&ba[0] instanceof Number&&pc[0] instanceof Number)
				{
					panel.setMinigameIcons(((Number)ba[0]).intValue(),((Number)pc[0]).intValue());
					minigameIconsLoaded=true;
				}
			} catch(RuntimeException unavailable){}
		}
		String nativeChapter =
			name.isEmpty() ? "" : InGameClanVerifier.chapterFor(client.getClanSettings(), name);
		// The native clan settings may be briefly null during a world hop.
		if (!name.isEmpty() && name.equals(session.account()) && nativeChapter.isEmpty() &&
			client.getClanSettings() == null)
			nativeChapter = session.nativeChapter();
		final String priorLfgAccount = session.account();
		if (session.observe(name, nativeChapter))
		{
			if (!priorLfgAccount.equals(name))
			{
				leaveLfgOnCharacterChange(priorLfgAccount, name);
			}
			banResyncReminder.reset();
			banLoginReminder.reset();
			if (!name.isEmpty())
			{
				communicationsInbox.onLogin();
				if ((newUiLogin || !name.equals(lastUiCharacter)) && panel != null)
				{
					if (!name.equals(lastUiCharacter))
						panel.clearTargetedBroadcasts();
					panel.beginLoginSession();
				}
				lastUiCharacter = name;
				newUiLogin = false;
			}
			discordRestoreRetryAt = 0;
			stopDiscordVerification();
			chapterEventMemberSession = null;
			if (panel != null)
			{
				panel.setChapterEventsScope("");
			}
			applicantBypass.clear();
			final long observedGeneration = session.generation();
			if (panel != null)
			{
				panel.showMessage("Checking Holy Empire membership...",
								  () -> session.generation() == observedGeneration);
			}
			if (scheduler != null && !scheduler.isShutdown() && !name.isEmpty())
			{
				scheduler.execute(this::sync);
				final String onboardingAccount = name;
				final String onboardingChapter = session.nativeChapter();
				final long onboardingGeneration = session.generation();
				if (!onboardingAccount.isEmpty())
					scheduler.execute(() -> restorePendingDiscord(onboardingAccount,
						onboardingChapter, onboardingGeneration));
			}
		}
		if (client.getGameState() == GameState.LOGGED_IN && chapterEventMemberSession != null &&
			!name.isEmpty() && !nativeChapter.isEmpty() && client.getClanSettings() != null)
		{
			net.runelite.api.clan.ClanRank observed = FederationInGameBanSyncButton.ownRank(client);
			if (observed != null)
			{
				int ordinal = observed.getRank();
				if (!name.equals(lastVerifiedRankAccount) || verifiedClanRank == null)
				{
					lastVerifiedRankAccount = name;
					verifiedClanRank = ordinal;
				}
				else if (verifiedClanRank != ordinal)
				{
					verifiedClanRank = ordinal;
					// A confirmed in-game rank change ends the persisted
					// Discord authorization for this RuneScape character.
					chapterEventMemberSession = null;
					liveAdminCapabilities = java.util.Collections.emptySet();
					liveAdminSessionToken = "";
					final String changedAccount = name;
					if (rememberedDiscord != null)
					{
						try
						{
							rememberedDiscord.clear(changedAccount);
						}
						catch (java.io.IOException ignored)
						{
						}
					}
					if (panel != null)
						panel.chapterEventsExpired(
							() -> session.isEligible() && changedAccount.equals(session.account()));
				}
			}
		}
		// Officer controls are presentational only. Protected uploads still require
		// a chapter-scoped server token; no client-provided rank authorizes a write.
		boolean permitted = session.isEligible() && !session.nativeChapter().isEmpty() &&
							session.rosterFor(name)
								.getOrDefault(name, java.util.Collections.emptyList())
								.contains(session.nativeChapter()) &&
							FederationInGameBanSyncButton.isOwnerOrDeputy(client);
		boolean wasOfficer = officerAuthorized;
		officerAuthorized = permitted;
		if (!permitted)
		{
			applicantBypass.clear();
		}
		if (panel != null)
		{
			// Only *confirmed* Discord admin/owner roles unlock admin panels;
			// native in-game rank and the server credential remain independent gates.
			panel.setMembershipConfirmed(client.getGameState() == GameState.LOGGED_IN &&
				(session.isEligible() || provisionalDiscordMember()));
			panel.setJoinEmpireContext(
				client.getGameState() == GameState.LOGGED_IN &&
				!session.account().isEmpty(),
				client.getClanSettings() != null);
			panel.setAdminEligible(announcementSessionReady());
			panel.setBroadcastEligible(broadcastSessionReady());
			panel.setAttendanceEligible(attendanceAuthority());
			panel.setOfficerSettingsEligible(permitted && liveAdminCapability("bans.sync") &&
									 liveAdminCapability("bans.directory.view"));
			panel.setGlobalBanSearchEligible(globalBanSearchSessionReady());
						panel.setChapterConfigEligible(chapterConfigSessionReady());
						probePointsEligibility();
			if (wasOfficer && !permitted)
			{
				panel.clearOfficerEvidence();
			}
		}
		if (permitted)
		{
			checkBanLoginSyncStatus();
		}
		observeAttendance(name, local);
		queuePendingVexillumRefresh();
	}

	/** Only equipment transitions can request a Vexillum-triggered refresh. */
	@Subscribe public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (!vexillumRefreshTrigger.onContainerChanged(
				event.getContainerId(), event.getItemContainer(), System.currentTimeMillis()))
		{
			return;
		}
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		pendingVexillumBanRefresh = true;
		queuePendingVexillumRefresh();
	}

	private void queuePendingVexillumRefresh()
	{
		if (!pendingVexillumBanRefresh || client.getGameState() != GameState.LOGGED_IN ||
			session.account().isEmpty() || scheduler == null || scheduler.isShutdown())
		{
			return;
		}
		pendingVexillumBanRefresh = false;
		if (officerAuthorized && panel != null)
		{
			panel.refreshPrivateBansOnVexillumEquip();
		}
		// Uses the public CDN only; does not rescan WOM groups or game ban menus.
		scheduler.execute(() -> sync(true));
	}

	@Subscribe public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.HOPPING)
			worldHopInProgress = true;
		if (event.getGameState() == GameState.LOGIN_SCREEN && !worldHopInProgress)
			newUiLogin = true;
		if (event.getGameState() == GameState.LOGGED_IN)
			worldHopInProgress = false;
		else if (panel != null && !worldHopInProgress && event.getGameState() != GameState.LOADING)
			panel.setMembershipConfirmed(false);
		if (event.getGameState() == GameState.STARTING)
		{
			renderedRankIconIndexes.clear();
			nativeRankImagesReady = false;
			nextNativeRankImagesRefresh = 0L;
		} // RuneLite recalculates registered icon positions.
		if (event.getGameState() != GameState.LOGGED_IN)
		{
			// A world hop temporarily enters LOADING/HOPPING: do not revoke
			// verified Discord state or increment the character generation.
			if (worldHopInProgress || event.getGameState() == GameState.LOADING ||
				event.getGameState() == GameState.HOPPING)
				return;
			applicantBypass.clear();
			chapterEventMemberSession = null;
			banResyncReminder.reset();
			banLoginReminder.reset();
			leaveLfgOnCharacterChange(session.account(), "");
			session.observe("", "");
			eventReminders.clearFeeds();
			officerAuthorized = false;
			vexillumRefreshTrigger.reset();
			pendingVexillumBanRefresh = false;
			if (panel != null)
			{
				panel.setOfficerSettingsEligible(false);
			}
			final long loggedOutGeneration = session.generation();
			if (panel != null)
			{
				panel.showMessage("Log in with an eligible Holy Empire account.",
								  () -> session.generation() == loggedOutGeneration);
			}
		}
	}

	/**
	 * Query private central synchronization metadata once per eligible key-holder
	 * login. RuneLite does not expose the native ban list until the Bans page is
	 * opened; only an absent central snapshot proves this particular condition.
	 * Never interpret HTTP failures or an empty *synced* list as missing sync.
	 */
	private void checkBanLoginSyncStatus()
	{
		if (!officerAuthorized || scheduler == null || scheduler.isShutdown())
		{
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		final String chapter = session.nativeChapter();
		if (currentBanBearer(account).isEmpty() || !banLoginReminder.claim(account, generation, chapter))
		{
			return;
		}
		scheduler.execute(() -> {
			if (!session.eligibleFor(account, generation) || !officerAuthorized ||
				!chapter.equals(session.nativeChapter()))
			{
				return;
			}
			final String endpoint = config.banSyncEndpoint();
			final String credential = currentBanBearer(account);
			if (!FederationBanUploadClient.acceptedEndpoint(endpoint) ||
				credential.isEmpty())
			{
				return; // Unknown status: do not warn based on guesswork.
			}
			try
			{
				FederationBanDirectoryClient.Snapshot data =
					FederationBanDirectoryClient.fetch(chapter, endpoint, credential, httpClient);
				if (!FederationBanLoginReminder.lacksConfirmedSync(data, chapter))
				{
					return;
				}
				clientThread.invoke(() -> {
					if (client.getGameState() == GameState.LOGGED_IN &&
						FederationInGameBanSyncButton.isOwnerOrDeputy(client) &&
						officerAuthorized && session.eligibleFor(account, generation) &&
						chapter.equals(session.nativeChapter()) &&
						banLoginReminder.shouldDeliver(account, generation, chapter))
					{
						chatMessageManager.queue(EmpireChatText.coloredGameMessage(
							FederationBanLoginReminder.MESSAGE, java.awt.Color.RED));
						notifier.notify(FederationBanLoginReminder.MESSAGE);
					}
				});
			}
			catch (Exception unavailable)
			{
				// Fail silently: a timeout/revoked credential is not proof that
				// the chapter's ban list has never been synchronized.
			}
		});
	}

	/** In-game chat stays visible even with desktop focus notifications suppressed. */
	private void promptBanSync(String description)
	{
		long now=System.currentTimeMillis();
		if (now-lastNativeModerationReminderAt<15000) return;
		lastNativeModerationReminderAt=now;
		String message="Holy Empire: "+description+
			" Open Clans > Settings > Bans and choose Sync Ban List.";
		notifier.notify(message);
		chatMessageManager.queue(
			EmpireChatText.coloredGameMessage(message, java.awt.Color.RED));
	}

	/** Native OSRS clan invite announcements carry both recruiter and recruit. */
	private void observeClanRecruitment(String raw)
	{
		if (client.getGameState()!=GameState.LOGGED_IN || !session.isEligible() ||
			client.getClanSettings()==null || scheduler==null || scheduler.isShutdown())
			return;
		HolyEmpireRecruitmentSignal signal = HolyEmpireRecruitmentSignal.parse(raw);
		if (signal==null)
			return;
		org.slf4j.LoggerFactory.getLogger(FederationPlugin.class)
			.info("Holy Empire recruitment: native invitation announcement detected");
		String chapter=InGameClanVerifier.recognizedChapter(client.getClanSettings().getName());
		if (chapter.isEmpty() || !chapter.equals(session.nativeChapter()))
			return;
		final ChapterEventsClient.MemberSession authorized=chapterEventMemberSession;
		if (authorized==null || !authorized.valid(chapter))
		{
			org.slf4j.LoggerFactory.getLogger(FederationPlugin.class)
				.warn("Holy Empire recruitment: report not sent; verify Discord for the active chapter");
			return;
		}
		// Every native invitation may be meaningful (including rapid reinvites).
		// Server-side chapter/WOM identity and observer upserts safely deduplicate
		// repeated reports, without losing fresh invitations or failed retries.
		final String account=session.account();
		final long generation=session.generation();
		scheduler.execute(() -> {
			if (authorized!=chapterEventMemberSession ||
				!session.eligibleFor(account,generation))
				return;
			try
			{
				boolean accepted=HolyEmpireRecruitmentClient.observe(
					chapter,signal,authorized,httpClient);
				org.slf4j.LoggerFactory.getLogger(FederationPlugin.class)
					.info(accepted
						? "Holy Empire recruitment: report accepted by server; awaiting WOM validation"
						: "Holy Empire recruitment: report not accepted (session or backend status)");
			}
			catch (java.io.IOException error)
			{
				// No character names, credentials or full URL in diagnostics.
				org.slf4j.LoggerFactory.getLogger(FederationPlugin.class)
					.warn("Holy Empire recruitment: server connection failed ({})",
						error.getClass().getSimpleName());
			}
		});
	}

	@Subscribe public void onChatMessage(net.runelite.api.events.ChatMessage event)
	{
		if (event.getType()==net.runelite.api.ChatMessageType.CLAN_MESSAGE)
			observeClanRecruitment(event.getMessage());
		if ((event.getType()!=net.runelite.api.ChatMessageType.GAMEMESSAGE &&
			event.getType()!=net.runelite.api.ChatMessageType.ENGINE) ||
			client.getGameState()!=GameState.LOGGED_IN || !session.isEligible() ||
			!FederationInGameBanSyncButton.isOwnerOrDeputy(client))
			return;
		if (FederationBanResyncReminder.confirmedClanModeration(event.getMessage()))
			promptBanSync("Clan moderation confirmed.");
	}

	/** Warn on the native OSRS clan Recruit action; never block an in-game action. */
	@Subscribe public void onMenuOptionClicked(MenuOptionClicked event)
	{
		if (client.getGameState() != GameState.LOGGED_IN || !session.isEligible())
		{
			return;
		}
		// RuneLite has no definitive ban/expulsion-completed event.
		// Prompt after an officer chooses an action, not after an ordinary departure.
		// Jagex's Bans page uses "Add" and "Remove", rather than the
		// player-menu "Ban" label. Warn for both workflows; sync remains a
		// deliberate click by an authorized owner or deputy.
		if ((FederationBanResyncReminder.isModerationAction(event.getMenuOption()) ||
			FederationBanResyncReminder.isNativeBanEditAction(
				event.getMenuOption(), event.getWidgetId())) &&
			// Own-rank check supports the native clan channel when the
			// ClanSettings object is temporarily unavailable.
			FederationInGameBanSyncButton.isOwnerOrDeputy(client))
		{
			promptBanSync("After changing the clan ban list, re-sync the shared list.");
		}
		if (FederationApplicantGuard.isApplicantAcceptance(event.getMenuOption(), event.getParam1(),
														   event.getWidgetId()))
		{
			// IDs only, never log the applicant's name, ban matches, or credentials.
			org.slf4j.LoggerFactory.getLogger(FederationPlugin.class)
				.info("Holy Empire native Applicants acceptance event observed");
			warnApplicantAcceptance(event);
			return;
		}
		MenuEntry menu = event.getMenuEntry();
		Player player = menu == null ? null : menu.getPlayer();
		String name = FederationRecruitmentGuard.recruitmentTarget(
			event.getMenuOption(), player == null ? null : player.getName(), event.getMenuTarget());
		if (name == null)
		{
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		boolean approved =
			officerAuthorized && FederationInGameBanSyncButton.isOwnerOrDeputy(client);
		FederationBanDirectoryClient.Snapshot snapshot =
			approved && panel != null ? panel.freshRecruitmentBanDirectory() : null;
		List<String> chapters = FederationRecruitmentGuard.matchingChapters(snapshot, name);
		boolean nonmemberBanned = session.publicBanWarningMatch(account, name);
		String message =
			!chapters.isEmpty() ? FederationRecruitmentGuard.recruitPopupWarningText(name, chapters)
			: nonmemberBanned	? FederationPublicBanWarnings.recruitPopupWarningText(name)
								: FederationRecruitmentGuard.warningText(
									  name, chapters,
									  snapshot != null || session.publicBanWarningAvailable(account));
		if (message == null)
		{
			return;
		}
		long now = System.currentTimeMillis();
		String key = WomDirectoryClient.normalize(name);
		Long previous = recruitmentAlertTimes.get(key);
		if (previous != null && now - previous < 5000)
		{
			return;
		}
		recruitmentAlertTimes.put(key, now);
		if (recruitmentAlertTimes.size() > 50)
		{
			recruitmentAlertTimes.clear();
		}
		final boolean includesPrivateData = !chapters.isEmpty();
		javax.swing.SwingUtilities.invokeLater(() -> {
			if (!session.eligibleFor(account, generation) || panel == null)
			{
				return;
			}
			if (includesPrivateData &&
				(!officerAuthorized || panel.freshRecruitmentBanDirectory() == null))
			{
				return;
			}
			HolyEmpireDialogs.showMessageDialog(panel, message, "Holy Empire Recruitment Warning",
												javax.swing.JOptionPane.WARNING_MESSAGE);
		});
		if (approved && snapshot == null && panel != null)
		{
			panel.preloadBanDirectory();
		}
	}

	/**
	 * Read only selected applicant details; never scan all list rows as the
	 * identity of the selected applicant.
	 */
	private static void selectedApplicantText(Widget widget, List<String> fields, int depth)
	{
		if (widget == null || widget.isHidden() || depth > 7 || fields.size() > 250)
		{
			return;
		}
		if (widget.getText() != null && !widget.getText().isBlank())
		{
			fields.add(widget.getText());
		}
		Widget[] children = widget.getChildren();
		if (children != null)
		{
			for (Widget child : children)
			{
				selectedApplicantText(child, fields, depth + 1);
			}
		}
	}

	/**
	 * Selection data is used for verification; a whole applicant list would
	 * cause false accusations against unrelated selected applicants.
	 */
	List<String> selectedApplicantFields()
	{
		List<String> selected = new java.util.ArrayList<>();
		try
		{
			selectedApplicantText(client.getWidget(InterfaceID.ClansApplicants.INFO_CONTAINER),
								  selected, 0);
			selectedApplicantText(client.getWidget(InterfaceID.ClansApplicants.INFO), selected, 0);
		}
		catch (RuntimeException unavailable)
		{
			// Native applicants widget can disappear while client updates.
		}
		return selected;
	}

	FederationBanDirectoryClient.Snapshot officerDirectoryForApplicants()
	{
		return client.getGameState() == GameState.LOGGED_IN && officerAuthorized &&
				session.isEligible() && panel != null
			? panel.freshRecruitmentBanDirectory()
			: null;
	}

	private void warnApplicantAcceptance(MenuOptionClicked event)
	{
		// Match the tested Recruit behavior: a verified officer sees a warning only
		// for a confirmed name in the private ban directory, never for an empty
		// Applicants screen or an unrelated applicant.
		final String account = session.account();
		final long generation = session.generation();
		final boolean authorized =
			officerAuthorized && FederationInGameBanSyncButton.isOwnerOrDeputy(client);
		final FederationBanDirectoryClient.Snapshot bans =
			authorized && panel != null ? panel.freshRecruitmentBanDirectory() : null;
		final List<String> selected = selectedApplicantFields();
		final String menuName = FederationApplicantGuard.extractExactName(event.getMenuTarget());
		String identified = FederationApplicantGuard.selectedApplicantName(selected);
		if (identified == null && !FederationApplicantGuard.hasSelectedIdentityEvidence(selected))
		{
			identified = menuName;
		}

		if (bans == null)
		{
			if (authorized && panel != null)
			{
				panel.preloadBanDirectory();
			}
			// Same unavailable-status advice as ordinary Recruit, but only if a
			// real applicant name was available. No popup for an empty screen.
			final String message = session.publicBanWarningMatch(account, identified)
									   ? FederationPublicBanWarnings.publicWarningText(identified)
									   : FederationRecruitmentGuard.warningText(
											 identified, java.util.Collections.emptyList(),
											 session.publicBanWarningAvailable(account));
			if (message != null)
			{
				javax.swing.SwingUtilities.invokeLater(() -> {
					if (panel != null && session.eligibleFor(account, generation))
					{
						HolyEmpireDialogs.showMessageDialog(
							panel, message, "Holy Empire Recruitment Warning",
							javax.swing.JOptionPane.WARNING_MESSAGE);
					}
				});
			}
			return;
		}

		if (!FederationApplicantGuard.hasSelectedIdentityEvidence(selected) && menuName != null)
		{
			selected.add(menuName);
		}
		final FederationApplicantGuard.Status status =
			FederationApplicantGuard.status(bans, selected);
		if (!FederationApplicantGuard.shouldCancelAccept(status))
		{
			return;
		}
		final String confirmed = FederationApplicantGuard.matchedBannedApplicant(bans, selected);
		if (confirmed == null)
		{
			return;
		}
		final List<String> chapters = FederationRecruitmentGuard.matchingChapters(bans, confirmed);
		if (chapters.isEmpty())
		{
			return;
		}
		// Consume an explicit, single-use approval ONLY for this still-banned
		// applicant in the same verified account, chapter and login generation.
		final String chapter = session.nativeChapter();
		if (applicantBypass.consume(account, generation, chapter, confirmed,
									System.currentTimeMillis()))
		{
			return; // second click: user chose Allow Once after seeing the warning
		}
		event.consume(); // first click: cancel native Accept before game action
		final String message =
			FederationRecruitmentGuard.warningText(confirmed, chapters, true) +
			"\n\nThe invitation was NOT sent.\n"
			+ "You may allow this one banned applicant after reviewing the warning.\n"
			+ "Choose Allow Once, then click Accept again within 15 seconds.";
		javax.swing.SwingUtilities.invokeLater(() -> {
			if (panel == null || !session.eligibleFor(account, generation) || !officerAuthorized ||
				!chapter.equals(session.nativeChapter()))
			{
				return;
			}
			// A stale or revoked officer snapshot must never arm an override.
			FederationBanDirectoryClient.Snapshot current = panel.freshRecruitmentBanDirectory();
			if (current == null ||
				FederationRecruitmentGuard.matchingChapters(current, confirmed).isEmpty())
			{
				return;
			}
			Object[] options = {"Keep Blocked", "Allow Once"};
			int choice = HolyEmpireDialogs.showOptionDialog(
				panel, message, "Holy Empire — Banned Applicant",
				javax.swing.JOptionPane.DEFAULT_OPTION, javax.swing.JOptionPane.WARNING_MESSAGE,
				null, options, options[0]);
			if (choice == 1 && session.eligibleFor(account, generation) && officerAuthorized &&
				chapter.equals(session.nativeChapter()) &&
				panel.freshRecruitmentBanDirectory() != null)
			{
				applicantBypass.arm(account, generation, chapter, confirmed,
									System.currentTimeMillis());
			}
		});
	}

	private void sync()
	{
		sync(false);
	}

	private void sync(boolean force)
	{
		final String before = session.account();
		final long generation = session.generation();
		if (before.isEmpty())
		{
			if (session.invalidate(before, generation) && panel != null)
			{
				panel.showMessage("Log in with an eligible Holy Empire account.",
								  () -> session.generation() == generation);
			}
			return;
		}
		try
		{
			WomDirectoryClient.Snapshot snapshot =
				force ? WomDirectoryClient.fetchFreshForVexillum(httpClient)
					  : WomDirectoryClient.fetch(httpClient);
			if (!session.publish(before, generation, snapshot))
			{
				return;
			}
			if (session.isEligible() && chapterImages != null && chapterImageWorker != null &&
				!chapterImageWorker.isShutdown())
			{
				// Only validated image SHA-256 digests in this complete roster
				// can trigger an HTTP request. Never block RuneLite's EDT.
				chapterImages.useDirectory(snapshot.directory);
				chapterImageWorker.execute(() -> {
					boolean loaded = chapterImages.loadMissing();
					if (loaded && panel != null)
					{
						panel.refreshChapterImages(() -> session.eligibleFor(before, generation));
					}
				});
			}
			if (panel != null)
			{
				if (session.isEligible())
				{
					panel.setChapterEventsScope(eventViewerChapter());
					panel.update(session.rosterFor(before), session.chaptersFor(before),
								 WomDirectoryClient.isUsingStaleCache(),
								 ()
									 -> session.eligibleFor(before, generation),
								 session.publicBanHashesFor(before));
				}
				else if (provisionalDiscordMember())
				{
					panel.setChapterEventsScope(eventViewerChapter());
					panel.showProvisionalMember(
						() -> memberViewingFor(before, generation));
				}
				else
				{
					panel.showNotVerified(
						() -> session.generation() == generation && !session.isEligible());
				}
			}
			if (session.eligibleFor(before, generation) ||
				(!session.isEligible() && !session.nativeChapter().isEmpty()))
			{
				// Login must prime the Events and attendance feeds without a
				// manual Refresh click. Do not repeat the public fetch on each
				// game tick or periodic WOM cache synchronization.
				boolean firstEventLoad =
					eventLoginRefresh.claim(before, generation, true);
				restoreRememberedDiscord();
				// Successful Discord restoration queues the personalized
				// fetch itself. Otherwise preload the public Empire calendar;
				// the personal checkmark is fetched after Discord reconnects.
				ChapterEventsClient.MemberSession member = chapterEventMemberSession;
				if (firstEventLoad && (member == null || !member.valid(member.chapter)))
					loadDiscordEvents();
			}
		}
		catch (Exception error)
		{
			org.slf4j.LoggerFactory.getLogger(FederationPlugin.class)
				.warn("WOM unavailable; no complete cached roster: {}", error.toString());
			if (session.invalidate(before, generation) && panel != null)
			{
				panel.showMessage("Roster temporarily unavailable. Will retry automatically.",
								  () -> session.generation() == generation);
			}
		}
	}

	Map<String, List<String>> members()
	{
		return session.rosterFor(currentAccount());
	}

	private void refreshNativeRankImages()
	{
		long now = System.currentTimeMillis();
		if (nativeRankImagesReady || now < nextNativeRankImagesRefresh)
		{
			return;
		}
		nextNativeRankImagesRefresh = now + 3_000L;
		try
		{
			NativeRankImages.Snapshot snapshot = NativeRankImages.read(client, chatIconManager);
			nativeRankImagesReady = snapshot.complete;
			if (!snapshot.images.isEmpty() && HolyEmpireAssets.useNativeRankImages(snapshot.images)
				&& panel != null)
			{
				panel.refreshRankImages(() -> session.isEligible());
			}
		}
		catch (RuntimeException unavailable)
		{
			// Client sprites may not yet be loaded. The bundled icons remain
			// available while we retry on a subsequent game tick.
		}
	}

	/** A verified member's rank image; keep the custom Emperor badge intact. */
	BufferedImage overheadRankImage(String playerName)
	{
		WomDirectoryClient.ChapterMember member = session.rankFor(playerName);
		return member == null ? null : rankImage(member);
	}

	private static BufferedImage rankImage(WomDirectoryClient.ChapterMember member)
	{
		boolean emperor = HolyEmpireRankDisplay.isEmperor(member.name);
		BufferedImage standard = emperor ? null : HolyEmpireAssets.nativeRankImage(member.rank);
		return standard != null ? standard : HolyEmpireAssets.fallbackRankImage(member.rank, emperor);
	}

	/** One local client-thread registration per distinct rank/image source. */
	private int menuRankIcon(String playerName)
	{
		if (client.getModIcons() == null)
		{
			return -1;
		}
		WomDirectoryClient.ChapterMember member = session.rankFor(playerName);
		if (member == null)
		{
			return -1;
		}
		boolean emperor = HolyEmpireRankDisplay.isEmperor(member.name);
		boolean nativeImage = !emperor && HolyEmpireAssets.nativeRankImage(member.rank) != null;
		String key = emperor ? "emperor" :
			(nativeImage ? "native:" : "bundled:") + NativeRankImages.key(member.rank);
		try
		{
			Integer id = customRankIconIds.get(key);
			if (id == null)
			{
				BufferedImage image = rankImage(member);
				if (image == null)
				{
					return -1;
				}
				// Register an Empire-owned index using the native artwork, so
				// deduplication never removes another plugin's native index.
				id = chatIconManager.registerChatIcon(image);
				customRankIconIds.put(key, id);
			}
			int index = chatIconManager.chatIconIndex(id);
			if (index >= 0)
			{
				renderedRankIconIndexes.add(index);
			}
			return index;
		}
		catch (RuntimeException failure)
		{
			return -1;
		}
	}

	/** Fetch one short-lived, in-memory combined directory for the current officer. */
	private void loadCombinedBans(boolean force)
	{
		if (!officerAuthorized || !session.isEligible() || scheduler == null ||
			scheduler.isShutdown())
		{
			return;
		}
		final String account = session.account();
		final long generation = session.generation();
		final String chapter = session.nativeChapter();
		final java.util.function.BooleanSupplier authorized = ()
			-> officerAuthorized && session.eligibleFor(account, generation) &&
				   chapter.equals(session.nativeChapter()) && liveAdminCapability("bans.sync");
		if (!authorized.getAsBoolean())
		{
			return;
		}
		final String endpoint = config.banSyncEndpoint();
		final String token = currentBanBearer(account);
		if (!FederationBanUploadClient.acceptedEndpoint(endpoint) || token.isEmpty())
		{
			if (panel != null)
			{
				panel.failBanDirectory("An active Discord officer session is required "
										   + "for the private ban list.",
									   authorized);
			}
			return;
		}
		scheduler.execute(() -> {
			if (!authorized.getAsBoolean())
			{
				return;
			}
			try
			{
				FederationBanDirectoryClient.Snapshot bans =
					FederationBanDirectoryClient.fetch(chapter, endpoint, token, httpClient);
				if (panel != null)
				{
					panel.displayBanDirectory(bans, authorized);
				}
			}
			catch (Exception error)
			{
				// Only report a generic network status; never log officer credentials or ban names.
				if (panel != null)
				{
					panel.failBanDirectory("Could not retrieve synchronized bans. Check the "
											   + "private connection and officer access.",
										   authorized);
				}
			}
		});
	}

	/** Pure session gate for a queued officer upload; never trust old logins. */
	static boolean currentOfficerCapture(FederationSession state, String account, long generation,
										 FederationBanRegistry.Snapshot snapshot, boolean approved)
	{
		return approved && state.eligibleFor(account, generation) &&
			state.nativeChapter().equals(snapshot.chapter);
	}

	/** User clicked the in-game ban-list Sync button; capture on game thread, POST off-thread. */
	private void syncBanListFromGame()
	{
		if (banUploadInProgress)
		{
			return;
		}
		final String activeAccount = session.account();
		final long activeGeneration = session.generation();
		if (!session.isEligible() || activeAccount.isEmpty())
		{
			banSyncMessage(
				"Verified Holy Empire membership is required before synchronizing bans.");
			return;
		}
		// Both native Owner/Deputy rank and matching verified membership are required.
		if (!FederationInGameBanSyncButton.isOwnerOrDeputy(client))
		{
			banSyncMessage(
				"Only verified Deputy Owners and Owners of the active chapter can sync bans.");
			return;
		}
		final FederationBanRegistry.Snapshot snapshot;
		try
		{
			snapshot = FederationBanWidgetCapture.read(client, java.time.Instant.now());
		}
		catch (RuntimeException ex)
		{
			banSyncMessage("Capture failed: " + ex.getMessage());
			return;
		}
		// A capture must belong to the very chapter verified for this login.
		if (!currentOfficerCapture(session, activeAccount, activeGeneration, snapshot,
								   officerAuthorized))
		{
			banSyncMessage(
				"Ban capture was canceled because the verified chapter or account changed.");
			return;
		}
		// The local preview is temporary; the private server independently authorizes uploads.
		if (panel != null)
		{
			panel.banRegistry().put(snapshot);
		}
		String endpoint = config.banSyncEndpoint();
		String token = currentBanBearer(activeAccount);
		if (!FederationBanUploadClient.acceptedEndpoint(endpoint) || token == null ||
			token.trim().length() < 24)
		{
			banSyncMessage(
				"Captured " + snapshot.names.size() + " banned account(s) from " +
				snapshot.chapter + " locally.\n\nCentral ban synchronization is not available yet; "
				+ "nothing was uploaded. The local capture is temporary and will be lost "
				+ "when RuneLite restarts.");
			return;
		}
		if (scheduler == null || scheduler.isShutdown())
		{
			banSyncMessage("Ban list captured locally. Upload is temporarily unavailable; "
						   + "nothing was uploaded.");
			return;
		}
		banUploadInProgress = true;
		scheduler.execute(() -> {
			String result;
			FederationBanUploadClient.Receipt receipt = null;
			try
			{
				if (!currentOfficerCapture(session, activeAccount, activeGeneration, snapshot,
										   officerAuthorized))
				{
					return;
				}
				receipt = FederationBanUploadClient.sendReceipt(
					snapshot, endpoint, token.trim(), httpClient);
				result = receipt.message;
			}
			catch (Exception ex)
			{
				// No credential, URL or banned account names in logs.
				result = "Ban sync failed: " + ex.getMessage();
			}
			finally
			{
				banUploadInProgress = false;
			}
			FederationBanUploadClient.Receipt successful = receipt;
			if (successful != null && currentOfficerCapture(session,activeAccount,
				activeGeneration,snapshot,officerAuthorized))
			{
				// Acknowledged full replacement is authoritative; never leave
				// stale removed names in the private directory until a reason
				// happens to be saved. Establish a new reminder baseline too.
				banResyncReminder.synced(snapshot);
				banLoginReminder.synced(activeAccount, activeGeneration, snapshot.chapter);
				loadCombinedBans(true);
			}
			if (successful == null || snapshot.names.isEmpty())
			{
				banSyncMessage(result, () -> currentOfficerCapture(session,activeAccount,
					activeGeneration,snapshot,officerAuthorized));
				return;
			}
			javax.swing.SwingUtilities.invokeLater(() -> {
				if (panel != null && currentOfficerCapture(session,activeAccount,
					activeGeneration,snapshot,officerAuthorized))
					promptForBanReason(snapshot,successful,endpoint,activeAccount,
						activeGeneration);
			});
		});
	}

	private volatile boolean banReasonClearInProgress;

	private boolean canClearSavedBanReason(FederationBanDirectoryClient.Entry entry)
	{
		return entry != null && officerAuthorized && session.isEligible() &&
			!banReasonClearInProgress && liveAdminCapability("bans.sync") &&
			entry.chapter.equals(session.nativeChapter()) &&
			(!entry.category.isEmpty() || !entry.reason.isEmpty());
	}

	/** Clear an existing annotation only; the underlying clan ban is untouched. */
	private void clearSavedBanReason(FederationBanDirectoryClient.Entry entry, int revision)
	{
		if (panel == null || !canClearSavedBanReason(entry) ||
			scheduler == null || scheduler.isShutdown())
			return;
		String account = session.account();
		long generation = session.generation();
		String endpoint = config.banSyncEndpoint();
		String bearer = currentBanBearer(account);
		if (!FederationBanUploadClient.acceptedEndpoint(endpoint) ||
			bearer == null || bearer.length() < 24)
		{
			banSyncMessage("Approved officer access is needed to clear a saved reason.");
			return;
		}
		String warning = "Clear the saved category and reason for " + entry.name +
			" in " + entry.chapter + "?\n\n" +
			"The player remains banned. This will not alter the native CC ban list." +
			(entry.discordPosted
				? "\n\nA previously published Servo-Skull notice in #ban-list " +
				  "will remain unchanged."
				: "\n\nNothing will be posted to Discord.");
		if (HolyEmpireDialogs.showConfirmDialog(panel, warning,
			"Clear Saved Ban Reason", javax.swing.JOptionPane.YES_NO_OPTION,
			javax.swing.JOptionPane.WARNING_MESSAGE) != javax.swing.JOptionPane.YES_OPTION)
			return;
		if (!canClearSavedBanReason(entry) || !session.eligibleFor(account, generation))
			return;
		banReasonClearInProgress = true;
		scheduler.execute(() -> {
			String result;
			boolean cleared = false;
			try
			{
				if (!session.eligibleFor(account, generation) ||
					!entry.chapter.equals(session.nativeChapter()) ||
					!officerAuthorized)
					return;
				FederationBanReasonClient.Result response =
					FederationBanReasonClient.clear(entry.chapter, entry.name, revision,
						endpoint, bearer, httpClient);
				result = response.message;
				cleared = true;
			}
			catch (Exception error)
			{
				result = "Ban reason was not cleared: " + error.getMessage();
			}
			finally
			{
				banReasonClearInProgress = false;
			}
			final String message = result;
			final boolean succeeded = cleared;
			javax.swing.SwingUtilities.invokeLater(() -> {
				if (panel == null || !session.eligibleFor(account, generation) ||
					!entry.chapter.equals(session.nativeChapter()) || !officerAuthorized)
					return;
				if (succeeded) loadCombinedBans(true);
				HolyEmpireDialogs.showMessageDialog(panel, message,
					"Clear Saved Ban Reason", succeeded
						? javax.swing.JOptionPane.INFORMATION_MESSAGE
						: javax.swing.JOptionPane.WARNING_MESSAGE);
			});
		});
	}

	/** Post-sync annotations never occur without an explicit officer action. */
	private void promptForBanReason(FederationBanRegistry.Snapshot snapshot,
			FederationBanUploadClient.Receipt receipt, String endpoint,
			String account, long generation)
	{
		if (panel == null || scheduler == null || scheduler.isShutdown() ||
			!currentOfficerCapture(session,account,generation,snapshot,officerAuthorized))
			return;
		FederationBanReasonDialog.Choice selected =
			FederationBanReasonDialog.ask(panel,snapshot,receipt);
		if (selected == null)
			return;
		String credential = currentBanBearer(account);
		if (credential == null || credential.length() < 24)
		{
			banSyncMessage("Officer authorization expired. Reason was not saved.");
			return;
		}
		scheduler.execute(() -> {
			String outcome;
			boolean saved = false;
			try
			{
				if (!currentOfficerCapture(session,account,generation,snapshot,officerAuthorized))
					return;
				FederationBanReasonClient.Result response =
					FederationBanReasonClient.send(snapshot.chapter,selected.rsn,
						selected.category,selected.reason,receipt.revision,
						selected.publish,endpoint,credential,httpClient);
				outcome = response.message;
				saved = true;
			}
			catch (Exception error)
			{
				outcome = "Ban reason was not saved: " + error.getMessage();
			}
			final String message = outcome;
			final boolean reasonSaved = saved;
			javax.swing.SwingUtilities.invokeLater(() -> {
				if (panel == null || !currentOfficerCapture(session,account,generation,
					snapshot,officerAuthorized))
					return;
				HolyEmpireDialogs.showMessageDialog(panel,message,"Holy Empire Ban Reason",
						reasonSaved ? javax.swing.JOptionPane.INFORMATION_MESSAGE
							: javax.swing.JOptionPane.WARNING_MESSAGE);
				if (reasonSaved)
					loadCombinedBans(true);
				if (selected.another)
					promptForBanReason(snapshot,receipt,endpoint,account,generation);
			});
		});
	}

	private void banSyncMessage(String message)
	{
		banSyncMessage(message, () -> true);
	}

	private void banSyncMessage(String message, java.util.function.BooleanSupplier stillCurrent)
	{
		javax.swing.SwingUtilities.invokeLater(() -> {
			if (panel != null && stillCurrent.getAsBoolean())
			{
				HolyEmpireDialogs.showMessageDialog(panel, message, "Holy Empire Ban Sync",
													javax.swing.JOptionPane.INFORMATION_MESSAGE);
			}
		});
	}

	/**
	 * Chatbox menus do not carry a world Player reference. Decorate native
	 * chat-player actions when each entry is created so the label is visible
	 * even when the right-click menu opens on the same client tick.
	 */
	@Subscribe(priority = -1.0f) public void onMenuEntryAdded(MenuEntryAdded event)
	{
		if (client.getGameState() != GameState.LOGGED_IN || !session.isEligible() ||
			HolyEmpirePvpPolicy.suppressPlayerIndicators(client))
		{
			return;
		}
		decorateChatMenuEntry(event.getMenuEntry(), members());
	}

	/** Affiliation as a separate row; keep native social targets untouched. */
	@Subscribe(priority = -1.0f) public void onMenuOpened(MenuOpened event)
	{
		if (client.getGameState() != GameState.LOGGED_IN || !session.isEligible() ||
			HolyEmpirePvpPolicy.suppressPlayerIndicators(client))
		{
			return;
		}
		Map<String, List<String>> lookup = members();
		if (lookup.isEmpty())
		{
			return;
		}
		for (MenuEntry entry : event.getMenuEntries())
		{
			if (!FederationChatMenuTags.isChatPlayerIdentityAction(
				entry.getType(), entry.getParam1(), entry.getOption()))
			{
				continue;
			}
			String key = FederationChatMenuTags.rosterName(
				entry.getTarget(), lookup, priorMenuTagLabels);
			if (key == null)
			{
				continue;
			}
			List<String> chapters = lookup.get(key);
			boolean same = SameChapterVisibility.isSameChapter(lookup.get(currentAccount()), chapters);
			boolean showTag = SameChapterVisibility.showMenuTag(
				config.showClanMenu(), same, config.showSameChapterMenu());
			boolean nativeRank = FederationMenuRankIcons.hasNativeRankIcon(
				entry.getTarget(), renderedRankIconIndexes);
			boolean showRank = SameChapterVisibility.showRankIcon(
				config.showClanRankIcons(), same, config.showSameChapterRankIcons(),
				nativeRank);
			if (!showTag && !showRank)
			{
				return;
			}
			String target = chapterMenuTag(entry.getTarget(), chapters, showTag);
			target = FederationMenuRankIcons.apply(target,
				showRank ? menuRankIcon(key) : -1, renderedRankIconIndexes, showRank);
			client.getMenu().createMenuEntry(-1)
				.setOption("Holy Empire")
				.setTarget(target)
				.setType(net.runelite.api.MenuAction.RUNELITE)
				.setDeprioritized(true)
				.onClick(clicked -> { });
			return;
		}
	}

	private String chapterMenuTag(String existing, List<String> chapters, boolean enabled)
	{
		String canonical = String.join(", ", chapters).replaceAll("[<>\\r\\n]", "");
		String display = ChapterTagNames.affiliation(config, chapters);
		Set<String> known =
			priorMenuTagLabels.computeIfAbsent(canonical, ignored -> new HashSet<>());
		if (known.size() >= 64)
		{
			known.clear();
		}
		known.add(canonical);
		known.add(display);
		return FederationMenuTags.apply(existing, chapters,
										ChapterIndicatorColors.menuColor(config, chapters), enabled,
										display, known);
	}

	private void decorateChatMenuEntry(MenuEntry entry, Map<String, List<String>> lookup)
	{
		if (entry == null || lookup == null || lookup.isEmpty() ||
			!FederationChatMenuTags.isChatPlayerMenu(entry.getType(), entry.getParam1(),
													 entry.getOption()))
		{
			return;
		}
		String old = entry.getTarget();
		String key = FederationChatMenuTags.rosterName(old, lookup, priorMenuTagLabels);
		if (key == null)
		{
			return;
		}
		List<String> chapters = lookup.get(key);
		boolean same = SameChapterVisibility.isSameChapter(lookup.get(currentAccount()), chapters);
		boolean showTag = SameChapterVisibility.showMenuTag(config.showClanMenu(), same,
															config.showSameChapterMenu());
		boolean nativeRank =
			FederationMenuRankIcons.hasNativeRankIcon(old, renderedRankIconIndexes);
		boolean showRank = SameChapterVisibility.showRankIcon(
			config.showClanRankIcons(), same, config.showSameChapterRankIcons(),
			nativeRank);

		String updated = chapterMenuTag(old, chapters, showTag);
		updated = FederationMenuRankIcons.apply(updated, showRank ? menuRankIcon(key) : -1,
												renderedRankIconIndexes, showRank);
		if (updated != null && !updated.equals(old))
		{
			entry.setTarget(updated);
		}
	}

	/** Observe only the native visible Bans page, without uploading the ban list. */
	private void checkForNewNativeBans()
	{
		long now = System.currentTimeMillis();
		if (now < nextBanResyncCheckMillis)
			return;
		nextBanResyncCheckMillis = now + 2500;
		if (client.getGameState() != GameState.LOGGED_IN ||
			!session.isEligible() ||
			!FederationInGameBanSyncButton.isOwnerOrDeputy(client))
		{
			banResyncReminder.reset();
			return;
		}
		net.runelite.api.widgets.Widget frame =
			client.getWidget(FederationInGameBanSyncButton.FRAME);
		if (frame == null || frame.isHidden())
			return;
		try
		{
			FederationBanRegistry.Snapshot observed =
				FederationBanWidgetCapture.read(client, java.time.Instant.now());
			if (banResyncReminder.observe(observed))
				promptBanSync("A new clan ban was detected.");
		}
		catch (RuntimeException unavailable)
		{
			// An empty/rebuilding widget is not evidence of a new ban.
		}
	}

	private void refreshEnemyDirectory()
	{
		try
		{
			enemyClanMembers = EnemyClanDirectory.fetch(httpClient);
		}
		catch (java.io.IOException unavailable)
		{
			// Never use stale names as evidence of enemy-clan membership.
			enemyClanMembers = java.util.Collections.emptySet();
		}
	}

	// Player Indicators decorates menus at default priority. Apply the CC tag last.
	@Subscribe(priority = -1.0f) public void onClientTick(ClientTick e)
	{
		if (inGameBanSyncButton != null)
		{
			inGameBanSyncButton.update(client);
		}
		checkForNewNativeBans();
		if (client.isMenuOpen())
		{
			return;
		}
		// Warn on EVERY world-player right-click, including when no Clan
		// Vexillum is equipped and the native Recruit option is absent.
		// Public ban warnings intentionally exclude current Empire roster
		// members. Only a live, authorized key holder may see their private
		// ban matches, and no chapter/reason is leaked to non-keys.
		FederationBanDirectoryClient.Snapshot recruitBans =
			officerAuthorized && panel != null ? panel.freshRecruitmentBanDirectory() : null;
		boolean pvpSuppressed = HolyEmpirePvpPolicy.suppressPlayerIndicators(client);
		for (MenuEntry menu : client.getMenu().getMenuEntries())
		{
			Player candidate = menu.getPlayer();
			if (candidate == null || candidate.getName() == null)
			{
				continue;
			}
			String name = FederationBanRegistry.validName(candidate.getName());
			if (name == null)
			{
				continue;
			}
			boolean privateMatch = officerAuthorized && recruitBans != null &&
				!FederationRecruitmentGuard.matchingChapters(recruitBans, name).isEmpty();
			boolean publicMatch = session.publicBanWarningMatch(currentAccount(), name);
			boolean enemyMatch = !pvpSuppressed && EnemyClanDirectory.contains(enemyClanMembers, name);
			String updated = HolyEmpirePlayerWarnings.append(menu.getTarget(),
				privateMatch || publicMatch, enemyMatch, config.enemyClanColor());
			if (updated != null && !updated.equals(menu.getTarget()))
			{
				menu.setTarget(updated);
			}
		}
		// Suppress custom chapter tags, rank markers, and enemy-clan warnings in all PvP areas.
		// Recruitment ban warnings above are unaffected.
		if (pvpSuppressed)
		{
			return;
		}
		Map<String, List<String>> lookup = members();
		if (lookup.isEmpty())
		{
			return;
		}
		Player local = client.getLocalPlayer();
		PlayerIndicatorsConfig indicators = configManager.getConfig(PlayerIndicatorsConfig.class);
		boolean nativeMenuColors = indicators != null && indicators.colorPlayerMenu() &&
			EmpireHighlightPriority.playerIndicatorsRunning(pluginManager);
		GuestIndicatorsCompatibility guests = local != null && indicators != null && config.respectGuestIndicators()
			? GuestIndicatorsCompatibility.read(pluginManager, configManager, indicators) : null;
		for (MenuEntry entry : client.getMenu().getMenuEntries())
		{
			// Existing world-player menus carry Player objects, chat menus do
			// not. Keep the original world-menu path and cover chat separately.
			decorateChatMenuEntry(entry, lookup);
			Player p = entry.getPlayer();
			if (p == null || p.getName() == null)
			{
				continue;
			}
			List<String> clans = lookup.get(WomDirectoryClient.normalize(p.getName()));
			if (clans == null || clans.isEmpty())
			{
				continue;
			}
			boolean same = SameChapterVisibility.isSameChapter(lookup.get(currentAccount()), clans);
			boolean showTag = SameChapterVisibility.showMenuTag(config.showClanMenu(), same,
																config.showSameChapterMenu());
			String old = entry.getTarget();
			// Preserve existing native ranks regardless of which chapter the player is in.
			boolean nativeRank =
				FederationMenuRankIcons.hasNativeRankIcon(old, renderedRankIconIndexes);
			boolean showRank = SameChapterVisibility.showRankIcon(
				config.showClanRankIcons(), same, config.showSameChapterRankIcons(),
				nativeRank);
			String updated = chapterMenuTag(old, clans, showTag);
			updated =
				FederationMenuRankIcons.apply(updated, showRank ? menuRankIcon(p.getName()) : -1,
											  renderedRankIconIndexes, showRank);
			if (local != null && local != p && indicators != null)
			{
				boolean nativeParty = runeLiteParty.isInParty() &&
					runeLiteParty.getMemberByDisplayName(p.getName()) != null;
				boolean guestClaim = guests != null && guests.claimsName(p, client.getClanChannel(),
					client.getGuestClanChannel(), local.getTeam(), nativeParty, indicators);
				int category = nativeMenuColors
					? EmpireHighlightPriority.activeCategory(p, local.getTeam(), nativeParty, indicators, false) : 0;
				boolean empireParty = HolyEmpirePartyIndicators.enabled(
					isEmpirePartyMember(local.getName(), p.getName()), nativeMenuColors, indicators, false);
				if (!guestClaim)
				{
					java.awt.Color color = FederationMenuNameColor.winner(config.colorPlayerMenu(),
						config.empireHighlightPriority(), category, empireParty,
						ChapterIndicatorColors.menuColor(config, clans), indicators.getPartyMemberColor());
					updated = FederationMenuNameColor.apply(updated, p.getName(), color);
				}
			}
			if (updated != null && !updated.equals(old))
			{
				entry.setTarget(updated);
			}
		}
	}
}
