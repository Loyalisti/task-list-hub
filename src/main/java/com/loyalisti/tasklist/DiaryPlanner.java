package com.loyalisti.tasklist;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.loyalisti.tasklist.data.GoalSource;
import com.loyalisti.tasklist.data.VarCheck;
import com.loyalisti.tasklist.model.Subtask;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.SwingUtilities;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.client.callback.ClientThread;

/**
 * Adds an achievement diary tier as a checklist of the tasks still missing on this account. Each
 * step ticks itself when the game marks the task done ({@link VarCheck}); kill tasks also get a
 * monster kill counter. Tasks come from {@code diary-tasks.json}, built during development from the
 * OSRS Wiki diary pages (task texts, requirements) and Quest Helper's diary helpers (BSD-2, the
 * varps/varbits of each task); nothing is fetched at runtime.
 */
@Slf4j
@Singleton
public class DiaryPlanner
{
	@Data
	static class DiaryTask
	{
		private String task;
		/** {@link VarCheck} that is true once the task is done. */
		private String check;
		/** Monster to kill, for a kill counter on the step. */
		private String kill;
		private int kills;
		private List<QuestPlanner.SkillReq> skills;
		/** Quest names as in the game. */
		private List<String> quests;
	}

	private final Client client;
	private final ClientThread clientThread;
	private final TaskStore store;
	private final Gson gson;
	private Map<String, List<DiaryTask>> tasks;

	@Inject
	DiaryPlanner(Client client, ClientThread clientThread, TaskStore store, Gson gson)
	{
		this.client = client;
		this.clientThread = clientThread;
		this.store = store;
		this.gson = gson;
	}

	private Map<String, List<DiaryTask>> tasks()
	{
		if (tasks == null)
		{
			try (InputStream in = DiaryPlanner.class.getResourceAsStream("diary-tasks.json");
				Reader r = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				tasks = gson.fromJson(r, new TypeToken<Map<String, List<DiaryTask>>>()
				{
				}.getType());
			}
			catch (Exception e)
			{
				log.warn("Can't read diary tasks", e);
				tasks = Map.of();
			}
		}
		return tasks;
	}

	/**
	 * Adds the diary tier (a {@link GoalSource.Category#DIARY} source) with its remaining tasks. Reads
	 * the account on the client thread; {@code onDone} gets a summary on the Swing thread.
	 */
	public void addDiary(GoalSource tier, Consumer<String> onDone)
	{
		clientThread.invokeLater(() ->
		{
			if (client.getGameState() != GameState.LOGGED_IN)
			{
				SwingUtilities.invokeLater(() -> onDone.accept("Log in first: the plugin checks which diary tasks you have already done."));
				return;
			}
			if (tier.read(client) >= 1)
			{
				SwingUtilities.invokeLater(() -> onDone.accept("You have already completed the " + tier.getName() + "."));
				return;
			}
			Task t = plan(tier);
			store.addTask(t);
			int left = t.getSubtasks().size() - 1;
			SwingUtilities.invokeLater(() -> onDone.accept(left == 0
				? "Every " + tier.getName() + " task is done: claim the reward."
				: "Added " + tier.getName() + " with " + left + " task(s) left."));
		});
	}

	/** Client thread. The remaining tasks in the diary's order, then the reward. */
	private Task plan(GoalSource tier)
	{
		Map<String, Quest> questsByName = new HashMap<>();
		for (Quest q : Quest.values())
		{
			questsByName.put(q.getName(), q);
		}
		Task t = new Task();
		t.setKind(TaskKind.CHECKLIST);
		t.setTitle(tier.getName());
		t.setNotes("Steps tick themselves when the game marks the diary task done.");
		for (DiaryTask d : tasks().getOrDefault(tier.getId(), List.of()))
		{
			if (VarCheck.isDone(client, d.getCheck()))
			{
				continue;
			}
			Subtask s = new Subtask(d.getTask(), false, missing(d, questsByName), killTask(d));
			s.setCheck(d.getCheck());
			t.getSubtasks().add(s);
		}
		Task reward = new Task();
		reward.setKind(TaskKind.ACCOUNT);
		reward.setTarget(tier.getId());
		reward.setGoal(1);
		reward.setTitle(tier.getName());
		t.getSubtasks().add(new Subtask("Claim the reward", false, null, reward));
		return t;
	}

	private static Task killTask(DiaryTask d)
	{
		if (d.getKill() == null)
		{
			return null;
		}
		Task k = new Task();
		k.setKind(TaskKind.NPC_KILLS);
		k.setTarget(d.getKill());
		k.setGoal(Math.max(1, d.getKills()));
		k.setTitle(TaskText.defaultTitle(k));
		return k;
	}

	/** Requirements the account doesn't meet yet, e.g. "Needs 72 Slayer (boostable), Heroes' Quest". */
	private String missing(DiaryTask d, Map<String, Quest> questsByName)
	{
		List<String> out = new ArrayList<>();
		for (QuestPlanner.SkillReq req : orEmpty(d.getSkills()))
		{
			Skill skill = SkillTracker.skillOf(req.getSkill());
			if (skill != null && client.getRealSkillLevel(skill) < req.getLevel())
			{
				out.add(req.getLevel() + " " + skill.getName() + (req.isBoostable() ? " (boostable)" : ""));
			}
		}
		for (String name : orEmpty(d.getQuests()))
		{
			Quest q = questsByName.get(name);
			if (q != null && q.getState(client) != QuestState.FINISHED)
			{
				out.add(q.getName());
			}
		}
		return out.isEmpty() ? null : "Needs " + String.join(", ", out);
	}

	private static <T> List<T> orEmpty(List<T> list)
	{
		return list == null ? List.of() : list;
	}
}
