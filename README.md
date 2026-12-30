# Holy Empire — RuneLite Plugin

**The official RuneLite plugin for the Holy Empire megaclan on World 465.** Find your fellow clanmates, explore the chapters of the Empire, and stay connected to clan events, announcements, and achievements without leaving RuneLite.

## Features

- **Recognize Holy Empire members:** See customizable minimap dots, overhead names, and chapter tags in right-click menus and chat. Identify which Holy Empire chapter someone belongs to, even if they're in a different clan chat. Custom identification indicators are disabled in PvP areas and PvP-type worlds.
- **Explore the Empire's chapters:** Browse chapter rosters, search for players across the Empire, and see members' ranks and rank icons. Verified linked alternate characters can be labeled **Alt of [Main]**. Searching a linked main or alternate RuneScape name also finds the other rostered linked characters. Open Wise Old Man profiles and RuneScape hiscores from roster entries.
- **Keep up with clan events:** View upcoming, ongoing, and past Empire-wide and chapter events in the Events panel, including event images, descriptions, and locations. Times adjust to your local time zone, with countdowns for approaching events and a clear indicator when an event is happening now.
- **Respond to Discord events:** Open the original Discord post or use the RSVP options available to verified chapter members, and see event interest totals without hunting through Discord channels.
- **Read announcements and broadcasts:** Catch up on Holy Empire announcements, follow links to their Discord posts, and receive enabled clan broadcasts and event reminders in RuneLite.
- **Spot Holy Empire house hosts:** Highlight Holy Empire player-owned house hosts and optionally move their listings to the top of the house advertisement board.
- **Customization:** Adjust indicator colors, chapter highlights, display priority, event reminders, and broadcast preferences in the Holy Empire settings. Highlight priority uses the seven-row editor directly in Holy Empire's RuneLite plugin settings.

## Installation

1. Open **RuneLite**, select **Configuration** (the wrench), and open the **Plugin Hub**.
2. Search for **Holy Empire** and click **Install**.
3. Open the **Holy Empire** icon in the RuneLite sidebar.

Anyone is welcome to install it, including guests and prospective recruits. The plugin recognizes members through the Holy Empire chapter rosters; clan-specific views and actions become available when your RuneScape account is in a recognized Holy Empire clan in-game and appears on a recognized chapter roster (or is temporarily approved through Discord onboarding). Leaving the clan returns the plugin to guest mode even if the roster has not yet synchronized. Recent roster changes may take time to synchronize.

If you're not a member yet, the sidebar provides a **Join The Empire** button. You can also visit [the Holy Empire Discord](https://discord.gg/w465) or [the Holy Empire ClanFinder page](https://osrsclanfinder.com/clans/holy-empire).

## Discord connection

Installing the plugin **does not require connecting Discord**. For Discord-linked member features, such as chapter event RSVPs, use **Verify Discord** in the Holy Empire panel to connect your eligible Discord account. For a prospective recruit without a detected clan, **Join The Empire** opens the Discord invite instead. This is separate from installing the plugin. Members with additional clan responsibilities may see extra controls based on their verified role, including account-scoped manual attendance history and saved report IDs for authorized attendance officers.

## Privacy and external services

Holy Empire is a third-party plugin maintained by the Holy Empire community, not by RuneLite or Jagex. Roster information, achievements, events, announcements, Looking for Group (LFG), opt-in Parties, chapter points/configuration, recruitment signals, and Discord-connected features use Holy Empire-operated services over HTTPS. Requests to these services expose your IP address and may involve your RuneScape account name, chapter, self-reported activity stats, or linked Discord identity. LFG listings and party join requests share the relevant activity statistics with other members or the party leader. When you explicitly join or create a Party, your live world, combat level, inventory, equipment, active and unlocked prayers, run energy, special attack energy, spellbook, and skill levels are shared with current party members. Party codes allow invited guests to join without Discord verification. Roster presence and a reported RuneScape name alone do not prove account ownership; share party codes only with people you trust.

When an authorized event officer saves an attendance report, it can contain observed RuneScape player names, chapter affiliations, and observation times. Protected attendance reports and private ban information are accessible only to authorized officers.

Holy Empire never asks for your RuneScape login password. Some information may become temporarily unavailable or outdated when a connected service is offline.

## Feedback and support

For bugs or feature requests, open an [issue on GitHub](https://github.com/Erhva/holy-empire-runelite/issues). To learn more about joining the Empire, visit [discord.gg/w465](https://discord.gg/w465).

## License

Licensed under the [BSD 2-Clause License](LICENSE). RuneScape, Discord, and other third-party names, artwork, and trademarks remain the property of their respective owners.

## Bundled catalogs

lfg-activities.tsv holds the activity display catalog. chapters.tsv holds the legacy chapter IDs, clan-chat aliases, descriptions and display order. These packaged tables contain data only; network-origin checks, membership gates, permissions, gameplay prerequisites and telemetry consent remain in Java.

Long display and status messages are stored in ui-text.properties. A regression fixture checks that extraction preserves their original wording, Unicode characters, spacing and line breaks. The catalog contains text only and does not define permission checks, actions or protocol validation.

## Source organization

Related package-private implementations share domain compilation units. Their class names and compiled interfaces are preserved. Public plugin entry points remain in their own files. Single-statement control flow uses unbraced, indented statements; local constructor declarations use Java 11 inferred types where the type is explicit in the initializer.

| Domain file | Internal types |
| --- | --- |
| AttendanceClients.java | AttendanceArchiveClient, AttendanceCumulative, AttendanceEventStatusClient, AttendanceRecoveryStore, AttendanceReminderPolicy, AttendanceReportClient, AttendanceSessionClient, AttendanceTracker |
| BanClients.java | BanDirectoryClient, BanReasonClient, BanReasonDialog, BanRegistry, BanUploadClient, BanWidgetCapture, ChapterAdminRequest, BanLoginReminder, BanResyncReminder, InGameBanSyncButton, ApplicantGuard, ApplicantOneTimeBypass, RecruitmentClient, RecruitmentGuard, RecruitmentSignal, PublicBanWarnings |
| ChapterAdministration.java | ChapterConfigClient, PointsClient |
| EventFeeds.java | ChapterEventsClient, DiscordEventsClient, EmpireCommunicationsClient, EmpireCommunicationsInbox, EmpireCommunicationsChatMessages, EmpireEventChatMessages, EmpireEventLoginRefreshGate, EmpireEventReminders, EventHistory, EventImageLoader, EventTimeDisplay |
| IndicatorPolicies.java | ChapterIndicatorColors, ChapterTagNames, ChatMenuTags, DotPriority, GuestIndicatorsCompatibility, MenuNameColor, MenuRankIcons, MenuTags, MinimapDot, NativeRankImages, PartyIndicators, PlayerIndicatorsNameLayout, PlayerWarnings, PvpPolicy, RankDisplay, SameChapterVisibility, HouseAdvertisementSorter, ClanVexillumEquipTrigger, EmpireChatText |
| PanelSupport.java | EmpireAssets, EmpireDialogs, EmpirePalette, EmpireTheme, MoveArrow, SwingTextSafety, UiText, EmpireHighlightOrderDialog, EmpireHighlightOrderSettings, EmpireEmergencyTicker, WomAchievementRotator |
| PartySupport.java | LfgClient, LfgRaidCounts, LfgRequirements, EmpirePartyClient, PartyPrayer |
| RosterData.java | CentralRosterClient, ChapterCatalog, ChapterDirectory, ChapterRankIndex, EnemyClanDirectory, RosterIndex, WomDirectoryClient, WomSnapshotCache, InGameClanVerifier, EmpireSession, WomAchievementsClient, RemoteChapterImages |
| TransportSupport.java | AtomicPluginFile, BoundedHttp, BundledTables, JsonFields, ValidationChecks, RosterEndpoint, OfficerCredentialStore, DiscordPendingStore |
