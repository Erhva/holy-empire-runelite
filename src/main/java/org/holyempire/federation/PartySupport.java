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
import java.util.ArrayList;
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
import java.util.stream.Collectors;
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
import static org.holyempire.federation.JsonFields.requiredBoolean;
import static org.holyempire.federation.JsonFields.requiredLong;
import static org.holyempire.federation.JsonFields.requiredString;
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
		String raidTitle()
		{
			int separator = title.indexOf(" · ");
			return separator < 0 ? title : title.substring(0, separator);
		}

		String difficulty()
		{
			int separator = title.indexOf(" · ");
			return separator < 0 ? "" : title.substring(separator + 3);
		}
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
	private static final Map<String, Activity> ACTIVITIES_BY_ID = ACTIVITIES.stream()
		.collect(Collectors.toUnmodifiableMap(a -> a.id, a -> a));
	static final List<List<Activity>> RAID_ROWS = raidRows();

	private static List<List<Activity>> raidRows()
	{
		Map<String, List<Activity>> rows = new LinkedHashMap<>();
		for (String raid : List.of("chambers_of_xeric", "theatre_of_blood", "tombs_of_amascut", "the_fractured_archive"))
			rows.put(raid, new ArrayList<>());
		for (Activity activity : ACTIVITIES)
			if ("Raids".equals(activity.category()))
				rows.computeIfAbsent(activity.raidBase(), key -> new ArrayList<>()).add(activity);
		return rows.values().stream().filter(row -> !row.isEmpty()).map(row -> {
			row.sort(java.util.Comparator.comparingInt(Activity::difficultyOrder));
			return List.copyOf(row);
		}).collect(Collectors.toUnmodifiableList());
	}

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
		return id == null ? null : ACTIVITIES_BY_ID.get(id);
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
		byte[] data = JsonFields.utf8(envelope);
		rejectIf(data.length > 4096, "Looking for Group request too large");
		Request request = new Request.Builder().url(ENDPOINT)
			.header("Accept", "application/json")
			.post(BoundedHttp.jsonBody(data)).build();
		try (Response response = BoundedHttp.execute(http, 3, 4, request))
		{
			if (response.code() != 200)
			{
				ResponseBody error=response.body();
				if(error!=null)
				{
					try
					{
						byte[] raw = BoundedHttp.readPrefix(error, 2048);
						if(raw.length<=2048)
						{
							JsonObject detail=JsonFields.parseObject(raw);
							String msg=requiredString(detail, "error");
							if(msg.length()<=240 && !msg.contains("\n"))
								throw new IOException(msg);
						}
					} catch(RuntimeException malformed) { /* use HTTP status below */ }
				}
				throw new IOException("Service returned HTTP " + response.code());
			}
			byte[] bytes = BoundedHttp.read(response.body(), MAX_RESPONSE,
				"LFG response unavailable", "LFG response too large");
			return JsonFields.parseObjectChecked(bytes, "Invalid LFG response");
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
		boolean joining = "join".equals(action);
		rejectIf(activity == null || !(joining || "list".equals(action) || "leave".equals(action)), "Unknown Looking for Group action");
		var form = JsonFields.actionPayload(action);
		form.addProperty("activity", activity.id);
		addIdentity(form, rsn, clientKey);
		if (joining)
		{
			if (!isNullOrEmpty(gang)) form.addProperty("gang", gang);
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
		var form = JsonFields.actionPayload(action);
		addIdentity(form, rsn, clientKey);
		JsonObject result = postEnvelope("lfg_request", form, http);
		rejectIf(("heartbeat".equals(action) && !result.has("alive")) ||
			("leave_all".equals(action) && !result.has("left")), "Invalid LFG lifecycle acknowledgment");
	}

	static void addIdentity(JsonObject form, String rsn, String clientKey)
		throws IOException
	{
		rejectIf(BanRegistry.validName(rsn) == null ||
			clientKey == null || !ValidationChecks.hex64(clientKey), "An eligible RuneScape session is required");
		form.addProperty("rsn", rsn);
		form.addProperty("client_key", clientKey);
	}

	private static Integer optionalInt(JsonObject member, String key, int min, int max) throws IOException
	{
		Integer value = JsonFields.nullableInt(member, key);
		if (value != null && (value < min || value > max)) throw new IOException("Invalid LFG " + key);
		return value;
	}

	static Snapshot parse(Activity activity, JsonObject payload) throws IOException
	{
		rejectIf(activity == null || payload == null || !payload.has("activity") ||
			!activity.id.equals(requiredString(payload, "activity")) ||
			!payload.has("members") || !payload.get("members").isJsonArray(), "Unexpected LFG activity response");
		JsonArray records = payload.getAsJsonArray("members");
		rejectIf(records.size() > 250, "LFG list too large");
		List<Member> result = new ArrayList<>();
		for (JsonElement record : records)
		{
			JsonObject member = record.getAsJsonObject();
			String name = requiredString(member, "rsn");
			String chapter = requiredString(member, "chapter");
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
			JsonElement rawModes = member.get("raid_modes");
			if (rawModes != null && rawModes.isJsonObject())
			{
				JsonObject modeObject = rawModes.getAsJsonObject();
				for (String mode:activity.modes())
				{
					Integer count=optionalInt(modeObject,mode,0,10000000);
					if(count!=null) modes.put(mode,count);
				}
			}
			String contact=JsonFields.stringIfAbsent(member, "contact_id");
			if(!ValidationChecks.hex32(contact)) contact="";
			boolean mine = requiredBoolean(member, "mine");
			String memberGang = optionalString(member, "gang");
			result.add(new Member(name, chapter,
				levels, mine,
				activity.combat ? optionalInt(member, "combat_level", 3, 126) : null,
				activity.raid ? optionalInt(member, "raid_completions", 0, 10000000) : null,
				optionalString(member, "raid_count_source"), modes, contact, memberGang));
		}
		Snapshot snap=new Snapshot(activity,result);
		JsonElement parties = payload.get("parties");
		if (parties != null && parties.isJsonArray())
		{
			List<ActiveParty> activeParties = new ArrayList<>();
			for (JsonElement el : parties.getAsJsonArray())
			{
				if(!el.isJsonObject())continue;
				JsonObject po=el.getAsJsonObject();
				String pid=optionalString(po, "id");
				String leader=optionalString(po, "leader");
				String act=optionalString(po, "activity", activity.id);
				boolean mine=JsonFields.flag(po, "mine");
				boolean requested=JsonFields.flag(po, "requested");
				List<PartyMemberSummary> pMembers=new ArrayList<>();
				for (JsonElement mel : JsonFields.arrayOrEmpty(po, "members"))
				{
					if(!mel.isJsonObject())continue;
					JsonObject mo=mel.getAsJsonObject();
					pMembers.add(new PartyMemberSummary(optionalString(mo, "name"), optionalString(mo, "chapter", "Guest"),
						JsonFields.nullableInt(mo, "combat"), JsonFields.nullableInt(mo, "primary_skill"), JsonFields.flag(mo, "leader")));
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
			snap.joinedIds = JsonFields.stringSetIfAbsent(payload, "joined");
			snap.joinedIds.removeIf(id -> activity(id) == null);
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
	private String lastObservedText;
	private static final Pattern BREAK_TAG = Pattern.compile("(?i)<br\\s*/?>");
	private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");
	private static final Pattern LINE_BREAK = Pattern.compile("\\R");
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
			lastObservedText = null;
		}
		if (current.isEmpty())
			return;
		Widget header = client.getWidget(InterfaceID.Collection.HEADER_TEXT);
		if (header == null || header.isHidden())
			return;
		var text = new StringBuilder();
		append(header, text, 0);
		String raw = text.toString();
		if (raw.equals(lastObservedText))
			return;
		lastObservedText = raw;
		String cleaned = clean(raw);
		String[] lines = LINE_BREAK.split(cleaned);
		String logTitle = title(lines);
		for (LfgClient.Activity a : LfgClient.ACTIVITIES)
		{
			if (!a.raid || !a.raidTitle().equalsIgnoreCase(logTitle))
				continue;
			Count count = parseCounts(a, cleaned, lines);
			if (count != null)
			{
				collection.put(a.raidBase(), count);
				return; // Difficulties of one raid share the same completion totals.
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
		return HTML_TAG.matcher(BREAK_TAG.matcher(s).replaceAll("\n")).replaceAll("")
			.replace('\u00a0', ' ');
	}

	private static String title(String[] lines)
	{
		for (String line : lines)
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
		String cleaned = clean(raw);
		return parseCounts(activity, cleaned, LINE_BREAK.split(cleaned));
	}

	private static Count parseCounts(LfgClient.Activity activity, String text, String[] lines)
	{
		try
		{
			Matcher total = TOTAL.matcher(text);
			Integer all = total.find() ? Integer.parseInt(total.group(1).replace(",", "")) : null;
			Map<String, Integer> modes = new LinkedHashMap<>();
			for (String line : lines)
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
			return boundedCount(all, "collection_log", modes);
		}
		catch (NumberFormatException e)
		{
			return null;
		}
	}

	private static Count boundedCount(Integer explicit, String source, Map<String, Integer> modes)
	{
		if (explicit == null && modes.isEmpty())
			return null;
		long total = explicit == null ? 0 : explicit;
		if (explicit == null)
			for (int count : modes.values())
				total += count;
		return total <= 10000000 ? new Count((int) total, source, modes) : null;
	}

	Count cached(String current, String activity)
	{
		return account.equals(current) ? collection.get(activity) : null;
	}

	private static final Map<String, List<Map.Entry<String, HiscoreSkill>>> RAID_HISCORES = Map.of(
		"chambers_of_xeric", List.of(Map.entry("normal", HiscoreSkill.CHAMBERS_OF_XERIC),
			Map.entry("cm", HiscoreSkill.CHAMBERS_OF_XERIC_CHALLENGE_MODE)),
		"theatre_of_blood", List.of(Map.entry("normal", HiscoreSkill.THEATRE_OF_BLOOD),
			Map.entry("hard", HiscoreSkill.THEATRE_OF_BLOOD_HARD_MODE)),
		"tombs_of_amascut", List.of(Map.entry("normal", HiscoreSkill.TOMBS_OF_AMASCUT),
			Map.entry("expert", HiscoreSkill.TOMBS_OF_AMASCUT_EXPERT)),
		"the_fractured_archive", List.of(Map.entry("normal", HiscoreSkill.THE_FRACTURED_ARCHIVE))
	);

	static Count hiscores(HiscoreClient client, String rsn, String activity)
	{
		var modes = RAID_HISCORES.get(activity);
		if (modes == null)
			return null;
		try
		{
			HiscoreResult result = client.lookup(rsn);
			if (result == null)
				return null;
			Map<String, Integer> counts = new LinkedHashMap<>();
			for (var mode : modes)
			{
				net.runelite.client.hiscore.Skill value = result.getSkill(mode.getValue());
				int count = value == null ? -1 : value.getLevel();
				if (count >= 0)
					counts.put(mode.getKey(), count);
			}
			return boundedCount(null, "hiscores", counts);
		}
		catch (IOException | RuntimeException unavailable)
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
	private static final int[] COMBAT_ACHIEVEMENT_TIERS = {
		VarbitID.CA_TIER_STATUS_EASY, VarbitID.CA_TIER_STATUS_MEDIUM,
		VarbitID.CA_TIER_STATUS_HARD, VarbitID.CA_TIER_STATUS_ELITE,
		VarbitID.CA_TIER_STATUS_MASTER, VarbitID.CA_TIER_STATUS_GRANDMASTER
	};

	private LfgRequirements()
	{
	}

	static List<String> missingRequirements(Client client, String activityId)
	{
		if (client == null || isNullOrEmpty(activityId))
			return Collections.emptyList();
		List<String> missing = new ArrayList<>();
		Quest accessQuest = null;
		Skill gwdSkill = null;
		switch (activityId)
		{
			case "zalcano":
				accessQuest = Quest.SONG_OF_THE_ELVES;
				break;
			case "wintertodt":
				requireSkill(client, Skill.FIREMAKING, 50, missing);
				break;
			case "guardians_of_the_rift":
				accessQuest = Quest.TEMPLE_OF_THE_EYE;
				break;
			case "volcanic_mine":
				requireQuestFinished(client, missing, Quest.BONE_VOYAGE);
				requireSkill(client, Skill.MINING, 50, missing);
				break;
			case "tempoross":
				requireSkill(client, Skill.FISHING, 35, missing);
				break;
			case "pest_control":
				Player local = client.getLocalPlayer();
				if (local == null || local.getCombatLevel() < 40)
					missing.add("40 Combat Level");
				break;
			case "the_fractured_archive":
				accessQuest = Quest.WHILE_GUTHIX_SLEEPS;
				break;
			case "theatre_of_blood":
			case "theatre_of_blood_entry":
			case "theatre_of_blood_hard":
			case "nightmare":
				accessQuest = Quest.PRIEST_IN_PERIL;
				break;
			case "tombs_of_amascut":
			case "tombs_of_amascut_entry":
			case "tombs_of_amascut_expert":
				accessQuest = Quest.BENEATH_CURSED_SANDS;
				break;
			case "chambers_of_xeric":
			case "chambers_of_xeric_cm":
				accessQuest = Quest.CLIENT_OF_KOUREND;
				break;
			case "yama":
				accessQuest = Quest.A_KINGDOM_DIVIDED;
				break;
			case "callisto":
			case "venenatis":
				if (client.getVarbitValue(VarbitID.WILDERNESS_DIARY_MEDIUM_COMPLETE) < 1)
					missing.add("Medium Wilderness Diary completed");
				break;
			case "nex":
				accessQuest = Quest.THE_FROZEN_DOOR;
				break;
			case "hueycoatl":
				accessQuest = Quest.CHILDREN_OF_THE_SUN;
				break;
			case "gwd_kree_arra":
				gwdSkill = Skill.RANGED;
				break;
			case "gwd_zilyana":
				gwdSkill = Skill.AGILITY;
				break;
			case "gwd_graardor":
				gwdSkill = Skill.STRENGTH;
				break;
			case "gwd_kril_tsutsaroth":
				gwdSkill = Skill.HITPOINTS;
				break;
			case "heroes_quest":
				requireQuestFinished(client, missing, Quest.SHIELD_OF_ARRAV, Quest.LOST_CITY,
					Quest.MERLINS_CRYSTAL, Quest.DRAGON_SLAYER_I);
				requireQuestStarted(client, Quest.HEROES_QUEST, missing);
				break;
			case "shield_of_arrav":
				requireQuestStarted(client, Quest.SHIELD_OF_ARRAV, missing);
				break;
			default:
				break;
		}
		if (accessQuest != null)
			requireQuestFinished(client, missing, accessQuest);
		if (gwdSkill != null)
		{
			checkGwdCommon(client, missing, gwdSkill == Skill.RANGED || gwdSkill == Skill.HITPOINTS);
			requireSkill(client, gwdSkill, 70, missing);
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
		boolean access = Quest.TROLL_STRONGHOLD.getState(client) == QuestState.FINISHED
			|| client.getVarpValue(VarPlayerID.TROLL_QUEST) >= 30;
		if (!access)
			for (int tier : COMBAT_ACHIEVEMENT_TIERS)
				if (client.getVarbitValue(tier) >= 1)
				{
					access = true;
					break;
				}
		if (!access)
			missing.add("Troll Stronghold (Partial Completion) or Easy Combat Achievements");
		if (includeStrOrAgi && client.getRealSkillLevel(Skill.STRENGTH) < 60 && client.getRealSkillLevel(Skill.AGILITY) < 60)
			missing.add("60 Strength or 60 Agility");
	}

	private static void requireQuestFinished(Client client, List<String> missing, Quest... quests)
	{
		for (Quest quest : quests)
			if (quest.getState(client) != QuestState.FINISHED)
				missing.add(quest.getName() + " completed");
	}

	private static void requireQuestStarted(Client client, Quest quest, List<String> missing)
	{
		if (quest.getState(client) == QuestState.NOT_STARTED)
			missing.add(quest.getName() + " started");
	}

	private static void requireSkill(Client client, Skill skill, int minLevel, List<String> missing)
	{
		if (client.getRealSkillLevel(skill) < minLevel)
			missing.add(minLevel + " " + skill.getName());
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
			this.members = unmodifiableList(members);
			this.invites = unmodifiableList(invites);
			this.joinRequests = unmodifiableList(joinRequests);
			this.messages = unmodifiableList(messages);
			this.signature = signature;
		}

		/** Chat and live values must not cause a full Swing layout rebuild. */
		boolean sameLayout(Snapshot other)
		{
			return other != null && code.equals(other.code) && activity.equals(other.activity) &&
				samePeople(members, other.members, true) && samePeople(invites, other.invites, false) &&
				samePeople(joinRequests, other.joinRequests, false);
		}

		private static boolean samePeople(List<Person> first, List<Person> second, boolean activeMembers)
		{
			if (first.size() != second.size())
				return false;
			for (int i = 0; i < first.size(); i++)
			{
				Person a = first.get(i), b = second.get(i);
				if (!a.id.equals(b.id) || !a.name.equals(b.name) || !a.chapter.equals(b.chapter) ||
					!a.activity.equals(b.activity) || a.mine != b.mine || a.leader != b.leader ||
					(!activeMembers && (a.memberCount != b.memberCount || a.combat != b.combat || !a.skills.equals(b.skills))) ||
					!a.requirementWarning.equals(b.requirementWarning) ||
					(a.state.size() == 0) != (b.state.size() == 0) ||
					!JsonFields.objectOrEmpty(a.state, "skills").keySet().equals(
						JsonFields.objectOrEmpty(b.state, "skills").keySet()))
					return false;
			}
			return true;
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
		var form = JsonFields.actionPayload(action);
		LfgClient.addIdentity(form, rsn, key);
		switch (action)
		{
			case "join": form.addProperty("code", value); break;
			case "set_activity": form.addProperty("activity", nullToEmpty(value)); break;
			case "request_join":
				form.addProperty("party", value);
				if (combatLevel > 0) form.addProperty("combat", combatLevel);
				addSkills(form, skillsPayload);
				String trimmed = nullToEmpty(requirementWarning).trim();
				if (!trimmed.isEmpty())
					form.addProperty("requirement_warning", trimmed.length() > 300 ? trimmed.substring(0, 300) : trimmed);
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

	private static List<Person> pendingPeople(JsonArray rows, boolean request) throws IOException
	{
		List<Person> people = new ArrayList<>();
		for (JsonElement row : rows)
		{
			JsonObject person = row.getAsJsonObject();
			String activity = optionalString(person, "activity");
			int memberCount = request ? 0 : JsonFields.optionalInt(person, "member_count", 1);
			int combat = request ? JsonFields.optionalInt(person, "combat", 0) : 0;
			Map<String, Integer> skills = JsonFields.intMap(person, "skills");
			String warning = request ? optionalString(person, "requirement_warning") : "";
			if (warning.length() > 300) warning = warning.substring(0, 300);
			people.add(new Person(id(person, "id"), name(person), false, false, "",
				activity, memberCount, combat, skills, warning));
		}
		return people;
	}

	static Snapshot parse(JsonObject root) throws IOException
	{
		try
		{
			String code = "";
			String activity = "";
			List<String> chat = new ArrayList<>();
			List<ChatLine> chatLines = new ArrayList<>();
			List<Person> members = new ArrayList<>();
			List<Message> messages = new ArrayList<>();
			JsonElement p = root.get("party");
			if (p != null && !p.isJsonNull())
			{
				JsonObject party = p.getAsJsonObject();
				code = requiredString(party, "code");
				if (!code.matches("[1-9][0-9]{4}")) throw new IOException("Invalid party code");
				activity = optionalString(party, "activity");
				JsonArray rows = party.getAsJsonArray("members");
				rejectIf(rows.size() > 12, "Invalid party size");
				for (JsonElement row : rows)
				{
					JsonObject m = row.getAsJsonObject();
					String chap = optionalString(m, "chapter", "Guest");
					var person = new Person(id(m, "id"), name(m), requiredBoolean(m, "mine"), requiredBoolean(m, "leader"), chap, "", 0, 0, Collections.emptyMap(), "");
					if (m.has("state")) person.state = m.getAsJsonObject("state");
					members.add(person);
				}
				if (party.has("chat"))
				{
					for (JsonElement line : party.getAsJsonArray("chat"))
					{
						JsonObject m = line.getAsJsonObject();
						String senderName = name(m);
						String text = requiredString(m, "text");
						long cid = m.has("id") ? requiredLong(m, "id") : 0L;
						boolean mine = JsonFields.flag(m, "mine");
						chat.add(senderName + ": " + text);
						chatLines.add(new ChatLine(cid, senderName, text, mine));
					}
				}
			}
			JsonArray invitationRows = root.getAsJsonArray("invites");
			JsonArray messageRows = root.getAsJsonArray("messages");
			rejectIf(invitationRows.size() > 30 || messageRows.size() > 50, "Party response too large");
			List<Person> invites = pendingPeople(invitationRows, false);
			JsonArray reqRows = JsonFields.arrayOrEmpty(root, "join_requests");
			List<Person> joinRequests = pendingPeople(reqRows, true);
			for (JsonElement row : messageRows)
			{
				JsonObject m = row.getAsJsonObject();
				String text = requiredString(m, "text");
				rejectIf(text.length() > 600, "Invalid message");
				messages.add(new Message(requiredLong(m, "id"), id(m, "contact"), name(m), text, requiredBoolean(m, "mine")));
			}
			var partySigObj = new JsonObject();
			if (p != null && !p.isJsonNull()) partySigObj.add("party", p);
			partySigObj.add("invites", invitationRows);
			partySigObj.add("join_requests", reqRows);
			var snap = new Snapshot(code, activity, members, invites, joinRequests, messages, partySigObj.toString());
			snap.chat = chat;
			snap.chatLines = chatLines;
			if (root.has("counts")) snap.counts = root.getAsJsonObject("counts");
			if (root.has("joined")) snap.joined = JsonFields.stringSetIfAbsent(root, "joined");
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
		if (!ValidationChecks.hex32(value)) throw new IOException("Invalid party contact");
		return value;
	}

	static String name(JsonObject o) throws IOException
	{
		String value = requiredString(o, "name");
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
