package com.loyalisti.tasklist.model;

import lombok.Data;

/** One item line of an {@link TaskKind#ITEMS} task. */
@Data
public class ItemGoal
{
	private int itemId;
	private String name;
	private int goal = 1;
	/** Last counted amount (inventory + equipment + bank). */
	private int have;
	/** Amount when the task started; {@link ItemMode#GAIN} counts from here. */
	private int baseline;
	/** {@link #have} and {@link #baseline} have been counted at least once. */
	private boolean counted;

	public int progress(ItemMode mode)
	{
		int p = mode == ItemMode.GAIN ? have - baseline : have;
		return Math.max(0, Math.min(p, goal));
	}

	public ItemGoal copy()
	{
		ItemGoal g = new ItemGoal();
		g.itemId = itemId;
		g.name = name;
		g.goal = goal;
		g.have = have;
		g.baseline = baseline;
		g.counted = counted;
		return g;
	}
}
