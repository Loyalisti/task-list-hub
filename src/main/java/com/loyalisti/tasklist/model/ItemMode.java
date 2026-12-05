package com.loyalisti.tasklist.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ItemMode
{
	HAVE("Have in total"),
	GAIN("Get more from now");

	private final String label;

	@Override
	public String toString()
	{
		return label;
	}
}
