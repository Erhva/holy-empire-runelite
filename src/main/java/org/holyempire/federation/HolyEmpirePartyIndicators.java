/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */
package org.holyempire.federation;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import net.runelite.client.plugins.playerindicators.PlayerIndicatorsConfig;

/** Local opt-in party indicators; never joins or modifies a RuneLite party. */
final class HolyEmpirePartyIndicators
{
	private static final long EXPIRY_MS = 30_000L;
	static final HolyEmpirePartyIndicators EMPTY =
		new HolyEmpirePartyIndicators("", Collections.emptySet(), 0L);
	private final String account;
	private final Set<String> names;
	private final long expiresAt;

	private HolyEmpirePartyIndicators(String account, Set<String> names, long expiresAt)
	{
		this.account = account;
		this.names = Collections.unmodifiableSet(names);
		this.expiresAt = expiresAt;
	}

	static HolyEmpirePartyIndicators from(String account, HolyEmpirePartyClient.Snapshot snapshot, long now)
	{
		String local = WomDirectoryClient.normalize(account);
		if (local.isEmpty() || snapshot == null || !snapshot.inParty() ||
			snapshot.members.stream().noneMatch(member -> member.mine &&
				local.equals(WomDirectoryClient.normalize(member.name))))
		{
			return EMPTY;
		}
		Set<String> names = new HashSet<>();
		for (HolyEmpirePartyClient.Person member : snapshot.members)
		{
			String name = WomDirectoryClient.normalize(member.name);
			if (!name.isEmpty() && !member.mine && !local.equals(name))
			{
				names.add(name);
			}
		}
		return new HolyEmpirePartyIndicators(local, names, now + EXPIRY_MS);
	}

	boolean contains(String local, String player, long now)
	{
		return now < expiresAt && account.equals(WomDirectoryClient.normalize(local)) &&
			names.contains(WomDirectoryClient.normalize(player));
	}

	static boolean enabled(boolean inEmpireParty, boolean indicatorsRunning,
						   PlayerIndicatorsConfig config, boolean inPvp)
	{
		return inEmpireParty && indicatorsRunning && config != null &&
			EmpireHighlightPriority.enabled(config.highlightPartyMembers(), inPvp);
	}

	static boolean empireWins(boolean empireEligible, EmpireHighlightPriority priority,
							  int nativeCategory, boolean empirePartyHighlight)
	{
		return empireEligible && EmpireHighlightPriority.selected(priority)
			.mayHighlightCategory(empirePartyHighlight ? 6 : nativeCategory);
	}
}
