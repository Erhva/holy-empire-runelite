/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import com.google.common.io.BaseEncoding;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Component;
import java.awt.Dimension;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.FontID;
import net.runelite.api.GameState;
import net.runelite.api.clan.ClanChannel;
import net.runelite.api.clan.ClanChannelMember;
import net.runelite.api.clan.ClanMember;
import net.runelite.api.clan.ClanRank;
import net.runelite.api.clan.ClanSettings;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.api.widgets.JavaScriptCallback;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetPositionMode;
import net.runelite.api.widgets.WidgetTextAlignment;
import net.runelite.api.widgets.WidgetType;
import net.runelite.client.util.Text;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static com.google.common.base.Strings.isNullOrEmpty;
import static com.google.common.base.Strings.nullToEmpty;
import static javax.swing.Box.createVerticalStrut;
import static org.holyempire.federation.UiText.uiText;
import static org.holyempire.federation.ValidationChecks.rejectIf;
import static org.holyempire.federation.WomDirectoryClient.normalize;

// Related package-private implementations share this compilation unit.
// Each type retains its original class name and class-file identity.

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Read-only combined private ban view. Retrieved only with a verified officer's
 * bearer token. The response is NEVER written to disk or RuneLite settings.
 */
final class BanDirectoryClient
{
	static final int MAX_RESPONSE = 600_000;
	static final int MAX_ENTRIES = 5000;
	static final long CACHE_MILLIS = 5 * 60 * 1000L;

	private BanDirectoryClient()
	{
	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Entry
	{
		final String chapter;
		final String name;
		final String identityStatus;
		final long capturedAt;
		final String category;
		final String reason;
		final String reasonOperator;
		final boolean discordPosted;


	}

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Chapter
	{
		final String name;
		final long capturedAt;
		final int revision;


	}

	static final class Snapshot
	{
		final List<Entry> entries;
		final Map<String, Chapter> chapters;

		Snapshot(List<Entry> entries, Map<String, Chapter> chapters)
		{
			this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
			this.chapters = Collections.unmodifiableMap(new LinkedHashMap<>(chapters));
		}
	}

	static Snapshot fetch(String chapter, String base, String bearer, OkHttpClient client)
		throws Exception
	{
		String approvedChapter = BanRegistry.officialChapter(chapter);
		if (approvedChapter == null)
			throw new IllegalArgumentException("Unknown chapter.");
		if (!BanUploadClient.acceptedEndpoint(base))
			throw new IllegalArgumentException("Official HTTPS ban endpoint required.");
		if (bearer == null || bearer.length() < 24 || bearer.length() > 256)
			throw new IllegalArgumentException("Officer credential is missing.");
		var requestJson = new JsonObject();
		requestJson.addProperty("chapter", approvedChapter);
		requestJson.addProperty("mode", "list");
		OkHttpClient bounded = BoundedHttp.client(client, 5, 8);
		Request request =
			BoundedHttp.authorizedJsonPost(base.replaceAll("/+$", "") + "/v1/ban-check", bearer,
			BoundedHttp.utf8JsonBody(requestJson.toString().getBytes(StandardCharsets.UTF_8)));
		try (Response response = bounded.newCall(request).execute())
		{
			BoundedHttp.requireOk(response, "Private ban directory returned HTTP ", ".");
			byte[] bytes = BoundedHttp.read(response.body(), MAX_RESPONSE,
				"Private ban directory response too large.", "Private ban directory response too large.");
			try
			{
				JsonObject document = JsonFields.parseObject(bytes);
				rejectIf(document.get("schema_version").getAsInt() != 1 ||
					!"ban-list".equals(document.get("kind").getAsString()), "Unexpected private ban directory schema.");
				JsonArray rawEntries = document.getAsJsonArray("entries");
				JsonArray rawChapters = document.getAsJsonArray("snapshots");
				rejectIf(rawEntries == null || rawEntries.size() > MAX_ENTRIES || rawChapters == null ||
					rawChapters.size() > ChapterCatalog.ORDERED.size(), "Private ban directory exceeds safe limits.");
				Map<String, Chapter> chapters = new LinkedHashMap<>();
				for (JsonElement element : rawChapters)
				{
					JsonObject row = element.getAsJsonObject();
					String chapterName = row.get("chapter").getAsString();
					long when = row.get("captured_at").getAsLong();
					int revision = row.get("revision").getAsInt();
					rejectIf(BanRegistry.officialChapter(chapterName) == null || when <= 0 ||
						revision < 1 || chapters.containsKey(chapterName), "Invalid chapter snapshot metadata.");
					chapters.put(chapterName, new Chapter(chapterName, when, revision));
				}
				List<Entry> entries = new ArrayList<>();
				for (JsonElement element : rawEntries)
				{
					JsonObject row = element.getAsJsonObject();
					String from = row.get("chapter").getAsString();
					String name = row.get("current_name").getAsString();
					String identity = row.get("identity_status").getAsString();
					long when = row.get("captured_at").getAsLong();
					rejectIf(!chapters.containsKey(from) ||
						BanRegistry.validName(name) == null ||
						!(identity.equals("tracked") || identity.equals("unresolved")) ||
						when != chapters.get(from).capturedAt, "Invalid private ban directory entry.");
					String category = JsonFields.optionalString(row, "category", "");
					String reason = JsonFields.optionalString(row, "reason", "");
					String operator = JsonFields.optionalString(row, "reason_operator", "");
					boolean published = JsonFields.flag(row, "discord_posted");
					rejectIf((!category.isEmpty() && !BanReasonClient.CATEGORIES.contains(category)) ||
						reason.length() > 400 || operator.length() > 32, "Invalid private ban reason metadata.");
					entries.add(new Entry(from, name, identity, when,
						category, reason, operator, published));
				}
				return new Snapshot(entries, chapters);
			}
			catch (IOException failure)
			{
				throw failure;
			}
			catch (RuntimeException failure)
			{
				throw new IOException("Invalid private ban directory response.", failure);
			}
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Admin-only, explicitly requested reason metadata and Servo-Skull publication. */
final class BanReasonClient
{
	static final String CHANNEL_ID = "1391781923365453945";
	static final String GUILD_ID = "736564064834289774";
	static final Set<String> CATEGORIES = Collections.unmodifiableSet(
		new HashSet<>(Arrays.asList(
			"Begging", "Scamming/Luring", "Botting/RWT", "Harassment", "Other")));

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Result
	{
		final String name;
		final boolean published;
		final String discordUrl;
		final String message;


	}

	private BanReasonClient() {}

	/** Clear an officer-authorized private reason without changing the ban. */
	static Result clear(String chapter, String rsn, int revision, String endpoint,
						String bearer, OkHttpClient http) throws IOException
	{
		rejectIf(!BanUploadClient.acceptedEndpoint(endpoint) ||
			bearer == null || bearer.length() < 24 || bearer.length() > 256 ||
			BanRegistry.officialChapter(chapter) == null ||
			BanRegistry.validName(rsn) == null || revision < 1, uiText("ban.reason.clear.authorization"));
		var data = new JsonObject();
		data.addProperty("action", "clear_reason");
		data.addProperty("chapter", chapter);
		data.addProperty("rsn", rsn);
		data.addProperty("revision", revision);
		OkHttpClient bounded = BoundedHttp.client(http, 5, 12);
		Request request = BoundedHttp.authorizedJsonPost(endpoint.replaceAll("/+$", "") + "/v1/ban-sync", bearer,
			BoundedHttp.utf8JsonBody(data.toString().getBytes(StandardCharsets.UTF_8)));
		try (Response response = bounded.newCall(request).execute())
		{
			BoundedHttp.requireOk(response, "Could not clear ban reason (HTTP ", "). Refresh the private ban list and retry.");
			byte[] raw = BoundedHttp.read(response.body(), 4096,
				"Invalid reason-clear acknowledgement.", "Invalid reason-clear acknowledgement.");
			try
			{
				JsonObject doc = JsonFields.parseObject(raw);
				rejectIf(!doc.get("ok").getAsBoolean() ||
					!doc.get("cleared").getAsBoolean() ||
					!chapter.equals(doc.get("chapter").getAsString()) ||
					!WomDirectoryClient.normalize(rsn).equals(
						WomDirectoryClient.normalize(doc.get("rsn").getAsString())), "Reason-clear response mismatch.");
				boolean posted = doc.get("discord_posted").getAsBoolean();
				return new Result(rsn, posted, "",
					uiText("saved.ban.reason") +
					(posted ? uiText("any.earlier.servo")
						: ""));
			}
			catch (RuntimeException bad)
			{
				throw new IOException("Invalid reason-clear response.", bad);
			}
		}
	}

	static JsonObject payload(String chapter, String rsn, String category,
							  String reason, int revision, boolean publish)
	{
		if (BanRegistry.officialChapter(chapter) == null ||
			BanRegistry.validName(rsn) == null ||
			!CATEGORIES.contains(category) || reason == null || reason.length() > 400 ||
			revision < 1 || reason.chars().anyMatch(c -> (c < 32 && c != '\n' &&
				c != '\t') || c == 127))
			throw new IllegalArgumentException("Invalid ban reason or category.");
		var body = new JsonObject();
		body.addProperty("action", "annotate");
		body.addProperty("chapter", chapter);
		body.addProperty("rsn", rsn);
		body.addProperty("category", category);
		body.addProperty("reason", reason);
		body.addProperty("revision", revision);
		body.addProperty("publish", publish);
		return body;
	}

	static Result send(String chapter, String rsn, String category, String reason,
					   int revision, boolean publish, String endpoint, String bearer,
					   OkHttpClient http) throws IOException
	{
		rejectIf(!BanUploadClient.acceptedEndpoint(endpoint) ||
			bearer == null || bearer.length() < 24 || bearer.length() > 256, uiText("ban.reason.save.authorization"));
		byte[] requestBytes = payload(chapter,rsn,category,reason,revision,publish)
			.toString().getBytes(StandardCharsets.UTF_8);
		rejectIf(requestBytes.length > 4096, "Ban reason request exceeds safe limit.");
		OkHttpClient bounded = BoundedHttp.client(http, 5, 12);
		Request request = BoundedHttp.authorizedJsonPost(endpoint.replaceAll("/+$", "") + "/v1/ban-sync", bearer,
			BoundedHttp.utf8JsonBody(requestBytes));
		try (Response response = bounded.newCall(request).execute())
		{
			BoundedHttp.requireOk(response, "Ban reason was not saved (HTTP ", "). Please refresh the ban list and retry.");
			byte[] raw = BoundedHttp.read(response.body(), 4096,
				"Invalid ban reason acknowledgement.", "Ban reason acknowledgement exceeds safe limit.");
			try
			{
				JsonObject doc = JsonFields.parseObject(raw);
				rejectIf(!doc.get("ok").getAsBoolean() || !doc.get("saved").getAsBoolean() ||
					!chapter.equals(doc.get("chapter").getAsString()) ||
					!category.equals(doc.get("category").getAsString()), "Ban reason acknowledgement mismatch.");
				String confirmed = doc.get("rsn").getAsString();
				rejectIf(BanRegistry.validName(confirmed) == null, "Unrecognized banned name in acknowledgement.");
				boolean posted = doc.get("published").getAsBoolean();
				String url = posted ? doc.get("discord_url").getAsString() : "";
				if (posted && !url.matches(
					"https://discord\\.com/channels/" + GUILD_ID + "/" +
					CHANNEL_ID + "/[0-9]{15,22}"))
					throw new IOException("Invalid Servo-Skull message destination.");
				String message = posted
					? uiText("ban.reason.saved")
					: publish
					  ? uiText("ban.reason.post.unconfirmed")
					  : uiText("ban.reason.private.only");
				return new Result(confirmed,posted,url,message);
			}
			catch (RuntimeException bad)
			{
				throw new IOException("Invalid ban reason response.",bad);
			}
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Centered post-sync workflow. Neither storing nor posting occurs on form creation. */
final class BanReasonDialog
{
	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	static final class Choice
	{
		final String rsn;
		final String category;
		final String reason;
		final boolean publish;
		final boolean another;


	}

	static final class Form
	{
		final JPanel panel = new JPanel();
		final JComboBox<String> player;
		final JComboBox<String> category = new JComboBox<>(
			new String[]{"Begging", "Scamming/Luring", "Botting/RWT", "Harassment", "Other"});
		final JTextArea reason = new JTextArea(4, 32);
		final JCheckBox publish = new JCheckBox(
			uiText("post.entry.via"));
		final JLabel counter = SwingTextSafety.plainLabel("0 / 400");

		Form(BanRegistry.Snapshot snapshot, BanUploadClient.Receipt receipt)
		{
			LinkedHashSet<String> order = new LinkedHashSet<>(receipt.newBans);
			order.addAll(snapshot.names);
			player = new JComboBox<>(order.toArray(new String[0]));
			player.setName("holyEmpireBanReasonPlayer");
			category.setName("holyEmpireBanReasonCategory");
			// Deliberately no preselected reason category. The admin must
			// make an affirmative choice rather than saving Begging by default.
			category.setSelectedIndex(-1);
			reason.setName("holyEmpireBanReasonText");
			publish.setName("holyEmpireBanReasonPublish");
			counter.setName("holyEmpireBanReasonCount");
			publish.setSelected(false);
			panel.setName("holyEmpireBanReasonForm");
			panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
			panel.add(SwingTextSafety.plainLabel(receipt.message));
			panel.add(createVerticalStrut(8));
			panel.add(SwingTextSafety.plainLabel(
				uiText("add.staff.only")));
			panel.add(createVerticalStrut(7));
			panel.add(SwingTextSafety.plainLabel("Banned RuneScape username"));
			panel.add(player);
			panel.add(createVerticalStrut(6));
			panel.add(SwingTextSafety.plainLabel("Category"));
			panel.add(category);
			panel.add(createVerticalStrut(6));
			panel.add(SwingTextSafety.plainLabel("Reason (optional)"));
			reason.setLineWrap(true);
			reason.setWrapStyleWord(true);
			var scroll = new JScrollPane(reason);
			scroll.setPreferredSize(new Dimension(350, 95));
			panel.add(scroll);
			panel.add(counter);
			reason.getDocument().addDocumentListener(new DocumentListener()
			{
				private void update() { counter.setText(reason.getText().length() + " / 400"); }
				@Override public void insertUpdate(DocumentEvent e) { update(); }
				@Override public void removeUpdate(DocumentEvent e) { update(); }
				@Override public void changedUpdate(DocumentEvent e) { update(); }
			});
			panel.add(createVerticalStrut(9));
			panel.add(publish);
			panel.add(SwingTextSafety.plainLabel(
				uiText("posting.optional.requires")));
		}

		Choice choice(boolean another)
		{
			String rsn = (String)player.getSelectedItem();
			String selected = (String)category.getSelectedItem();
			String entered = reason.getText().trim();
			// Clicking Save with no input is equivalent to Skip: do not
			// create a category, reason, or Discord notice for this ban.
			if (selected == null && entered.isEmpty() && !publish.isSelected())
				return null;
			if (BanRegistry.validName(rsn) == null ||
				!BanReasonClient.CATEGORIES.contains(selected) ||
				entered.length() > 400)
				throw new IllegalArgumentException(uiText("choose.valid.ban"));
			return new Choice(rsn,selected,entered,publish.isSelected(),another);
		}
	}

	private BanReasonDialog() {}

	/** Returns null if the admin skips. Never posts without two explicit actions. */
	static Choice ask(Component parent, BanRegistry.Snapshot snapshot,
					  BanUploadClient.Receipt receipt)
	{
		if (snapshot.names.isEmpty()) return null;
		var form = new Form(snapshot,receipt);
		String[] choices = {"Save and finish", "Save and add another", "Skip"};
		while (true)
		{
			int selected = EmpireDialogs.showOptionDialog(
				parent, form.panel, "Holy Empire Ban Reason",
				JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
				null, choices, choices[2]);
			if (selected != 0 && selected != 1) return null;
			Choice choice;
			try
			{
				choice = form.choice(selected == 1);
			}
			catch (IllegalArgumentException problem)
			{
				EmpireDialogs.showMessageDialog(parent,problem.getMessage(),
					"Invalid Ban Reason",JOptionPane.WARNING_MESSAGE);
				continue; // Retain the admin's typed text and dropdown state.
			}
			if (choice == null) return null; // Blank form: no annotation or post.
			if (choice.publish)
			{
				String details = uiText("servo.skull.post") + choice.rsn + "\nCategory: " + choice.category +
					"\nReason: " + (choice.reason.isEmpty() ? "Not specified" : choice.reason) +
					"\n\nPublish this record?";
				if (EmpireDialogs.showConfirmDialog(parent, details,
					"Confirm Discord Publication",JOptionPane.YES_NO_OPTION,
					JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION)
					return null;
			}
			return choice;
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Local, user-initiated evidence snapshots; no HTTP or automatic uploads. */
final class BanRegistry
{
	static final int MAX_PER_CHAPTER = 100;

	static final class Snapshot
	{
		final String chapter;
		final String timestamp;
		final String source;
		final List<String> names;

		Snapshot(String chapter, String timestamp, String source, List<String> names)
		{
			this.chapter = chapter;
			this.timestamp = timestamp;
			this.source = source;
			this.names = Collections.unmodifiableList(new ArrayList<>(names));
		}
	}

	private final Map<String, Snapshot> snapshots = new LinkedHashMap<>();

	static String officialChapter(String raw)
	{
		for (ChapterCatalog.Chapter chapter : ChapterCatalog.ORDERED)
		{
			if (normalize(chapter.name)
					.equals(normalize(raw)))
				return chapter.name;
		}
		return null;
	}

	static String validName(String raw)
	{
		if (raw == null)
			return null;
		String cleaned = raw.replace('\u00a0', ' ').trim().replaceAll(" +", " ");
		return cleaned.matches("[A-Za-z0-9 _-]{1,12}") &&
			normalize(cleaned).matches("[a-z0-9 ]{1,12}") ? cleaned : null;
	}

	static Snapshot fromVisibleWidget(String chapter, List<String> rawNames, Instant capturedAt)
	{
		String canonical = officialChapter(chapter);
		if (canonical == null)
			throw new IllegalArgumentException(
				"The active clan is not a configured Holy Empire chapter.");
		if (rawNames == null)
			throw new IllegalArgumentException("Ban-list entries are unavailable.");
		Map<String, String> names = new LinkedHashMap<>();
		for (String raw : rawNames)
		{
			String name = validName(raw);
			if (name != null)
				names.putIfAbsent(normalize(name), name);
		}
		if (names.isEmpty() &&
			rawNames.stream().anyMatch(value -> value != null && !value.trim().isEmpty()))
			throw new IllegalArgumentException("Ban-list entries could not be read.");
		// An explicitly captured empty widget is authoritative and replaces
		// the previous chapter snapshot when synced by an officer.
		if (names.size() > MAX_PER_CHAPTER)
		{
			throw new IllegalArgumentException(
				"Unexpected number of ban-list entries; capture was rejected.");
		}
		return new Snapshot(canonical, capturedAt.toString(), "LIVE_WIDGET",
							new ArrayList<>(names.values()));
	}

	synchronized void put(Snapshot snapshot)
	{
		snapshots.put(snapshot.chapter, snapshot);
	}

	/** Do not carry private captures across account changes or logout. */
	synchronized void clear()
	{
		snapshots.clear();
	}

	synchronized int total()
	{
		int sum = 0;
		for (Snapshot s : snapshots.values())
			sum += s.names.size();
		return sum;
	}

	synchronized int chapterCount()
	{
		return snapshots.size();
	}

	synchronized List<String> matches(String rsn)
	{
		String normalized = normalize(rsn);
		if (validName(rsn) == null)
			return Collections.emptyList();
		List<String> matches = new ArrayList<>();
		for (Snapshot s : snapshots.values())
		{
			for (String entry : s.names)
			{
				if (normalize(entry).equals(normalized))
				{
					matches.add(s.chapter + " (" + s.timestamp + ", " + s.source + ")");
					break;
				}
			}
		}
		return Collections.unmodifiableList(matches);
	}

}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** One explicit chapter-admin upload; no automatic player collection or retries. */
final class BanUploadClient
{
	static final String OFFICIAL_ENDPOINT = "https://bans.holyempireosrs.cc";

	static final class Receipt
	{
		final String message;
		final int revision;
		final List<String> newBans;

		Receipt(String message, int revision, List<String> newBans)
		{
			this.message = message;
			this.revision = revision;
			this.newBans = Collections.unmodifiableList(new ArrayList<>(newBans));
		}
	}

	private BanUploadClient()
	{
	}

	static boolean acceptedEndpoint(String raw)
	{
		try
		{
			URI uri = URI.create(raw);
			if (uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null ||
				uri.getRawQuery() != null)
				return false;
			String path = uri.getRawPath();
			if (!isNullOrEmpty(path) && !path.equals("/"))
				return false;
			if ("https".equalsIgnoreCase(uri.getScheme()) &&
				"bans.holyempireosrs.cc".equalsIgnoreCase(uri.getHost()) && uri.getPort() == -1)
				return true;
			return false;
		}
		catch (RuntimeException ex)
		{
			return false;
		}
	}

	static String payload(BanRegistry.Snapshot capture)
	{
		var root = new JsonObject();
		root.addProperty("schema_version", 1);
		root.addProperty("chapter", capture.chapter);
		root.addProperty("captured_at", Instant.parse(capture.timestamp).getEpochSecond());
		var names = new JsonArray();
		for (String name : capture.names)
			names.add(name);
		root.add("bans", names);
		return root.toString();
	}

	static String send(BanRegistry.Snapshot capture, String base, String token,
					   OkHttpClient http) throws Exception
	{
		return sendReceipt(capture, base, token, http).message;
	}

	static Receipt sendReceipt(BanRegistry.Snapshot capture, String base,
						  String token, OkHttpClient http) throws Exception
	{
		if (!acceptedEndpoint(base))
			throw new IllegalArgumentException(
				"Configure an HTTPS private ban-sync endpoint first.");
		if (token == null || token.length() < 24 || token.length() > 256)
			throw new IllegalArgumentException("A chapter administrator upload token is required.");
		URI origin = URI.create(base);
		String normalized = origin.toString().replaceAll("/+$", "");
		byte[] body = payload(capture).getBytes(StandardCharsets.UTF_8);
		if (body.length > 16000)
			throw new IllegalArgumentException("Ban payload too large.");
		// A bearer credential must never be forwarded to a redirected hostname.
		// This derived client inherits RuneLite's TLS and proxy configuration.
		OkHttpClient bounded = BoundedHttp.client(http, 5, 7);
		Request request =
			new Request.Builder()
				.url(normalized + "/v1/ban-sync")
				.header("Authorization", "Bearer " + token)
				.post(BoundedHttp.utf8JsonBody(body))
				.build();
		try (Response response = bounded.newCall(request).execute())
		{
			if (response.code() == 429)
			{
				String retry = response.header("Retry-After", "");
				String detail = "Please try again shortly.";
				try
				{
					long seconds = Long.parseLong(retry.trim());
					if (seconds > 0 && seconds <= 86400)
					{
						long minutes = (seconds + 59) / 60;
						detail = seconds < 60 ? "Try again in " + seconds + " seconds."
											  : "Try again in about " + minutes +
													(minutes == 1 ? " minute." : " minutes.");
					}
				}
				catch (NumberFormatException ignored)
				{
				}
				throw new IOException(
					"Ban sync is temporarily rate-limited (HTTP 429). "
					+ "This upload did not change the central ban list. " + detail);
			}
			BoundedHttp.requireOk(response, "Ban-sync server refused upload (HTTP ", ").");
			ResponseBody responseBody = response.body();
			rejectIf(responseBody == null || responseBody.contentLength() > 2048, "Ban-sync acknowledgement missing or too large.");
			byte[] data;
			try (InputStream stream = responseBody.byteStream())
			{
				data = stream.readNBytes(2049);
			}
			rejectIf(data.length > 2048, "Ban-sync acknowledgement too large.");
			JsonObject result =
				JsonFields.parseObject(data);
			rejectIf(!result.has("ok") || !result.get("ok").getAsBoolean() ||
				!capture.chapter.equals(result.get("chapter").getAsString()) ||
				result.get("count").getAsInt() != capture.names.size(), "Ban-sync acknowledgement did not match capture.");
			int revision = result.get("revision").getAsInt();
			rejectIf(revision < 1, "Ban-sync revision was invalid.");
			Set<String> available = new HashSet<>();
			for (String name : capture.names)
				available.add(WomDirectoryClient.normalize(name));
			Set<String> seen = new HashSet<>();
			List<String> fresh = new ArrayList<>();
			if (result.has("new_bans"))
			{
				JsonArray additions = result.getAsJsonArray("new_bans");
				rejectIf(additions == null || additions.size() > capture.names.size(), "Invalid synced ban changes.");
				for (com.google.gson.JsonElement element : additions)
				{
					String name = element.getAsString();
					String normalizedName = WomDirectoryClient.normalize(name);
					rejectIf(BanRegistry.validName(name) == null ||
						!available.contains(normalizedName) || !seen.add(normalizedName), "Unexpected synced ban name.");
					fresh.add(name);
				}
			}
			int removed = result.has("removed_bans")
				? result.get("removed_bans").getAsInt() : 0;
			rejectIf(removed < 0 || removed > BanRegistry.MAX_PER_CHAPTER, "Invalid removed-ban count.");
			String message = "Synced " + capture.names.size() + " bans for " +
				capture.chapter + " (revision " + revision + ").";
			if (removed > 0)
				message += " Removed " + removed + " no-longer-banned player" +
					(removed == 1 ? "" : "s") + " from the chapter list.";
			return new Receipt(message, revision, fresh);
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Read-only capture using the legacy RuneLite ban-list widget structure. */
final class BanWidgetCapture
{
	// Observed in P2GR's former Ban List Enhanced exporter; verify in game before release.
	static final int BANS_GROUP = 689;
	static final int BANS_CONTAINER_CHILD = 6;

	private BanWidgetCapture()
	{
	}

	static BanRegistry.Snapshot read(Client client, Instant now)
	{
		if (client.getGameState() != GameState.LOGGED_IN)
			throw new IllegalStateException("Log into RuneScape before capturing.");
		ClanSettings settings = client.getClanSettings();
		if (settings == null || BanRegistry.officialChapter(settings.getName()) == null)
			throw new IllegalStateException(
				"Join your own configured Holy Empire clan before capturing.");
		Widget page = client.getWidget(BANS_GROUP, 0);
		Widget entries = client.getWidget(BANS_GROUP, BANS_CONTAINER_CHILD);
		if (page == null || entries == null || page.isHidden() || entries.isHidden())
			throw new IllegalStateException(
				"Open your clan's Settings → Bans page before pressing Capture Ban List.");
		Widget[] children = entries.getChildren();
		if (children == null)
		{
			// The visible Bans container can have no dynamic children.
			children = new Widget[0];
		}
		// RuneLite getChildren() is a sparse dynamic-child array. Its allocated
		// length can greatly exceed the number of bans shown (e.g. hundreds of
		// null or empty slots for only three banned players). Never treat the
		// array capacity as a ban count; validate actual RSNs after filtering.
		if (children.length > 16384)
			throw new IllegalStateException("Ban-list widget exceeded safe inspection limit.");
		List<String> names = new ArrayList<>();
		for (Widget child : children)
		{
			// Native clan-ban rows may retain text in hidden/deleted dynamic
			// widget slots after an unban. Hidden rows are not active bans.
			if (child == null || child.isSelfHidden() || child.getText() == null)
				continue;
			String name = Text.removeTags(child.getText());
			if (name != null)
				names.add(name);
		}
		return BanRegistry.fromVisibleWidget(settings.getName(), names, now);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Fixed-origin, bounded transport for authenticated chapter configuration and points. */
final class ChapterAdminRequest
{
	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	enum Kind
	{
		POINTS("points_request", "Chapter points", "chapter admin", 15, 512 * 1024, Integer.MAX_VALUE),
		CONFIG("chapter_config_request", "Chapter configuration", "Key Member", 12, 64 * 1024, 4096);

		final String envelopeKey;
		final String label;
		final String role;
		final int timeoutSeconds;
		final int responseLimit;
		final int payloadLimit;


	}

	private ChapterAdminRequest()
	{
	}

	static JsonObject post(Kind kind, ChapterEventsClient.MemberSession session, JsonObject inner,
		OkHttpClient http) throws IOException
	{
		rejectIf(session == null || isNullOrEmpty(session.token), "Verify Discord as a " + kind.role + " first.");
		var envelope = new JsonObject();
		envelope.add(kind.envelopeKey, inner);
		byte[] payload = envelope.toString().getBytes(StandardCharsets.UTF_8);
		if (payload.length > kind.payloadLimit)
			throw new IOException(kind.label + " payload too large.");
		OkHttpClient client = BoundedHttp.client(http, 8, kind.timeoutSeconds);
		Request request = BoundedHttp.authorizedJsonPost(ChapterEventsClient.BASE + "/v1/chapter-events/read", session.token,
			BoundedHttp.jsonBody(payload));
		try (Response response = client.newCall(request).execute())
		{
			ResponseBody body = response.body();
			byte[] raw = body == null ? new byte[0] : body.byteStream().readNBytes(kind.responseLimit + 1);
			if (raw.length > kind.responseLimit)
				throw new IOException(kind.label + " response too large.");
			var text = new String(raw, StandardCharsets.UTF_8);
			if (!response.isSuccessful())
			{
				String detail = "HTTP " + response.code();
				try
				{
					JsonObject error = JsonFields.parseObject(text);
					if (error.has("error") && !error.get("error").isJsonNull())
						detail = error.get("error").getAsString();
				}
				catch (RuntimeException ignored) {}
				throw new IOException(detail);
			}
			return JsonFields.parseObject(text);
		}
	}
}

// Related package-private implementations share this compilation unit.
// Each type retains its original class name and class-file identity.

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Login-scoped, chapter-scoped notification gate for officers.
 * A zero-entry chapter with a snapshot is synchronized; missing metadata is
 * not. Failed/private-directory network requests must never be reported as
 * proof of a missing sync.
 */
final class BanLoginReminder
{
	static final String MESSAGE =
		"Holy Empire: Your chapter's ban-list is not synchronized. Open Clans > "
		+ "Settings > Bans and click Sync Ban List.";

	private String account = "";
	private String chapter = "";
	private long generation = -1;
	private boolean claimed;
	private boolean synced;

	synchronized void reset()
	{
		account = "";
		chapter = "";
		generation = -1;
		claimed = false;
		synced = false;
	}

	synchronized boolean claim(String name, long currentGeneration, String currentChapter)
	{
		if (isNullOrEmpty(name) || isNullOrEmpty(currentChapter) || BanRegistry.officialChapter(currentChapter) == null)
			return false;
		if (!same(name, currentGeneration, currentChapter))
		{
			account = name;
			chapter = currentChapter;
			generation = currentGeneration;
			claimed = false;
			synced = false;
		}
		if (claimed)
			return false;
		claimed = true;
		return true;
	}

	synchronized boolean shouldDeliver(String name, long currentGeneration, String currentChapter)
	{
		return claimed && !synced && same(name, currentGeneration, currentChapter);
	}

	synchronized void synced(String name, long currentGeneration, String currentChapter)
	{
		if (same(name, currentGeneration, currentChapter))
			synced = true;
	}

	private boolean same(String name, long currentGeneration, String currentChapter)
	{
		return generation == currentGeneration && account.equals(name) &&
			chapter.equals(currentChapter);
	}

	static boolean lacksConfirmedSync(BanDirectoryClient.Snapshot data, String chapter)
	{
		String recognized = BanRegistry.officialChapter(chapter);
		return data != null && recognized != null && !data.chapters.containsKey(recognized);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Session-local read-only comparison of the visible native clan bans. */
final class BanResyncReminder
{
	private String chapter = "";
	private Set<String> baseline;
	private Set<String> candidate;
	private int stableReads;

	/** A native clan-officer action, not evidence of server success. */
	static boolean isModerationAction(String option)
	{
		if (option == null)
			return false;
		String cleaned = Text.removeTags(option)
			.trim().toLowerCase(Locale.ROOT);
		return cleaned.equals("ban") || cleaned.equals("ban member") ||
			cleaned.equals("ban player") || cleaned.equals("ban user") ||
			cleaned.equals("ban from clan") || cleaned.equals("kick") ||
			cleaned.equals("kick member") || cleaned.equals("kick player") ||
			cleaned.equals("kick from clan") || cleaned.equals("expel") ||
			cleaned.equals("expel member") || cleaned.equals("expel player") ||
			cleaned.equals("remove member") || cleaned.equals("remove from clan");
	}

	/** The Bans page uses Add/Remove, not the player-menu Ban action. */
	static boolean isNativeBanEditAction(String option, int widgetId)
	{
		if (option == null || (widgetId >>> 16) != BanWidgetCapture.BANS_GROUP)
			return false;
		String cleaned = Text.removeTags(option)
			.trim().toLowerCase(Locale.ROOT);
		return cleaned.equals("add") || cleaned.equals("remove") ||
			cleaned.equals("delete") || cleaned.equals("unban") ||
			cleaned.equals("add ban") || cleaned.equals("remove ban") ||
			cleaned.equals("ban") || cleaned.equals("confirm");
	}

	static boolean confirmedClanModeration(String message)
	{
		if (message == null) return false;
		String text=Text.removeTags(message)
			.toLowerCase(Locale.ROOT).trim();
		return text.matches("(?s).*\\b(?:has been|was)\\s+(?:banned|unbanned|kicked|expelled)\\s+from\\s+(?:the |your )?clan\\b.*")
			|| text.matches("(?s).*\\byou have\\s+(?:banned|unbanned|kicked|expelled)\\b.*\\b(?:clan|member)\\b.*")
			|| text.matches("(?s).*\\b(?:added|removed)\\b.*\\b(?:clan|ban)\\s+list\\b.*")
			|| text.matches("(?s).*\\b(?:clan|ban)\\s+list\\b.*\\b(?:added|removed|unbanned)\\b.*");
	}

	synchronized void reset()
	{
		chapter = "";
		baseline = null;
		candidate = null;
		stableReads = 0;
	}

	/** A successfully acknowledged central sync is our authoritative local baseline. */
	synchronized void synced(BanRegistry.Snapshot snapshot)
	{
		if (snapshot == null)
		{
			reset();
			return;
		}
		chapter = snapshot.chapter;
		baseline = keys(snapshot);
		candidate = new LinkedHashSet<>(baseline);
		stableReads = 2;
	}

	private static Set<String> keys(BanRegistry.Snapshot snapshot)
	{
		Set<String> values = new LinkedHashSet<>();
		for (String name : snapshot.names)
			values.add(WomDirectoryClient.normalize(name));
		return values;
	}

	/**
	 * Any confirmed change after the last sync needs a reminder. Both bans
	 * and unbans matter; never upload automatically. Require two matching
	 * reads, or four when the list briefly becomes completely empty.
	 */
	synchronized boolean observe(BanRegistry.Snapshot snapshot)
	{
		if (snapshot == null || snapshot.chapter == null)
			return false;
		if (!snapshot.chapter.equals(chapter))
		{
			reset();
			chapter = snapshot.chapter;
		}
		Set<String> current = keys(snapshot);
		if (!current.equals(candidate))
		{
			candidate = current;
			stableReads = 1;
			return false;
		}
		if (++stableReads < 2)
			return false;
		if (baseline == null)
		{
			baseline = current;
			return false;
		}
		// The native widget can briefly empty during a rebuild. Only an
		// unchanged empty list held for four polls (about ten seconds) can
		// indicate removing the last ban.
		if (current.isEmpty() && !baseline.isEmpty() && stableReads < 4)
			return false;
		boolean changed = !baseline.equals(current);
		baseline = current;
		return changed;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Adds a native-looking, client-only button to the actual ClansBanned.FRAME.
 * The capture/transmission action still needs independent server authorization.
 */
final class InGameBanSyncButton
{
	static final int BANS_GROUP = InterfaceID.CLANS_BANNED;
	static final int FRAME = InterfaceID.ClansBanned.FRAME;
	static final int CONTENTS = BanWidgetCapture.BANS_CONTAINER_CHILD;

	private final Runnable requestSync;
	private final List<Widget> parts = new ArrayList<>();
	private final List<Integer> baseSprites = new ArrayList<>();
	private Widget parent;
	private Widget textWidget;
	private boolean hovered;

	InGameBanSyncButton(Runnable requestSync)
	{
		this.requestSync = requestSync;
	}

	static ClanRank ownRank(Client client)
	{
		if (client == null || client.getGameState() != GameState.LOGGED_IN ||
			client.getLocalPlayer() == null || client.getLocalPlayer().getName() == null)
			return null;
		String me = WomDirectoryClient.normalize(client.getLocalPlayer().getName());
		ClanSettings settings = client.getClanSettings();
		if (settings != null && BanRegistry.officialChapter(settings.getName()) != null)
		{
			ClanMember member = settings.findMember(client.getLocalPlayer().getName());
			if (member == null && settings.getMembers() != null)
			{
				for (ClanMember candidate : settings.getMembers())
				{
					if (candidate != null &&
						me.equals(WomDirectoryClient.normalize(candidate.getName())))
					{
						member = candidate;
						break;
					}
				}
			}
			if (member != null)
				return member.getRank();
		}
		// The live clan channel may populate before ClanSettings is available.
		// Never use the separate guest-clan channel for authorizing actions.
		ClanChannel channel = client.getClanChannel();
		if (channel != null && BanRegistry.officialChapter(channel.getName()) != null)
		{
			ClanChannelMember member = channel.findMember(client.getLocalPlayer().getName());
			if (member == null && channel.getMembers() != null)
			{
				for (ClanChannelMember candidate : channel.getMembers())
				{
					if (candidate != null &&
						me.equals(WomDirectoryClient.normalize(candidate.getName())))
					{
						member = candidate;
						break;
					}
				}
			}
			if (member != null)
				return member.getRank();
		}
		return null;
	}

	static boolean isOwnerOrDeputy(Client client)
	{
		ClanRank rank = ownRank(client);
		return rank != null && (rank.getRank() == ClanRank.OWNER.getRank() ||
								rank.getRank() == ClanRank.DEPUTY_OWNER.getRank());
	}

	void update(Client client)
	{
		// ClansBanned frame is child 2; child 0 is NOT the visible frame.
		Widget frame = client.getWidget(FRAME);
		Widget entries = client.getWidget(BANS_GROUP, CONTENTS);
		if (frame == null || frame.isHidden() || entries == null || entries.isHidden() ||
			!isOwnerOrDeputy(client))
		{
			clear(client);
			return;
		}

		if (frame == parent && textWidget != null && isStillChild(frame, textWidget))
		{
			showParts(true);
			return;
		}
		// Reopening Bans recreates the native frame and invalidates dynamic widgets.
		parts.clear();
		baseSprites.clear();
		parent = frame;
		textWidget = null;

		// Same 9-part in-game stone button style as the WOM Sync Group plugin.
		addSprite(SpriteID.V2StoneButton.TOP_LEFT, 6, 6, 9, 9);
		addSprite(SpriteID.V2StoneButton.TOP_RIGHT, 128, 6, 9, 9);
		addSprite(SpriteID.V2StoneButton.BOTTOM_LEFT, 6, 20, 9, 9);
		addSprite(SpriteID.V2StoneButton.BOTTOM_RIGHT, 128, 20, 9, 9);
		addSprite(SpriteID.V2StoneButton.LEFT, 6, 15, 9, 5);
		addSprite(SpriteID.V2StoneButton.TOP, 15, 6, 113, 9);
		addSprite(SpriteID.V2StoneButton.RIGHT, 128, 15, 9, 5);
		addSprite(SpriteID.V2StoneButton.BOTTOM, 15, 20, 113, 9);
		Widget label = frame.createChild(-1, WidgetType.TEXT);
		// Native widget action text is already "Sync Ban List". A nonempty
		// widget name becomes the right-click/hover target and leaks internal IDs.
		label.setName("");
		label.setOriginalX(6);
		label.setOriginalY(6);
		label.setOriginalWidth(131);
		label.setOriginalHeight(23);
		label.setXPositionMode(WidgetPositionMode.ABSOLUTE_LEFT);
		label.setYPositionMode(WidgetPositionMode.ABSOLUTE_TOP);
		label.setXTextAlignment(WidgetTextAlignment.CENTER);
		label.setYTextAlignment(WidgetTextAlignment.CENTER);
		label.setFontId(FontID.PLAIN_11);
		label.setTextShadowed(true);
		label.setText("<col=ffffff>Sync Ban List</col>");
		label.setAction(0, "Sync Ban List");
		label.setOnMouseOverListener((JavaScriptCallback)event -> hover(true));
		label.setOnMouseLeaveListener((JavaScriptCallback)event -> hover(false));
		label.setOnOpListener((JavaScriptCallback)event -> {
			if (isOwnerOrDeputy(client))
				requestSync.run();
		});
		label.setHasListener(true);
		label.revalidate();
		parts.add(label);
		textWidget = label;
		hovered = false;
	}

	private void addSprite(int sprite, int x, int y, int width, int height)
	{
		Widget part = parent.createChild(-1, WidgetType.GRAPHIC);
		part.setSpriteId(sprite);
		part.setOriginalX(x);
		part.setOriginalY(y);
		part.setOriginalWidth(width);
		part.setOriginalHeight(height);
		part.setXPositionMode(WidgetPositionMode.ABSOLUTE_LEFT);
		part.setYPositionMode(WidgetPositionMode.ABSOLUTE_TOP);
		part.revalidate();
		parts.add(part);
		baseSprites.add(sprite);
	}

	private void hover(boolean active)
	{
		if (hovered == active)
			return;
		hovered = active;
		for (int i = 0; i < baseSprites.size(); i++)
		{
			Widget part = parts.get(i);
			part.setSpriteId(baseSprites.get(i) + (active ? 8 : 0));
			part.revalidate();
		}
		if (textWidget != null)
		{
			textWidget.setText(active ? "<col=ffdf77>Sync Ban List</col>"
									  : "<col=ffffff>Sync Ban List</col>");
		}
	}

	private static boolean isStillChild(Widget root, Widget child)
	{
		Widget[] children = root.getChildren();
		if (children == null)
			return false;
		for (Widget entry : children)
		{
			if (entry == child)
				return true;
		}
		return false;
	}

	private void showParts(boolean visible)
	{
		for (Widget part : parts)
		{
			if (part != null && part.isSelfHidden() == visible)
				part.setHidden(!visible);
		}
	}

	void clear(Client client)
	{
		if (parent != null && textWidget != null && isStillChild(parent, textWidget))
			showParts(false);
		else
		{
			// Old interface no longer holds the widgets.
			parts.clear();
			baseSprites.clear();
			textWidget = null;
			parent = null;
			hovered = false;
		}
	}
}

// Related package-private implementations share this compilation unit.
// Each type retains its original class name and class-file identity.

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Scoped strictly to the native OSRS Clan Applicants -> Accept interaction. */
final class ApplicantGuard
{
	private ApplicantGuard()
	{
	}

	static boolean isApplicantAcceptance(String option, int paramWidget, int clickedWidget)
	{
		final int accept = InterfaceID.ClansApplicants.ACCEPT;
		final int group = InterfaceID.CLANS_APPLICANTS;
		String action = option == null ? "" : Text.removeTags(option).trim();
		// Widget-based matching catches buttons whose menu action is "Select".
		if (paramWidget == accept || clickedWidget == accept)
			return action.isEmpty() || "Accept".equalsIgnoreCase(action) ||
				"Select".equalsIgnoreCase(action) || "Continue".equalsIgnoreCase(action);
		return "Accept".equalsIgnoreCase(action) &&
			((paramWidget >>> 16) == group || (clickedWidget >>> 16) == group);
	}

	/**
	 * Use only the selected applicant's details pane (not the whole applicants
	 * list). Do not accuse somebody based on another applicant in the list.
	 */
	enum Status
	{
		BANNED,
		CLEAR,
		UNVERIFIED
	}

	static Status status(BanDirectoryClient.Snapshot directory,
						 List<String> selectedDetails)
	{
		if (directory == null)
			return Status.UNVERIFIED;
		String selected = selectedApplicantName(selectedDetails);
		if (selected == null)
			return Status.UNVERIFIED;
		return RecruitmentGuard.matchingChapters(directory, selected).isEmpty()
			? Status.CLEAR
			: Status.BANNED;
	}

	static String matchedBannedApplicant(BanDirectoryClient.Snapshot approvedDirectory,
										 List<String> selectedDetails)
	{
		String applicant = selectedApplicantName(selectedDetails);
		if (applicant == null || approvedDirectory == null)
			return null;
		for (BanDirectoryClient.Entry entry : approvedDirectory.entries)
		{
			if (WomDirectoryClient.normalize(entry.name)
					.equals(WomDirectoryClient.normalize(applicant)))
				return entry.name;
		}
		return null;
	}

	/**
	 * The selected applicant name must be unambiguous. Prefer a labeled name in
	 * the selected-details panel, never infer identity from the full applicants
	 * list or from descriptive game text.
	 */
	static String selectedApplicantName(List<String> selectedDetails)
	{
		if (selectedDetails == null || selectedDetails.isEmpty())
			return null;
		Set<String> labeled = new LinkedHashSet<>();
		Set<String> plain = new LinkedHashSet<>();
		for (String raw : selectedDetails)
		{
			if (raw == null)
				continue;
			String text = Text.removeTags(raw).trim();
			boolean explicit = text.matches("(?i)^(applicant|name)\\s*:.*");
			// Numeric-only unlabeled strings are normally OSRS skill levels,
			// not names. Explicit "Applicant: 123" still supports numeric RSNs.
			if (!explicit && text.matches("[0-9]+"))
				continue;
			String candidate = extractExactName(text);
			if (candidate == null)
				continue;
			if (explicit)
				labeled.add(candidate);
			else
				plain.add(candidate);
		}
		if (labeled.size() > 1)
			return null;
		if (labeled.size() == 1)
			return labeled.iterator().next();
		return plain.size() == 1 ? plain.iterator().next() : null;
	}

	/**
	 * True only when the selected detail pane supplies a plausible player
	 * name. This lets an explicit menu-target RSN be used if the pane is empty,
	 * without overriding ambiguous selected-person evidence.
	 */
	static boolean hasSelectedIdentityEvidence(List<String> selectedDetails)
	{
		if (selectedDetails == null)
			return false;
		for (String raw : selectedDetails)
		{
			if (raw == null)
				continue;
			String value = Text.removeTags(raw).trim();
			if (!value.matches("(?i)^(applicant|name)\\s*:.*") && value.matches("[0-9]+"))
				continue;
			if (extractExactName(value) != null)
				return true;
		}
		return false;
	}

	static String extractExactName(String source)
	{
		if (source == null)
			return null;
		String clean = Text.removeTags(source).trim();
		clean = clean.replaceFirst("(?i)^(?:applicant|name)\\s*:\\s*", "");
		int detail = clean.indexOf(" (level-");
		if (detail < 0)
			detail = clean.indexOf(" (skill-");
		if (detail >= 0)
			clean = clean.substring(0, detail);
		int chapter = clean.indexOf(" [");
		if (chapter >= 0)
			clean = clean.substring(0, chapter);
		clean = clean.trim();
		// UI placeholders, action labels and skill/tooltips are not player names.
		if (clean.isEmpty() || clean.matches("[-_ ]+") ||
			clean.matches("(?i)^(accept|reject|recruit|apply|info|select|refresh|back|"
						  + "invite.*|choose.*|combat.*|skill.*|clan.*|total.*|status.*|"
						  + "applicant.*|name|online|offline|none|unknown|attack|strength|"
						  + "defence|hitpoints|ranged|prayer|magic|cooking|woodcutting|fishing|"
						  + "mining|smithing|crafting|agility|thieving|farming|herblore|slayer|"
						  + "hunter|construction|firemaking|runecraft|overall|members|apply|"
						  + "invitation|skills)$"))
			return null;
		return BanRegistry.validName(clean);
	}

	/**
	 * Match the normal Recruit warning behavior: never cancel an unknown or
	 * unlisted applicant. Only a confirmed ban-list match blocks acceptance.
	 */
	static boolean shouldCancelAccept(Status status)
	{
		return status == Status.BANNED;
	}

	static String unverifiedWarning()
	{
		return uiText("recruitment.applicant.unchecked");
	}

	static String bannedWarning(String applicant, List<String> chapters)
	{
		String standard = RecruitmentGuard.warningText(applicant, chapters, true);
		return standard == null ? unverifiedWarning()
								: standard + "\n\nThis is an Applicants -> Accept action.";
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/**
 * Single-use confirmation for accepting one explicitly named banned applicant.
 * The user must first acknowledge the specific ban warning, then click Accept
 * again within the short expiry. No automatic game action is ever sent.
 */
final class ApplicantOneTimeBypass
{
	static final long VALIDITY_MILLIS = 15_000;
	private Approval pending;

	private static final class Approval
	{
		final String account;
		final long generation;
		final String chapter;
		final String applicant;
		final long expiresAt;

		Approval(String account, long generation, String chapter, String applicant, long expiresAt)
		{
			this.account = account;
			this.generation = generation;
			this.chapter = chapter;
			this.applicant = applicant;
			this.expiresAt = expiresAt;
		}
	}

	synchronized void clear()
	{
		pending = null;
	}

	synchronized boolean arm(String account, long generation, String chapter, String applicant,
							 long now)
	{
		String valid = BanRegistry.validName(applicant);
		if (valid == null || isNullOrEmpty(account) || isNullOrEmpty(chapter))
		{
			pending = null;
			return false;
		}
		pending = new Approval(WomDirectoryClient.normalize(account), generation, chapter,
							   WomDirectoryClient.normalize(valid), now + VALIDITY_MILLIS);
		return true;
	}

	/** A mismatching retry invalidates rather than preserving the previous pass. */
	synchronized boolean consume(String account, long generation, String chapter, String applicant,
								 long now)
	{
		Approval prior = pending;
		pending = null;
		if (prior == null)
			return false;
		return now < prior.expiresAt &&
			prior.account.equals(WomDirectoryClient.normalize(account)) &&
			prior.generation == generation && prior.chapter.equals(chapter) &&
			prior.applicant.equals(WomDirectoryClient.normalize(applicant));
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved. Licensed under the BSD 2-Clause License.
 */

/**
 * Reports a native clan recruitment announcement to the chapter service.
 * Member-scoped Discord session is needed so arbitrary public HTTP requests
 * cannot create pending recruiter claims. The bot independently verifies WOM
 * membership and requires a signed admin action before awarding anything.
 */
final class RecruitmentClient
{
	private static final String ENDPOINT =
		"https://bans.holyempireosrs.cc/v1/chapter-events/read";
	private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

	private RecruitmentClient() {}

	static boolean observe(String chapter, RecruitmentSignal signal,
						   ChapterEventsClient.MemberSession session,
						   OkHttpClient http) throws IOException
	{
		if (session == null || !session.valid(chapter) || signal == null ||
			InGameClanVerifier.recognizedChapter(chapter).isEmpty())
			return false;
		var report = new JsonObject();
		report.addProperty("recruited", signal.recruited);
		report.addProperty("recruiter", signal.recruiter);
		var body = new JsonObject();
		body.add("recruitment_report", report);
		// Chapter is deliberately omitted: only the verified bearer session
		// defines the actual chapter. Never send a Discord bot/webhook token.
		byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
		if (bytes.length > 320)
			return false;
		OkHttpClient bounded = http.newBuilder().followRedirects(false)
			.followSslRedirects(false).connectTimeout(3, TimeUnit.SECONDS)
			.readTimeout(4, TimeUnit.SECONDS)
			.callTimeout(6, TimeUnit.SECONDS).build();
		Request request = BoundedHttp.authorizedJsonPost(ENDPOINT, session.token,
			RequestBody.create(JSON, bytes));
		try (Response response = bounded.newCall(request).execute())
		{
			return response.code() == 200 || response.code() == 202;
		}
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Pure recruitment menu identification and authorized ban-directory matching. */
final class RecruitmentGuard
{
	private RecruitmentGuard()
	{
	}

	static String recruitmentTarget(String action, String playerName, String menuTarget)
	{
		if (action == null || !"recruit".equalsIgnoreCase(Text.removeTags(action).trim()))
			return null;
		String candidate = playerName == null || playerName.isBlank()
							   ? Text.removeTags(nullToEmpty(menuTarget)).trim()
							   : playerName.trim();
		// The native player menu often adds combat level and our chapter tag.
		int detail = candidate.indexOf(" (level-");
		if (detail < 0)
			detail = candidate.indexOf(" (skill-");
		if (detail >= 0)
			candidate = candidate.substring(0, detail).trim();
		int chapterTag = candidate.indexOf(" [");
		if (chapterTag >= 0)
			candidate = candidate.substring(0, chapterTag).trim();
		return BanRegistry.validName(candidate);
	}

	static List<String> matchingChapters(BanDirectoryClient.Snapshot snapshot,
										 String playerName)
	{
		if (snapshot == null || BanRegistry.validName(playerName) == null)
			return Collections.emptyList();
		String normalized = WomDirectoryClient.normalize(playerName);
		Set<String> chapters = new LinkedHashSet<>();
		for (BanDirectoryClient.Entry entry : snapshot.entries)
		{
			if (WomDirectoryClient.normalize(entry.name).equals(normalized))
				chapters.add(entry.chapter);
		}
		return Collections.unmodifiableList(new ArrayList<>(chapters));
	}

	/** Private, key-member-only text for the native Recruit pop-up. */
	static String recruitPopupWarningText(String name, List<String> chapters)
	{
		String player = BanRegistry.validName(name);
		if (player == null || chapters == null || chapters.isEmpty())
			return null;
		return "HOLY EMPIRE BAN-LIST WARNING\n\n" + player + " is banned in:\n" +
			String.join("\n", chapters) + "\n\nConfirm their ban status before recruiting.";
	}

	static String warningText(String name, List<String> chapters, boolean statusAvailable)
	{
		String player = BanRegistry.validName(name);
		if (player == null)
			return null;
		if (!chapters.isEmpty())
			return "HOLY EMPIRE BAN-LIST WARNING\n\n" + player + " is banned in:\n" +
				String.join("\n", chapters) +
				uiText("consult.authorized.owner");
		if (!statusAvailable)
			return uiText("recruitment.status.prefix") + player + uiText("could.not.verified");
		return null;
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved. Licensed under the BSD 2-Clause License.
 */

/**
 * Reads a native OSRS clan announcement, never merely a clan channel login.
 * Source: CLAN_MESSAGE text emitted after successful native recruitment.
 * Recruiter attribution remains unverified until a chapter admin approves it.
 */
final class RecruitmentSignal
{
	private static final Pattern INVITED = Pattern.compile(
		"^(.{1,32}?) has been invited into the clan by (.{1,32}?)\\.?$",
		Pattern.CASE_INSENSITIVE);

	final String recruited;
	final String recruiter;

	RecruitmentSignal(String recruited, String recruiter)
	{
		this.recruited = recruited;
		this.recruiter = recruiter;
	}

	static RecruitmentSignal parse(String raw)
	{
		if (raw == null || raw.length() > 512)
			return null;
		String text = Text.removeTags(raw).replace('\u00a0', ' ').trim();
		Matcher result = INVITED.matcher(text);
		if (!result.matches())
			return null;
		String recruited = Text.toJagexName(result.group(1).trim());
		String recruiter = Text.toJagexName(result.group(2).trim());
		if (BanRegistry.validName(recruited) == null ||
			BanRegistry.validName(recruiter) == null ||
			WomDirectoryClient.normalize(recruited).equals(
				WomDirectoryClient.normalize(recruiter)))
			return null;
		return new RecruitmentSignal(recruited, recruiter);
	}
}

/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

/** Advisory for non-officers: hashes of names banned but absent from every roster. */
final class PublicBanWarnings
{
	private PublicBanWarnings()
	{
	}

	static String hash(String name)
	{
		if (BanRegistry.validName(name) == null)
			return "";
		String normalized = WomDirectoryClient.normalize(name);
		try
		{
			byte[] data = MessageDigest.getInstance("SHA-256").digest(
				normalized.getBytes(StandardCharsets.UTF_8));
			return BaseEncoding.base16().lowerCase().encode(data);
		}
		catch (NoSuchAlgorithmException error)
		{
			throw new IllegalStateException("SHA-256 unavailable", error);
		}
	}

	static boolean matches(String name, Set<String> publicHashes, Map<String, List<String>> roster)
	{
		String normalized = WomDirectoryClient.normalize(name);
		if (normalized.isEmpty() || roster.containsKey(normalized))
			return false;
		return publicHashes.contains(hash(name));
	}

	/** A successful private officer fetch may warn even when the name is rostered. */
	static boolean privateVisible(boolean authorized, boolean hasPrivateSnapshot, String name,
								  List<String> privateMatches, Map<String, List<String>> roster)
	{
		return authorized && hasPrivateSnapshot && !privateMatches.isEmpty();
	}

	/** Public, non-key-member text for the native Recruit pop-up. */
	static String recruitPopupWarningText(String name)
	{
		String player = BanRegistry.validName(name);
		if (player == null)
			return null;
		return "HOLY EMPIRE BAN-LIST WARNING\n\n" + player + uiText("appears.on.chapter");
	}

	static String publicWarningText(String name)
	{
		String valid = BanRegistry.validName(name);
		if (valid == null)
			return null;
		return "HOLY EMPIRE BAN-LIST WARNING\n\n" + valid +
			uiText("appears.on.synchronized");
	}
}
