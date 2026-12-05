package com.loyalisti.tasklist.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum Repeat
{
	NONE("Never"),
	DAILY("Daily reset"),
	WEEKLY("Weekly reset"),
	INTERVAL("Timer after done");

	private final String label;

	@Override
	public String toString()
	{
		return label;
	}
}
