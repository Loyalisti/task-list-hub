package com.loyalisti.tasklist;

import com.loyalisti.tasklist.data.GoalSource;
import com.loyalisti.tasklist.model.ItemMode;
import com.loyalisti.tasklist.model.Task;

/** Rules shared by the form, the store and loading. */
public final class TaskRules
{
	private TaskRules()
	{
	}

	/**
	 * Whether repeating makes sense: goals that stay reached (a level, a finished quest, a total kill
	 * count, a diary or account milestone) would only finish again right away when they come back.
	 */
	public static boolean canRepeat(Task t)
	{
		switch (t.getKind())
		{
			case SKILL:
			case QUEST:
				return false;
			case KILL_COUNT:
				return t.getCountMode() == ItemMode.GAIN;
			case ACCOUNT:
			{
				GoalSource g = GoalSource.get(t.getTarget());
				return g == null || g.getCategory() == GoalSource.Category.DAILY;
			}
			default:
				return true;
		}
	}

	public static String whyNoRepeat(Task t)
	{
		return "Repeating isn't available here: a reached " + t.getKind().getLabel().toLowerCase()
			+ " stays reached, so it would finish again right away.";
	}
}
