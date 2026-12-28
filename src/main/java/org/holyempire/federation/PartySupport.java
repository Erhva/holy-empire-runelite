/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.SpriteID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.hiscore.HiscoreClient;
import net.runelite.client.hiscore.HiscoreResult;
import net.runelite.client.hiscore.HiscoreSkill;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static com.google.common.base.Strings.isNullOrEmpty;
import static com.google.common.base.Strings.nullToEmpty;
import static java.util.Collections.unmodifiableList;
import static org.holyempire.federation.JsonFields.optionalString;
import static org.holyempire.federation.ValidationChecks.rejectIf;

// Related package-private implementations share this compilation unit.
// Each type retains its original class name and class-file identity.

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Opt-in, WOM roster-gated LFG. No Discord, player scans or passive telemetry.
 * RuneLite RSN claims are not cryptographically attested by Jagex. */
final class LfgClient
{
	private static final String ENDPOINT = "https://bans.holyempireosrs.cc/v1/chapter-events/roster-read";
	private static final int MAX_RESPONSE = 96 * 1024;

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	static final class Activity
	{
		final String id;
		final String title;
		final String category;
		final boolean combat;
		final List<String> skills;
		final String raidBase;
		final List<String> modes;
		final String iconKey;
		final boolean raid;

		String raidBase() { return raidBase; }
		String raidTitle() { return title.split(" · ", 2)[0]; }
		String difficulty() { return title.contains(" · ") ? title.split(" · ", 2)[1] : ""; }
		String category() { return category; }
		boolean isQuest() { return "Quests".equals(category); }
		List<String> modes() { return modes; }

		int difficultyOrder()
		{
			String diff = difficulty();
			if ("Entry".equals(diff)) return 0;
			if ("Normal".equals(diff) || diff.isEmpty()) return 1;
			return 2;
		}

		@Override public String toString() { return title; }
	}

	static final List<Activity> ACTIVITIES = loadActivities();

	/** Load the bundled display/activity catalogue; never read remote or user-configurable definitions. */
	private static List<Activity> loadActivities()
	{
		List<Activity> result = new ArrayList<>();
		Set<String> ids = new HashSet<>();
		try
		{
			for (String[] row : BundledTables.rows("lfg-activities.tsv", 8))
			{
				rejectIf(row.length != 8 || !row[0].matches("[a-z0-9_]+") || !ids.add(row[0]), "Invalid LFG activity ID");
				rejectIf(!List.of("Bossing", "Raids", "Minigames", "Quests").contains(row[2]) ||
					!List.of("true", "false").contains(row[3]) || row[1].isEmpty(), "Invalid LFG activity metadata");
				List<String> skills = splitCsv(row[4]);
				skills.forEach(skill -> Skill.valueOf(skill.toUpperCase(Locale.ROOT)));
				var activity = new Activity(row[0], row[1], row[2], Boolean.parseBoolean(row[3]),
					skills, row[5], splitCsv(row[6]), row[7], "Raids".equals(row[2]));
				rejectIf(activity.raid != !activity.modes.isEmpty() || activity.isQuest() != skills.isEmpty(),
					"Invalid LFG activity skills or completion modes");
				result.add(activity);
			}
			rejectIf(result.isEmpty(), "Empty LFG activity catalogue");
		}
		catch (IOException | IllegalArgumentException error)
		{
			throw new ExceptionInInitializerError(error);
		}
		result.sort(java.util.Comparator.comparing(a -> a.title, String.CASE_INSENSITIVE_ORDER));
		return unmodifiableList(result);
	}

	private static List<String> splitCsv(String value)
	{
		return value.isEmpty() ? Collections.emptyList() : List.of(value.split(","));
	}

	static Activity activity(String id)
	{
		for (Activity candidate : ACTIVITIES)
		{
			if (candidate.id.equals(id))
				return candidate;
		}
		return null;
	}

	static final class Member
	{
		final String rsn;
		final String chapter;
		final Map<String, Integer> skills;
		final boolean mine;
		final Integer combatLevel;
		final Integer completions;
		final String completionSource;
		final Map<String,Integer> raidModes;
		final String contactId;
		final String gang;
		Member(String rsn, String chapter, Map<String, Integer> skills, boolean mine,
			   Integer combatLevel, Integer completions, String completionSource, Map<String,Integer> raidModes, String contactId, String gang)
		{
			this.rsn = rsn;
			this.chapter = chapter;
			this.skills = Collections.unmodifiableMap(skills);
			this.mine = mine;
			this.combatLevel = combatLevel;
			this.completions = completions;
			this.completionSource = completionSource;
			this.raidModes = Collections.unmodifiableMap(raidModes);
			this.contactId = nullToEmpty(contactId);
			this.gang = nullToEmpty(gang);
		}

		String skillSummary(Activity activity)
		{
			var text = new StringBuilder();
			for (String name : activity.skills)
			{
				Integer level = skills.get(name);
				if (level != null)
				{
					if (text.length() != 0) text.append(" · ");
					text.append(name).append(' ').append(level);
				}
			}
			return text.toString();
		}
	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class PartyMemberSummary
	{
		final String name;
		final String chapter;
		final Integer combat;
		final Integer primarySkill;
		final boolean leader;


	}

	static final class ActiveParty
	{
		final String id;
		final String leader;
		final String activity;
		final boolean mine;
		final boolean requested;
		final List<PartyMemberSummary> members;

		ActiveParty(String id, String leader, String activity, boolean mine, boolean requested, List<PartyMemberSummary> members)
		{
			this.id = id;
			this.leader = leader;
			this.activity = activity;
			this.mine = mine;
			this.requested = requested;
			this.members = unmodifiableList(members);
		}
	}

	static final class Snapshot
	{
		final Activity activity;
		final List<Member> members;
		List<ActiveParty> parties = Collections.emptyList();
		JsonObject counts;
		Set<String> joinedIds;
		Snapshot(Activity activity, List<Member> members)
		{
			this.activity = activity;
			this.members = unmodifiableList(members);
		}

		boolean joined()
		{
			for (Member member : members)
			{
				if (member.mine) return true;
			}
			return false;
		}
	}

	static Map<String, Integer> skillLevels(Client client, Activity activity)
	{
		Map<String, Integer> result = new LinkedHashMap<>();
		for (String name : activity.skills)
		{
			Skill skill = Skill.valueOf(name.toUpperCase(Locale.ROOT));
			int level = client.getRealSkillLevel(skill);
			result.put(name, Math.max(1, Math.min(99, level)));
		}
		return Collections.unmodifiableMap(result);
	}

	static JsonObject postEnvelope(String key, JsonObject form, OkHttpClient http) throws IOException
	{
		// The deployed tunnel permits this existing route; the explicit envelope
		// is handled only by LFG and never authorizes private chapter events.
		var envelope = new JsonObject();
		envelope.add(key, form);
		byte[] data = envelope.toString().getBytes(StandardCharsets.UTF_8);
		rejectIf(data.length > 4096, "Looking for Group request too large");
		OkHttpClient bounded = BoundedHttp.client(http, 3, 4);
		Request request = new Request.Builder().url(ENDPOINT)
			.header("Accept", "application/json")
			.post(BoundedHttp.jsonBody(data)).build();
		try (Response response = bounded.newCall(request).execute())
		{
			if (response.code() != 200)
			{
				ResponseBody error=response.body();
				if(error!=null)
				{
					try(InputStream stream=error.byteStream())
					{
						byte[] raw=stream.readNBytes(2049);
						if(raw.length<=2048)
						{
							JsonObject detail=JsonFields.parseObject(raw);
							String msg=detail.get("error").getAsString();
							if(msg.length()<=240 && !msg.contains("\n"))
								throw new IOException(msg);
						}
					} catch(RuntimeException malformed) { /* use HTTP status below */ }
				}
				throw new IOException("Service returned HTTP " + response.code());
			}
			byte[] bytes = BoundedHttp.read(response.body(), MAX_RESPONSE,
				"LFG response unavailable", "LFG response too large");
			try
			{
				return JsonFields.parseObject(bytes);
			}
			catch (RuntimeException malformed)
			{
				throw new IOException("Invalid LFG response", malformed);
			}
		}
	}

	static Snapshot request(Activity activity, String action, String rsn, Map<String, Integer> levels,
							String chapterHint, String clientKey, Integer combatLevel,
							Integer completions, String completionSource, Map<String,Integer> raidModes, OkHttpClient http) throws IOException
	{
		return request(activity, action, rsn, levels, chapterHint, clientKey, combatLevel, completions, completionSource, raidModes, null, http);
	}

	static Snapshot request(Activity activity, String action, String rsn, Map<String, Integer> levels,
							String chapterHint, String clientKey, Integer combatLevel,
							Integer completions, String completionSource, Map<String,Integer> raidModes, String gang, OkHttpClient http) throws IOException
	{
		rejectIf(activity == null || !Arrays.asList("list", "join", "leave").contains(action), "Unknown Looking for Group action");
		var form = new JsonObject();
		form.addProperty("action", action);
		form.addProperty("activity", activity.id);
		addIdentity(form, rsn, clientKey);
		if ("join".equals(action) && !isNullOrEmpty(gang))
			form.addProperty("gang", gang);
		if ("join".equals(action))
		{
			rejectIf(levels == null || !levels.keySet().equals(
					new HashSet<>(activity.skills)), "Your RuneScape skills are unavailable");
			var attributes = new JsonObject();
			for (String skill : activity.skills)
			{
				Integer value = levels.get(skill);
				rejectIf(value == null || value < 1 || value > 99, "Invalid LFG skill level");
				attributes.addProperty(skill, value);
			}
			form.add("skills", attributes);
			form.addProperty("private_on", false);
			form.addProperty("plugin_chat", true);
			if (activity.combat && combatLevel != null) form.addProperty("combat_level", combatLevel);
			if (activity.raid && completions != null)
			{
				form.addProperty("raid_completions", completions);
				form.addProperty("raid_count_source", completionSource);
				if (raidModes != null)
				{
					var modes = new JsonObject();
					raidModes.forEach(modes::addProperty);
					form.add("raid_modes", modes);
				}
			}
			// This is a display hint only: the server picks a chapter from WOM.
			form.addProperty("chapter_hint", nullToEmpty(chapterHint));
		}
		return parse(activity, postEnvelope("lfg_request", form, http));
	}

	static void lifecycle(String action, String rsn, String clientKey, OkHttpClient http)
		throws IOException
	{
		rejectIf(!"heartbeat".equals(action) && !"leave_all".equals(action), "Unknown Looking for Group lifecycle action");
		var form = new JsonObject();
		form.addProperty("action", action);
		addIdentity(form, rsn, clientKey);
		JsonObject result = postEnvelope("lfg_request", form, http);
		rejectIf(("heartbeat".equals(action) && !result.has("alive")) ||
			("leave_all".equals(action) && !result.has("left")), "Invalid LFG lifecycle acknowledgment");
	}

	static void addIdentity(JsonObject form, String rsn, String clientKey)
		throws IOException
	{
		rejectIf(BanRegistry.validName(rsn) == null ||
			clientKey == null || !clientKey.matches("[0-9a-f]{64}"), "An eligible RuneScape session is required");
		form.addProperty("rsn", rsn);
		form.addProperty("client_key", clientKey);
	}

	private static Integer optionalInt(JsonObject member, String key, int min, int max) throws IOException
	{
		if (!member.has(key) || member.get(key).isJsonNull()) return null;
		int value = member.get(key).getAsInt();
		if (value < min || value > max) throw new IOException("Invalid LFG " + key);
		return value;
	}

	static Snapshot parse(Activity activity, JsonObject payload) throws IOException
	{
		rejectIf(activity == null || payload == null || !payload.has("activity") ||
			!activity.id.equals(payload.get("activity").getAsString()) ||
			!payload.has("members") || !payload.get("members").isJsonArray(), "Unexpected LFG activity response");
		JsonArray records = payload.getAsJsonArray("members");
		rejectIf(records.size() > 250, "LFG list too large");
		List<Member> result = new ArrayList<>();
		for (JsonElement record : records)
		{
			JsonObject member = record.getAsJsonObject();
			String name = member.get("rsn").getAsString();
			String chapter = member.get("chapter").getAsString();
			rejectIf(BanRegistry.validName(name) == null ||
				!chapter.matches("[A-Za-z0-9][A-Za-z0-9 -]{0,79}"), "Invalid LFG member");
			JsonObject skills = member.getAsJsonObject("skills");
			rejectIf(skills == null || !skills.keySet().containsAll(activity.skills), "Invalid LFG skill list");
			Map<String, Integer> levels = new LinkedHashMap<>();
			for (String skill : activity.skills)
			{
				int level = skills.get(skill).getAsInt();
				rejectIf(level < 1 || level > 99, "Invalid LFG skill level");
				levels.put(skill, level);
			}
			Map<String,Integer> modes = new LinkedHashMap<>();
			if (member.has("raid_modes") && member.get("raid_modes").isJsonObject())
			{
				JsonObject modeObject=member.getAsJsonObject("raid_modes");
				for (String mode:activity.modes())
				{
					Integer count=optionalInt(modeObject,mode,0,10000000);
					if(count!=null) modes.put(mode,count);
				}
			}
			String contact=member.has("contact_id")?member.get("contact_id").getAsString():"";
			if(!contact.matches("[0-9a-f]{32}")) contact="";
			boolean mine = member.get("mine").getAsBoolean();
			String memberGang = optionalString(member, "gang", "");
			result.add(new Member(name, chapter,
				Collections.unmodifiableMap(levels), mine,
				activity.combat ? optionalInt(member, "combat_level", 3, 126) : null,
				activity.raid ? optionalInt(member, "raid_completions", 0, 10000000) : null,
				optionalString(member, "raid_count_source", ""), modes, contact, memberGang));
		}
		Snapshot snap=new Snapshot(activity,result);
		if(payload.has("parties")&&payload.get("parties").isJsonArray())
		{
			List<ActiveParty> activeParties=new ArrayList<>();
			for (JsonElement el : payload.getAsJsonArray("parties"))
			{
				if(!el.isJsonObject())continue;
				JsonObject po=el.getAsJsonObject();
				String pid=optionalString(po, "id", "");
				String leader=optionalString(po, "leader", "");
				String act=po.has("activity")&&!po.get("activity").isJsonNull()?po.get("activity").getAsString():activity.id;
				boolean mine=JsonFields.flag(po, "mine");
				boolean requested=JsonFields.flag(po, "requested");
				List<PartyMemberSummary> pMembers=new ArrayList<>();
				if(po.has("members")&&po.get("members").isJsonArray())
				{
					for (JsonElement mel : po.getAsJsonArray("members"))
					{
						if(!mel.isJsonObject())continue;
						JsonObject mo=mel.getAsJsonObject();
						String mname=optionalString(mo, "name", "");
						String mchap=optionalString(mo, "chapter", "Guest");
						Integer mcb=mo.has("combat")&&!mo.get("combat").isJsonNull()?mo.get("combat").getAsInt():null;
						Integer mps=mo.has("primary_skill")&&!mo.get("primary_skill").isJsonNull()?mo.get("primary_skill").getAsInt():null;
						boolean mlead=JsonFields.flag(mo, "leader");
						pMembers.add(new PartyMemberSummary(mname,mchap,mcb,mps,mlead));
					}
				}
				if(!pid.isEmpty()&&!pMembers.isEmpty())
				{
					activeParties.add(new ActiveParty(pid,leader,act,mine,requested,pMembers));
				}
			}
			snap.parties=unmodifiableList(activeParties);
		}
		if (payload.has("counts") && payload.has("joined"))
		{
			snap.counts=payload.getAsJsonObject("counts");
			snap.joinedIds=new HashSet<>();
			for(JsonElement id:payload.getAsJsonArray("joined"))if(activity(id.getAsString())!=null)snap.joinedIds.add(id.getAsString());
		}
		return snap;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

final class LfgRaidCounts
{
	static final class Count
	{
		final int value;
		final String source;
		final Map<String, Integer> modes;


		Count(int value, String source, Map<String, Integer> modes)
		{
			this.value = value;
			this.source = source;
			this.modes = Collections.unmodifiableMap(new LinkedHashMap<>(modes));
		}
	}

	private final Map<String, Count> collection = new HashMap<>();
	private String account = "";
	private static final Pattern TOTAL =
		Pattern.compile("(?i)\\btotal\\s+(?:completions?|clears?|kill count)\\s*:\\s*([0-9,]+)");
	private static final Pattern COUNT =
		Pattern.compile("(?i)^([^:\\n]*?(?:completions?|clears?|kill count))\\s*:\\s*([0-9,]+)\\s*$");

	void observe(Client client, String current)
	{
		if (!account.equals(current))
		{
			account = current;
			collection.clear();
		}
		if (current.isEmpty())
			return;
		Widget header = client.getWidget(InterfaceID.Collection.HEADER_TEXT);
		if (header == null || header.isHidden())
			return;
		var text = new StringBuilder();
		append(header, text, 0);
		for (LfgClient.Activity a : LfgClient.ACTIVITIES)
		{
			if (a.raid)
			{
				Count c = parse(a, title(text.toString()), text.toString());
				if (c != null)
					collection.put(a.raidBase(), c);
			}
		}
	}

	private static void append(Widget w, StringBuilder text, int depth)
	{
		if (w == null || w.isHidden() || depth > 3)
			return;
		String s = w.getText();
		if (!isNullOrEmpty(s))
			text.append(s).append('\n');
		Widget[] children = w.getDynamicChildren();
		if (children != null)
		{
			for (Widget child : children)
				append(child, text, depth + 1);
		}
	}

	private static String clean(String s)
	{
		return s.replaceAll("(?i)<br\\s*/?>", "\n")
			.replaceAll("<[^>]+>", "")
			.replace('\u00a0', ' ');
	}

	private static String title(String s)
	{
		for (String line : clean(s).split("\\R"))
		{
			if (!line.trim().isEmpty())
				return line.trim();
		}
		return "";
	}

	static Count parse(LfgClient.Activity activity, String title, String raw)
	{
		if (!activity.raid || !activity.raidTitle().equalsIgnoreCase(title.trim()))
			return null;
		String text = clean(raw);
		try
		{
			Matcher total = TOTAL.matcher(text);
			Integer all = total.find() ? Integer.parseInt(total.group(1).replace(",", "")) : null;
			Map<String, Integer> modes = new LinkedHashMap<>();
			for (String line : text.split("\\R"))
			{
				Matcher m = COUNT.matcher(line.trim());
				if (!m.matches())
					continue;
				String label = m.group(1).trim().toLowerCase(Locale.ROOT);
				if (label.contains("total"))
					continue;
				String mode = label.contains("entry") || label.contains("story") ? "entry"
					: label.contains("challenge") ? "cm"
					: label.contains("expert") ? "expert"
					: label.contains("hard") ? "hard" : "normal";
				if (activity.modes().contains(mode))
					modes.put(mode, Integer.parseInt(m.group(2).replace(",", "")));
			}
			if (all != null && activity.modes().size() == 1 && modes.isEmpty())
				modes.put("normal", all);
			if (modes.isEmpty() && all == null)
				return null;
			long sum = 0;
			for (int v : modes.values())
				sum += v;
			long result = all != null ? all : sum;
			return result <= 10000000 ? new Count((int) result, "collection_log", modes) : null;
		}
		catch (NumberFormatException e)
		{
			return null;
		}
	}

	Count cached(String current, String activity)
	{
		return account.equals(current) ? collection.get(activity) : null;
	}

	static Count hiscores(HiscoreClient client, String rsn, String activity)
	{
		HiscoreSkill[] modes;
		switch (activity)
		{
			case "chambers_of_xeric":
				modes = new HiscoreSkill[] {
					HiscoreSkill.CHAMBERS_OF_XERIC,
					HiscoreSkill.CHAMBERS_OF_XERIC_CHALLENGE_MODE
				};
				break;
			case "theatre_of_blood":
				modes = new HiscoreSkill[] {
					HiscoreSkill.THEATRE_OF_BLOOD,
					HiscoreSkill.THEATRE_OF_BLOOD_HARD_MODE
				};
				break;
			case "tombs_of_amascut":
				modes = new HiscoreSkill[] {
					HiscoreSkill.TOMBS_OF_AMASCUT,
					HiscoreSkill.TOMBS_OF_AMASCUT_EXPERT
				};
				break;
			case "the_fractured_archive":
				modes = new HiscoreSkill[] {
					HiscoreSkill.THE_FRACTURED_ARCHIVE
				};
				break;
			default:
				return null;
		}
		try
		{
			HiscoreResult result = client.lookup(rsn);
			if (result == null)
				return null;
			int total = 0;
			int ranked = 0;
			Map<String, Integer> counts = new LinkedHashMap<>();
			for (HiscoreSkill mode : modes)
			{
				net.runelite.client.hiscore.Skill value = result.getSkill(mode);
				if (value != null && value.getLevel() >= 0)
				{
					total += value.getLevel();
					ranked++;
					String id = mode == HiscoreSkill.CHAMBERS_OF_XERIC_CHALLENGE_MODE ? "cm"
						: mode == HiscoreSkill.THEATRE_OF_BLOOD_HARD_MODE ? "hard"
						: mode == HiscoreSkill.TOMBS_OF_AMASCUT_EXPERT ? "expert" : "normal";
					counts.put(id, value.getLevel());
				}
			}
			return ranked > 0 && total >= 0 && total <= 10000000
				? new Count(total, "hiscores", counts) : null;
		}
		catch (java.io.IOException | RuntimeException unavailable)
		{
			return null;
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Client-side activity requirement checks for LFG listings. */
final class LfgRequirements
{
	private LfgRequirements()
	{
	}

	static List<String> missingRequirements(Client client, String activityId)
	{
		if (client == null || isNullOrEmpty(activityId))
			return Collections.emptyList();
		List<String> missing = new ArrayList<>();
		Player local = client.getLocalPlayer();
		int combatLevel = local == null ? 0 : local.getCombatLevel();
		switch (activityId)
		{
			case "zalcano":
				requireQuestFinished(client, Quest.SONG_OF_THE_ELVES, "Song of the Elves completed", missing);
				break;
			case "wintertodt":
				requireSkill(client, Skill.FIREMAKING, 50, "50 Firemaking", missing);
				break;
			case "guardians_of_the_rift":
				requireQuestFinished(client, Quest.TEMPLE_OF_THE_EYE, "Temple of the Eye completed", missing);
				break;
			case "volcanic_mine":
				requireQuestFinished(client, Quest.BONE_VOYAGE, "Bone Voyage completed", missing);
				requireSkill(client, Skill.MINING, 50, "50 Mining", missing);
				break;
			case "tempoross":
				requireSkill(client, Skill.FISHING, 35, "35 Fishing", missing);
				break;
			case "pest_control":
				if (combatLevel < 40)
					missing.add("40 Combat Level");
				break;
			case "the_fractured_archive":
				requireQuestFinished(client, Quest.WHILE_GUTHIX_SLEEPS, "While Guthix Sleeps completed", missing);
				break;
			case "theatre_of_blood":
			case "theatre_of_blood_entry":
			case "theatre_of_blood_hard":
			case "nightmare":
				requireQuestFinished(client, Quest.PRIEST_IN_PERIL, "Priest in Peril completed", missing);
				break;
			case "tombs_of_amascut":
			case "tombs_of_amascut_entry":
			case "tombs_of_amascut_expert":
				requireQuestFinished(client, Quest.BENEATH_CURSED_SANDS, "Beneath Cursed Sands completed", missing);
				break;
			case "chambers_of_xeric":
			case "chambers_of_xeric_cm":
				requireQuestFinished(client, Quest.CLIENT_OF_KOUREND, "Client of Kourend completed", missing);
				break;
			case "yama":
				requireQuestFinished(client, Quest.A_KINGDOM_DIVIDED, "A Kingdom Divided completed", missing);
				break;
			case "callisto":
			case "venenatis":
				if (client.getVarbitValue(VarbitID.WILDERNESS_DIARY_MEDIUM_COMPLETE) < 1)
					missing.add("Medium Wilderness Diary completed");
				break;
			case "nex":
				requireQuestFinished(client, Quest.THE_FROZEN_DOOR, "The Frozen Door completed", missing);
				break;
			case "hueycoatl":
				requireQuestFinished(client, Quest.CHILDREN_OF_THE_SUN, "Children of the Sun completed", missing);
				break;
			case "gwd_kree_arra":
				checkGwdCommon(client, missing, true);
				requireSkill(client, Skill.RANGED, 70, "70 Ranged", missing);
				break;
			case "gwd_zilyana":
				checkGwdCommon(client, missing, false);
				requireSkill(client, Skill.AGILITY, 70, "70 Agility", missing);
				break;
			case "gwd_graardor":
				checkGwdCommon(client, missing, false);
				requireSkill(client, Skill.STRENGTH, 70, "70 Strength", missing);
				break;
			case "gwd_kril_tsutsaroth":
				checkGwdCommon(client, missing, true);
				requireSkill(client, Skill.HITPOINTS, 70, "70 Hitpoints", missing);
				break;
			case "heroes_quest":
				requireQuestFinished(client, Quest.SHIELD_OF_ARRAV, "Shield of Arrav completed", missing);
				requireQuestFinished(client, Quest.LOST_CITY, "Lost City completed", missing);
				requireQuestFinished(client, Quest.MERLINS_CRYSTAL, "Merlin's Crystal completed", missing);
				requireQuestFinished(client, Quest.DRAGON_SLAYER_I, "Dragon Slayer I completed", missing);
				requireQuestStarted(client, Quest.HEROES_QUEST, "Heroes' Quest started", missing);
				break;
			case "shield_of_arrav":
				requireQuestStarted(client, Quest.SHIELD_OF_ARRAV, "Shield of Arrav started", missing);
				break;
			default:
				break;
		}
		return missing;
	}

	static String formatMissing(List<String> missing)
	{
		if (missing == null || missing.isEmpty())
			return "";
		return "Requirements not met:\n" + String.join("\n", missing);
	}

	private static void checkGwdCommon(Client client, List<String> missing, boolean includeStrOrAgi)
	{
		boolean trollAccess = Quest.TROLL_STRONGHOLD.getState(client) == QuestState.FINISHED
			|| client.getVarpValue(VarPlayerID.TROLL_QUEST) >= 30;
		boolean easyCa = client.getVarbitValue(VarbitID.CA_TIER_STATUS_EASY) >= 1
			|| client.getVarbitValue(VarbitID.CA_TIER_STATUS_MEDIUM) >= 1
			|| client.getVarbitValue(VarbitID.CA_TIER_STATUS_HARD) >= 1
			|| client.getVarbitValue(VarbitID.CA_TIER_STATUS_ELITE) >= 1
			|| client.getVarbitValue(VarbitID.CA_TIER_STATUS_MASTER) >= 1
			|| client.getVarbitValue(VarbitID.CA_TIER_STATUS_GRANDMASTER) >= 1;
		if (!trollAccess && !easyCa)
			missing.add("Troll Stronghold (Partial Completion) or Easy Combat Achievements");
		if (includeStrOrAgi)
		{
			int str = client.getRealSkillLevel(Skill.STRENGTH);
			int agi = client.getRealSkillLevel(Skill.AGILITY);
			if (str < 60 && agi < 60)
				missing.add("60 Strength or 60 Agility");
		}
	}

	private static void requireQuestFinished(Client client, Quest quest, String label, List<String> missing)
	{
		if (quest.getState(client) != QuestState.FINISHED)
			missing.add(label);
	}

	private static void requireQuestStarted(Client client, Quest quest, String label, List<String> missing)
	{
		if (quest.getState(client) == QuestState.NOT_STARTED)
			missing.add(label);
	}

	private static void requireSkill(Client client, Skill skill, int minLevel, String label, List<String> missing)
	{
		if (client.getRealSkillLevel(skill) < minLevel)
			missing.add(label);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

final class EmpirePartyClient
{
	static final class Person
	{
		final String id, name, chapter, activity, requirementWarning;
		final boolean mine, leader;
		final int memberCount;
		final int combat;
		final Map<String, Integer> skills;
		JsonObject state = new JsonObject();

		Person(String id, String name, boolean mine, boolean leader, String chapter, String activity,
			   int memberCount, int combat, Map<String, Integer> skills, String requirementWarning)
		{
			this.id = id;
			this.name = name;
			this.mine = mine;
			this.leader = leader;
			this.chapter = isNullOrEmpty(chapter) ? "Guest" : chapter;
			this.activity = nullToEmpty(activity);
			this.memberCount = Math.max(0, memberCount);
			this.combat = Math.max(0, combat);
			this.skills = skills == null ? Collections.emptyMap() : Collections.unmodifiableMap(new LinkedHashMap<>(skills));
			this.requirementWarning = nullToEmpty(requirementWarning).trim();
		}
	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class ChatLine
	{
		final long id;
		final String name, text;
		final boolean mine;


	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Message
	{
		final long id;
		final String contact, name, text;
		final boolean mine;


	}

	static final class Snapshot
	{
		final String code;
		final String activity;
		final List<Person> members, invites, joinRequests;
		final List<Message> messages;
		final String signature;
		JsonObject counts = new JsonObject();
		Set<String> joined = new HashSet<>();
		List<String> chat = new ArrayList<>();
		List<ChatLine> chatLines = new ArrayList<>();

		Snapshot(String code, String activity, List<Person> members, List<Person> invites,
				 List<Person> joinRequests, List<Message> messages, String signature)
		{
			this.code = code;
			this.activity = nullToEmpty(activity);
			this.members = Collections.unmodifiableList(members);
			this.invites = Collections.unmodifiableList(invites);
			this.joinRequests = Collections.unmodifiableList(joinRequests);
			this.messages = Collections.unmodifiableList(messages);
			this.signature = signature;
		}

		boolean inParty() { return !code.isEmpty(); }
		boolean leader() { return members.stream().anyMatch(p -> p.mine && p.leader); }
		int totalPendingCount() { return invites.size() + joinRequests.size(); }
	}

	private static void addSkills(JsonObject form, Map<String, Integer> skills)
	{
		if (skills != null && !skills.isEmpty())
		{
			var payload = new JsonObject();
			skills.forEach(payload::addProperty);
			form.add("skills", payload);
		}
	}

	static Snapshot call(String action, String value, String text, String rsn, String key, OkHttpClient http) throws IOException
	{
		return call(action, value, text, rsn, key, http, null, null, 0, "");
	}

	static Snapshot call(String action, String value, String text, String rsn, String key, OkHttpClient http,
						 JsonObject state, Map<String, Integer> skillsPayload, int combatLevel,
						 String requirementWarning) throws IOException
	{
		var form = new JsonObject();
		form.addProperty("action", action);
		LfgClient.addIdentity(form, rsn, key);
		switch (action)
		{
			case "join": form.addProperty("code", value); break;
			case "set_activity": form.addProperty("activity", nullToEmpty(value)); break;
			case "request_join":
				form.addProperty("party", value);
				if (combatLevel > 0) form.addProperty("combat", combatLevel);
				addSkills(form, skillsPayload);
				if (requirementWarning != null && !requirementWarning.trim().isEmpty())
				{
					String trimmed = requirementWarning.trim();
					form.addProperty("requirement_warning", trimmed.length() > 300 ? trimmed.substring(0, 300) : trimmed);
				}
				break;
			case "accept_request": case "decline_request":
				form.addProperty("request", value);
				break;
			case "invite":
				form.addProperty("target", value);
				if (!isNullOrEmpty(text)) form.addProperty("activity", text);
				addSkills(form, skillsPayload);
				break;
			case "kick": case "block": form.addProperty("target", value); break;
			case "accept": case "decline": form.addProperty("invite", value); break;
			case "message": form.addProperty("target", value); form.addProperty("text", text); break;
			case "party_chat": form.addProperty("text", text); break;
			case "poll": if (state != null) form.add("state", state); break;
			case "create": case "leave": case "disconnect": break;
			default: throw new IOException("Unknown party action");
		}
		return parse(LfgClient.postEnvelope("party_request", form, http));
	}

	static Snapshot parse(JsonObject root) throws IOException
	{
		try
		{
			String code = "";
			String activity = "";
			List<String> chat = new ArrayList<>();
			List<ChatLine> chatLines = new ArrayList<>();
			List<Person> members = new ArrayList<>(), invites = new ArrayList<>(), joinRequests = new ArrayList<>();
			List<Message> messages = new ArrayList<>();
			JsonElement p = root.get("party");
			if (p != null && !p.isJsonNull())
			{
				JsonObject party = p.getAsJsonObject();
				code = party.get("code").getAsString();
				if (!code.matches("[1-9][0-9]{4}")) throw new IOException("Invalid party code");
				if (party.has("activity") && !party.get("activity").isJsonNull())
					activity = party.get("activity").getAsString();
				JsonArray rows = party.getAsJsonArray("members");
				rejectIf(rows.size() > 12, "Invalid party size");
				for (JsonElement row : rows)
				{
					JsonObject m = row.getAsJsonObject();
					String chap = JsonFields.optionalString(m, "chapter", "Guest");
					var person = new Person(id(m, "id"), name(m), m.get("mine").getAsBoolean(), m.get("leader").getAsBoolean(), chap, "", 0, 0, Collections.emptyMap(), "");
					if (m.has("state")) person.state = m.getAsJsonObject("state");
					members.add(person);
				}
				if (party.has("chat"))
				{
					for (JsonElement line : party.getAsJsonArray("chat"))
					{
						JsonObject m = line.getAsJsonObject();
						String senderName = name(m);
						String text = m.get("text").getAsString();
						long cid = m.has("id") ? m.get("id").getAsLong() : 0L;
						boolean mine = JsonFields.flag(m, "mine");
						chat.add(senderName + ": " + text);
						chatLines.add(new ChatLine(cid, senderName, text, mine));
					}
				}
			}
			JsonArray invitationRows = root.getAsJsonArray("invites");
			JsonArray messageRows = root.getAsJsonArray("messages");
			rejectIf(invitationRows.size() > 30 || messageRows.size() > 50, "Party response too large");
			for (JsonElement row : invitationRows)
			{
				JsonObject i = row.getAsJsonObject();
				String act = JsonFields.optionalString(i, "activity", "");
				int memberCount = JsonFields.optionalInt(i, "member_count", 1);
				Map<String, Integer> invSkills = new LinkedHashMap<>();
				if (i.has("skills") && i.get("skills").isJsonObject())
				{
					for (Map.Entry<String, JsonElement> e : i.getAsJsonObject("skills").entrySet())
						invSkills.put(e.getKey(), e.getValue().getAsInt());
				}
				invites.add(new Person(id(i, "id"), name(i), false, false, "", act, memberCount, 0, invSkills, ""));
			}
			JsonArray reqRows = root.has("join_requests") && root.get("join_requests").isJsonArray()
				? root.getAsJsonArray("join_requests") : new JsonArray();
			for (JsonElement row : reqRows)
			{
				JsonObject r = row.getAsJsonObject();
				String act = JsonFields.optionalString(r, "activity", "");
				int cb = JsonFields.optionalInt(r, "combat", 0);
				Map<String, Integer> reqSkills = new LinkedHashMap<>();
				if (r.has("skills") && r.get("skills").isJsonObject())
				{
					for (Map.Entry<String, JsonElement> e : r.getAsJsonObject("skills").entrySet())
						reqSkills.put(e.getKey(), e.getValue().getAsInt());
				}
				String reqWarn = JsonFields.optionalString(r, "requirement_warning", "");
				if (reqWarn.length() > 300) reqWarn = reqWarn.substring(0, 300);
				joinRequests.add(new Person(id(r, "id"), name(r), false, false, "", act, 0, cb, reqSkills, reqWarn));
			}
			for (JsonElement row : messageRows)
			{
				JsonObject m = row.getAsJsonObject();
				String text = m.get("text").getAsString();
				rejectIf(text.length() > 600, "Invalid message");
				messages.add(new Message(m.get("id").getAsLong(), id(m, "contact"), name(m), text, m.get("mine").getAsBoolean()));
			}
			var partySigObj = new JsonObject();
			if (p != null && !p.isJsonNull()) partySigObj.add("party", p);
			partySigObj.add("invites", invitationRows);
			partySigObj.add("join_requests", reqRows);
			var snap = new Snapshot(code, activity, members, invites, joinRequests, messages, partySigObj.toString());
			snap.chat = chat;
			snap.chatLines = chatLines;
			if (root.has("counts")) snap.counts = root.getAsJsonObject("counts");
			if (root.has("joined")) for (JsonElement id : root.getAsJsonArray("joined")) snap.joined.add(id.getAsString());
			return snap;
		}
		catch (RuntimeException e)
		{
			throw new IOException("Invalid party response", e);
		}
	}

	static String id(JsonObject o, String field) throws IOException
	{
		String value = o.get(field).getAsString();
		if (!value.matches("[0-9a-f]{32}")) throw new IOException("Invalid party contact");
		return value;
	}

	static String name(JsonObject o) throws IOException
	{
		String value = o.get("name").getAsString();
		rejectIf(BanRegistry.validName(value) == null, "Invalid member name");
		return value;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** The party prayer display order, sprites and unlock requirements share one definition. */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
enum PartyPrayer
{
	THICK_SKIN(1, SpriteID.PRAYER_THICK_SKIN, SpriteID.PRAYER_THICK_SKIN_DISABLED),
	BURST_OF_STRENGTH(4, SpriteID.PRAYER_BURST_OF_STRENGTH, SpriteID.PRAYER_BURST_OF_STRENGTH_DISABLED),
	CLARITY_OF_THOUGHT(7, SpriteID.PRAYER_CLARITY_OF_THOUGHT, SpriteID.PRAYER_CLARITY_OF_THOUGHT_DISABLED),
	SHARP_EYE(8, SpriteID.PRAYER_SHARP_EYE, SpriteID.PRAYER_SHARP_EYE_DISABLED),
	MYSTIC_WILL(9, SpriteID.PRAYER_MYSTIC_WILL, SpriteID.PRAYER_MYSTIC_WILL_DISABLED),
	ROCK_SKIN(10, SpriteID.PRAYER_ROCK_SKIN, SpriteID.PRAYER_ROCK_SKIN_DISABLED),
	SUPERHUMAN_STRENGTH(13, SpriteID.PRAYER_SUPERHUMAN_STRENGTH, SpriteID.PRAYER_SUPERHUMAN_STRENGTH_DISABLED),
	IMPROVED_REFLEXES(16, SpriteID.PRAYER_IMPROVED_REFLEXES, SpriteID.PRAYER_IMPROVED_REFLEXES_DISABLED),
	RAPID_RESTORE(19, SpriteID.PRAYER_RAPID_RESTORE, SpriteID.PRAYER_RAPID_RESTORE_DISABLED),
	RAPID_HEAL(22, SpriteID.PRAYER_RAPID_HEAL, SpriteID.PRAYER_RAPID_HEAL_DISABLED),
	PROTECT_ITEM(25, SpriteID.PRAYER_PROTECT_ITEM, SpriteID.PRAYER_PROTECT_ITEM_DISABLED),
	HAWK_EYE(26, SpriteID.PRAYER_HAWK_EYE, SpriteID.PRAYER_HAWK_EYE_DISABLED),
	MYSTIC_LORE(27, SpriteID.PRAYER_MYSTIC_LORE, SpriteID.PRAYER_MYSTIC_LORE_DISABLED),
	STEEL_SKIN(28, SpriteID.PRAYER_STEEL_SKIN, SpriteID.PRAYER_STEEL_SKIN_DISABLED),
	ULTIMATE_STRENGTH(31, SpriteID.PRAYER_ULTIMATE_STRENGTH, SpriteID.PRAYER_ULTIMATE_STRENGTH_DISABLED),
	INCREDIBLE_REFLEXES(34, SpriteID.PRAYER_INCREDIBLE_REFLEXES, SpriteID.PRAYER_INCREDIBLE_REFLEXES_DISABLED),
	PROTECT_FROM_MAGIC(37, SpriteID.PRAYER_PROTECT_FROM_MAGIC, SpriteID.PRAYER_PROTECT_FROM_MAGIC_DISABLED),
	PROTECT_FROM_MISSILES(40, SpriteID.PRAYER_PROTECT_FROM_MISSILES, SpriteID.PRAYER_PROTECT_FROM_MISSILES_DISABLED),
	PROTECT_FROM_MELEE(43, SpriteID.PRAYER_PROTECT_FROM_MELEE, SpriteID.PRAYER_PROTECT_FROM_MELEE_DISABLED),
	EAGLE_EYE(44, SpriteID.PRAYER_EAGLE_EYE, SpriteID.PRAYER_EAGLE_EYE_DISABLED),
	MYSTIC_MIGHT(45, SpriteID.PRAYER_MYSTIC_MIGHT, SpriteID.PRAYER_MYSTIC_MIGHT_DISABLED),
	RETRIBUTION(46, SpriteID.PRAYER_RETRIBUTION, SpriteID.PRAYER_RETRIBUTION_DISABLED),
	REDEMPTION(49, SpriteID.PRAYER_REDEMPTION, SpriteID.PRAYER_REDEMPTION_DISABLED),
	SMITE(52, SpriteID.PRAYER_SMITE, SpriteID.PRAYER_SMITE_DISABLED),
	PRESERVE(55, SpriteID.PRAYER_PRESERVE, SpriteID.PRAYER_PRESERVE_DISABLED, 0, VarbitID.PRAYER_PRESERVE_UNLOCKED, 1),
	CHIVALRY(60, SpriteID.PRAYER_CHIVALRY, SpriteID.PRAYER_CHIVALRY_DISABLED, 65, VarbitID.KR_KNIGHTWAVES_STATE, 8),
	DEADEYE(62, SpriteID.PRAYER_DEADEYE, SpriteID.PRAYER_DEADEYE_DISABLED, 0, VarbitID.PRAYER_DEADEYE_UNLOCKED, 1),
	MYSTIC_VIGOUR(63, SpriteID.PRAYER_MYSTIC_VIGOUR, SpriteID.PRAYER_MYSTIC_VIGOUR_DISABLED, 0, VarbitID.PRAYER_MYSTIC_VIGOUR_UNLOCKED, 1),
	PIETY(70, SpriteID.PRAYER_PIETY, SpriteID.PRAYER_PIETY_DISABLED, 70, VarbitID.KR_KNIGHTWAVES_STATE, 8),
	RIGOUR(74, SpriteID.PRAYER_RIGOUR, SpriteID.PRAYER_RIGOUR_DISABLED, 70, VarbitID.PRAYER_RIGOUR_UNLOCKED, 1),
	AUGURY(77, SpriteID.PRAYER_AUGURY, SpriteID.PRAYER_AUGURY_DISABLED, 70, VarbitID.PRAYER_AUGURY_UNLOCKED, 1);

	final int level;
	private final int normalSprite;
	private final int disabledSprite;
	private final int defence;
	private final int varbit;
	private final int unlockValue;

	PartyPrayer(int level, int normalSprite, int disabledSprite)
	{
		this(level, normalSprite, disabledSprite, 0, -1, 0);
	}


	int sprite(boolean usable)
	{
		return usable ? normalSprite : disabledSprite;
	}

	boolean unlocked(int prayer, int defenceLevel, IntUnaryOperator varbitValue)
	{
		if (prayer < level || (defence > 0 && defenceLevel < defence))
			return false;
		if (varbit < 0)
			return true;
		int value = varbitValue.applyAsInt(varbit);
		return unlockValue == 8 ? value >= 8 : value == unlockValue;
	}
}
