package com.loyalisti.tasklist;

import com.loyalisti.tasklist.model.TaskKind;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;

/**
 * Quest state via {@link Quest#getState} (a client script). There is no event for quest progress,
 * so open quest tasks are checked every few ticks.
 */
@Singleton
public class QuestTracker
{
	private static final int CHECK_EVERY_TICKS = 5;

	private final Client client;
	private final TaskStore store;
	private int ticks;

	@Inject
	QuestTracker(Client client, TaskStore store)
	{
		this.client = client;
		this.store = store;
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		if (client.getGameState() != GameState.LOGGED_IN || !store.hasOpen(TaskKind.QUEST))
		{
			return;
		}
		if (++ticks < CHECK_EVERY_TICKS && !store.hasUncounted(TaskKind.QUEST))
		{
			return;
		}
		ticks = 0;
		store.updateTracked(TaskKind.QUEST, t ->
		{
			Quest quest = questOf(t.getTarget());
			if (quest == null)
			{
				return false;
			}
			QuestState state = quest.getState(client);
			int p = state == QuestState.FINISHED ? 2 : state == QuestState.IN_PROGRESS ? 1 : 0;
			boolean changed = !t.isCounted() || t.getProgress() != p;
			t.setProgress(p);
			t.setCounted(true);
			return changed;
		});
	}

	public static Quest questOf(String name)
	{
		if (name == null)
		{
			return null;
		}
		try
		{
			return Quest.valueOf(name);
		}
		catch (IllegalArgumentException e)
		{
			return null;
		}
	}
}
