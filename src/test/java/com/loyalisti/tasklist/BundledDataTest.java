package com.loyalisti.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.loyalisti.tasklist.data.FarmingData;
import com.loyalisti.tasklist.data.GoalSource;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import net.runelite.api.Quest;
import net.runelite.api.Skill;
import org.junit.Test;

public class BundledDataTest
{
	@Test
	public void questRequirementsReferToKnownThings() throws Exception
	{
		Map<String, QuestPlanner.Requirements> reqs;
		try (InputStreamReader r = new InputStreamReader(
			QuestPlanner.class.getResourceAsStream("quest-requirements.json"), StandardCharsets.UTF_8))
		{
			reqs = new Gson().fromJson(r, new TypeToken<Map<String, QuestPlanner.Requirements>>()
			{
			}.getType());
		}
		for (Quest q : Quest.values())
		{
			if (q != Quest.RECIPE_FOR_DISASTER)
			{
				assertTrue("no requirements for " + q, reqs.containsKey(q.name()));
			}
		}
		reqs.forEach((quest, r) ->
		{
			assertNotNull("unknown quest " + quest, QuestTracker.questOf(quest));
			list(r.getQuests()).forEach(p -> assertNotNull(quest + " -> " + p, QuestTracker.questOf(p)));
			list(r.getStarted()).forEach(p -> assertNotNull(quest + " -> " + p, QuestTracker.questOf(p)));
			list(r.getSkills()).forEach(s -> assertNotNull(quest + " -> " + s.getSkill(), Skill.valueOf(s.getSkill())));
			list(r.getGoals()).forEach(g -> assertNotNull(quest + " -> " + g, GoalSource.get(g.split("=")[0])));
		});
	}

	@Test
	public void diaryTasksCoverEveryTier() throws Exception
	{
		Map<String, List<DiaryPlanner.DiaryTask>> diaries;
		try (InputStreamReader r = new InputStreamReader(
			DiaryPlanner.class.getResourceAsStream("diary-tasks.json"), StandardCharsets.UTF_8))
		{
			diaries = new Gson().fromJson(r, new TypeToken<Map<String, List<DiaryPlanner.DiaryTask>>>()
			{
			}.getType());
		}
		for (GoalSource g : GoalSource.all(GoalSource.Category.DIARY))
		{
			List<DiaryPlanner.DiaryTask> tasks = diaries.get(g.getId());
			assertNotNull("no tasks for " + g.getId(), tasks);
			assertTrue(g.getId() + " has " + tasks.size() + " tasks", tasks.size() >= 4 && tasks.size() <= 20);
			java.util.Set<String> checks = new java.util.HashSet<>();
			for (DiaryPlanner.DiaryTask t : tasks)
			{
				assertTrue(g.getId() + ": " + t.getCheck(), com.loyalisti.tasklist.data.VarCheck.isValid(t.getCheck()));
				assertTrue(g.getId() + ": same check twice " + t.getCheck(), checks.add(t.getCheck()));
				list(t.getSkills()).forEach(s -> assertNotNull(t.getTask() + " -> " + s.getSkill(), SkillTracker.skillOf(s.getSkill())));
			}
		}
		assertEquals(GoalSource.all(GoalSource.Category.DIARY).size(), diaries.size());
	}

	@Test
	public void farmingLocationsHaveCoordinates()
	{
		FarmingData.LOCATIONS.forEach(l -> assertNotNull(l.getName(), l.getPoint()));
		assertEquals(FarmingData.BIRDHOUSES.size(), FarmingData.BIRDHOUSE_POINTS.size());
		FarmingData.notedLocations().forEach(n -> assertNotNull("note for unknown location " + n, FarmingData.location(n)));
	}

	private static <T> List<T> list(List<T> l)
	{
		return l == null ? List.of() : l;
	}
}
