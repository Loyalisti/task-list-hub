package com.loyalisti.tasklist.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class Task
{
	private String id;
	private String title;
	private String notes;
	private String group;
	private TaskKind kind = TaskKind.CHECK;
	/**
	 * Counter target. Tracked kinds: slayer = assigned amount, skill = target XP, kill counts = wanted
	 * KC (total) or kills (more), quest = 2 (finished).
	 */
	private int goal = 1;
	/**
	 * Counter progress; checkbox tasks use 0/1. Tracked kinds: slayer = kills done, skill = current XP,
	 * kill count = current KC, monster kills = kills since the task was added, quest = 0/1/2.
	 */
	private int progress;
	/** Skill XP or KC when the task was added (progress bars of skills, "more" kill counts). */
	private int baseline;
	/** Tracked kinds: skill name, quest enum name, boss (kill count key), monster name, slayer creature. */
	private String target;
	/** Extra text from the game, e.g. the slayer task's location. */
	private String detail;
	/** Skill goal given as XP instead of a level. */
	private boolean targetIsXp;
	/** Kill count goal: total KC or more kills from now. */
	private ItemMode countMode = ItemMode.HAVE;
	/** Checklist: a step's tracked task only counts once the steps before it are done. */
	private boolean inOrder;
	/** Checklist steps tick themselves from XP drops (farming/birdhouse runs). */
	private AutoTick autoTick = AutoTick.NONE;
	/** progress/baseline were read from the game at least once. */
	private boolean counted;
	private List<Subtask> subtasks = new ArrayList<>();
	private List<ItemGoal> items = new ArrayList<>();
	private ItemMode itemMode = ItemMode.HAVE;
	/** Count potion doses, charged/uncharged versions etc. as the same item. */
	private boolean countVariants = true;
	private Repeat repeat = Repeat.NONE;
	/** Minutes until a finished {@link Repeat#INTERVAL} task comes back. */
	private int repeatMinutes = 60;
	/**
	 * Epoch millis when the task is ready (0 = no timer). For a finished repeating task this is when it
	 * returns to its list; for an open task it is a countdown ("ready in").
	 */
	private long readyAt;
	/** The "is ready" notification for {@link #readyAt} was sent. */
	private boolean readyNotified;
	private boolean done;
	private long doneAt;

	public int effectiveGoal()
	{
		switch (kind)
		{
			case COUNTER:
				return Math.max(1, goal);
			case CHECKLIST:
				return subtasks.size();
			case ITEMS:
				return items.stream().mapToInt(ItemGoal::getGoal).sum();
			case SLAYER:
				return Math.max(0, goal);
			case SKILL:
				return Math.max(1, goal - baseline);
			case QUEST:
				return 2;
			case KILL_COUNT:
			case NPC_KILLS:
			case ACCOUNT:
				return Math.max(1, goal);
			case FARMING_CONTRACT:
				return 0; // ongoing: never completes, just keeps showing the current contract
			default:
				return 1;
		}
	}

	public int effectiveProgress()
	{
		switch (kind)
		{
			case COUNTER:
				return Math.min(progress, effectiveGoal());
			case CHECKLIST:
				return (int) subtasks.stream().filter(Subtask::isDone).count();
			case ITEMS:
				return items.stream().mapToInt(i -> i.progress(itemMode)).sum();
			case SLAYER:
			case QUEST:
			case NPC_KILLS:
				return clamp(progress);
			case SKILL:
				return counted ? clamp(progress - baseline) : 0;
			case KILL_COUNT:
				return counted ? clamp(countMode == ItemMode.GAIN ? progress - baseline : progress) : 0;
			case ACCOUNT:
				return counted ? clamp(progress) : 0;
			case FARMING_CONTRACT:
				return counted ? Math.max(0, progress) : 0; // contracts turned in since the task was added
			default:
				return progress > 0 ? 1 : 0;
		}
	}

	private int clamp(int p)
	{
		return Math.max(0, Math.min(p, effectiveGoal()));
	}

	public boolean isComplete()
	{
		if (kind == TaskKind.SKILL)
		{
			// also when the skill was already past the target when the task was added
			return counted && progress >= goal;
		}
		int g = effectiveGoal();
		return g > 0 && effectiveProgress() >= g;
	}

	/** True when the step can't start yet: an in-order checklist with an earlier step still open. */
	public boolean isWaiting(Subtask step)
	{
		if (!inOrder)
		{
			return false;
		}
		for (Subtask s : subtasks)
		{
			if (s == step)
			{
				return false;
			}
			if (!s.isDone())
			{
				return true;
			}
		}
		return false;
	}

	/** Counting starts from now (a waiting in-order step became the current one). */
	public void startCounting()
	{
		counted = false;
		items.forEach(i -> i.setCounted(false));
		if (kind == TaskKind.NPC_KILLS || kind == TaskKind.FARMING_CONTRACT)
		{
			progress = 0;
		}
	}

	public Subtask nextSubtask()
	{
		return subtasks.stream().filter(s -> !s.isDone()).findFirst().orElse(null);
	}

	/** Starts the task over (repeating task came back, or put back from Done). */
	public void resetProgress()
	{
		subtasks.forEach(s ->
		{
			s.setDone(false);
			s.setDoneAt(0);
			if (s.getTask() != null)
			{
				s.getTask().setDone(false);
				s.getTask().setDoneAt(0);
				s.getTask().resetProgress();
			}
		});
		// "get more" starts again from what the player has now
		items.forEach(i -> i.setBaseline(i.getHave()));
		switch (kind)
		{
			case SKILL:
			case QUEST:
				break; // follows the game state (these can't repeat, see TaskRules)
			case SLAYER:
				// forget the finished assignment; the tracker picks up the next one ("get one from a master")
				target = null;
				detail = null;
				goal = 0;
				progress = 0;
				counted = false;
				break;
			case ACCOUNT:
				// read again (daily flags were cleared by the reset)
				progress = 0;
				counted = false;
				break;
			case KILL_COUNT:
				baseline = progress;
				break;
			case FARMING_CONTRACT:
				break; // ongoing: comes back from Done when the crop is grown, keeps its count
			default:
				progress = 0;
		}
	}

	public Task copy()
	{
		Task t = new Task();
		t.id = id;
		t.title = title;
		t.notes = notes;
		t.group = group;
		t.kind = kind;
		t.goal = goal;
		t.progress = progress;
		t.baseline = baseline;
		t.target = target;
		t.detail = detail;
		t.targetIsXp = targetIsXp;
		t.countMode = countMode;
		t.counted = counted;
		t.autoTick = autoTick;
		t.inOrder = inOrder;
		subtasks.forEach(s -> t.subtasks.add(s.copy()));
		items.forEach(i -> t.items.add(i.copy()));
		t.itemMode = itemMode;
		t.countVariants = countVariants;
		t.repeat = repeat;
		t.repeatMinutes = repeatMinutes;
		t.readyAt = readyAt;
		t.readyNotified = readyNotified;
		t.done = done;
		t.doneAt = doneAt;
		return t;
	}
}
