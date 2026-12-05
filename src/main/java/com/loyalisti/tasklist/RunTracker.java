package com.loyalisti.tasklist;

import com.loyalisti.tasklist.model.AutoTick;
import java.util.EnumMap;
import java.util.Map;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.StatChanged;
import net.runelite.client.eventbus.Subscribe;

/**
 * Ticks farming/birdhouse run steps from XP drops (any open run; see TaskStore#tickRunStep).
 * Farming: the first Farming XP in a place ticks that place's step (by the patch's map region, from Time
 * Tracking's patch list; custom steps learn their region); more XP in the same place is ignored. Birdhouses: every Hunter XP drop is one
 * emptied birdhouse.
 */
@Singleton
public class RunTracker
{
	/** XP in a neighbouring map region this soon after a tick is the same patch area. */
	private static final long SAME_VISIT_MS = 45_000;

	private final Client client;
	private final TaskStore store;
	private final Map<Skill, Integer> lastXp = new EnumMap<>(Skill.class);
	private int lastTickRegion = -1;
	private long lastTickTime;

	@Inject
	RunTracker(Client client, TaskStore store)
	{
		this.client = client;
		this.store = store;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (e.getGameState() == GameState.LOGIN_SCREEN || e.getGameState() == GameState.HOPPING)
		{
			lastXp.clear();
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged e)
	{
		Skill skill = e.getSkill();
		if (skill != Skill.FARMING && skill != Skill.HUNTER)
		{
			return;
		}
		Integer before = lastXp.put(skill, e.getXp());
		if (before == null || e.getXp() <= before)
		{
			return; // first value after login, or no gain
		}
		Player p = client.getLocalPlayer();
		if (p == null)
		{
			return;
		}
		if (skill == Skill.HUNTER)
		{
			store.tickRunStep(AutoTick.HUNTER_XP, p.getWorldLocation(), false);
			return;
		}
		WorldPoint pos = p.getWorldLocation();
		int region = pos.getRegionID();
		if (region == lastTickRegion)
		{
			return; // more XP at the same patches
		}
		long now = System.currentTimeMillis();
		boolean sameVisit = lastTickRegion >= 0 && now - lastTickTime < SAME_VISIT_MS && adjacent(region, lastTickRegion);
		store.tickRunStep(AutoTick.FARMING_XP, pos, sameVisit);
		lastTickRegion = region;
		lastTickTime = now;
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		if (lastTickRegion < 0)
		{
			return;
		}
		Player p = client.getLocalPlayer();
		if (p != null && System.currentTimeMillis() - lastTickTime > SAME_VISIT_MS)
		{
			int region = p.getWorldLocation().getRegionID();
			if (region != lastTickRegion && !adjacent(region, lastTickRegion))
			{
				lastTickRegion = -1; // left the area: the next visit here (next run) ticks again
			}
		}
	}

	private static boolean adjacent(int a, int b)
	{
		return Math.abs((a >> 8) - (b >> 8)) <= 1 && Math.abs((a & 0xFF) - (b & 0xFF)) <= 1;
	}
}
