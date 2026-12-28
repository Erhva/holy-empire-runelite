/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.Color;
import java.text.Normalizer;
import net.runelite.api.ChatMessageType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.util.Text;

import static com.google.common.base.Strings.isNullOrEmpty;

/** One safe Jagex-chat formatting path for all user-visible Empire notices. */
final class EmpireChatText
{
	private EmpireChatText()
	{
	}

	/** OSRS game chat cannot render emoji and many Discord Unicode symbols.
	 * Keep the full Unicode title in the Events panel and native notifications;
	 * only game-chat messages are converted to readable ASCII. */
	static String readableGameText(String source)
	{
		if (isNullOrEmpty(source))
		{
			return "";
		}
		String decomposed = Normalizer.normalize(source, Normalizer.Form.NFKD);
		StringBuilder result = new StringBuilder(decomposed.length());
		for (int offset = 0; offset < decomposed.length();)
		{
			int character = decomposed.codePointAt(offset);
			offset += Character.charCount(character);
			switch (character)
			{
				case '\u2018':
				case '\u2019':
				case '\u201a':
				case '\u201b':
				case '\u2032':
					result.append('\'');
					break;
				case '\u201c':
				case '\u201d':
				case '\u201e':
				case '\u201f':
				case '\u2033':
					result.append('"');
					break;
				case '\u2010':
				case '\u2011':
				case '\u2012':
				case '\u2013':
				case '\u2014':
				case '\u2015':
				case '\u2212':
					result.append('-');
					break;
				case '\u2026':
					result.append("...");
					break;
				default:
					int type = Character.getType(character);
					if (character >= 0x20 && character <= 0x7e)
					{
						result.append((char)character);
					}
					else if (type == Character.NON_SPACING_MARK ||
						type == Character.COMBINING_SPACING_MARK ||
						type == Character.ENCLOSING_MARK ||
						character == 0x200d || character == 0x200c)
					{
						// Remove accents following NFKD, emoji modifiers,
						// variation selectors and zero-width joiners.
					}
					else
					{
						// Replace unsupported emoji/symbols with a separator,
						// not the visible question marks emitted by game chat.
						result.append(' ');
					}
			}
		}
		return result.toString().replaceAll("\\s+", " ").trim();
	}

	static QueuedMessage coloredGameMessage(String message, Color color)
	{
		// Game chat uses Jagex markup, not Swing HTML entities. Strip only
		// unrenderable Unicode, then escape markup while preserving quotes.
		String readable = readableGameText(message);
		String formatted = new ChatMessageBuilder()
			.append(color, Text.escapeJagex(readable))
			.build();
		return QueuedMessage.builder()
			.type(ChatMessageType.GAMEMESSAGE)
			.value(readable)
			.runeLiteFormattedMessage(formatted)
			.build();
	}
}
