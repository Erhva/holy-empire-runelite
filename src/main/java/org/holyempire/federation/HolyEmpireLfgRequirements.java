/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import static com.google.common.base.Strings.isNullOrEmpty;

/** Client-side activity requirement checks for LFG listings. */
final class HolyEmpireLfgRequirements
{
	private HolyEmpireLfgRequirements()
	{
	}

	static List<String> missingRequirements(Client client, String activityId)
	{
		if (client == null || isNullOrEmpty(activityId))
		{
			return Collections.emptyList();
		}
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
				{
					missing.add("40 Combat Level");
				}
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
				{
					missing.add("Medium Wilderness Diary completed");
				}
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
		{
			return "";
		}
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
		{
			missing.add("Troll Stronghold (Partial Completion) or Easy Combat Achievements");
		}
		if (includeStrOrAgi)
		{
			int str = client.getRealSkillLevel(Skill.STRENGTH);
			int agi = client.getRealSkillLevel(Skill.AGILITY);
			if (str < 60 && agi < 60)
			{
				missing.add("60 Strength or 60 Agility");
			}
		}
	}

	private static void requireQuestFinished(Client client, Quest quest, String label, List<String> missing)
	{
		if (quest.getState(client) != QuestState.FINISHED)
		{
			missing.add(label);
		}
	}

	private static void requireQuestStarted(Client client, Quest quest, String label, List<String> missing)
	{
		if (quest.getState(client) == QuestState.NOT_STARTED)
		{
			missing.add(label);
		}
	}

	private static void requireSkill(Client client, Skill skill, int minLevel, String label, List<String> missing)
	{
		if (client.getRealSkillLevel(skill) < minLevel)
		{
			missing.add(label);
		}
	}
}
