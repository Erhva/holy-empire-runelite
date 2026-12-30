package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.HashSet;
import org.junit.Test;

import static org.junit.Assert.*;

public class HolyEmpireLfgClientTest
{
    // Digest of the 32 canonical activity rows from the pre-refactor Java catalog.
    @Test public void bundledCatalogPreservesEveryActivityField()
    {
        StringBuilder catalog = new StringBuilder();
        for (LfgClient.Activity activity : LfgClient.ACTIVITIES)
        {
            catalog.append(String.join("\t", activity.id, activity.title, activity.category(),
                Boolean.toString(activity.combat), String.join(",", activity.skills),
                activity.raidBase(), String.join(",", activity.modes()), activity.iconKey)).append('\n');
        }
        assertEquals("62fdb379ebe22b1a815463a3cfea3f2686cf4e1d7ee82fa0feba9115d4b7e382",
            com.google.common.hash.Hashing.sha256().hashString(catalog,
                java.nio.charset.StandardCharsets.UTF_8).toString());
    }

    @Test public void activityCatalogIsUniqueAndIncludesSkillRequirements()
    {
        HashSet<String> ids = new HashSet<>();
        for (LfgClient.Activity activity : LfgClient.ACTIVITIES)
        {
            assertTrue(ids.add(activity.id));
            if (activity.isQuest()) assertTrue(activity.skills.isEmpty()); else assertTrue(activity.skills.size() > 0);
            assertEquals(activity, LfgClient.activity(activity.id));
        }
        assertEquals(32, ids.size());
        assertEquals("Quests", LfgClient.activity("shield_of_arrav").category());
        assertEquals("Quests", LfgClient.activity("heroes_quest").category());
        assertNull(LfgClient.activity("vetion"));
        assertNotNull(LfgClient.activity("dagannoth_kings"));
        assertNotNull(LfgClient.activity("volcanic_mine"));
        assertNull(LfgClient.activity("artio"));
        assertNull(LfgClient.activity("spindel"));
        assertNull(LfgClient.activity("calvarion"));
        assertEquals("Nightmare", LfgClient.activity("nightmare").title);
        assertNotNull(LfgClient.activity("yama"));
        assertNull(LfgClient.activity("chaos_elemental"));
        assertNull(LfgClient.activity("king_black_dragon"));
        assertEquals(java.util.List.of("Fishing"), LfgClient.activity("tempoross").skills);
        assertEquals(java.util.List.of("Firemaking"), LfgClient.activity("wintertodt").skills);
        assertEquals(java.util.List.of("Runecraft"), LfgClient.activity("guardians_of_the_rift").skills);
        assertEquals(java.util.List.of("Mining"), LfgClient.activity("zalcano").skills);
        assertNull(LfgClient.activity("god_wars"));
        assertTrue(LfgClient.activity("the_fractured_archive").raid);
        for (int i=1;i<LfgClient.ACTIVITIES.size();i++)
            assertTrue(LfgClient.ACTIVITIES.get(i-1).title.compareToIgnoreCase(
                LfgClient.ACTIVITIES.get(i).title)<=0);
        assertNull(LfgClient.activity("not-supported"));
    }

    @Test public void readsCollectionLogTotalsWithoutCountingItems()
    {
        LfgClient.Activity raid=LfgClient.activity("chambers_of_xeric");
        LfgRaidCounts.Count c=LfgRaidCounts.parse(raid,raid.raidTitle(),
            "Chambers of Xeric<br>Obtained: 12/23<br>Completions: <col=ffffff>1,234</col><br>Challenge Mode completions: 12");
        assertNotNull(c);
        assertEquals(1246,c.value);
        assertEquals(Integer.valueOf(1234),c.modes.get("normal"));
        assertEquals(Integer.valueOf(12),c.modes.get("cm"));
        assertEquals("collection_log",c.source);
        assertNull(LfgRaidCounts.parse(raid,"Tombs of Amascut","Completions: 42"));
        assertEquals(42,LfgRaidCounts.parse(raid,raid.raidTitle(),
            "Total completions: 42<br>Normal completions: 25<br>Challenge Mode completions: 17").value);
    }

    @Test public void readsServerDerivedChapterAndVerifiedSessionQueue()
        throws IOException
    {
        LfgClient.Activity activity = LfgClient.activity("tempoross");
        JsonObject result = new JsonObject();
        result.addProperty("activity", "tempoross");
        JsonArray rows = new JsonArray();
        JsonObject member = new JsonObject();
        member.addProperty("rsn", "Fish Knight");
        member.addProperty("chapter", "Holy Mafia");
        member.addProperty("mine", true);
        member.addProperty("expires_at", 9999999999L);
        JsonObject skills = new JsonObject();
        skills.addProperty("Fishing", 99);

        member.add("skills", skills);
        rows.add(member);
        result.add("members", rows);
        LfgClient.Snapshot snapshot = LfgClient.parse(activity, result);
        assertEquals("Holy Mafia", snapshot.members.get(0).chapter);
        assertTrue(snapshot.joined());
        assertTrue(snapshot.members.get(0).skillSummary(activity).contains("Fishing 99"));
        result.addProperty("activity", "nex");
        try
        {
            LfgClient.parse(activity, result);
            fail("Unexpected activity accepted");
        }
        catch (IOException expected)
        {
        }
    }

    @Test public void cachedRaidBoardPreservesEveryDifficultyAndExplicitOrder()
    {
        java.util.List<java.util.List<String>> rows = new java.util.ArrayList<>();
        for (java.util.List<LfgClient.Activity> row : LfgClient.RAID_ROWS)
        {
            rows.add(row.stream().map(a -> a.id).collect(java.util.stream.Collectors.toList()));
            assertThrows(UnsupportedOperationException.class, () -> row.clear());
        }
        assertEquals(java.util.List.of(
            java.util.List.of("chambers_of_xeric", "chambers_of_xeric_cm"),
            java.util.List.of("theatre_of_blood_entry", "theatre_of_blood", "theatre_of_blood_hard"),
            java.util.List.of("tombs_of_amascut_entry", "tombs_of_amascut", "tombs_of_amascut_expert"),
            java.util.List.of("the_fractured_archive")), rows);
        assertEquals(LfgClient.ACTIVITIES.stream().filter(a -> a.raid).count(),
            LfgClient.RAID_ROWS.stream().mapToLong(java.util.List::size).sum());
        assertThrows(UnsupportedOperationException.class, () -> LfgClient.RAID_ROWS.clear());
    }

    @Test public void optionalPartyFieldsRemainTolerantButRequiredMemberFieldsAreStrict()
        throws IOException
    {
        LfgClient.Activity activity = LfgClient.activity("chambers_of_xeric");
        JsonObject payload = new JsonObject();
        payload.addProperty("activity", activity.id);
        JsonArray members = new JsonArray();
        JsonObject member = new JsonObject();
        member.addProperty("rsn", "Raid Knight");
        member.addProperty("chapter", "Holy Empire");
        member.addProperty("mine", true);
        JsonObject skills = new JsonObject();
        for (String skill : activity.skills)
            skills.addProperty(skill, 99);
        member.add("skills", skills);
        members.add(member);
        payload.add("members", members);
        member.addProperty("raid_modes", 42);
        payload.add("parties", new JsonObject());
        LfgClient.Snapshot empty = LfgClient.parse(activity, payload);
        assertTrue(empty.parties.isEmpty());
        assertTrue(empty.members.get(0).raidModes.isEmpty());
        JsonObject modes = new JsonObject();
        modes.addProperty("normal", 17);
        modes.addProperty("cm", 3);
        modes.addProperty("expert", 999);
        member.add("raid_modes", modes);
        assertEquals(java.util.Map.of("normal", 17, "cm", 3), LfgClient.parse(activity, payload).members.get(0).raidModes);

        JsonArray parties = new JsonArray();
        parties.add(42);
        JsonObject party = new JsonObject();
        party.addProperty("id", "12345");
        JsonArray partyMembers = new JsonArray();
        partyMembers.add("ignored");
        JsonObject person = new JsonObject();
        person.addProperty("name", "Raid Knight");
        person.addProperty("leader", true);
        person.addProperty("combat", 126);
        partyMembers.add(person);
        party.add("members", partyMembers);
        parties.add(party);
        payload.add("parties", parties);
        LfgClient.ActiveParty active = LfgClient.parse(activity, payload).parties.get(0);
        assertEquals("12345", active.id);
        assertEquals(activity.id, active.activity);
        assertEquals(1, active.members.size());
        assertEquals("Guest", active.members.get(0).chapter);
        assertEquals(Integer.valueOf(126), active.members.get(0).combat);
        assertTrue(active.members.get(0).leader);
        assertThrows(UnsupportedOperationException.class, () -> active.members.clear());
        member.remove("mine");
        assertThrows(NullPointerException.class, () -> LfgClient.parse(activity, payload));
    }

    @Test public void raidCountBoundsAndExplicitTotalsRemainUnchanged()
    {
        LfgClient.Activity raid = LfgClient.activity("chambers_of_xeric");
        String title = raid.raidTitle();
        assertNull(LfgRaidCounts.parse(raid, title, "Obtained: 42"));
        assertNull(LfgRaidCounts.parse(raid, title,
            "Normal completions: 10,000,000<br>Challenge Mode completions: 1"));
        assertNull(LfgRaidCounts.parse(raid, title, "Total completions: 10,000,001"));
        assertEquals(10_000_000, LfgRaidCounts.parse(raid, title,
            "Normal completions: 9,999,999<br>Challenge Mode completions: 1").value);
        assertEquals(0, LfgRaidCounts.parse(raid, title, "Normal completions: 0").value);
        var explicit = LfgRaidCounts.parse(raid, title,
            "Total completions: 42<br>Normal completions: 25<br>Challenge Mode completions: 18");
        assertEquals(42, explicit.value);
        assertEquals(Integer.valueOf(18), explicit.modes.get("cm"));
        var single = LfgClient.activity("the_fractured_archive");
        assertEquals(Integer.valueOf(5), LfgRaidCounts.parse(single, single.raidTitle(),
            "Total completions: 5").modes.get("normal"));
    }
}
