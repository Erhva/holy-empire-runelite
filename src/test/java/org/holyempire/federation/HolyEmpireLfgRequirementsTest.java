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
                        return new int[] {0, 0};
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
    public void enforcesSkillCombatAndDiaryRequirements()
    {
        Map<Skill, Integer> skills = new EnumMap<>(Skill.class);
        skills.put(Skill.FIREMAKING, 49);
        skills.put(Skill.FISHING, 34);
        Map<Integer, Integer> varbits = new HashMap<>();
        Map<Integer, Integer> varps = new HashMap<>();

        Client low = fakeClient(35, skills, varbits, varps);
        assertFalse(HolyEmpireLfgRequirements.missingRequirements(low, "wintertodt").isEmpty());
        assertFalse(HolyEmpireLfgRequirements.missingRequirements(low, "tempoross").isEmpty());
        assertFalse(HolyEmpireLfgRequirements.missingRequirements(low, "pest_control").isEmpty());
        assertFalse(HolyEmpireLfgRequirements.missingRequirements(low, "callisto").isEmpty());
        assertFalse(HolyEmpireLfgRequirements.missingRequirements(low, "venenatis").isEmpty());

        skills.put(Skill.FIREMAKING, 50);
        skills.put(Skill.FISHING, 35);
        varbits.put(VarbitID.WILDERNESS_DIARY_MEDIUM_COMPLETE, 1);
        Client ready = fakeClient(40, skills, varbits, varps);
        assertTrue(HolyEmpireLfgRequirements.missingRequirements(ready, "wintertodt").isEmpty());
        assertTrue(HolyEmpireLfgRequirements.missingRequirements(ready, "tempoross").isEmpty());
        assertTrue(HolyEmpireLfgRequirements.missingRequirements(ready, "pest_control").isEmpty());
        assertTrue(HolyEmpireLfgRequirements.missingRequirements(ready, "callisto").isEmpty());
        assertTrue(HolyEmpireLfgRequirements.missingRequirements(ready, "venenatis").isEmpty());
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
        List<String> kreeMissing = HolyEmpireLfgRequirements.missingRequirements(blocked, "gwd_kree_arra");
        assertEquals(3, kreeMissing.size());

        // Defeated Dad (30) + 60 Agility + 70 Ranged satisfies Kree'arra
        varps.put(VarPlayerID.TROLL_QUEST, 30);
        skills.put(Skill.AGILITY, 60);
        skills.put(Skill.RANGED, 70);
        assertTrue(HolyEmpireLfgRequirements.missingRequirements(blocked, "gwd_kree_arra").isEmpty());

        // Easy CA also satisfies GWD entry even without Troll Stronghold
        varps.put(VarPlayerID.TROLL_QUEST, 0);
        varbits.put(VarbitID.CA_TIER_STATUS_EASY, 1);
        assertTrue(HolyEmpireLfgRequirements.missingRequirements(blocked, "gwd_kree_arra").isEmpty());

        // Zilyana 70 Agility, Graardor 70 Strength, K'ril 70 Hitpoints
        assertFalse(HolyEmpireLfgRequirements.missingRequirements(blocked, "gwd_zilyana").isEmpty());
        assertFalse(HolyEmpireLfgRequirements.missingRequirements(blocked, "gwd_graardor").isEmpty());
        assertFalse(HolyEmpireLfgRequirements.missingRequirements(blocked, "gwd_kril_tsutsaroth").isEmpty());

        skills.put(Skill.AGILITY, 70);
        skills.put(Skill.STRENGTH, 70);
        skills.put(Skill.HITPOINTS, 70);
        assertTrue(HolyEmpireLfgRequirements.missingRequirements(blocked, "gwd_zilyana").isEmpty());
        assertTrue(HolyEmpireLfgRequirements.missingRequirements(blocked, "gwd_graardor").isEmpty());
        assertTrue(HolyEmpireLfgRequirements.missingRequirements(blocked, "gwd_kril_tsutsaroth").isEmpty());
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

        List<String> graardor = HolyEmpireLfgRequirements.missingRequirements(low, "gwd_graardor");
        assertEquals(2, graardor.size());
        assertEquals("Troll Stronghold (Partial Completion) or Easy Combat Achievements", graardor.get(0));
        assertEquals("70 Strength", graardor.get(1));

        String formatted = HolyEmpireLfgRequirements.formatMissing(graardor);
        assertEquals(
            "Requirements not met:\nTroll Stronghold (Partial Completion) or Easy Combat Achievements\n70 Strength",
            formatted);
    }
}
