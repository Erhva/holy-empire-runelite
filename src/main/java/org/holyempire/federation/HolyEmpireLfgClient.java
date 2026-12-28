/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.runelite.api.Client;
import net.runelite.api.Skill;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Opt-in, WOM roster-gated LFG. No Discord, player scans or passive telemetry.
 * RuneLite RSN claims are not cryptographically attested by Jagex. */
final class HolyEmpireLfgClient
{
	private static final String ENDPOINT = "https://bans.holyempireosrs.cc/v1/chapter-events/roster-read";
	private static final int MAX_RESPONSE = 96 * 1024;

	static final class Activity
	{
		final String id;
		final String title;
		final List<String> skills;
		final boolean combat;
		final boolean raid;
		String raidBase()
		{
			for(String base:Arrays.asList("chambers_of_xeric","theatre_of_blood","tombs_of_amascut"))
				if(id.equals(base)||id.startsWith(base+"_"))return base;
			return id;
		}
		String raidTitle(){return title.contains(" · ")?title.substring(0,title.indexOf(" · ")):title;}
		String difficulty(){return title.contains(" · ")?title.substring(title.indexOf(" · ")+3):"";}
		String category()
		{
			if (raid)
			{
				return "Raids";
			}
			switch (id)
			{
				case "barbarian_assault":
				case "guardians_of_the_rift":
				case "pest_control":
				case "tempoross":
				case "volcanic_mine":
				case "wintertodt":
				case "zalcano":
					return "Minigames";
				case "shield_of_arrav":
				case "heroes_quest":
					return "Quests";
				default:
					return "Bossing";
			}
		}
		boolean isQuest()
		{
			return "Quests".equals(category());
		}
		int difficultyOrder()
		{
			String diff = difficulty();
			if ("Entry".equals(diff)) return 0;
			if ("Normal".equals(diff) || diff.isEmpty()) return 1;
			return 2;
		}
		List<String> modes()
		{
			switch(raidBase())
			{
				case "chambers_of_xeric": return Arrays.asList("normal","cm");
				case "theatre_of_blood": return Arrays.asList("entry","normal","hard");
				case "tombs_of_amascut": return Arrays.asList("entry","normal","expert");
				case "the_fractured_archive": return Collections.singletonList("normal");
				default: return Collections.emptyList();
			}
		}

		Activity(String id, String title, boolean combat, boolean raid, String... skills)
		{
			this.id = id;
			this.title = title;
			this.combat = combat;
			this.raid = raid;
			this.skills = Collections.unmodifiableList(Arrays.asList(skills));
		}

		@Override public String toString() { return title; }
	}

	static final List<Activity> ACTIVITIES = sortedActivities();
	private static List<Activity> sortedActivities()
	{
		List<Activity> list = new ArrayList<>(Arrays.asList(
		new Activity("barbarian_assault", "Barbarian Assault", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("callisto", "Callisto", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("chambers_of_xeric", "Chambers of Xeric", true, true, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic", "Herblore"),
		new Activity("corporeal_beast", "Corporeal Beast", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("dagannoth_kings", "Dagannoth Kings", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("guardians_of_the_rift", "Guardians of the Rift", false, false, "Runecraft"),
		new Activity("gwd_graardor", "General Graardor", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("gwd_kree_arra", "Kree'arra", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("gwd_kril_tsutsaroth", "K'ril Tsutsaroth", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("gwd_zilyana", "Commander Zilyana", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("hueycoatl", "Hueycoatl", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("nex", "Nex", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("pest_control", "Pest Control", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("royal_titans", "Royal Titans", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("scurrius", "Scurrius", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("tempoross", "Tempoross", false, false, "Fishing"),
		new Activity("the_fractured_archive", "The Fractured Archive", true, true, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("nightmare", "Nightmare", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("theatre_of_blood", "Theatre of Blood", true, true, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("tombs_of_amascut", "Tombs of Amascut", true, true, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("venenatis", "Venenatis", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("volcanic_mine", "Volcanic Mine", false, false, "Mining"),
		new Activity("wintertodt", "Wintertodt", false, false, "Firemaking"),
		new Activity("yama", "Yama", true, false, "Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic"),
		new Activity("zalcano", "Zalcano", false, false, "Mining"),
		new Activity("shield_of_arrav", "Shield of Arrav", false, false),
		new Activity("heroes_quest", "Heroes Quest", false, false)
		));
		List<Activity> variants=new ArrayList<>();
		for(Activity a:list)
		{
			String[] difficulties;
			switch(a.id)
			{
				case "chambers_of_xeric": difficulties=new String[]{"cm:Challenge Mode"};break;
				case "theatre_of_blood": difficulties=new String[]{"entry:Entry","hard:Hard"};break;
				case "tombs_of_amascut": difficulties=new String[]{"entry:Entry","expert:Expert"};break;
				default: variants.add(a);continue;
			}
			String[] skills=a.skills.toArray(new String[0]);
			variants.add(new Activity(a.id,a.title+" · Normal",a.combat,a.raid,skills));
			for(String v:difficulties){String[] parts=v.split(":",2);variants.add(new Activity(a.id+"_"+parts[0],a.title+" · "+parts[1],a.combat,a.raid,skills));}
		}
		list=variants;
		list.sort(java.util.Comparator.comparing(a -> a.title, String.CASE_INSENSITIVE_ORDER));
		return Collections.unmodifiableList(list);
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
			   Integer combatLevel, Integer completions, String completionSource, Map<String,Integer> raidModes, String contactId)
		{
			this(rsn, chapter, skills, mine, combatLevel, completions, completionSource, raidModes, contactId, "");
		}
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
			this.contactId = contactId == null ? "" : contactId;
			this.gang = gang == null ? "" : gang;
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

	static final class PartyMemberSummary
	{
		final String name;
		final String chapter;
		final Integer combat;
		final Integer primarySkill;
		final boolean leader;

		PartyMemberSummary(String name, String chapter, Integer combat, Integer primarySkill, boolean leader)
		{
			this.name = name;
			this.chapter = chapter;
			this.combat = combat;
			this.primarySkill = primarySkill;
			this.leader = leader;
		}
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
			this.members = Collections.unmodifiableList(members);
		}
	}

	static final class Snapshot
	{
		final Activity activity;
		final List<Member> members;
		List<ActiveParty> parties = Collections.emptyList();
		JsonObject counts;
		java.util.Set<String> joinedIds;
		Snapshot(Activity activity, List<Member> members)
		{
			this.activity = activity;
			this.members = Collections.unmodifiableList(members);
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
			Skill skill = Skill.valueOf(name.toUpperCase(java.util.Locale.ROOT));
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
		if (data.length > 4096)
		{
			throw new IOException("Looking for Group request too large");
		}
		OkHttpClient bounded = http.newBuilder().followRedirects(false).followSslRedirects(false)
			.connectTimeout(3, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build();
		Request request = new Request.Builder().url(ENDPOINT)
			.header("Accept", "application/json")
			.post(RequestBody.create(MediaType.parse("application/json"), data)).build();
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
							JsonObject detail=new JsonParser().parse(new String(raw,StandardCharsets.UTF_8)).getAsJsonObject();
							String msg=detail.get("error").getAsString();
							if(msg.length()<=240 && !msg.contains("\n"))
								throw new IOException(msg);
						}
					} catch(RuntimeException malformed) { /* use HTTP status below */ }
				}
				throw new IOException("Service returned HTTP " + response.code());
			}
			ResponseBody body = response.body();
			if (body == null || body.contentLength() > MAX_RESPONSE)
			{
				throw new IOException("LFG response unavailable");
			}
			byte[] bytes;
			try (InputStream stream = body.byteStream())
			{
				bytes = stream.readNBytes(MAX_RESPONSE + 1);
			}
			if (bytes.length > MAX_RESPONSE)
			{
				throw new IOException("LFG response too large");
			}
			try
			{
				return new JsonParser().parse(new String(bytes, StandardCharsets.UTF_8))
					.getAsJsonObject();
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
		if (activity == null || !Arrays.asList("list", "join", "leave").contains(action))
		{
			throw new IOException("Unknown Looking for Group action");
		}
		JsonObject form = new JsonObject();
		form.addProperty("action", action);
		form.addProperty("activity", activity.id);
		addIdentity(form, rsn, clientKey);
		if ("join".equals(action) && gang != null && !gang.isEmpty())
		{
			form.addProperty("gang", gang);
		}
		if ("join".equals(action))
		{
			if (levels == null || !levels.keySet().equals(
					new java.util.HashSet<>(activity.skills)))
			{
				throw new IOException("Your RuneScape skills are unavailable");
			}
			JsonObject attributes = new JsonObject();
			for (String skill : activity.skills)
			{
				Integer value = levels.get(skill);
				if (value == null || value < 1 || value > 99)
				{
					throw new IOException("Invalid LFG skill level");
				}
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
			form.addProperty("chapter_hint", chapterHint == null ? "" : chapterHint);
		}
		return parse(activity, postEnvelope("lfg_request", form, http));
	}

	static void lifecycle(String action, String rsn, String clientKey, OkHttpClient http)
		throws IOException
	{
		if (!"heartbeat".equals(action) && !"leave_all".equals(action))
		{
			throw new IOException("Unknown Looking for Group lifecycle action");
		}
		JsonObject form = new JsonObject();
		form.addProperty("action", action);
		addIdentity(form, rsn, clientKey);
		JsonObject result = postEnvelope("lfg_request", form, http);
		if (("heartbeat".equals(action) && !result.has("alive")) ||
			("leave_all".equals(action) && !result.has("left")))
		{
			throw new IOException("Invalid LFG lifecycle acknowledgment");
		}
	}

	static void addIdentity(JsonObject form, String rsn, String clientKey)
		throws IOException
	{
		if (FederationBanRegistry.validName(rsn) == null ||
			clientKey == null || !clientKey.matches("[0-9a-f]{64}"))
		{
			throw new IOException("An eligible RuneScape session is required");
		}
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
		if (activity == null || payload == null || !payload.has("activity") ||
			!activity.id.equals(payload.get("activity").getAsString()) ||
			!payload.has("members") || !payload.get("members").isJsonArray())
		{
			throw new IOException("Unexpected LFG activity response");
		}
		JsonArray records = payload.getAsJsonArray("members");
		if (records.size() > 250)
		{
			throw new IOException("LFG list too large");
		}
		List<Member> result = new ArrayList<>();
		for (JsonElement record : records)
		{
			JsonObject member = record.getAsJsonObject();
			String name = member.get("rsn").getAsString();
			String chapter = member.get("chapter").getAsString();
			if (FederationBanRegistry.validName(name) == null ||
				!chapter.matches("[A-Za-z0-9][A-Za-z0-9 -]{0,79}"))
			{
				throw new IOException("Invalid LFG member");
			}
			JsonObject skills = member.getAsJsonObject("skills");
			if (skills == null || !skills.keySet().containsAll(activity.skills))
			{
				throw new IOException("Invalid LFG skill list");
			}
			Map<String, Integer> levels = new LinkedHashMap<>();
			for (String skill : activity.skills)
			{
				int level = skills.get(skill).getAsInt();
				if (level < 1 || level > 99)
				{
					throw new IOException("Invalid LFG skill level");
				}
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
			String memberGang = member.has("gang") && !member.get("gang").isJsonNull()
				? member.get("gang").getAsString() : "";
			result.add(new Member(name, chapter,
				Collections.unmodifiableMap(levels), mine,
				activity.combat ? optionalInt(member, "combat_level", 3, 126) : null,
				activity.raid ? optionalInt(member, "raid_completions", 0, 10000000) : null,
				member.has("raid_count_source") && !member.get("raid_count_source").isJsonNull()
					? member.get("raid_count_source").getAsString() : "", modes, contact, memberGang));
		}
		Snapshot snap=new Snapshot(activity,result);
		if(payload.has("parties")&&payload.get("parties").isJsonArray())
		{
			List<ActiveParty> activeParties=new ArrayList<>();
			for (JsonElement el : payload.getAsJsonArray("parties"))
			{
				if(!el.isJsonObject())continue;
				JsonObject po=el.getAsJsonObject();
				String pid=po.has("id")&&!po.get("id").isJsonNull()?po.get("id").getAsString():"";
				String leader=po.has("leader")&&!po.get("leader").isJsonNull()?po.get("leader").getAsString():"";
				String act=po.has("activity")&&!po.get("activity").isJsonNull()?po.get("activity").getAsString():activity.id;
				boolean mine=po.has("mine")&&po.get("mine").getAsBoolean();
				boolean requested=po.has("requested")&&po.get("requested").getAsBoolean();
				List<PartyMemberSummary> pMembers=new ArrayList<>();
				if(po.has("members")&&po.get("members").isJsonArray())
				{
					for (JsonElement mel : po.getAsJsonArray("members"))
					{
						if(!mel.isJsonObject())continue;
						JsonObject mo=mel.getAsJsonObject();
						String mname=mo.has("name")&&!mo.get("name").isJsonNull()?mo.get("name").getAsString():"";
						String mchap=mo.has("chapter")&&!mo.get("chapter").isJsonNull()?mo.get("chapter").getAsString():"Guest";
						Integer mcb=mo.has("combat")&&!mo.get("combat").isJsonNull()?mo.get("combat").getAsInt():null;
						Integer mps=mo.has("primary_skill")&&!mo.get("primary_skill").isJsonNull()?mo.get("primary_skill").getAsInt():null;
						boolean mlead=mo.has("leader")&&mo.get("leader").getAsBoolean();
						pMembers.add(new PartyMemberSummary(mname,mchap,mcb,mps,mlead));
					}
				}
				if(!pid.isEmpty()&&!pMembers.isEmpty())
				{
					activeParties.add(new ActiveParty(pid,leader,act,mine,requested,pMembers));
				}
			}
			snap.parties=Collections.unmodifiableList(activeParties);
		}
		if (payload.has("counts") && payload.has("joined"))
		{
			snap.counts=payload.getAsJsonObject("counts");
			snap.joinedIds=new java.util.HashSet<>();
			for(JsonElement id:payload.getAsJsonArray("joined"))if(activity(id.getAsString())!=null)snap.joinedIds.add(id.getAsString());
		}
		return snap;
	}
}
