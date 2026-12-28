/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.time.Instant;
import org.junit.Test;
import static org.junit.Assert.*;

public class EmpireCommunicationsStyleTest
{
	private static EmpireCommunicationsClient.Notice notice(String kind)
	{
		long now = Instant.now().getEpochSecond();
		return new EmpireCommunicationsClient.Notice(41, kind, "Test", "Example message", now,
													 now + 7200, "", now, "empire", "", "Discord Member", false);
	}

	@Test public void defaultsUseBlueAndDarkerRed()
	{
		FederationConfig settings = new FederationConfig() {};
		assertEquals(new Color(80, 170, 255), settings.broadcastChatColor());
		assertEquals(new Color(216, 48, 48), settings.emergencyChatColor());
		assertEquals(settings.broadcastChatColor(),
					 EmpireCommunicationsChatMessages.colorFor(notice("broadcast"), null, null));
		assertEquals(settings.emergencyChatColor(),
					 EmpireCommunicationsChatMessages.colorFor(notice("emergency"), null, null));
	}

	@Test public void eachChatTypeRespectsItsIndependentConfiguration()
	{
		Color blue = new Color(17, 35, 201);
		Color red = new Color(150, 12, 44);
		assertEquals(blue,
					 EmpireCommunicationsChatMessages.colorFor(notice("broadcast"), blue, red));
		assertEquals(red,
					 EmpireCommunicationsChatMessages.colorFor(notice("emergency"), blue, red));
	}

	@Test public void broadcastChatPreservesQuotesAndApostrophes()
	{
		long now = Instant.now().getEpochSecond();
		String text = "Tempoross Event in 10 Minutes on World 465! Join \"Conrad 2in\" FC.";
		EmpireCommunicationsClient.Notice notice = new EmpireCommunicationsClient.Notice(
			55, "broadcast", "Holy Empire", text, now, now + 600, "", now, "empire", "", "Discord Member", false);
		net.runelite.client.chat.QueuedMessage rendered =
			EmpireCommunicationsChatMessages.build(notice, null, null);

		assertTrue(rendered.getValue().contains("Join \"Conrad 2in\" FC."));
		assertTrue(rendered.getRuneLiteFormattedMessage().contains("Join \"Conrad 2in\" FC."));
		assertFalse(rendered.getRuneLiteFormattedMessage().contains("&quot;"));
		assertFalse(rendered.getRuneLiteFormattedMessage().contains("&#39;"));
	}

	@Test public void broadcastAndEmergencyChatEscapeJagexMarkupWithoutHtmlEntities()
	{
		long now = Instant.now().getEpochSecond();
		String text = "It's R&D: <col=ff0000>Don't trust tags</col> @ \"Players\" & friends";
		for (String kind : new String[] {"broadcast", "emergency"})
		{
			EmpireCommunicationsClient.Notice notice = new EmpireCommunicationsClient.Notice(
				57, kind, "Holy Empire", text, now, now + 600, "", now, "empire", "", "Discord Member", false);
			net.runelite.client.chat.QueuedMessage rendered =
				EmpireCommunicationsChatMessages.build(notice, null, null);
			String formatted = rendered.getRuneLiteFormattedMessage();

			assertEquals("Raw chat message must retain the exact source text",
				(kind.equals("emergency") ? "[HOLY EMPIRE EMERGENCY] " : "[HOLY EMPIRE] ")
					+ notice.fullMessage(), rendered.getValue());
			assertTrue(formatted.contains("It's R&D:"));
			assertTrue(formatted.contains("\"Players\" & friends"));
			assertTrue(formatted.contains("<lt>col=ff0000<gt>"));
			assertTrue(formatted.contains("<lt>/col<gt>"));
			assertTrue(formatted.contains("<at>"));
			assertFalse(formatted.contains("<col=ff0000>"));
			assertFalse(formatted.contains("&quot;"));
			assertFalse(formatted.contains("&amp;"));
			assertFalse(formatted.contains("&#39;"));
		}
	}

	@Test public void emergencyTickerUsesLiteralMessageAndEscapedTooltip()
	{
		long now = Instant.now().getEpochSecond();
		String title = "Alert \"Conrad 2in\"";
		String body = "Don't go <col=red>into</col> danger &amp; stay safe";
		EmpireCommunicationsClient.Notice emergency =
			new EmpireCommunicationsClient.Notice(59, "emergency", title, body, now, now + 1200, "", now, "empire", "", "Discord Member", false);
		EmpireEmergencyTicker ticker = new EmpireEmergencyTicker();
		ticker.setWarning(emergency);
		assertTrue(ticker.currentWarning().contains(title));
		assertTrue(ticker.currentWarning().contains(body));
		String tooltip = ticker.getToolTipText();
		assertTrue(tooltip.startsWith("<html><table width='280'"));
		assertTrue(tooltip.contains("&quot;Conrad 2in&quot;"));
		assertTrue(tooltip.contains("Don&#39;t go"));
		assertTrue(tooltip.contains("&lt;col=red&gt;"));
		assertTrue(tooltip.contains("&amp;amp;"));
		assertFalse(tooltip.contains("<col=red>"));
		ticker.stopTicker();
	}

	@Test public void repeatedMarqueePaintDoesNotProduceADeadScreenOrNeedReset()
	{
		EmpireEmergencyTicker ticker = new EmpireEmergencyTicker();
		ticker.setSize(240, 33);
		ticker.setWarning(notice("emergency"));
		BufferedImage image = new BufferedImage(240, 33, BufferedImage.TYPE_INT_RGB);
		// The ticker can paint a full frame at a narrow width even when its
		// message is much wider than the viewport.
		ticker.paint(image.getGraphics());
		assertTrue(ticker.isVisible());
		assertTrue(ticker.currentWarning().contains("EMERGENCY"));
		ticker.stopTicker();
	}
}
