/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 */
package org.holyempire.federation;

import java.awt.Color;
import net.runelite.api.ChatMessageType;
import net.runelite.client.chat.QueuedMessage;
import org.junit.Test;
import static org.junit.Assert.*;

public class EmpireChatTextTest
{
	@Test public void chatTextKeepsLiteralPunctuationAndEscapesJagexTags()
	{
		String source = "Join \"Conrad 2in\" FC. It's R&D <col=ff0000>red</col> @everyone & friends";
		QueuedMessage output = EmpireChatText.coloredGameMessage(source, new Color(50, 120, 200));
		String formatted = output.getRuneLiteFormattedMessage();
		assertEquals(ChatMessageType.GAMEMESSAGE, output.getType());
		assertEquals(source, output.getValue());
		assertTrue(formatted.contains("Join \"Conrad 2in\" FC. It's R&D"));
		assertTrue(formatted.contains("<lt>col=ff0000<gt>red<lt>/col<gt>"));
		assertTrue(formatted.contains("<at>everyone & friends"));
		assertFalse(formatted.contains("<col=ff0000>"));
		for (String entity : new String[] {"&quot;", "&amp;", "&lt;", "&#39;"})
			assertFalse("Should never emit Swing HTML entity " + entity, formatted.contains(entity));
	}

	@Test public void eventReminderKeepsQuotedTitlesAndDoesNotRunInjectedTags()
	{
		String source = "Holy Empire: \"Barrows\" <img=12> event in 10 minutes! & bring friends";
		for (boolean starting : new boolean[] {false, true})
		{
			EmpireEventReminders.Alert alert =
				new EmpireEventReminders.Alert(source, net.runelite.client.config.Notification.ON,
					starting);
			QueuedMessage rendered = EmpireEventChatMessages.build(alert);
			assertEquals(source, rendered.getValue());
			assertTrue(rendered.getRuneLiteFormattedMessage().contains("\"Barrows\""));
			assertTrue(rendered.getRuneLiteFormattedMessage().contains("<lt>img=12<gt>"));
			assertFalse(rendered.getRuneLiteFormattedMessage().contains("<img=12>"));
			assertTrue(rendered.getRuneLiteFormattedMessage().contains("& bring friends"));
		}
	}

	@Test public void swordEmojiInEmpireEventTitleDoesNotProduceQuestionMarks()
	{
		DiscordEventsClient.Event event = new DiscordEventsClient.Event(
			"empire", "", "1562506241689788436",
			"🗡️🗡️W330 Invasion: Sacred Blade 🗡️🗡️", "", "scheduled", "World 330",
			java.time.Instant.parse("2026-12-03T00:00:00Z"), null,
			"https://discord.com/events/736564064834289774/1562506241689788436", "", 0, 0, 0, "");
		String original = EmpireEventReminders.message(event, 15);
		assertTrue("Do not change original feed title", event.name.startsWith("🗡️🗡️"));
		assertTrue("Native desktop notification can keep emojis", original.contains("🗡️"));
		EmpireEventReminders.Alert alert = new EmpireEventReminders.Alert(
			original, net.runelite.client.config.Notification.ON, false);
		QueuedMessage output = EmpireEventChatMessages.build(alert);
		String readable = "Holy Empire: W330 Invasion: Sacred Blade starts in about 15 minutes.";
		assertEquals(readable, output.getValue());
		assertTrue(output.getRuneLiteFormattedMessage().contains(readable));
		assertFalse(output.getRuneLiteFormattedMessage().contains("?"));
		assertFalse(output.getRuneLiteFormattedMessage().contains("🗡"));
		assertTrue("Reminder uses dark green", output.getRuneLiteFormattedMessage().contains("<col=007a30>"));
	}

	@Test public void discordSmartQuotesAndAccentsRemainReadableInGameChat()
	{
		QueuedMessage output = EmpireChatText.coloredGameMessage(
			"Join “Conrad 2in” — it’s a café… 🎉 <col=ff0000>look</col> & friends",
			Color.RED);
		assertEquals(
			"Join \"Conrad 2in\" - it's a cafe... <col=ff0000>look</col> & friends",
			output.getValue());
		assertTrue(output.getRuneLiteFormattedMessage().contains(
			"Join \"Conrad 2in\" - it's a cafe..."));
		assertFalse(output.getRuneLiteFormattedMessage().contains("🎉"));
		assertFalse(output.getRuneLiteFormattedMessage().contains("<col=ff0000>look"));
		assertTrue(output.getRuneLiteFormattedMessage().contains("<lt>col=ff0000<gt>"));
		assertFalse(output.getRuneLiteFormattedMessage().contains("&quot;"));
	}

	@Test public void manualAttendanceAndBanSyncStyleMessagesUseTheSameSafeRenderer()
	{
		String attendance = "Attendance for \"A&B\" <col=000000> is still running";
		String ban = "Holy Empire: \"Bans\" <img=4> Open Clans > Settings";
		for (String sample : new String[] {attendance, ban})
		{
			QueuedMessage message = EmpireChatText.coloredGameMessage(sample, Color.RED);
			assertEquals(sample, message.getValue());
			assertTrue(message.getRuneLiteFormattedMessage().contains("\""));
			if (sample.contains("&"))
				assertTrue(message.getRuneLiteFormattedMessage().contains("&"));
			assertFalse(message.getRuneLiteFormattedMessage().contains("&quot;"));
			assertFalse(message.getRuneLiteFormattedMessage().contains("<col=000000>"));
			assertFalse(message.getRuneLiteFormattedMessage().contains("<img=4>"));
		}
	}
}
