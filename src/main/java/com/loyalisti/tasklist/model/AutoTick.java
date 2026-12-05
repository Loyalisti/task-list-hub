package com.loyalisti.tasklist.model;

/** Checklist steps that tick themselves from XP drops (open runs; the current task goes first). */
public enum AutoTick
{
	NONE,
	/** Farming run: one step per location, learned from where Farming XP is gained. */
	FARMING_XP,
	/** Birdhouse run: every Hunter XP drop (emptying a birdhouse) ticks the next step. */
	HUNTER_XP
}
