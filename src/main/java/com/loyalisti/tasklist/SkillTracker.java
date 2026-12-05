package com.loyalisti.tasklist;

import com.loyalisti.tasklist.model.TaskKind;
import com.loyalisti.tasklist.model.Resets;
import java.util.Objects;
import javax.inject.Inject;
import lombok.Setter;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Skill;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.StatChanged;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.xptracker.XpTrackerService;
import net.runelite.client.util.QuantityFormatter;

/** Skill XP goals, from {@link StatChanged}. */
@Singleton
public class SkillTracker
{
	private final Client client;
	private final TaskStore store;
	/** Stats are sent once after login; until then the client reports 0 XP. */
	private boolean statsLoaded;
	/** The core XP Tracker's rates, for the time-to-goal estimate; null if unavailable. */
	@Setter
	private XpTrackerService xpTracker;

	@Inject
	SkillTracker(Client client, TaskStore store)
	{
		this.client = client;
		this.store = store;
	}

	public void reset()
	{
		statsLoaded = client.getGameState() == GameState.LOGGED_IN && client.getRealSkillLevel(Skill.HITPOINTS) >= 10;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (e.getGameState() == GameState.LOGIN_SCREEN || e.getGameState() == GameState.HOPPING)
		{
			statsLoaded = false;
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged e)
	{
		statsLoaded = true;
		update(e.getSkill());
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		if (statsLoaded && store.hasUncounted(TaskKind.SKILL))
		{
			update(null);
		}
	}

	/** @param only a single skill, or null for all */
	private void update(Skill only)
	{
		store.updateTracked(TaskKind.SKILL, t ->
		{
			Skill skill = skillOf(t.getTarget());
			if (skill == null || (only != null && skill != only))
			{
				return false;
			}
			int xp = client.getSkillExperience(skill);
			String eta = eta(skill, t.getGoal() - xp);
			boolean changed = !t.isCounted() || xp != t.getProgress() || !Objects.equals(eta, t.getDetail());
			if (!t.isCounted())
			{
				t.setBaseline(xp);
				t.setCounted(true);
			}
			t.setProgress(xp);
			t.setDetail(eta);
			return changed;
		});
	}

	/** "~1h 20m at 85k xp/h" from the XP Tracker's current rate, or null without a rate. */
	private String eta(Skill skill, int xpLeft)
	{
		if (xpTracker == null || xpLeft <= 0)
		{
			return null;
		}
		int perHour = xpTracker.getXpHr(skill);
		if (perHour <= 0)
		{
			return null;
		}
		long millis = (long) (xpLeft / (double) perHour * 3_600_000L);
		// rounded to minutes so the text doesn't change on every XP drop
		return "~" + (millis < 60_000 ? "<1m" : Resets.formatDuration(millis / 60_000 * 60_000)) + " at "
			+ QuantityFormatter.quantityToStackSize(perHour) + " xp/h";
	}

	public static Skill skillOf(String name)
	{
		if (name == null)
		{
			return null;
		}
		try
		{
			return Skill.valueOf(name);
		}
		catch (IllegalArgumentException e)
		{
			return null;
		}
	}
}
