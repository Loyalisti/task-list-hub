package com.loyalisti.tasklist;

import com.loyalisti.tasklist.model.TaskKind;
import java.util.Locale;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.events.GameTick;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.NpcLootReceived;

/**
 * Boss kill counts come from the core Chat Commands plugin, which saves every "Your X kill count is"
 * message per account (RS-profile config group {@code killcount}, key = lower-case boss name).
 * Monster kills are counted from loot events of the core loot manager.
 */
@Singleton
public class KillTracker
{
	public static final String KILLCOUNT_GROUP = "killcount";

	private final ConfigManager configManager;
	private final TaskStore store;

	@Inject
	KillTracker(ConfigManager configManager, TaskStore store)
	{
		this.configManager = configManager;
		this.store = store;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (KILLCOUNT_GROUP.equals(e.getGroup()))
		{
			updateKillCounts(e.getKey());
		}
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		if (store.hasUncounted(TaskKind.KILL_COUNT))
		{
			updateKillCounts(null);
		}
		if (store.hasUncounted(TaskKind.NPC_KILLS))
		{
			store.updateTracked(TaskKind.NPC_KILLS, t ->
			{
				boolean changed = !t.isCounted();
				t.setCounted(true);
				return changed;
			});
		}
	}

	@Subscribe
	public void onNpcLootReceived(NpcLootReceived e)
	{
		String name = e.getNpc().getName();
		if (name == null)
		{
			return;
		}
		store.updateTracked(TaskKind.NPC_KILLS, t ->
		{
			if (t.getTarget() == null || !t.getTarget().equalsIgnoreCase(name))
			{
				return false;
			}
			t.setProgress(t.getProgress() + 1);
			t.setCounted(true);
			return true;
		});
	}

	/** @param onlyKey a single killcount key, or null for all */
	private void updateKillCounts(String onlyKey)
	{
		store.updateTracked(TaskKind.KILL_COUNT, t ->
		{
			String key = key(t.getTarget());
			if (key == null || (onlyKey != null && !onlyKey.equals(key)))
			{
				return false;
			}
			Integer kc = configManager.getRSProfileConfiguration(KILLCOUNT_GROUP, key, Integer.class);
			int value = kc == null ? 0 : kc;
			if (!t.isCounted())
			{
				t.setBaseline(value);
				t.setProgress(value);
				t.setCounted(true);
				return true;
			}
			if (value == t.getProgress())
			{
				return false;
			}
			t.setProgress(value);
			return true;
		});
	}

	static String key(String boss)
	{
		return boss == null || boss.trim().isEmpty() ? null : boss.trim().toLowerCase(Locale.ROOT);
	}
}
