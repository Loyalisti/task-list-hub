package com.loyalisti.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.loyalisti.tasklist.model.Subtask;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

public class RunStepTest
{
	private static List<Subtask> steps(String... titles)
	{
		List<Subtask> out = new ArrayList<>();
		for (String t : titles)
		{
			out.add(new Subtask(t, false));
		}
		return out;
	}

	@Test
	public void knownPatchesMatchByPositionNotOrder()
	{
		List<Subtask> run = steps("Farming Guild: Herbs", "Weiss: Herbs", "Troll Stronghold: Herbs");
		// the bad learned data from before: the two swapped
		Map<String, List<Integer>> learned = new HashMap<>();
		learned.put("troll stronghold: herbs", new ArrayList<>(List.of(11325)));
		learned.put("weiss: herbs", new ArrayList<>(List.of(11321)));

		// Troll Stronghold first (before Weiss in the list order)
		assertEquals("Troll Stronghold: Herbs", TaskStore.pickRunStep(run, learned, new WorldPoint(2826, 3694, 0)).getTitle());
		assertEquals("Weiss: Herbs", TaskStore.pickRunStep(run, learned, new WorldPoint(2848, 3935, 0)).getTitle());
	}

	@Test
	public void patchTypesInTheStepPickTheRegion()
	{
		List<Subtask> run = steps("Lumbridge: Hops", "Great Conch (Summer Shore): Coral", "Yanille: Hops");
		Map<String, List<Integer>> learned = new HashMap<>();
		// coral nursery is in a separate region (13194), far from the island's map point
		assertEquals("Great Conch (Summer Shore): Coral", TaskStore.pickRunStep(run, learned, new WorldPoint(3290, 8860, 0)).getTitle());
		// Lumbridge hops are north of town, not at the tree patch
		assertEquals("Lumbridge: Hops", TaskStore.pickRunStep(run, learned, new WorldPoint(3227, 3313, 0)).getTitle());
		assertNull("Lumbridge tree patch isn't the hops step", TaskStore.pickRunStep(steps("Lumbridge: Hops"), learned, new WorldPoint(3193, 3231, 0)));
		assertTrue(learned.isEmpty());
	}

	@Test
	public void customStepsLearnTheirPlace()
	{
		List<Subtask> run = steps("Falador: Herbs", "My secret patch");
		Map<String, List<Integer>> learned = new HashMap<>();
		WorldPoint secret = new WorldPoint(2000, 2000, 0);
		assertEquals("My secret patch", TaskStore.pickRunStep(run, learned, secret).getTitle());
		assertEquals(List.of(secret.getRegionID()), learned.get("my secret patch"));
		// XP near a known patch whose step is done doesn't tick the custom step
		run.get(0).setDone(true);
		learned.clear();
		assertNull(TaskStore.pickRunStep(run, learned, new WorldPoint(3055, 3308, 0)));
	}
}
