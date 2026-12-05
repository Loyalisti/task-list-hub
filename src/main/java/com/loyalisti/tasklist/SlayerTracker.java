package com.loyalisti.tasklist;

import com.loyalisti.tasklist.model.TaskKind;
import java.util.List;
import java.util.Objects;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.DBTableID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.eventbus.Subscribe;

/**
 * Follows the current slayer assignment through the same varps and game tables the core Slayer
 * plugin reads (count, original count, creature, Konar area, boss tasks).
 */
@Singleton
public class SlayerTracker
{
	/** {@link VarPlayerID#SLAYER_TARGET} value of boss tasks; the boss is in a varbit (as in the core Slayer plugin). */
	private static final int BOSS_TASK_TARGET = 98;

	private final Client client;
	private final TaskStore store;
	private final TaskListConfig config;
	private boolean dirty = true;
	/** Remaining kills seen earlier this session; -1 = nothing seen yet (varps may not be loaded). */
	private int lastRemaining = -1;

	@Inject
	SlayerTracker(Client client, TaskStore store, TaskListConfig config)
	{
		this.client = client;
		this.store = store;
		this.config = config;
	}

	public void reset()
	{
		dirty = true;
		lastRemaining = -1;
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged e)
	{
		int varp = e.getVarpId();
		if (varp == VarPlayerID.SLAYER_COUNT || varp == VarPlayerID.SLAYER_TARGET || varp == VarPlayerID.SLAYER_AREA
			|| varp == VarPlayerID.SLAYER_COUNT_ORIGINAL || e.getVarbitId() == VarbitID.SLAYER_TARGET_BOSSID)
		{
			dirty = true;
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (e.getGameState() == GameState.LOGIN_SCREEN || e.getGameState() == GameState.HOPPING)
		{
			lastRemaining = -1;
		}
		dirty = true;
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		if ((!dirty && !store.hasUncounted(TaskKind.SLAYER)) || client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		dirty = false;

		int remaining = client.getVarpValue(VarPlayerID.SLAYER_COUNT);
		int previous = lastRemaining;
		lastRemaining = remaining;
		if (remaining > 0)
		{
			int original = Math.max(remaining, client.getVarpValue(VarPlayerID.SLAYER_COUNT_ORIGINAL));
			String name = creatureName();
			String area = areaName();
			if (name == null)
			{
				return;
			}
			if (config.autoSlayerTask())
			{
				// the completed-tasks counter makes two identical assignments in a row distinct
				store.autoAddSlayerTask(name + "|" + original + "|" + client.getVarbitValue(VarbitID.SLAYER_TASKS_COMPLETED));
			}
			store.updateTracked(TaskKind.SLAYER, t ->
			{
				boolean changed = !t.isCounted() || t.getGoal() != original || t.getProgress() != original - remaining
					|| !name.equals(t.getTarget()) || !Objects.equals(area, t.getDetail());
				t.setGoal(original);
				t.setProgress(original - remaining);
				t.setTarget(name);
				t.setDetail(area);
				t.setCounted(true);
				return changed;
			});
		}
		else
		{
			// The count dropped to 0 while we watched: the last kill finished the task. A 0 right after
			// login is not trusted (could be unloaded varps); then tasks just wait for the next assignment.
			boolean finished = previous > 0;
			store.updateTracked(TaskKind.SLAYER, t ->
			{
				if (finished && t.getTarget() != null && t.getGoal() > 0 && t.getProgress() < t.getGoal())
				{
					t.setProgress(t.getGoal());
					return true;
				}
				if (!t.isCounted())
				{
					t.setCounted(true);
					return true;
				}
				return false;
			});
		}
	}

	private String creatureName()
	{
		int target = client.getVarpValue(VarPlayerID.SLAYER_TARGET);
		int taskRow;
		if (target == BOSS_TASK_TARGET)
		{
			List<Integer> rows = client.getDBRowsByValue(DBTableID.SlayerTaskSublist.ID,
				DBTableID.SlayerTaskSublist.COL_TASK_SUBTABLE_ID, 0, client.getVarbitValue(VarbitID.SLAYER_TARGET_BOSSID));
			if (rows.isEmpty())
			{
				return null;
			}
			taskRow = (Integer) client.getDBTableField(rows.get(0), DBTableID.SlayerTaskSublist.COL_TASK, 0)[0];
		}
		else
		{
			List<Integer> rows = client.getDBRowsByValue(DBTableID.SlayerTask.ID, DBTableID.SlayerTask.COL_ID, 0, target);
			if (rows.isEmpty())
			{
				return null;
			}
			taskRow = rows.get(0);
		}
		return (String) client.getDBTableField(taskRow, DBTableID.SlayerTask.COL_NAME_UPPERCASE, 0)[0];
	}

	private String areaName()
	{
		int area = client.getVarpValue(VarPlayerID.SLAYER_AREA);
		if (area <= 0)
		{
			return null;
		}
		List<Integer> rows = client.getDBRowsByValue(DBTableID.SlayerArea.ID, DBTableID.SlayerArea.COL_AREA_ID, 0, area);
		if (rows.isEmpty())
		{
			return null;
		}
		return (String) client.getDBTableField(rows.get(0), DBTableID.SlayerArea.COL_AREA_NAME_IN_HELPER, 0)[0];
	}
}
