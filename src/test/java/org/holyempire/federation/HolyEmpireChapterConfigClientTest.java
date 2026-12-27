/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.gson.JsonParser;
import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class HolyEmpireChapterConfigClientTest
{
    @Test
    public void parsesChapterConfigurationSnapshot() throws IOException
    {
        String raw = "{"
            + "\"chapter\":\"Holy Chaos\","
            + "\"points\":{"
            + "  \"opted_in\":true,"
            + "  \"default_rank\":\"bronze\","
            + "  \"discord_join_rank\":\"chaos\","
            + "  \"progression\":["
            + "    {\"rank\":\"bronze\",\"minimum_points\":0},"
            + "    {\"rank\":\"supervisor\",\"minimum_points\":7}"
            + "  ]"
            + "},"
            + "\"recruitment\":{\"channel_id\":\"1540034566847471716\"},"
            + "\"attendance\":{\"channel_id\":\"123456789012345678\"}"
            + "}";
        HolyEmpireChapterConfigClient.Config cfg =
            HolyEmpireChapterConfigClient.parse(new JsonParser().parse(raw).getAsJsonObject());
        assertEquals("Holy Chaos", cfg.chapter);
        assertTrue(cfg.pointsOptedIn);
        assertEquals("bronze", cfg.defaultRank);
        assertEquals("chaos", cfg.discordJoinRank);
        assertEquals(2, cfg.progression.size());
        assertEquals("supervisor", cfg.progression.get(1).rank);
        assertEquals(7, cfg.progression.get(1).minimumPoints);
        assertEquals("1540034566847471716", cfg.recruitmentChannelId);
        assertEquals("123456789012345678", cfg.attendanceChannelId);
    }
}
