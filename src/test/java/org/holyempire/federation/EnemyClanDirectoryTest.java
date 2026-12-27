package org.holyempire.federation;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnemyClanDirectoryTest
{
    @Test public void parsesOnlyWomGroup12431()
        throws Exception
    {
        JsonObject doc = new JsonObject();
        doc.addProperty("schema_version", 1);
        doc.addProperty("group_id", 12431);
        doc.addProperty("generated_at", System.currentTimeMillis() / 1000L);
        JsonArray memberships = new JsonArray();
        memberships.add("Enemy Knight");
        doc.add("members", memberships);
        Set<String> names = EnemyClanDirectory.parse(doc);
        assertTrue(EnemyClanDirectory.contains(names, "enemy_knight"));
        assertFalse(EnemyClanDirectory.contains(names, "Not Enemy"));
        doc.addProperty("group_id", 12432);
        try
        {
            EnemyClanDirectory.parse(doc);
            fail("A different WOM group must never be trusted");
        }
        catch (IOException expected)
        {
        }
    }

    @Test public void doesNotExposeEnemyRosterToEmpireSearch()
    {
        assertFalse(java.util.Arrays.stream(WomDirectoryClient.GROUPS)
            .anyMatch(id -> id == EnemyClanDirectory.WOM_GROUP_ID));
    }
}
