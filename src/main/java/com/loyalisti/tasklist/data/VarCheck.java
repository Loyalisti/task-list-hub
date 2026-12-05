package com.loyalisti.tasklist.data;

import java.util.function.IntUnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.Client;

/**
 * A "done" check on game variables, stored with checklist steps that tick themselves (achievement
 * diary tasks): {@code p<varp>:<bit>} = that bit of the varp is set, {@code b<varbit><op><value>}
 * with op {@code = != < <= > >=}, e.g. {@code b3566>4} (5 bananas picked).
 */
public final class VarCheck
{
	private static final Pattern VARP_BIT = Pattern.compile("p(\\d+):(\\d+)");
	private static final Pattern VARBIT = Pattern.compile("b(\\d+)(!=|<=|>=|=|<|>)(-?\\d+)");

	private VarCheck()
	{
	}

	public static boolean isValid(String check)
	{
		return check != null && (VARP_BIT.matcher(check).matches() || VARBIT.matcher(check).matches());
	}

	/** Client thread. Unknown checks are never done. */
	public static boolean isDone(Client client, String check)
	{
		return test(check, client::getVarpValue, client::getVarbitValue);
	}

	static boolean test(String check, IntUnaryOperator varp, IntUnaryOperator varbit)
	{
		if (check == null)
		{
			return false;
		}
		Matcher m = VARP_BIT.matcher(check);
		if (m.matches())
		{
			return (varp.applyAsInt(Integer.parseInt(m.group(1))) & (1 << Integer.parseInt(m.group(2)))) != 0;
		}
		m = VARBIT.matcher(check);
		if (!m.matches())
		{
			return false;
		}
		int v = varbit.applyAsInt(Integer.parseInt(m.group(1)));
		int want = Integer.parseInt(m.group(3));
		switch (m.group(2))
		{
			case "=":
				return v == want;
			case "!=":
				return v != want;
			case "<":
				return v < want;
			case "<=":
				return v <= want;
			case ">":
				return v > want;
			default:
				return v >= want;
		}
	}
}
