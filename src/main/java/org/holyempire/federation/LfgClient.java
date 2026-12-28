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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Skill;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static com.google.common.base.Strings.isNullOrEmpty;
import static com.google.common.base.Strings.nullToEmpty;
import static java.util.Collections.unmodifiableList;
import static org.holyempire.federation.JsonFields.optionalString;
import static org.holyempire.federation.ValidationChecks.rejectIf;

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
				Activity activity = new Activity(row[0], row[1], row[2], Boolean.parseBoolean(row[3]),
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
			{
				return candidate;
			}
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
			StringBuilder text = new StringBuilder();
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
		JsonObject envelope = new JsonObject();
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
		JsonObject form = new JsonObject();
		form.addProperty("action", action);
		form.addProperty("activity", activity.id);
		addIdentity(form, rsn, clientKey);
		if ("join".equals(action) && !isNullOrEmpty(gang))
		{
			form.addProperty("gang", gang);
		}
		if ("join".equals(action))
		{
			rejectIf(levels == null || !levels.keySet().equals(
					new HashSet<>(activity.skills)), "Your RuneScape skills are unavailable");
			JsonObject attributes = new JsonObject();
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
					JsonObject modes = new JsonObject();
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
		JsonObject form = new JsonObject();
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
