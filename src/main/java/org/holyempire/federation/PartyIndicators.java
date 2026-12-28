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

import static org.holyempire.federation.WomDirectoryClient.normalize;

/** Local opt-in party indicators; never joins or modifies a RuneLite party. */
final class PartyIndicators
{
	private static final long EXPIRY_MS = 30_000L;
	static final PartyIndicators EMPTY =
		new PartyIndicators("", Collections.emptySet(), 0L);
	private final String account;
	private final Set<String> names;
	private final long expiresAt;

	private PartyIndicators(String account, Set<String> names, long expiresAt)
	{
		this.account = account;
		this.names = Collections.unmodifiableSet(names);
		this.expiresAt = expiresAt;
	}

	static PartyIndicators from(String account, EmpirePartyClient.Snapshot snapshot, long now)
	{
		String local = normalize(account);
		if (local.isEmpty() || snapshot == null || !snapshot.inParty() ||
			snapshot.members.stream().noneMatch(member -> member.mine &&
				local.equals(normalize(member.name))))
		{
			return EMPTY;
		}
		Set<String> names = new HashSet<>();
		for (EmpirePartyClient.Person member : snapshot.members)
		{
			String name = normalize(member.name);
			if (!name.isEmpty() && !member.mine && !local.equals(name))
			{
				names.add(name);
			}
		}
		return new PartyIndicators(local, names, now + EXPIRY_MS);
	}

	boolean contains(String local, String player, long now)
	{
		return now < expiresAt && account.equals(normalize(local)) &&
			names.contains(normalize(player));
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
