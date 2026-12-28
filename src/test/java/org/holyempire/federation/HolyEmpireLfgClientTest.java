package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.HashSet;
import org.junit.Test;
import static org.junit.Assert.*;

public class HolyEmpireLfgClientTest
{
    @Test public void activityCatalogIsUniqueAndIncludesSkillRequirements()
    {
        HashSet<String> ids = new HashSet<>();
        for (HolyEmpireLfgClient.Activity activity : HolyEmpireLfgClient.ACTIVITIES)
        {
            assertTrue(ids.add(activity.id));
            if (activity.isQuest()) assertTrue(activity.skills.isEmpty()); else assertTrue(activity.skills.size() > 0);
            assertEquals(activity, HolyEmpireLfgClient.activity(activity.id));
        }
        assertEquals(32, ids.size());
        assertEquals("Quests", HolyEmpireLfgClient.activity("shield_of_arrav").category());
        assertEquals("Quests", HolyEmpireLfgClient.activity("heroes_quest").category());
        assertNull(HolyEmpireLfgClient.activity("vetion"));
        assertNotNull(HolyEmpireLfgClient.activity("dagannoth_kings"));
        assertNotNull(HolyEmpireLfgClient.activity("volcanic_mine"));
        assertNull(HolyEmpireLfgClient.activity("artio"));
        assertNull(HolyEmpireLfgClient.activity("spindel"));
        assertNull(HolyEmpireLfgClient.activity("calvarion"));
        assertEquals("Nightmare", HolyEmpireLfgClient.activity("nightmare").title);
        assertNotNull(HolyEmpireLfgClient.activity("yama"));
        assertNull(HolyEmpireLfgClient.activity("chaos_elemental"));
        assertNull(HolyEmpireLfgClient.activity("king_black_dragon"));
        assertEquals(java.util.List.of("Fishing"), HolyEmpireLfgClient.activity("tempoross").skills);
        assertEquals(java.util.List.of("Firemaking"), HolyEmpireLfgClient.activity("wintertodt").skills);
        assertEquals(java.util.List.of("Runecraft"), HolyEmpireLfgClient.activity("guardians_of_the_rift").skills);
        assertEquals(java.util.List.of("Mining"), HolyEmpireLfgClient.activity("zalcano").skills);
        assertNull(HolyEmpireLfgClient.activity("god_wars"));
        assertTrue(HolyEmpireLfgClient.activity("the_fractured_archive").raid);
        for (int i=1;i<HolyEmpireLfgClient.ACTIVITIES.size();i++)
            assertTrue(HolyEmpireLfgClient.ACTIVITIES.get(i-1).title.compareToIgnoreCase(
                HolyEmpireLfgClient.ACTIVITIES.get(i).title)<=0);
        assertNull(HolyEmpireLfgClient.activity("not-supported"));
    }

    @Test public void readsCollectionLogTotalsWithoutCountingItems()
    {
        HolyEmpireLfgClient.Activity raid=HolyEmpireLfgClient.activity("chambers_of_xeric");
        HolyEmpireLfgRaidCounts.Count c=HolyEmpireLfgRaidCounts.parse(raid,raid.raidTitle(),
            "Chambers of Xeric<br>Obtained: 12/23<br>Completions: <col=ffffff>1,234</col><br>Challenge Mode completions: 12");
        assertNotNull(c);
        assertEquals(1246,c.value);
        assertEquals(Integer.valueOf(1234),c.modes.get("normal"));
        assertEquals(Integer.valueOf(12),c.modes.get("cm"));
        assertEquals("collection_log",c.source);
        assertNull(HolyEmpireLfgRaidCounts.parse(raid,"Tombs of Amascut","Completions: 42"));
        assertEquals(42,HolyEmpireLfgRaidCounts.parse(raid,raid.raidTitle(),
            "Total completions: 42<br>Normal completions: 25<br>Challenge Mode completions: 17").value);
    }

    @Test public void readsServerDerivedChapterAndVerifiedSessionQueue()
        throws IOException
    {
        HolyEmpireLfgClient.Activity activity = HolyEmpireLfgClient.activity("tempoross");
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
        HolyEmpireLfgClient.Snapshot snapshot = HolyEmpireLfgClient.parse(activity, result);
        assertEquals("Holy Mafia", snapshot.members.get(0).chapter);
        assertTrue(snapshot.joined());
        assertTrue(snapshot.members.get(0).skillSummary(activity).contains("Fishing 99"));
        result.addProperty("activity", "nex");
        try
        {
            HolyEmpireLfgClient.parse(activity, result);
            fail("Unexpected activity accepted");
        }
        catch (IOException expected)
        {
        }
    }
}
