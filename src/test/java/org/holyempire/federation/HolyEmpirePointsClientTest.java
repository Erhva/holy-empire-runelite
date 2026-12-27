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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HolyEmpirePointsClientTest
{
    @Test
    public void parsesPointsOverviewAndReports() throws IOException
    {
        String raw = "{"
            + "\"enabled\":true,"
            + "\"chapter\":\"Holy Chaos\","
            + "\"pending_count\":1,"
            + "\"message\":\"Added 5 pts for Harohad (Total: 12)\","
            + "\"members\":["
            + "  {\"rsn\":\"Harohad\",\"points\":12,\"current_rank\":\"Bronze\",\"eligible_rank\":\"Supervisor\",\"promote\":true},"
            + "  {\"rsn\":\"Erhva\",\"points\":100,\"current_rank\":\"Owner\",\"eligible_rank\":\"Beast\",\"promote\":false}"
            + "],"
            + "\"reports\":["
            + "  {\"number\":\"42\",\"title\":\"Empire Bossing\",\"attendees\":14,\"awarded\":false}"
            + "]"
            + "}";
        HolyEmpirePointsClient.Overview ov =
            HolyEmpirePointsClient.parse(new JsonParser().parse(raw).getAsJsonObject());
        assertTrue(ov.enabled);
        assertEquals("Holy Chaos", ov.chapter);
        assertEquals(1, ov.pendingCount);
        assertEquals(2, ov.members.size());
        assertTrue(ov.members.get(0).promote);
        assertEquals("Supervisor", ov.members.get(0).eligibleRank);
        assertFalse(ov.members.get(1).promote);
        assertEquals(1, ov.reports.size());
        assertEquals("42", ov.reports.get(0).number);
        assertFalse(ov.reports.get(0).awarded);
    }
}
