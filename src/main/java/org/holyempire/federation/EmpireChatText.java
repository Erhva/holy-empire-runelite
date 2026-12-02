/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.Color;
import net.runelite.api.ChatMessageType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.util.Text;

/** One safe Jagex-chat formatting path for all user-visible Empire notices. */
final class EmpireChatText
{
	private EmpireChatText()
	{
	}

	static QueuedMessage coloredGameMessage(String message, Color color)
	{
		// Swing HTML escaping is not valid here. Jagex escaping preserves
		// quotes, apostrophes and ampersands, but blocks color/image tags.
		String formatted = new ChatMessageBuilder()
			.append(color, Text.escapeJagex(message))
			.build();
		return QueuedMessage.builder()
			.type(ChatMessageType.GAMEMESSAGE)
			.value(message)
			.runeLiteFormattedMessage(formatted)
			.build();
	}
}
