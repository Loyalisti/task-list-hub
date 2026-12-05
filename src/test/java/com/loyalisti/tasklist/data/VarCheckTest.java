package com.loyalisti.tasklist.data;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class VarCheckTest
{
	@Test
	public void varpBits()
	{
		assertTrue(VarCheck.test("p1186:29", v -> v == 1186 ? 1 << 29 : 0, v -> 0));
		assertFalse(VarCheck.test("p1186:29", v -> v == 1186 ? 1 << 28 : 0, v -> 0));
		// bit 31 is the sign bit
		assertTrue(VarCheck.test("p1186:31", v -> Integer.MIN_VALUE, v -> 0));
	}

	@Test
	public void varbitComparisons()
	{
		assertFalse(VarCheck.test("b3566>4", v -> 0, v -> 4));
		assertTrue(VarCheck.test("b3566>4", v -> 0, v -> 5));
		assertTrue(VarCheck.test("b3575!=0", v -> 0, v -> 1));
		assertFalse(VarCheck.test("b3575!=0", v -> 0, v -> 0));
		assertTrue(VarCheck.test("b2187=6", v -> 0, v -> 6));
	}

	@Test
	public void unknownChecksAreNeverDone()
	{
		assertFalse(VarCheck.isValid("x12"));
		assertFalse(VarCheck.test("x12", v -> -1, v -> -1));
		assertFalse(VarCheck.test(null, v -> -1, v -> -1));
	}
}
