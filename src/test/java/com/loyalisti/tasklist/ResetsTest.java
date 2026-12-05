package com.loyalisti.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.loyalisti.tasklist.model.Repeat;
import com.loyalisti.tasklist.model.Resets;
import com.loyalisti.tasklist.model.Subtask;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import java.time.Instant;
import org.junit.Test;

public class ResetsTest
{
	private static long utc(String s)
	{
		return Instant.parse(s).toEpochMilli();
	}

	@Test
	public void dailyResetIsNextUtcMidnight()
	{
		assertEquals(utc("2026-10-23T00:00:00Z"), Resets.nextDaily(utc("2026-10-22T23:59:00Z")));
		assertEquals(utc("2026-10-23T00:00:00Z"), Resets.nextDaily(utc("2026-10-22T00:00:00Z")));
	}

	@Test
	public void weeklyResetIsNextWednesday()
	{
		// 2026-10-22 is a Thursday
		assertEquals(utc("2026-10-28T00:00:00Z"), Resets.nextWeekly(utc("2026-10-22T12:00:00Z")));
		// on Wednesday itself the reset already happened at 00:00 -> next week
		assertEquals(utc("2026-11-04T00:00:00Z"), Resets.nextWeekly(utc("2026-10-28T00:00:00Z")));
	}

	@Test
	public void intervalReturnTime()
	{
		Task t = new Task();
		t.setRepeat(Repeat.INTERVAL);
		t.setRepeatMinutes(50);
		assertEquals(1000 + 50 * 60_000L, Resets.returnTime(t, 1000));
		t.setRepeat(Repeat.NONE);
		assertEquals(0, Resets.returnTime(t, 1000));
	}

	@Test
	public void formatDuration()
	{
		assertEquals("45s", Resets.formatDuration(45_000));
		assertEquals("12m", Resets.formatDuration(12 * 60_000));
		assertEquals("1h 05m", Resets.formatDuration(65 * 60_000));
		assertEquals("3d 4h", Resets.formatDuration((3 * 24 + 4) * 3_600_000L));
	}

	@Test
	public void progressByKind()
	{
		Task c = new Task();
		c.setKind(TaskKind.COUNTER);
		c.setGoal(180);
		c.setProgress(112);
		assertFalse(c.isComplete());
		c.setProgress(200);
		assertEquals(180, c.effectiveProgress());
		assertTrue(c.isComplete());

		Task l = new Task();
		l.setKind(TaskKind.CHECKLIST);
		l.getSubtasks().add(new Subtask("Falador", true));
		l.getSubtasks().add(new Subtask("Catherby", false));
		assertEquals(1, l.effectiveProgress());
		assertEquals("Catherby", l.nextSubtask().getTitle());
		assertFalse(l.isComplete());
	}
}
