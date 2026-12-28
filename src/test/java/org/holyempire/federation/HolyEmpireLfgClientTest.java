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
}
