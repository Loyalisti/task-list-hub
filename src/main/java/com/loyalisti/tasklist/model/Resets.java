package com.loyalisti.tasklist.model;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;

/** Game reset times: daily at 00:00 UTC, weekly on Wednesday 00:00 UTC. */
public final class Resets
{
	private Resets()
	{
	}

	public static long nextDaily(long now)
	{
		LocalDate today = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate();
		return today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
	}

	public static long nextWeekly(long now)
	{
		LocalDate today = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate();
		LocalDate next = today.with(TemporalAdjusters.next(DayOfWeek.WEDNESDAY));
		return next.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
	}

	/** When a task finished at {@code now} comes back, or 0 if it doesn't repeat. */
	public static long returnTime(Task task, long now)
	{
		switch (task.getRepeat())
		{
			case DAILY:
				return nextDaily(now);
			case WEEKLY:
				return nextWeekly(now);
			case INTERVAL:
				return now + Math.max(1, task.getRepeatMinutes()) * 60_000L;
			default:
				return 0;
		}
	}

	/** "45s", "12m", "1h 05m", "3d 4h". */
	public static String formatDuration(long millis)
	{
		long s = Math.max(0, millis / 1000);
		if (s < 60)
		{
			return s + "s";
		}
		long m = s / 60;
		if (m < 60)
		{
			return m + "m";
		}
		long h = m / 60;
		if (h < 24)
		{
			return String.format("%dh %02dm", h, m % 60);
		}
		return String.format("%dd %dh", h / 24, h % 24);
	}
}
