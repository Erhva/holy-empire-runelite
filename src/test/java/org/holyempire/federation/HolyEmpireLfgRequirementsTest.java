/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.lang.reflect.Proxy;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HolyEmpireLfgRequirementsTest
{
    private static Client fakeClient(final int combatLevel, final Map<Skill, Integer> skills,
                                     final Map<Integer, Integer> varbits, final Map<Integer, Integer> varps)
    {
        return fakeClient(combatLevel, skills, varbits, varps, 0);
    }

    private static Client fakeClient(final int combatLevel, final Map<Skill, Integer> skills,
                                     final Map<Integer, Integer> varbits, final Map<Integer, Integer> varps,
                                     final int questResponse)
    {
        final Player player = (Player) Proxy.newProxyInstance(
            Player.class.getClassLoader(),
            new Class<?>[] {Player.class},
            (p, m, args) -> "getCombatLevel".equals(m.getName()) ? combatLevel : defaultReturn(m.getReturnType()));
        return (Client) Proxy.newProxyInstance(
            Client.class.getClassLoader(),
            new Class<?>[] {Client.class},
            (p, m, args) -> {
                switch (m.getName())
                {
                    case "getLocalPlayer":
                        return player;
                    case "getRealSkillLevel":
                        return skills.getOrDefault((Skill) args[0], 1);
                    case "getVarbitValue":
                        return varbits.getOrDefault((Integer) args[0], 0);
                    case "getVarpValue":
                        return varps.getOrDefault((Integer) args[0], 0);
                    case "getIntStack":
                        return new int[] {questResponse, 0};
                    default:
                        return defaultReturn(m.getReturnType());
                }
            });
    }

    private static Object defaultReturn(Class<?> type)
    {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        return null;
    }

    @Test
    public void requirementNamesAndOrderRemainTheSameForEveryQuestAndSkill()
    {
        Client low = fakeClient(1, Map.of(), Map.of(), Map.of(), 1);
        Map<String, List<String>> expected = Map.ofEntries(
            Map.entry("zalcano", List.of("Song of the Elves completed")),
            Map.entry("wintertodt", List.of("50 Firemaking")),
            Map.entry("tempoross", List.of("35 Fishing")),
            Map.entry("guardians_of_the_rift", List.of("Temple of the Eye completed")),
            Map.entry("volcanic_mine", List.of("Bone Voyage completed", "50 Mining")),
            Map.entry("the_fractured_archive", List.of("While Guthix Sleeps completed")),
            Map.entry("theatre_of_blood", List.of("Priest in Peril completed")),
            Map.entry("theatre_of_blood_entry", List.of("Priest in Peril completed")),
            Map.entry("theatre_of_blood_hard", List.of("Priest in Peril completed")),
            Map.entry("nightmare", List.of("Priest in Peril completed")),
            Map.entry("tombs_of_amascut", List.of("Beneath Cursed Sands completed")),
            Map.entry("tombs_of_amascut_entry", List.of("Beneath Cursed Sands completed")),
            Map.entry("tombs_of_amascut_expert", List.of("Beneath Cursed Sands completed")),
            Map.entry("chambers_of_xeric", List.of("Client of Kourend completed")),
            Map.entry("chambers_of_xeric_cm", List.of("Client of Kourend completed")),
            Map.entry("yama", List.of("A Kingdom Divided completed")),
            Map.entry("nex", List.of("The Frozen Door completed")),
            Map.entry("hueycoatl", List.of("Children of the Sun completed")),
            Map.entry("shield_of_arrav", List.of("Shield of Arrav started")),
            Map.entry("heroes_quest", List.of("Shield of Arrav completed", "Lost City completed",
                "Merlin's Crystal completed", "Dragon Slayer I completed", "Heroes' Quest started"))
        );
        expected.forEach((activity, labels) ->
            assertEquals(activity, labels, LfgRequirements.missingRequirements(low, activity)));
        Client started = fakeClient(1, Map.of(), Map.of(), Map.of(), 0);
        assertTrue(LfgRequirements.missingRequirements(started, "shield_of_arrav").isEmpty());
        assertEquals(4, LfgRequirements.missingRequirements(started, "heroes_quest").size());
        Client finished = fakeClient(1, Map.of(), Map.of(), Map.of(), 2);
        assertTrue(LfgRequirements.missingRequirements(finished, "heroes_quest").isEmpty());
    }

    @Test
    public void enforcesSkillCombatAndDiaryRequirements()
    {
        Map<Skill, Integer> skills = new EnumMap<>(Skill.class);
        skills.put(Skill.FIREMAKING, 49);
        skills.put(Skill.FISHING, 34);
        Map<Integer, Integer> varbits = new HashMap<>();
        Map<Integer, Integer> varps = new HashMap<>();

        Client low = fakeClient(35, skills, varbits, varps);
        assertFalse(LfgRequirements.missingRequirements(low, "wintertodt").isEmpty());
        assertFalse(LfgRequirements.missingRequirements(low, "tempoross").isEmpty());
        assertFalse(LfgRequirements.missingRequirements(low, "pest_control").isEmpty());
        assertFalse(LfgRequirements.missingRequirements(low, "callisto").isEmpty());
        assertFalse(LfgRequirements.missingRequirements(low, "venenatis").isEmpty());

        skills.put(Skill.FIREMAKING, 50);
        skills.put(Skill.FISHING, 35);
        varbits.put(VarbitID.WILDERNESS_DIARY_MEDIUM_COMPLETE, 1);
        Client ready = fakeClient(40, skills, varbits, varps);
        assertTrue(LfgRequirements.missingRequirements(ready, "wintertodt").isEmpty());
        assertTrue(LfgRequirements.missingRequirements(ready, "tempoross").isEmpty());
        assertTrue(LfgRequirements.missingRequirements(ready, "pest_control").isEmpty());
        assertTrue(LfgRequirements.missingRequirements(ready, "callisto").isEmpty());
        assertTrue(LfgRequirements.missingRequirements(ready, "venenatis").isEmpty());
    }

    @Test
    public void enforcesGwdBossAccessAndBossSpecificLevels()
    {
        Map<Skill, Integer> skills = new EnumMap<>(Skill.class);
        skills.put(Skill.STRENGTH, 59);
        skills.put(Skill.AGILITY, 59);
        skills.put(Skill.RANGED, 69);
        skills.put(Skill.HITPOINTS, 69);
        Map<Integer, Integer> varbits = new HashMap<>();
        Map<Integer, Integer> varps = new HashMap<>();
        varps.put(VarPlayerID.TROLL_QUEST, 20);

        Client blocked = fakeClient(100, skills, varbits, varps);
        List<String> kreeMissing = LfgRequirements.missingRequirements(blocked, "gwd_kree_arra");
        assertEquals(List.of("Troll Stronghold (Partial Completion) or Easy Combat Achievements",
            "60 Strength or 60 Agility", "70 Ranged"), kreeMissing);

        // Defeated Dad (30) + 60 Agility + 70 Ranged satisfies Kree'arra
        varps.put(VarPlayerID.TROLL_QUEST, 30);
        skills.put(Skill.AGILITY, 60);
        skills.put(Skill.RANGED, 70);
        assertTrue(LfgRequirements.missingRequirements(blocked, "gwd_kree_arra").isEmpty());

        // Easy CA also satisfies GWD entry even without Troll Stronghold
        varps.put(VarPlayerID.TROLL_QUEST, 0);
        varbits.put(VarbitID.CA_TIER_STATUS_EASY, 1);
        assertTrue(LfgRequirements.missingRequirements(blocked, "gwd_kree_arra").isEmpty());

        // Zilyana 70 Agility, Graardor 70 Strength, K'ril 70 Hitpoints
        assertFalse(LfgRequirements.missingRequirements(blocked, "gwd_zilyana").isEmpty());
        assertFalse(LfgRequirements.missingRequirements(blocked, "gwd_graardor").isEmpty());
        assertFalse(LfgRequirements.missingRequirements(blocked, "gwd_kril_tsutsaroth").isEmpty());

        skills.put(Skill.AGILITY, 70);
        skills.put(Skill.STRENGTH, 70);
        skills.put(Skill.HITPOINTS, 70);
        assertTrue(LfgRequirements.missingRequirements(blocked, "gwd_zilyana").isEmpty());
        assertTrue(LfgRequirements.missingRequirements(blocked, "gwd_graardor").isEmpty());
        assertTrue(LfgRequirements.missingRequirements(blocked, "gwd_kril_tsutsaroth").isEmpty());
    }

    @Test
    public void omitsOverlappingGwdStrengthAndFormatsOnePerLine()
    {
        Map<Skill, Integer> skills = new EnumMap<>(Skill.class);
        skills.put(Skill.STRENGTH, 50);
        skills.put(Skill.AGILITY, 50);
        Map<Integer, Integer> varbits = new HashMap<>();
        Map<Integer, Integer> varps = new HashMap<>();
        Client low = fakeClient(80, skills, varbits, varps);

        List<String> graardor = LfgRequirements.missingRequirements(low, "gwd_graardor");
        assertEquals(2, graardor.size());
        assertEquals("Troll Stronghold (Partial Completion) or Easy Combat Achievements", graardor.get(0));
        assertEquals("70 Strength", graardor.get(1));

        String formatted = LfgRequirements.formatMissing(graardor);
        assertEquals(
            "Requirements not met:\nTroll Stronghold (Partial Completion) or Easy Combat Achievements\n70 Strength",
            formatted);
    }
}
