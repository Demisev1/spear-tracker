package com.speartracker;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.runelite.client.util.Text;

/**
 * The game thread adds observations. Swing controls the trip boundary.
 * Only a finished trip exposes a report, and starting cannot overwrite one.
 */
final class SpearTrip
{
	enum Phase { READY, RECORDING, FINISHED }

	private static final class Member
	{
		final String rsn;
		int spears;
		Integer lastTick;

		Member(String rsn)
		{
			this.rsn = rsn;
		}
	}

	private final Map<String, Member> members = new HashMap<>();
	private volatile Phase phase = Phase.READY;
	private boolean clan;
	private boolean friends;
	private Instant started;
	private Instant ended;
	private Map<String, Integer> results = Collections.emptyMap();

	Phase phase()
	{
		return phase;
	}

	synchronized void start(boolean clan, boolean friends)
	{
		if (phase != Phase.READY || (!clan && !friends))
		{
			throw new IllegalStateException("Choose a chat and reset any previous trip first.");
		}
		this.clan = clan;
		this.friends = friends;
		started = Instant.now();
		phase = Phase.RECORDING;
	}

	synchronized void record(String name, boolean inClan, boolean inFriends, int tick)
	{
		if (phase != Phase.RECORDING || !(clan && inClan || friends && inFriends) || name == null)
		{
			return;
		}

		String rsn = Text.removeTags(name).replace('\u00a0', ' ').trim();
		String key = Text.toJagexName(rsn).toLowerCase(Locale.ROOT);
		if (key.isEmpty() || !rsn.matches("[A-Za-z0-9 _-]{1,12}"))
		{
			return;
		}

		Member member = members.computeIfAbsent(key, ignored -> new Member(rsn));
		if (member.lastTick == null || member.lastTick != tick)
		{
			member.spears++;
			member.lastTick = tick;
		}
	}

	synchronized void clearTicks()
	{
		// A new connection can reuse a tick number from the last world.
		members.values().forEach(member -> member.lastTick = null);
	}

	synchronized void end()
	{
		if (phase != Phase.RECORDING)
		{
			return;
		}
		ended = Instant.now();
		if (ended.isBefore(started))
		{
			ended = started;
		}
		Map<String, Integer> ranked = new LinkedHashMap<>();
		members.values().stream()
			.sorted(Comparator.comparingInt((Member member) -> member.spears).reversed()
				.thenComparing(member -> member.rsn, String.CASE_INSENSITIVE_ORDER))
			.forEach(member -> ranked.put(member.rsn, member.spears));
		results = Collections.unmodifiableMap(ranked);
		members.clear();
		phase = Phase.FINISHED;
	}

	synchronized void reset()
	{
		members.clear();
		results = Collections.emptyMap();
		started = null;
		ended = null;
		phase = Phase.READY;
	}

	synchronized long elapsedSeconds()
	{
		return started == null ? 0 : Math.max(0, Duration.between(started,
			ended == null ? Instant.now() : ended).getSeconds());
	}

	synchronized Map<String, Integer> counts()
	{
		return results;
	}

	synchronized String csv()
	{
		if (phase != Phase.FINISHED)
		{
			throw new IllegalStateException("End the trip before exporting.");
		}
		StringBuilder out = new StringBuilder("RSN,Spears\r\n");
		results.forEach((rsn, count) ->
		{
			// RSNs are restricted above. Also neutralize a leading spreadsheet minus.
			if (rsn.startsWith("-"))
			{
				out.append('\'');
			}
			out.append(rsn).append(',').append(count).append("\r\n");
		});
		return out.toString();
	}

	synchronized DiscordReport report()
	{
		return new DiscordReport(started, ended, results, csv().getBytes(StandardCharsets.UTF_8));
	}
}
