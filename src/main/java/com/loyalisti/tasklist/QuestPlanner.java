package com.loyalisti.tasklist;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.loyalisti.tasklist.data.GoalSource;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.SwingUtilities;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Experience;
import net.runelite.api.GameState;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;

/**
 * Adds a quest together with everything still missing for it: unfinished prerequisite quests (in
 * the order they can be done), skill levels, diaries, combat level / quest points and other notes.
 * Requirements come from {@code quest-requirements.json}, built during development from the OSRS
 * Wiki (Module:Questreq/data and the quest pages); nothing is fetched at runtime.
 */
@Slf4j
@Singleton
public class QuestPlanner
{
	@Data
	static class SkillReq
	{
		private String skill;
		private int level;
		private boolean boostable;
		private boolean ironman;
	}

	@Data
	static class Requirements
	{
		private List<String> quests;
		/** Quests that only need to be started. */
		private List<String> started;
		/** {@link GoalSource} ids, "ID=value" for numeric ones (combat level, quest points). */
		private List<String> goals;
		private List<String> other;
		private List<SkillReq> skills;
	}

	private final Client client;
	private final ClientThread clientThread;
	private final TaskStore store;
	private final Gson gson;
	private Map<String, Requirements> requirements;
	/** Quests finished on this account, as last read; used to hide them in pickers. */
	private volatile Set<Quest> finished = Set.of();

	@Inject
	QuestPlanner(Client client, ClientThread clientThread, TaskStore store, Gson gson)
	{
		this.client = client;
		this.clientThread = clientThread;
		this.store = store;
		this.gson = gson;
	}

	private Map<String, Requirements> requirements()
	{
		if (requirements == null)
		{
			try (InputStream in = QuestPlanner.class.getResourceAsStream("quest-requirements.json");
				Reader r = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				requirements = gson.fromJson(r, new TypeToken<Map<String, Requirements>>()
				{
				}.getType());
			}
			catch (Exception e)
			{
				log.warn("Can't read quest requirements", e);
				requirements = Map.of();
			}
		}
		return requirements;
	}

	/**
	 * Adds the quest and its missing requirements into a new list named after the quest. Reads the
	 * account's progress on the client thread; {@code onDone} gets a summary on the Swing thread.
	 */
	public void addWithRequirements(Quest quest, Consumer<String> onDone)
	{
		clientThread.invokeLater(() ->
		{
			if (client.getGameState() != GameState.LOGGED_IN)
			{
				SwingUtilities.invokeLater(() -> onDone.accept("Log in first: the plugin checks what you have already done."));
				return;
			}
			List<Task> tasks = plan(quest);
			String group = quest.getName();
			store.addGroup(group);
			for (Task t : tasks)
			{
				t.setGroup(group);
				store.addTask(t);
			}
			int missing = tasks.size() - 1;
			SwingUtilities.invokeLater(() -> onDone.accept(missing == 0
				? "Nothing else is missing for " + quest.getName() + "."
				: "Added " + quest.getName() + " and " + missing + " missing requirement(s) to the list \"" + group + "\"."));
		});
	}

	/**
	 * Re-reads which quests are finished (client thread) and hands the set to {@code then} on the
	 * Swing thread. Logged out, the last known set is used.
	 */
	public void refreshFinished(Consumer<Set<Quest>> then)
	{
		clientThread.invokeLater(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				Set<Quest> done = java.util.EnumSet.noneOf(Quest.class);
				for (Quest q : Quest.values())
				{
					if (q.getState(client) == QuestState.FINISHED)
					{
						done.add(q);
					}
				}
				finished = done;
			}
			Set<Quest> result = finished;
			SwingUtilities.invokeLater(() -> then.accept(result));
		});
	}

	/** Unfinished quests that need Sailing (the skill, or Pandemonium where it starts), sorted by name. */
	public List<Quest> sailingQuests()
	{
		List<Quest> out = new ArrayList<>();
		for (Map.Entry<String, Requirements> e : requirements().entrySet())
		{
			Requirements r = e.getValue();
			boolean sailing = e.getKey().equals("PANDEMONIUM")
				|| orEmpty(r.getSkills()).stream().anyMatch(s -> "SAILING".equals(s.getSkill()));
			Quest q = QuestTracker.questOf(e.getKey());
			if (sailing && q != null && !finished.contains(q))
			{
				out.add(q);
			}
		}
		out.sort(java.util.Comparator.comparing(Quest::getName));
		return out;
	}

	/** Client thread. The quest's task last, after its requirements. */
	private List<Task> plan(Quest root)
	{
		boolean ironman = client.getVarbitValue(VarbitID.IRONMAN) != 0;
		List<Quest> quests = new ArrayList<>();
		Set<Quest> visited = new HashSet<>();
		Set<Quest> toStart = new LinkedHashSet<>();
		Map<Skill, SkillReq> skills = new EnumMap<>(Skill.class);
		Map<String, Integer> numericGoals = new java.util.LinkedHashMap<>();
		Set<String> diaries = new LinkedHashSet<>();
		Set<String> other = new LinkedHashSet<>();

		visit(root, visited, quests, toStart, skills, numericGoals, diaries, other, ironman);

		List<Task> out = new ArrayList<>();
		for (SkillReq req : skills.values())
		{
			Skill skill = SkillTracker.skillOf(req.getSkill());
			if (skill == null || client.getRealSkillLevel(skill) >= req.getLevel())
			{
				continue;
			}
			Task t = new Task();
			t.setKind(TaskKind.SKILL);
			t.setTarget(skill.name());
			t.setGoal(Experience.getXpForLevel(req.getLevel()));
			t.setTitle(req.getLevel() + " " + skill.getName() + (req.isBoostable() ? " (boostable)" : ""));
			out.add(t);
		}
		numericGoals.forEach((id, value) ->
		{
			GoalSource g = GoalSource.get(id);
			if (g != null && g.read(client) < value)
			{
				Task t = new Task();
				t.setKind(TaskKind.ACCOUNT);
				t.setTarget(id);
				t.setGoal(value);
				t.setTitle(value + " " + g.getName());
				out.add(t);
			}
		});
		for (String id : diaries)
		{
			GoalSource g = GoalSource.get(id);
			if (g != null && g.read(client) < 1)
			{
				Task t = new Task();
				t.setKind(TaskKind.ACCOUNT);
				t.setTarget(id);
				t.setGoal(1);
				t.setTitle(g.getName());
				out.add(t);
			}
		}
		for (String o : other)
		{
			Task t = new Task();
			t.setTitle(o);
			t.setNotes("Requirement from the OSRS Wiki; tick it yourself.");
			out.add(t);
		}
		for (Quest q : toStart)
		{
			if (q.getState(client) == QuestState.NOT_STARTED && !quests.contains(q))
			{
				Task t = new Task();
				t.setTitle("Start " + q.getName());
				out.add(t);
			}
		}
		// prerequisites in a doable order (visit adds a quest after its own prerequisites)
		for (Quest q : quests)
		{
			Task t = new Task();
			t.setKind(TaskKind.QUEST);
			t.setTarget(q.name());
			t.setGoal(2);
			t.setTitle(q.getName());
			out.add(t);
		}
		return out;
	}

	private void visit(Quest q, Set<Quest> visited, List<Quest> order, Set<Quest> toStart, Map<Skill, SkillReq> skills,
		Map<String, Integer> numericGoals, Set<String> diaries, Set<String> other, boolean ironman)
	{
		if (!visited.add(q) || q.getState(client) == QuestState.FINISHED)
		{
			return;
		}
		Requirements r = requirements().get(q.name());
		if (r != null)
		{
			for (String name : orEmpty(r.getQuests()))
			{
				Quest p = QuestTracker.questOf(name);
				if (p != null)
				{
					visit(p, visited, order, toStart, skills, numericGoals, diaries, other, ironman);
				}
			}
			for (String name : orEmpty(r.getStarted()))
			{
				Quest p = QuestTracker.questOf(name);
				if (p != null)
				{
					toStart.add(p);
				}
			}
			for (SkillReq s : orEmpty(r.getSkills()))
			{
				if (s.isIronman() && !ironman)
				{
					continue;
				}
				Skill skill = SkillTracker.skillOf(s.getSkill());
				SkillReq have = skill == null ? null : skills.get(skill);
				if (skill != null && (have == null || have.getLevel() < s.getLevel()))
				{
					skills.put(skill, s);
				}
			}
			for (String g : orEmpty(r.getGoals()))
			{
				int eq = g.indexOf('=');
				if (eq > 0)
				{
					numericGoals.merge(g.substring(0, eq), Integer.parseInt(g.substring(eq + 1)), Math::max);
				}
				else
				{
					diaries.add(g);
				}
			}
			other.addAll(orEmpty(r.getOther()));
		}
		order.add(q);
	}

	private static <T> List<T> orEmpty(List<T> list)
	{
		return list == null ? List.of() : list;
	}
}
