package com.loyalisti.tasklist;

import com.loyalisti.tasklist.data.GoalSource;
import com.loyalisti.tasklist.data.VarCheck;
import com.loyalisti.tasklist.model.Resets;
import com.loyalisti.tasklist.model.TaskKind;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;

/**
 * Account goals, diaries and daily collections ({@link GoalSource}), and checklist steps with a
 * {@link VarCheck} (diary tasks); plain varbit reads every few ticks.
 *
 * Daily "collected" flags are only cleared by the game when the player logs in or hops after the
 * daily reset (OSRS Wiki: "log out and in again, or use the world switcher"). Until then the flag
 * still says yesterday's "collected", so it is only trusted if this session started after the
 * reset, or the flag was seen cleared since the reset.
 */
@Singleton
public class AccountTracker
{
	private static final int CHECK_EVERY_TICKS = 3;
	/** Varbits right after a login/hop may still be the old ones for a moment. */
	static final long SESSION_SETTLE_MS = 10_000;
	static final String STALE_DAILY = "Relog or hop to refresh (the game updates it after the reset)";

	private final Client client;
	private final TaskStore store;
	private int ticks;
	/** When the current login session (login or world hop) started. */
	private long sessionStart = System.currentTimeMillis();
	private GameState lastState = GameState.UNKNOWN;
	/** Daily sources seen "not collected" since {@link #resetSeen}. */
	private final Set<String> clearedSinceReset = new HashSet<>();
	private long resetSeen;

	@Inject
	AccountTracker(Client client, TaskStore store)
	{
		this.client = client;
		this.store = store;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		GameState s = e.getGameState();
		if (s == GameState.LOGGED_IN && lastState != GameState.LOGGED_IN && lastState != GameState.LOADING)
		{
			// a login or world hop: the server refreshes daily flags now
			sessionStart = System.currentTimeMillis();
		}
		if (s != GameState.LOADING)
		{
			lastState = s;
		}
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		boolean checks = store.hasOpenChecks();
		if (client.getGameState() != GameState.LOGGED_IN || (!checks && !store.hasOpen(TaskKind.ACCOUNT)))
		{
			return;
		}
		if (++ticks < CHECK_EVERY_TICKS && !store.hasUncounted(TaskKind.ACCOUNT))
		{
			return;
		}
		ticks = 0;
		if (checks)
		{
			store.tickChecks(check -> VarCheck.isDone(client, check));
		}
		long now = System.currentTimeMillis();
		long lastReset = Resets.nextDaily(now) - 86_400_000L;
		if (lastReset != resetSeen)
		{
			resetSeen = lastReset;
			clearedSinceReset.clear();
		}
		boolean freshSession = sessionStart >= lastReset;

		store.updateTracked(TaskKind.ACCOUNT, t ->
		{
			GoalSource source = GoalSource.get(t.getTarget());
			if (source == null)
			{
				return false;
			}
			int value = source.read(client);
			if (value < 0)
			{
				return false;
			}
			String detail = null;
			if (source.getCategory() == GoalSource.Category.DAILY)
			{
				if (now - sessionStart < SESSION_SETTLE_MS)
				{
					return false;
				}
				if (value == 0)
				{
					clearedSinceReset.add(source.getId());
				}
				else if (!freshSession && !clearedSinceReset.contains(source.getId()))
				{
					// still yesterday's flag
					value = 0;
					detail = STALE_DAILY;
				}
			}
			boolean changed = !t.isCounted() || t.getProgress() != value || !Objects.equals(detail, t.getDetail());
			t.setProgress(value);
			t.setDetail(detail);
			t.setCounted(true);
			return changed;
		});
	}
}
