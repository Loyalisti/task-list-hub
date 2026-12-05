package com.loyalisti.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import com.loyalisti.tasklist.data.FarmingData;
import com.loyalisti.tasklist.data.FarmingData.PatchType;
import java.time.Instant;
import java.util.EnumSet;
import net.runelite.client.plugins.timetracking.farming.Produce;
import org.junit.Test;

public class FarmingDataTest
{
	private static long utc(String time)
	{
		return Instant.parse("2026-11-01T" + time + ":00Z").toEpochMilli();
	}

	/** Our growth table = the slowest crop of each patch in the core Time Tracking plugin's Produce table. */
	@Test
	public void growthMatchesTimeTracking()
	{
		for (PatchType type : PatchType.values())
		{
			String impl = type == PatchType.HARDWOOD ? "HARDWOOD_TREE" : type.name();
			Produce slowest = null;
			for (Produce p : Produce.values())
			{
				if (p.getPatchImplementation() != null && p.getPatchImplementation().name().equals(impl) && p.getTickrate() > 0
					&& (slowest == null || p.getTickrate() * (p.getStages() - 1) > slowest.getTickrate() * (slowest.getStages() - 1)))
				{
					slowest = p;
				}
			}
			assertTrue("no produce for " + type, slowest != null);
			assertEquals(type + " cycle", slowest.getTickrate(), type.getCycleMinutes());
			assertEquals(type + " cycles", slowest.getStages() - 1, type.getCycles());
		}
	}

	@Test
	public void coralGrowsOnFortyMinuteTicks()
	{
		// planted 12:05: grows at 12:40, 13:20, 14:00, 14:40 (not 12:05 + 160 min = 14:45)
		long planted = utc("12:05");
		assertEquals(utc("14:40"), FarmingData.readyAt(EnumSet.of(PatchType.CORAL), planted, null, null));
		// planted right after a tick: the full 160 minutes
		assertEquals(utc("14:40"), FarmingData.readyAt(EnumSet.of(PatchType.CORAL), utc("12:00"), null, null));
		// the slowest patch of a step counts: herbs are done at 13:20, coral at 14:40
		assertEquals(utc("14:40"), FarmingData.readyAt(EnumSet.of(PatchType.HERB, PatchType.CORAL), planted, null, null));
		assertEquals(utc("13:20"), FarmingData.readyAt(EnumSet.of(PatchType.HERB), planted, null, null));
	}

	@Test
	public void accountTickOffset()
	{
		// offset 7 min: 40-minute ticks at 12:33, 13:13 ... (7 min before the epoch-aligned ones)
		assertEquals(utc("14:33"), FarmingData.growthTick(40, 4, utc("12:05"), 7, 40));
		assertEquals(utc("15:13"), FarmingData.growthTick(40, 4, utc("12:34"), 7, 40));
		// offset not measured precisely enough for 40-minute ticks: ignored (as in Time Tracking)
		assertEquals(utc("14:40"), FarmingData.growthTick(40, 4, utc("12:05"), 7, 20));
		// ...but fine for 20-minute ticks: 12:13, 12:33 ...
		assertEquals(utc("13:13"), FarmingData.growthTick(20, 4, utc("12:05"), 7, 20));
	}

	@Test
	public void stepTypes()
	{
		assertEquals(EnumSet.of(PatchType.CORAL, PatchType.CALQUAT), FarmingData.stepTypes("Great Conch (Summer Shore): Coral, Calquat"));
		assertTrue(FarmingData.stepTypes("Buy seeds: Herbs").isEmpty());
	}
}
