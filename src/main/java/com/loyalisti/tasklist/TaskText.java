package com.loyalisti.tasklist;

import com.loyalisti.tasklist.data.GoalSource;
import com.loyalisti.tasklist.model.ItemMode;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import java.util.Locale;
import net.runelite.api.Experience;
import net.runelite.api.Quest;
import net.runelite.api.Skill;
import net.runelite.client.util.QuantityFormatter;

/** Titles and progress texts shared by the panel and the overlay. */
public final class TaskText
{
	private TaskText()
	{
	}

	public static String title(Task t)
	{
		switch (t.getKind())
		{
			case SLAYER:
				return t.getTarget() == null ? orDefault(t.getTitle(), "Slayer task") : "Slayer: " + t.getTarget();
			default:
				return orDefault(t.getTitle(), t.getKind().getLabel());
		}
	}

	/** Text for the progress bar, or null for the default "progress / goal". */
	public static String progress(Task t)
	{
		switch (t.getKind())
		{
			case SLAYER:
				if (t.getTarget() == null || t.getGoal() <= 0)
				{
					return "No task - get one from a master";
				}
				return (t.getGoal() - t.getProgress()) + " left of " + t.getGoal();
			case SKILL:
			{
				if (!t.isCounted())
				{
					return "Log in to read XP";
				}
				int left = Math.max(0, t.getGoal() - t.getProgress());
				if (t.isTargetIsXp())
				{
					return QuantityFormatter.quantityToStackSize(t.getProgress()) + " / "
						+ QuantityFormatter.quantityToStackSize(t.getGoal()) + " xp";
				}
				return "Lvl " + Experience.getLevelForXp(t.getProgress()) + "/" + Experience.getLevelForXp(t.getGoal())
					+ " · " + QuantityFormatter.quantityToStackSize(left) + " xp left";
			}
			case QUEST:
				if (!t.isCounted())
				{
					return "Log in to check";
				}
				return t.getProgress() >= 2 ? "Finished" : t.getProgress() == 1 ? "In progress" : "Not started";
			case KILL_COUNT:
				if (!t.isCounted())
				{
					return "?";
				}
				if (t.getCountMode() == ItemMode.GAIN)
				{
					return t.effectiveProgress() + "/" + t.getGoal() + " kills (KC " + t.getProgress() + ")";
				}
				return "KC " + t.getProgress() + "/" + t.getGoal();
			case NPC_KILLS:
				return t.effectiveProgress() + "/" + t.getGoal() + " kills";
			case FARMING_CONTRACT:
				return contractsDone(t);
			case ACCOUNT:
			{
				GoalSource g = GoalSource.get(t.getTarget());
				if (!t.isCounted())
				{
					return g != null && g.getId().equals("PEST_CONTROL") ? "Board a Pest Control boat to check" : "Log in to check";
				}
				if (g != null && !g.getCategory().hasAmount())
				{
					return t.getProgress() >= 1 ? "Done" : "Not done";
				}
				return t.getProgress() + "/" + t.getGoal();
			}
			default:
				return null;
		}
	}

	private static String contractsDone(Task t)
	{
		if (!t.isCounted())
		{
			return "Log in to check";
		}
		int n = t.effectiveProgress();
		return n + (n == 1 ? " contract" : " contracts") + " turned in";
	}

	/** Compact progress for a sub-step line: "23/40", "Lvl 61/70", "In progress". */
	public static String shortProgress(Task t)
	{
		if (t.isDone())
		{
			return "done";
		}
		switch (t.getKind())
		{
			case CHECK:
				return "";
			case QUEST:
			case ACCOUNT:
				return t.getKind() == TaskKind.ACCOUNT && t.getGoal() > 1 ? t.effectiveProgress() + "/" + t.getGoal() : progress(t);
			case SKILL:
				return t.isCounted() ? "Lvl " + Experience.getLevelForXp(t.getProgress()) + "/" + Experience.getLevelForXp(t.getGoal()) : "?";
			case SLAYER:
				return t.getGoal() > 0 ? t.getProgress() + "/" + t.getGoal() : "no task";
			case FARMING_CONTRACT:
				return contractsDone(t);
			default:
				return t.effectiveProgress() + "/" + t.effectiveGoal();
		}
	}

	/** A short line under the title (slayer location etc.), or null. */
	public static String detail(Task t)
	{
		return t.getDetail();
	}

	/** Title for a tracked task the player didn't name. */
	public static String defaultTitle(Task t)
	{
		switch (t.getKind())
		{
			case SKILL:
			{
				Skill skill = SkillTracker.skillOf(t.getTarget());
				String name = skill == null ? "Skill" : skill.getName();
				return t.isTargetIsXp()
					? QuantityFormatter.quantityToStackSize(t.getGoal()) + " " + name + " xp"
					: Experience.getLevelForXp(t.getGoal()) + " " + name;
			}
			case QUEST:
			{
				Quest q = QuestTracker.questOf(t.getTarget());
				return q == null ? "Quest" : q.getName();
			}
			case KILL_COUNT:
			{
				String boss = capitalize(t.getTarget());
				return t.getCountMode() == ItemMode.GAIN ? t.getGoal() + " more " + boss + " kills" : boss + " KC " + t.getGoal();
			}
			case NPC_KILLS:
				return "Kill " + t.getGoal() + " " + capitalize(t.getTarget());
			case SLAYER:
				return "Slayer task";
			case FARMING_CONTRACT:
				return "Farming contracts";
			case ACCOUNT:
			{
				GoalSource g = GoalSource.get(t.getTarget());
				if (g == null)
				{
					return "Account goal";
				}
				return g.getCategory().hasAmount() ? t.getGoal() + " " + g.getName() : g.getName();
			}
			default:
				return t.getKind().getLabel();
		}
	}

	public static String capitalize(String s)
	{
		if (s == null || s.isEmpty())
		{
			return "";
		}
		StringBuilder sb = new StringBuilder();
		for (String w : s.split(" "))
		{
			if (sb.length() > 0)
			{
				sb.append(' ');
			}
			sb.append(w.isEmpty() ? w : w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1));
		}
		return sb.toString();
	}

	private static String orDefault(String s, String d)
	{
		return s == null || s.trim().isEmpty() ? d : s;
	}
}
