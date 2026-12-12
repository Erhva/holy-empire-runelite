/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.lang.reflect.Proxy;
import net.runelite.api.Player;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig.HighlightSetting;
import org.junit.Test;

import static org.junit.Assert.*;

/** Priority settings must not suppress Holy Empire while Player Indicators is off. */
public class EmpireDisabledPlayerIndicatorsTest
{
    private static Player friend()
    {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
            (instance, method, args) ->
            {
                switch (method.getName())
                {
                    case "isFriend": return true;
                    case "isFriendsChatMember": return false;
                    case "isClanMember": return false;
                    case "getTeam": return 0;
                    default: throw new AssertionError("Unexpected player method: " + method.getName());
                }
            });
    }

    private static PlayerIndicatorsConfig activeFriendConfig()
    {
        return new PlayerIndicatorsConfig()
        {
            @Override public HighlightSetting highlightFriends()
            {
                return HighlightSetting.ENABLED;
            }
        };
    }

    @Test public void disabledPlayerIndicatorsCannotBlockAnySavedPriority()
    {
        Player player = friend();
        PlayerIndicatorsConfig indicatorSettings = activeFriendConfig();
        for (EmpireHighlightPriority priority : EmpireHighlightPriority.values())
        {
            assertTrue("Player Indicators off: " + priority,
                EmpireHighlightPriority.canHighlight(priority, player, 0, false,
                    indicatorSettings, false, false));
        }
    }

    @Test public void enabledPlayerIndicatorsRetainSavedPrecedence()
    {
        Player player = friend();
        PlayerIndicatorsConfig indicatorSettings = activeFriendConfig();
        assertFalse(EmpireHighlightPriority.canHighlight(EmpireHighlightPriority.BELOW_FRIENDS,
            player, 0, false, indicatorSettings, false, true));
        assertTrue(EmpireHighlightPriority.canHighlight(EmpireHighlightPriority.BELOW_PARTY,
            player, 0, false, indicatorSettings, false, true));
    }

    @Test public void turningOffIndicatorsDoesNotBypassOtherOverlayGuards()
    {
        assertFalse(EmpireHighlightPriority.canHighlight(EmpireHighlightPriority.BELOW_OTHERS,
            null, 0, false, activeFriendConfig(), false, false));
    }
}
