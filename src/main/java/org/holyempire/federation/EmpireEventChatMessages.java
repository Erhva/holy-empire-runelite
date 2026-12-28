/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.awt.Color;
import net.runelite.client.chat.QueuedMessage;

/** Default chat-only event notifications, independent of focus or tray settings. */
final class EmpireEventChatMessages
{
	private static final Color REMINDER_GREEN = new Color(0x007a30);
	private static final Color START_GREEN = new Color(0x00cc00);

	private EmpireEventChatMessages()
	{
	}

	static QueuedMessage build(EmpireEventReminders.Alert alert)
	{
		return EmpireChatText.coloredGameMessage(
			alert.text, alert.starting ? START_GREEN : REMINDER_GREEN);
	}
}
