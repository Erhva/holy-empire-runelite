package org.holyempire.federation;

import net.runelite.api.gameval.ItemID;
import org.junit.Test;
import static org.junit.Assert.*;

public class HolyEmpireBannerCountOverlayTest
{
    @Test public void differentEmpireChapterBannersCountTogether()
    {
        HolyEmpireBannerCountOverlay.Counts result = new HolyEmpireBannerCountOverlay.Counts();
        result.add(ItemID.CLAN_VEXILLUM_BLUE, true);
        result.add(ItemID.CLAN_VEXILLUM_RED, true);
        result.add(ItemID.CLAN_VEXILLUM_BLUE, false);
        assertEquals(2, result.empire);
        assertEquals(1, result.other);

    }

    @Test public void nonBannerEquipmentIsIgnored()
    {
        HolyEmpireBannerCountOverlay.Counts result = new HolyEmpireBannerCountOverlay.Counts();
        result.add(ItemID.BRONZE_SWORD, true);
        result.add(-1, false);
        assertEquals(0, result.empire);
        assertEquals(0, result.other);
    }
}
