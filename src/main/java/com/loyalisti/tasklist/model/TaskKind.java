package com.loyalisti.tasklist.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum TaskKind
{
	CHECK("Checkbox"),
	COUNTER("Counter"),
	CHECKLIST("Checklist"),
	ITEMS("Items"),
	SLAYER("Slayer task"),
	SKILL("Skill goal"),
	QUEST("Quest"),
	KILL_COUNT("Boss kill count"),
	NPC_KILLS("Kill monsters"),
	ACCOUNT("Account goal / diary / daily"),
	FARMING_CONTRACT("Farming contracts");

	private final String label;

	/** Progress comes from the game, not from clicks. Ticking such a task files it as done by hand. */
	public boolean isTracked()
	{
		return ordinal() >= ITEMS.ordinal();
	}

	@Override
	public String toString()
	{
		return label;
	}
}
