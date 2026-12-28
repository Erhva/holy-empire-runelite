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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import okhttp3.OkHttpClient;

final class HolyEmpirePartyClient
{
	static final class Person
	{
		final String id, name, chapter, activity, requirementWarning;
		final boolean mine, leader;
		final int memberCount;
		final int combat;
		final Map<String, Integer> skills;
		JsonObject state = new JsonObject();

		Person(String id, String name, boolean mine, boolean leader)
		{
			this(id, name, mine, leader, "Guest", "", 0, 0, Collections.emptyMap(), "");
		}

		Person(String id, String name, boolean mine, boolean leader, String chapter, String activity)
		{
			this(id, name, mine, leader, chapter, activity, 0, 0, Collections.emptyMap(), "");
		}

		Person(String id, String name, boolean mine, boolean leader, String chapter, String activity,
			   int memberCount, int combat, Map<String, Integer> skills)
		{
			this(id, name, mine, leader, chapter, activity, memberCount, combat, skills, "");
		}

		Person(String id, String name, boolean mine, boolean leader, String chapter, String activity,
			   int memberCount, int combat, Map<String, Integer> skills, String requirementWarning)
		{
			this.id = id;
			this.name = name;
			this.mine = mine;
			this.leader = leader;
			this.chapter = chapter == null || chapter.isEmpty() ? "Guest" : chapter;
			this.activity = activity == null ? "" : activity;
			this.memberCount = Math.max(0, memberCount);
			this.combat = Math.max(0, combat);
			this.skills = skills == null ? Collections.emptyMap() : Collections.unmodifiableMap(new LinkedHashMap<>(skills));
			this.requirementWarning = requirementWarning == null ? "" : requirementWarning.trim();
		}
	}

	static final class ChatLine
	{
		final long id;
		final String name, text;
		final boolean mine;

		ChatLine(long id, String name, String text, boolean mine)
		{
			this.id = id;
			this.name = name;
			this.text = text;
			this.mine = mine;
		}
	}

	static final class Message
	{
		final long id;
		final String contact, name, text;
		final boolean mine;

		Message(long id, String contact, String name, String text, boolean mine)
		{
			this.id = id;
			this.contact = contact;
			this.name = name;
			this.text = text;
			this.mine = mine;
		}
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
			this.activity = activity == null ? "" : activity;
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

	static Snapshot call(String action, String value, String text, String rsn, String key, OkHttpClient http) throws IOException
	{
		return call(action, value, text, rsn, key, http, null, null, 0);
	}

	static Snapshot call(String action, String value, String text, String rsn, String key, OkHttpClient http, JsonObject state) throws IOException
	{
		return call(action, value, text, rsn, key, http, state, null, 0);
	}

	static Snapshot call(String action, String value, String text, String rsn, String key, OkHttpClient http,
						 JsonObject state, Map<String, Integer> inviteSkills) throws IOException
	{
		return call(action, value, text, rsn, key, http, state, inviteSkills, 0);
	}

	static Snapshot call(String action, String value, String text, String rsn, String key, OkHttpClient http,
						 JsonObject state, Map<String, Integer> skillsPayload, int combatLevel) throws IOException
	{
		return call(action, value, text, rsn, key, http, state, skillsPayload, combatLevel, "");
	}

	static Snapshot call(String action, String value, String text, String rsn, String key, OkHttpClient http,
						 JsonObject state, Map<String, Integer> skillsPayload, int combatLevel,
						 String requirementWarning) throws IOException
	{
		JsonObject form = new JsonObject();
		form.addProperty("action", action);
		HolyEmpireLfgClient.addIdentity(form, rsn, key);
		switch (action)
		{
			case "join": form.addProperty("code", value); break;
			case "set_activity": form.addProperty("activity", value == null ? "" : value); break;
			case "request_join":
				form.addProperty("party", value);
				if (combatLevel > 0) form.addProperty("combat", combatLevel);
				if (skillsPayload != null && !skillsPayload.isEmpty())
				{
					JsonObject sk = new JsonObject();
					for (Map.Entry<String, Integer> e : skillsPayload.entrySet()) sk.addProperty(e.getKey(), e.getValue());
					form.add("skills", sk);
				}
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
				if (text != null && !text.isEmpty()) form.addProperty("activity", text);
				if (skillsPayload != null && !skillsPayload.isEmpty())
				{
					JsonObject sk = new JsonObject();
					for (Map.Entry<String, Integer> e : skillsPayload.entrySet()) sk.addProperty(e.getKey(), e.getValue());
					form.add("skills", sk);
				}
				break;
			case "kick": case "block": form.addProperty("target", value); break;
			case "accept": case "decline": form.addProperty("invite", value); break;
			case "message": form.addProperty("target", value); form.addProperty("text", text); break;
			case "party_chat": form.addProperty("text", text); break;
			case "poll": if (state != null) form.add("state", state); break;
			case "create": case "leave": case "disconnect": break;
			default: throw new IOException("Unknown party action");
		}
		return parse(HolyEmpireLfgClient.postEnvelope("party_request", form, http));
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
				{
					activity = party.get("activity").getAsString();
				}
				JsonArray rows = party.getAsJsonArray("members");
				if (rows.size() > 12) throw new IOException("Invalid party size");
				for (JsonElement row : rows)
				{
					JsonObject m = row.getAsJsonObject();
					String chap = m.has("chapter") && !m.get("chapter").isJsonNull() ? m.get("chapter").getAsString() : "Guest";
					Person person = new Person(id(m, "id"), name(m), m.get("mine").getAsBoolean(), m.get("leader").getAsBoolean(), chap, "");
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
						boolean mine = m.has("mine") && m.get("mine").getAsBoolean();
						chat.add(senderName + ": " + text);
						chatLines.add(new ChatLine(cid, senderName, text, mine));
					}
				}
			}
			JsonArray invitationRows = root.getAsJsonArray("invites");
			JsonArray messageRows = root.getAsJsonArray("messages");
			if (invitationRows.size() > 30 || messageRows.size() > 50) throw new IOException("Party response too large");
			for (JsonElement row : invitationRows)
			{
				JsonObject i = row.getAsJsonObject();
				String act = i.has("activity") && !i.get("activity").isJsonNull() ? i.get("activity").getAsString() : "";
				int memberCount = i.has("member_count") && !i.get("member_count").isJsonNull() ? i.get("member_count").getAsInt() : 1;
				Map<String, Integer> invSkills = new LinkedHashMap<>();
				if (i.has("skills") && i.get("skills").isJsonObject())
				{
					for (Map.Entry<String, JsonElement> e : i.getAsJsonObject("skills").entrySet())
					{
						invSkills.put(e.getKey(), e.getValue().getAsInt());
					}
				}
				invites.add(new Person(id(i, "id"), name(i), false, false, "", act, memberCount, 0, invSkills));
			}
			JsonArray reqRows = root.has("join_requests") && root.get("join_requests").isJsonArray()
				? root.getAsJsonArray("join_requests") : new JsonArray();
			for (JsonElement row : reqRows)
			{
				JsonObject r = row.getAsJsonObject();
				String act = r.has("activity") && !r.get("activity").isJsonNull() ? r.get("activity").getAsString() : "";
				int cb = r.has("combat") && !r.get("combat").isJsonNull() ? r.get("combat").getAsInt() : 0;
				Map<String, Integer> reqSkills = new LinkedHashMap<>();
				if (r.has("skills") && r.get("skills").isJsonObject())
				{
					for (Map.Entry<String, JsonElement> e : r.getAsJsonObject("skills").entrySet())
					{
						reqSkills.put(e.getKey(), e.getValue().getAsInt());
					}
				}
				String reqWarn = r.has("requirement_warning") && !r.get("requirement_warning").isJsonNull()
					? r.get("requirement_warning").getAsString() : "";
				if (reqWarn.length() > 300) reqWarn = reqWarn.substring(0, 300);
				joinRequests.add(new Person(id(r, "id"), name(r), false, false, "", act, 0, cb, reqSkills, reqWarn));
			}
			for (JsonElement row : messageRows)
			{
				JsonObject m = row.getAsJsonObject();
				String text = m.get("text").getAsString();
				if (text.length() > 600) throw new IOException("Invalid message");
				messages.add(new Message(m.get("id").getAsLong(), id(m, "contact"), name(m), text, m.get("mine").getAsBoolean()));
			}
			JsonObject partySigObj = new JsonObject();
			if (p != null && !p.isJsonNull()) partySigObj.add("party", p);
			partySigObj.add("invites", invitationRows);
			partySigObj.add("join_requests", reqRows);
			Snapshot snap = new Snapshot(code, activity, members, invites, joinRequests, messages, partySigObj.toString());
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
		if (FederationBanRegistry.validName(value) == null) throw new IOException("Invalid member name");
		return value;
	}
}
