/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import javax.swing.SwingUtilities;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.Test;

import static org.junit.Assert.*;

/** Regression tests for RuneLite Plugin Hub network-origin restrictions. */
public class EventImageLoaderTest
{
	private static final String EVENT = "234567890123456789";
	private static final String HASH = "abcdef0123456789abcdef0123456789";

	@Test public void acceptsOnlyFirstPartyPublicEventCovers()
	{
		String allowed =
			"https://roster.holyempireosrs.cc/v2/event-images/" + EVENT + "/" + HASH + ".png";
		assertTrue(EventImageLoader.approvedPublicUrl(allowed, EVENT));
		assertFalse(EventImageLoader.approvedPublicUrl(
			"https://cdn.discordapp.com/guild-events/" + EVENT + "/" + HASH + ".png", EVENT));
		assertFalse(EventImageLoader.approvedPublicUrl(
			"https://roster.holyempireosrs.cc.evil.example/v2/event-images/" + EVENT + "/" + HASH +
				".png",
			EVENT));
		assertFalse(EventImageLoader.approvedPublicUrl(allowed + "?redirect=1", EVENT));
		assertFalse(EventImageLoader.approvedPublicUrl(allowed, "999999999999999999"));
	}

	@Test public void rejectsMalformedOrMissingImageOrigins()
	{
		assertFalse(EventImageLoader.approvedPublicUrl(null, EVENT));
		assertFalse(EventImageLoader.approvedPublicUrl("", EVENT));
		assertFalse(EventImageLoader.approvedPublicUrl(
			"https://roster.holyempireosrs.cc/v2/event-images/" + EVENT + "/../image.png", EVENT));
	}

	@Test public void firstPartyImageIsDecodedAsynchronouslyUsingInjectedOkHttp() throws Exception
	{
		BufferedImage original = new BufferedImage(3, 4, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream stream = new ByteArrayOutputStream();
		assertTrue(ImageIO.write(original, "png", stream));
		byte[] png = stream.toByteArray();
		OkHttpClient http =
			new OkHttpClient.Builder()
				.addInterceptor(chain
								-> new Response.Builder()
									   .request(chain.request())
									   .protocol(Protocol.HTTP_1_1)
									   .code(200)
									   .message("OK")
									   .body(ResponseBody.create(MediaType.parse("image/png"), png))
									   .build())
				.build();
		EventImageLoader loader = new EventImageLoader(http, () -> null);
		try
		{
			String url =
				"https://roster.holyempireosrs.cc/v2/event-images/" + EVENT + "/" + HASH + ".png";
			DiscordEventsClient.Event event = new DiscordEventsClient.Event(
				"empire", "", EVENT, "Test", "", "scheduled", "", Instant.now(),
				Instant.now().plusSeconds(1800),
				"https://discord.com/events/123456789012345678/" + EVENT, url, 0, 0, 0, "");
			CountDownLatch finished = new CountDownLatch(1);
			AtomicReference<ImageIcon> result = new AtomicReference<>();
			loader.load(event, icon -> {
				result.set(icon);
				finished.countDown();
			});
			assertTrue("Async image callback should complete", finished.await(5, TimeUnit.SECONDS));
			assertNotNull("Image must decode successfully", result.get());
			assertEquals(3, result.get().getIconWidth());
			assertEquals(4, result.get().getIconHeight());
		}
		finally
		{
			loader.close();
		}
	}
	@Test public void concurrentRequestsShareFetchAndFailedResultCache() throws Exception
	{
		AtomicInteger calls = new AtomicInteger();
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		OkHttpClient http = new OkHttpClient.Builder().addInterceptor(chain -> {
			calls.incrementAndGet();
			started.countDown();
			try
			{
				if (!release.await(5, TimeUnit.SECONDS))
					throw new java.io.IOException("Timed out waiting for second subscriber");
			}
			catch (InterruptedException ex)
			{
				Thread.currentThread().interrupt();
				throw new java.io.IOException(ex);
			}
			return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
				.code(503).message("Unavailable").body(ResponseBody.create(MediaType.parse("text/plain"), "")).build();
		}).build();
		EventImageLoader loader = new EventImageLoader(http, () -> null);
		try
		{
			DiscordEventsClient.Event event = publicEvent();
			CountDownLatch finished = new CountDownLatch(2);
			AtomicInteger nullOnEdt = new AtomicInteger();
			java.util.function.Consumer<ImageIcon> listener = icon -> {
				if (icon == null && SwingUtilities.isEventDispatchThread()) nullOnEdt.incrementAndGet();
				finished.countDown();
			};
			loader.load(event, listener);
			assertTrue(started.await(5, TimeUnit.SECONDS));
			loader.load(event, listener);
			release.countDown();
			assertTrue(finished.await(5, TimeUnit.SECONDS));
			assertEquals(2, nullOnEdt.get());
			assertEquals(1, calls.get());
			CountDownLatch cached = new CountDownLatch(1);
			loader.load(event, icon -> {
				if (icon == null && SwingUtilities.isEventDispatchThread()) nullOnEdt.incrementAndGet();
				cached.countDown();
			});
			assertTrue(cached.await(5, TimeUnit.SECONDS));
			assertEquals(3, nullOnEdt.get());
			assertEquals("Negative cache should avoid redundant fetch", 1, calls.get());
		}
		finally
		{
			release.countDown();
			loader.close();
		}
	}

	@Test public void rejectedWorkerStillNotifiesSubscriberOnEdt() throws Exception
	{
		AtomicInteger calls = new AtomicInteger();
		OkHttpClient http = new OkHttpClient.Builder().addInterceptor(chain -> {
			calls.incrementAndGet();
			throw new java.io.IOException("Unexpected fetch");
		}).build();
		EventImageLoader loader = new EventImageLoader(http, () -> null);
		loader.close();
		CountDownLatch finished = new CountDownLatch(1);
		loader.load(publicEvent(), icon -> {
			if (icon == null && SwingUtilities.isEventDispatchThread()) finished.countDown();
		});
		assertTrue(finished.await(5, TimeUnit.SECONDS));
		assertEquals(0, calls.get());
	}

	private static DiscordEventsClient.Event publicEvent()
	{
		return new DiscordEventsClient.Event("empire", "", EVENT, "Test", "", "scheduled", "",
			Instant.now(), Instant.now().plusSeconds(1800),
			"https://discord.com/events/123456789012345678/" + EVENT,
			"https://roster.holyempireosrs.cc/v2/event-images/" + EVENT + "/" + HASH + ".png", 0, 0, 0, "");
	}

	@Test public void sharedMemoryDecoderEnforcesBothDimensionAndPixelLimits() throws Exception
	{
		BufferedImage source = new BufferedImage(3, 4, BufferedImage.TYPE_INT_ARGB);
		source.setRGB(1, 2, 0xff123456);
		ByteArrayOutputStream data = new ByteArrayOutputStream();
		assertTrue(ImageIO.write(source, "png", data));
		byte[] png = data.toByteArray();
		assertNull(EmpireAssets.readBoundedImage(png, 3, 12));
		assertNull(EmpireAssets.readBoundedImage(png, 4, 11));
		BufferedImage decoded = EmpireAssets.readBoundedImage(png, 4, 12);
		assertNotNull(decoded);
		assertEquals(source.getRGB(1, 2), decoded.getRGB(1, 2));
		assertNull(EmpireAssets.readBoundedImage(new byte[] {1, 2, 3}, 4, 12));
	}

}
