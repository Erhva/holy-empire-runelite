/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.client.util.Filepath;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

public class WomSnapshotCacheTest
{
	@Rule public TemporaryFolder folder = new TemporaryFolder();

	private WomDirectoryClient.Snapshot fullSnapshot()
	{
		Map<String, List<String>> members = new HashMap<>();
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters = new HashMap<>();
		for (int i = 0; i < WomDirectoryClient.GROUPS.length; i++)
		{
			String player = "test" + i;
			String clan = WomDirectoryClient.CLANS[i];
			members.put(player, Collections.singletonList(clan));
			chapters.put(clan, Collections.singletonList(
								   new WomDirectoryClient.ChapterMember(player, "owner", false, "")));
		}
		return new WomDirectoryClient.Snapshot(members, chapters, 0, java.util.Collections.emptySet(), false, ChapterDirectory.legacy());
	}

	@Test public void loginAgainUsesSnapshotWithoutNetwork() throws Exception
	{
		Filepath path =
			Filepath.Unchecked.getRooted(folder.getRoot().toPath()).joinSegment("wom-cache.json");
		AtomicInteger requests = new AtomicInteger();
		WomSnapshotCache cache = new WomSnapshotCache();
		long now = 1_800_000_000_000L;
		WomSnapshotCache.Result first = cache.get(now, path, () -> {
			requests.incrementAndGet();
			return fullSnapshot();
		});
		assertFalse(first.stale);
		WomSnapshotCache.Result second = cache.get(now + 1000, path, () -> {
			requests.incrementAndGet();
			throw new IOException("Should not make API calls on login");
		});
		assertFalse(second.stale);
		assertEquals(1, requests.get());
	}

	@Test public void equipmentRefreshBypassesFreshCacheWithoutContactingWom() throws Exception
	{
		Filepath path = Filepath.Unchecked.getRooted(folder.getRoot().toPath())
							.joinSegment("vexillum-cache.json");
		long now = 1_800_000_000_000L;
		AtomicInteger fetches = new AtomicInteger();
		WomSnapshotCache cache = new WomSnapshotCache();
		cache.get(now, path, () -> {
			fetches.incrementAndGet();
			return fullSnapshot();
		});
		cache.get(now + 1000, path, () -> {
			fetches.incrementAndGet();
			return fullSnapshot();
		});
		assertEquals(1, fetches.get());
		WomSnapshotCache.Result refreshed = cache.get(now + 2000, path, () -> {
			fetches.incrementAndGet();
			return fullSnapshot();
		}, true);
		assertFalse(refreshed.stale);
		assertEquals("Vexillum forces one CDN refresh despite fresh local cache", 2, fetches.get());
	}

	@Test public void nativeMemberMissingFromFreshDiskCacheRefreshesImmediatelyAndRetriesPaced() throws Exception
	{
		Filepath path = Filepath.Unchecked.getRooted(folder.getRoot().toPath()).joinSegment("pending-member.json");
		long now = 1_800_000_000_000L;
		new WomSnapshotCache().get(now, path, this::fullSnapshot);
		WomSnapshotCache cache = new WomSnapshotCache();
		AtomicInteger requests = new AtomicInteger();
		WomSnapshotCache.Fetcher fetch = () -> {
			requests.incrementAndGet();
			return fullSnapshot();
		};
		// A guest or a known member must not cause extra network traffic.
		assertFalse(cache.get(now + 1000, path, fetch, false, "").snapshot.eligible("Harohad"));
		assertTrue(cache.get(now + 1000, path, fetch, false, "test0").snapshot.eligible("test0"));
		assertEquals(0, requests.get());
		assertFalse(cache.get(now + 1000, path, fetch, false, "Harohad").snapshot.eligible("Harohad"));
		assertEquals(1, requests.get());
		cache.get(now + 2000, path, fetch, false, "Harohad");
		cache.get(now + 3000, path, fetch, false, "newalt");
		assertEquals("Missing-member refresh pacing is shared across account changes", 1, requests.get());
		WomDirectoryClient.Snapshot original = fullSnapshot();
		Map<String, List<String>> members = new HashMap<>(original.members);
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters = new HashMap<>(original.chapters);
		members.put("harohad", List.of("Holy Chaos"));
		var chaos = new java.util.ArrayList<>(chapters.get("Holy Chaos"));
		chaos.add(new WomDirectoryClient.ChapterMember("Harohad", "bronze", true, "Erhva"));
		chapters.put("Holy Chaos", chaos);
		WomDirectoryClient.Snapshot updated = new WomDirectoryClient.Snapshot(members, chapters, 0,
			Set.of(), false, ChapterDirectory.legacy());
		long after = now + 1000 + WomSnapshotCache.MISSING_MEMBER_REFRESH_MS;
		assertTrue(cache.get(after, path, () -> {
			requests.incrementAndGet();
			return updated;
		}, false, "Harohad").snapshot.eligible("Harohad"));
		cache.get(after + 1000, path, fetch, false, "Harohad");
		assertEquals("Once synchronized, the usual cache TTL applies", 2, requests.get());
	}

	@Test public void missingMemberRefreshHonorsExistingFailureBackoff() throws Exception
	{
		Filepath path = Filepath.Unchecked.getRooted(folder.getRoot().toPath()).joinSegment("pending-failure.json");
		long now = 1_800_000_000_000L;
		new WomSnapshotCache().get(now, path, this::fullSnapshot);
		WomSnapshotCache cache = new WomSnapshotCache();
		AtomicInteger requests = new AtomicInteger();
		WomSnapshotCache.Fetcher failing = () -> {
			requests.incrementAndGet();
			throw new IOException("CDN unavailable");
		};
		assertTrue(cache.get(now + 1000, path, failing, false, "Harohad").stale);
		assertTrue(cache.get(now + 1000 + WomSnapshotCache.MISSING_MEMBER_REFRESH_MS,
			path, failing, false, "Harohad").stale);
		assertEquals("An unconfirmed member cannot bypass failure backoff", 1, requests.get());
	}

	@Test public void restartReusesFreshDiskCache() throws Exception
	{
		Filepath path =
			Filepath.Unchecked.getRooted(folder.getRoot().toPath()).joinSegment("wom-cache.json");
		long now = 1_800_000_000_000L;
		new WomSnapshotCache().get(now, path, this::fullSnapshot);
		WomSnapshotCache freshProcess = new WomSnapshotCache();
		WomSnapshotCache.Result result = freshProcess.get(now + 3000, path, () -> {
			throw new IOException("No WOM fetch permitted while cached");
		});
		assertFalse(result.stale);
		assertTrue(result.snapshot.eligible("test0"));
		assertEquals(
			"House of 465",
			result.snapshot.chapters.get("House of 465").get(0).readableRank().equals("Owner")
				? "House of 465"
				: "missing");
	}

	@Test public void linkedMainAndAltAttributionSurviveCacheRestart() throws Exception
	{
		Filepath path = Filepath.Unchecked.getRooted(folder.getRoot().toPath())
			.joinSegment("alt-roster.json");
		long now = 1_800_000_000_000L;
		WomDirectoryClient.Snapshot original = fullSnapshot();
		Map<String, List<WomDirectoryClient.ChapterMember>> chapters =
			new HashMap<>(original.chapters);
		chapters.put("Holy Chaos", java.util.Arrays.asList(
			new WomDirectoryClient.ChapterMember("Erhva", "deputy_owner", false, ""),
			new WomDirectoryClient.ChapterMember("Harohad", "bronze", true, "Erhva")));
		WomDirectoryClient.Snapshot withAlt = new WomDirectoryClient.Snapshot(
			original.members, chapters, now, java.util.Collections.emptySet(), false, ChapterDirectory.legacy());
		new WomSnapshotCache().get(now, path, () -> withAlt);
		com.google.gson.JsonObject disk = new com.google.gson.JsonParser()
			.parse(new String(java.nio.file.Files.readAllBytes(folder.getRoot().toPath().resolve("alt-roster.json")), java.nio.charset.StandardCharsets.UTF_8))
			.getAsJsonObject();
		assertEquals(3, disk.get("schema").getAsInt());
		WomSnapshotCache.Result restored =
			new WomSnapshotCache().get(now + 3000, path, () -> {
				throw new IOException("New network request not required");
			});
		List<WomDirectoryClient.ChapterMember> roster = restored.snapshot.chapters.get("Holy Chaos");
		assertEquals(2, roster.size());
		assertFalse(roster.get(0).alt);
		assertEquals("", roster.get(0).altSubtitle());
		assertTrue(roster.get(1).alt);
		assertEquals("Erhva", roster.get(1).altOf);
		assertEquals("Alt of Erhva", roster.get(1).altSubtitle());
	}

	@Test public void legacyCacheWithoutAltMetadataRequiresCdnRefresh() throws Exception
	{
		Filepath path = Filepath.Unchecked.getRooted(folder.getRoot().toPath())
			.joinSegment("legacy-roster.json");
		long now = 1_800_000_000_000L;
		new WomSnapshotCache().get(now, path, this::fullSnapshot);
		String disk = new String(java.nio.file.Files.readAllBytes(folder.getRoot().toPath().resolve("legacy-roster.json")), java.nio.charset.StandardCharsets.UTF_8);
		assertTrue(disk.contains("\"schema\":3"));
		path.write(disk.replace("\"schema\":3", "\"schema\":2")
			.getBytes(java.nio.charset.StandardCharsets.UTF_8));
		AtomicInteger cdnCalls = new AtomicInteger();
		WomSnapshotCache.Result refreshed = new WomSnapshotCache().get(
			now + 2000, path, () -> {
				cdnCalls.incrementAndGet();
				return fullSnapshot();
			});
		assertEquals("Old caches missing alt metadata must be rejected", 1, cdnCalls.get());
		assertFalse(refreshed.stale);
	}

	@Test public void cachedNonmemberWarningHashesSurviveRestart() throws Exception
	{
		Filepath path = Filepath.Unchecked.getRooted(folder.getRoot().toPath())
							.joinSegment("wom-warning-cache.json");
		long now = 1_800_000_000_000L;
		WomDirectoryClient.Snapshot original = fullSnapshot();
		Set<String> warningHashes =
			Collections.singleton(PublicBanWarnings.hash("Non Member"));
		WomDirectoryClient.Snapshot withWarnings = new WomDirectoryClient.Snapshot(
			original.members, original.chapters, now, warningHashes, true, ChapterDirectory.legacy());
		new WomSnapshotCache().get(now, path, () -> withWarnings);
		WomSnapshotCache.Result restored = new WomSnapshotCache().get(now + 3000, path, () -> {
			throw new IOException("No network request needed on fresh cache");
		});
		assertTrue(restored.snapshot.publicBanStatusAvailable);
		assertTrue(PublicBanWarnings.matches(
			"Non Member", restored.snapshot.publicBanHashes, restored.snapshot.members));
	}

	@Test public void failedRefreshRetainsOldPublicRosterAndBacksOff() throws Exception
	{
		Filepath path =
			Filepath.Unchecked.getRooted(folder.getRoot().toPath()).joinSegment("wom-cache.json");
		long now = 1_800_000_000_000L;
		WomSnapshotCache cache = new WomSnapshotCache();
		cache.get(now, path, this::fullSnapshot);
		AtomicInteger attempts = new AtomicInteger();
		WomSnapshotCache.Result stale = cache.get(now + WomSnapshotCache.FRESH_MS + 1, path, () -> {
			attempts.incrementAndGet();
			throw new IOException("WOM HTTP 429");
		});
		assertTrue(stale.stale);
		assertTrue(stale.snapshot.eligible("test8"));
		WomSnapshotCache.Result duringCooldown =
			cache.get(now + WomSnapshotCache.FRESH_MS + 1000, path, () -> {
				attempts.incrementAndGet();
				throw new IOException("No request during backoff");
			});
		assertTrue(duringCooldown.stale);
		assertEquals(1, attempts.get());
	}

	@Test public void excessiveStalenessIsNotAccepted() throws Exception
	{
		Filepath path =
			Filepath.Unchecked.getRooted(folder.getRoot().toPath()).joinSegment("wom-cache.json");
		long now = 1_800_000_000_000L;
		new WomSnapshotCache().get(now, path, this::fullSnapshot);
		try
		{
			new WomSnapshotCache().get(now + WomSnapshotCache.MAX_STALE_MS + 1, path,
									   () -> { throw new IOException("WOM offline"); });
			fail("Must fail instead of using expired snapshot");
		}
		catch (IOException expected)
		{
			assertEquals("WOM offline", expected.getMessage());
		}
	}

	@Test public void symlinkCacheCannotReadOutsidePluginDirectory() throws Exception
	{
		Path outer = folder.getRoot().toPath();
		Path isolated = folder.newFolder("private-cache").toPath();
		Filepath outside = Filepath.Unchecked.getRooted(outer).joinSegment("outside.json");
		long now = 1_800_000_000_000L;
		new WomSnapshotCache().get(now, outside, this::fullSnapshot);
		java.nio.file.Files.createSymbolicLink(isolated.resolve("wom-cache.json"),
											   outer.resolve("outside.json"));
		Filepath inside = Filepath.Unchecked.getRooted(isolated).joinSegment("wom-cache.json");
		AtomicInteger fetches = new AtomicInteger();
		WomSnapshotCache.Result result = new WomSnapshotCache().get(now + 1000, inside, () -> {
			fetches.incrementAndGet();
			return fullSnapshot();
		});
		assertEquals("Symlink cache cannot substitute external saved roster", 1, fetches.get());
		assertTrue(result.snapshot.eligible("test0"));
	}

	@Test public void corruptCacheIsIgnored() throws Exception
	{
		Filepath path =
			Filepath.Unchecked.getRooted(folder.getRoot().toPath()).joinSegment("wom-cache.json");
		path.write("{corrupt-json".getBytes(java.nio.charset.StandardCharsets.UTF_8));
		WomSnapshotCache.Result current =
			new WomSnapshotCache().get(1_800_000_000_000L, path, this::fullSnapshot);
		assertTrue(current.snapshot.eligible("test15"));
	}

	@Test public void boundedPluginReadChecksBothSizeLimits() throws Exception
	{
		Filepath file = Filepath.Unchecked.getRooted(folder.getRoot().toPath()).joinSegment("bounded.bin");
		byte[] bytes = {1, 2, 3, 4};
		file.write(bytes);
		assertArrayEquals(bytes, AtomicPluginFile.readBounded(file, 4, 4));
		assertNull(AtomicPluginFile.readBounded(file, 1, 3));
		assertNull(AtomicPluginFile.readBounded(file, 5, 8));
		file.write(new byte[]{9});
		assertArrayEquals(new byte[]{9}, AtomicPluginFile.readBounded(file, 1, 4));
		file.write(new byte[0]);
		assertNull(AtomicPluginFile.readBounded(file, 1, 4));
	}

	@Test public void boundedPluginReadNeverFollowsSymlinks() throws Exception
	{
		Path target = folder.newFile("outside.bin").toPath();
		java.nio.file.Files.write(target, new byte[]{1, 2, 3, 4});
		Path inner = folder.newFolder("bounded-private").toPath();
		java.nio.file.Files.createSymbolicLink(inner.resolve("link.bin"), target);
		try
		{
			Filepath link = Filepath.Unchecked.getRooted(inner).joinSegment("link.bin");
			assertNull(AtomicPluginFile.readBounded(link, 1, 4));
		}
		catch (IOException | SecurityException expected)
		{
			// Rejecting the symlink while resolving or opening it is also safe.
		}
	}

}
