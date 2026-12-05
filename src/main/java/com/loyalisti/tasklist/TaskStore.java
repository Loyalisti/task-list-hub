package com.loyalisti.tasklist;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.loyalisti.tasklist.data.FarmingData;
import com.loyalisti.tasklist.model.AutoTick;
import com.loyalisti.tasklist.model.ItemGoal;
import com.loyalisti.tasklist.model.Repeat;
import com.loyalisti.tasklist.model.Resets;
import com.loyalisti.tasklist.model.Subtask;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskData;
import com.loyalisti.tasklist.model.TaskKind;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.ConfigManager;

/**
 * The task lists of the logged-in account, stored as JSON in the RuneScape-profile config
 * (so every account has its own lists). All methods are synchronized: the panel calls them on the
 * Swing thread, trackers on the client thread. Getters return copies.
 */
@Slf4j
@Singleton
public class TaskStore
{
	static final String KEY_DATA = "data";
	static final List<String> DEFAULT_GROUPS = List.of("Today", "Long-term");

	public interface Listener
	{
		void changed();

		default void completed(Task task)
		{
		}

		/** A timer ran out: an open task became ready, or a finished repeating task came back. */
		default void ready(Task task, boolean returned)
		{
		}
	}

	private final ConfigManager configManager;
	private final Gson gson;
	private final List<Listener> listeners = new CopyOnWriteArrayList<>();

	private TaskData data;
	/** RS profile the data belongs to; saving goes there even after the client switched profiles. */
	private String profileKey;
	/** Changes not written to the config yet; written at most every {@link #FLUSH_INTERVAL_MS}. */
	private boolean dirty;
	private long lastFlush;
	private static final long FLUSH_INTERVAL_MS = 5_000;
	/** Time Tracking's measured farming tick offset (RS-profile config, minutes). */
	private static final String TIME_TRACKING_GROUP = "timetracking";
	private static final String FARM_TICK_OFFSET = "farmTickOffset";
	private static final String FARM_TICK_OFFSET_PRECISION = "farmTickOffsetPrecision";
	/** Time from a farming step's tick (first XP there) to the patches being planted. */
	private static final long PLANT_DELAY_MS = 60_000;

	@Inject
	TaskStore(ConfigManager configManager, Gson gson)
	{
		this.configManager = configManager;
		this.gson = gson;
	}

	public void addListener(Listener l)
	{
		listeners.add(l);
	}

	public void removeListener(Listener l)
	{
		listeners.remove(l);
	}

	/** (Re)loads the current profile's data; without a profile (not logged in yet) nothing is loaded. */
	public void load()
	{
		synchronized (this)
		{
			flush();
			data = null;
			profileKey = configManager.getRSProfileKey();
			if (profileKey != null)
			{
				String json = configManager.getConfiguration(TaskListConfig.GROUP, profileKey, KEY_DATA);
				TaskData loaded = null;
				if (json != null)
				{
					try
					{
						loaded = gson.fromJson(json, TaskData.class);
					}
					catch (JsonParseException e)
					{
						log.warn("Task list data is unreadable, starting empty", e);
					}
				}
				data = normalize(loaded);
			}
		}
		fireChanged();
	}

	private static TaskData normalize(TaskData d)
	{
		if (d == null)
		{
			d = new TaskData();
		}
		if (d.getGroups() == null || d.getGroups().isEmpty())
		{
			d.setGroups(new ArrayList<>(DEFAULT_GROUPS));
		}
		if (d.getTasks() == null)
		{
			d.setTasks(new ArrayList<>());
		}
		if (d.getLearnedRegions() == null)
		{
			d.setLearnedRegions(new java.util.HashMap<>());
		}
		if (d.getFarmingRoute() == null)
		{
			d.setFarmingRoute(new ArrayList<>());
		}
		if (d.getFarmingNotes() == null)
		{
			d.setFarmingNotes(new java.util.HashMap<>());
		}
		if (d.getFarmingPresets() == null)
		{
			d.setFarmingPresets(new java.util.LinkedHashMap<>());
		}
		for (Task t : d.getTasks())
		{
			if (t.getSubtasks() == null)
			{
				t.setSubtasks(new ArrayList<>());
			}
			if (t.getItems() == null)
			{
				t.setItems(new ArrayList<>());
			}
			for (Subtask st : t.getSubtasks())
			{
				Task c = st.getTask();
				if (c != null)
				{
					if (c.getSubtasks() == null)
					{
						c.setSubtasks(new ArrayList<>());
					}
					if (c.getItems() == null)
					{
						c.setItems(new ArrayList<>());
					}
					if (c.getKind() == null)
					{
						st.setTask(null);
					}
				}
			}
			if (t.getAutoTick() == null)
			{
				t.setAutoTick(com.loyalisti.tasklist.model.AutoTick.NONE);
			}
			if (t.getCountMode() == null)
			{
				t.setCountMode(com.loyalisti.tasklist.model.ItemMode.HAVE);
			}
			if (t.getItemMode() == null)
			{
				t.setItemMode(com.loyalisti.tasklist.model.ItemMode.HAVE);
			}
			if (t.getKind() == TaskKind.FARMING_CONTRACT && t.getGoal() != 0)
			{
				// contract tasks used to have a target amount ("10 farming contracts"); they're ongoing now
				if (t.getTitle() == null || t.getTitle().matches("(?i)\\d* *farming contracts?"))
				{
					t.setTitle("Farming contracts");
				}
				t.setGoal(0);
				t.setDone(false);
				t.setDoneAt(0);
			}
			if (t.getKind() == null)
			{
				t.setKind(TaskKind.CHECK);
			}
			if (t.getRepeat() == null)
			{
				t.setRepeat(com.loyalisti.tasklist.model.Repeat.NONE);
			}
			if (t.getGroup() == null || !d.getGroups().contains(t.getGroup()))
			{
				t.setGroup(d.getGroups().get(0));
			}
			if (t.getRepeat() != com.loyalisti.tasklist.model.Repeat.NONE && !TaskRules.canRepeat(t))
			{
				// saved before repeating was blocked for goals that stay reached
				t.setRepeat(com.loyalisti.tasklist.model.Repeat.NONE);
				if (t.isDone())
				{
					t.setReadyAt(0);
				}
			}
		}
		return d;
	}

	public synchronized boolean isLoaded()
	{
		return data != null;
	}

	public synchronized List<String> getGroups()
	{
		return data == null ? List.of() : new ArrayList<>(data.getGroups());
	}

	public synchronized List<Task> getTasks()
	{
		return data == null ? List.of() : data.getTasks().stream().map(Task::copy).collect(Collectors.toList());
	}

	public synchronized Task getTask(String id)
	{
		Task t = find(id);
		return t == null ? null : t.copy();
	}

	public synchronized Task getCurrentTask()
	{
		Task t = data == null ? null : find(data.getCurrentTaskId());
		return t == null || t.isDone() ? null : t.copy();
	}

	/** Open tasks in display order (groups in order, tasks in list order). */
	public synchronized List<Task> getOpenTasks()
	{
		List<Task> out = new ArrayList<>();
		if (data == null)
		{
			return out;
		}
		for (String g : data.getGroups())
		{
			for (Task t : data.getTasks())
			{
				if (!t.isDone() && g.equals(t.getGroup()))
				{
					out.add(t.copy());
				}
			}
		}
		return out;
	}

	// ---- task changes ----

	public void addTask(Task task)
	{
		mutate(now ->
		{
			Task t = task.copy();
			t.setId(UUID.randomUUID().toString());
			if (t.getGroup() == null || !data.getGroups().contains(t.getGroup()))
			{
				t.setGroup(data.getGroups().get(0));
			}
			data.getTasks().add(t);
			if (data.getCurrentTaskId() == null)
			{
				data.setCurrentTaskId(t.getId());
			}
			return checkCompletion(t, now);
		});
	}

	/** Replaces the editable fields of the task with the same id. */
	public void updateTask(Task edited)
	{
		mutate(now ->
		{
			Task t = find(edited.getId());
			if (t == null)
			{
				return null;
			}
			boolean timerChanged = edited.getReadyAt() != t.getReadyAt();
			t.setTitle(edited.getTitle());
			t.setNotes(edited.getNotes());
			t.setGroup(data.getGroups().contains(edited.getGroup()) ? edited.getGroup() : t.getGroup());
			boolean recount = edited.getKind() != t.getKind()
				|| !java.util.Objects.equals(edited.getTarget(), t.getTarget())
				|| edited.getCountMode() != t.getCountMode();
			t.setKind(edited.getKind());
			t.setGoal(edited.getGoal());
			if (!t.getKind().isTracked())
			{
				// tracked progress comes from the game; the form's copy may be stale
				t.setProgress(edited.getProgress());
			}
			t.setTarget(edited.getTarget());
			t.setTargetIsXp(edited.isTargetIsXp());
			t.setCountMode(edited.getCountMode());
			t.setAutoTick(edited.getAutoTick());
			t.setInOrder(edited.isInOrder());
			if (recount)
			{
				t.setCounted(false);
				t.setProgress(0);
				t.setBaseline(0);
				t.setDetail(null);
			}
			// a step's tracked task keeps its live counts (the form's copy may be older)
			// (steps with the same name are matched in order)
			java.util.Map<String, java.util.Deque<Task>> live = new java.util.HashMap<>();
			t.getSubtasks().stream().filter(s -> s.getTask() != null)
				.forEach(s -> live.computeIfAbsent(s.getTitle(), k -> new java.util.ArrayDeque<>()).add(s.getTask()));
			t.setSubtasks(new ArrayList<>());
			for (Subtask s : edited.getSubtasks())
			{
				Subtask c = s.copy();
				java.util.Deque<Task> same = live.get(c.getTitle());
				if (c.getTask() != null && same != null && !same.isEmpty())
				{
					c.setTask(same.poll());
				}
				t.getSubtasks().add(c);
			}
			boolean recountItems = edited.getItemMode() != t.getItemMode() || edited.isCountVariants() != t.isCountVariants();
			t.setItems(new ArrayList<>());
			for (ItemGoal g : edited.getItems())
			{
				ItemGoal c = g.copy();
				if (recountItems)
				{
					c.setCounted(false);
				}
				t.getItems().add(c);
			}
			t.setItemMode(edited.getItemMode());
			t.setCountVariants(edited.isCountVariants());
			t.setRepeat(edited.getRepeat());
			t.setRepeatMinutes(edited.getRepeatMinutes());
			if (timerChanged)
			{
				t.setReadyAt(edited.getReadyAt());
				t.setReadyNotified(false);
			}
			// tracked tasks may have been ticked off by hand; editing them doesn't undo that
			if (t.isDone() && !t.isComplete() && !t.getKind().isTracked())
			{
				reopen(t);
			}
			return checkCompletion(t, now);
		});
	}

	public void deleteTask(String id)
	{
		mutate(now ->
		{
			data.getTasks().removeIf(t -> t.getId().equals(id));
			if (id.equals(data.getCurrentTaskId()))
			{
				data.setCurrentTaskId(null);
			}
			return null;
		});
	}

	public void setCurrent(String id)
	{
		mutate(now ->
		{
			data.setCurrentTaskId(id);
			return null;
		});
	}

	/** Checkbox click: ticks a checkbox task, or puts a finished task back into its list. */
	public void toggle(String id)
	{
		mutate(now ->
		{
			Task t = find(id);
			if (t == null)
			{
				return null;
			}
			if (t.isDone())
			{
				reopen(t);
				t.resetProgress();
				return null;
			}
			if (t.getKind().isTracked())
			{
				// progress comes from the game; ticking just files it as done
				return complete(t, now);
			}
			switch (t.getKind())
			{
				case COUNTER:
					t.setProgress(t.effectiveGoal());
					break;
				case CHECKLIST:
					t.getSubtasks().stream().filter(s -> !s.isDone()).forEach(s ->
					{
						s.setDone(true);
						s.setDoneAt(now);
					});
					break;
				default:
					t.setProgress(1);
			}
			return checkCompletion(t, now);
		});
	}

	public void addProgress(String id, int delta)
	{
		mutate(now ->
		{
			Task t = find(id);
			if (t == null || t.isDone())
			{
				return null;
			}
			t.setProgress(Math.max(0, t.getProgress() + delta));
			return checkCompletion(t, now);
		});
	}

	public void toggleSubtask(String id, int index)
	{
		mutate(now ->
		{
			Task t = find(id);
			if (t == null || index < 0 || index >= t.getSubtasks().size())
			{
				return null;
			}
			Subtask s = t.getSubtasks().get(index);
			s.setDone(!s.isDone());
			s.setDoneAt(s.isDone() ? now : 0);
			if (s.getTask() != null)
			{
				// ticking by hand files the sub-step as done; unticking makes it track again
				s.getTask().setDone(s.isDone());
				s.getTask().setDoneAt(s.isDone() ? now : 0);
			}
			if (s.isDone())
			{
				startNextStep(t);
			}
			if (t.isDone() && !t.isComplete())
			{
				reopen(t);
			}
			return checkCompletion(t, now);
		});
	}

	public void startTimer(String id, long millis)
	{
		mutate(now ->
		{
			Task t = find(id);
			if (t != null)
			{
				t.setReadyAt(now + millis);
				t.setReadyNotified(false);
			}
			return null;
		});
	}

	public void clearTimer(String id)
	{
		mutate(now ->
		{
			Task t = find(id);
			if (t != null && !t.isDone())
			{
				t.setReadyAt(0);
				t.setReadyNotified(false);
			}
			return null;
		});
	}

	/** Moves a task up (-1) or down (+1) among the tasks of its group. */
	public void moveTask(String id, int direction)
	{
		mutate(now ->
		{
			Task t = find(id);
			if (t == null)
			{
				return null;
			}
			List<Task> all = data.getTasks();
			int i = all.indexOf(t);
			for (int j = i + direction; j >= 0 && j < all.size(); j += direction)
			{
				Task other = all.get(j);
				if (other.getGroup().equals(t.getGroup()) && other.isDone() == t.isDone())
				{
					all.set(i, other);
					all.set(j, t);
					break;
				}
			}
			return null;
		});
	}

	public void moveToGroup(String id, String group)
	{
		mutate(now ->
		{
			Task t = find(id);
			if (t != null && data.getGroups().contains(group))
			{
				// to the end of the new group
				data.getTasks().remove(t);
				t.setGroup(group);
				data.getTasks().add(t);
			}
			return null;
		});
	}

	/** Deletes finished tasks that don't repeat. */
	public void clearFinished()
	{
		mutate(now ->
		{
			data.getTasks().removeIf(t -> t.isDone() && t.getReadyAt() == 0);
			return null;
		});
	}

	// ---- groups ----

	public boolean addGroup(String name)
	{
		String n = name == null ? "" : name.trim();
		synchronized (this)
		{
			if (data == null || n.isEmpty() || data.getGroups().contains(n))
			{
				return false;
			}
		}
		mutate(now ->
		{
			data.getGroups().add(n);
			return null;
		});
		return true;
	}

	public boolean renameGroup(String from, String to)
	{
		String n = to == null ? "" : to.trim();
		synchronized (this)
		{
			if (data == null || n.isEmpty() || data.getGroups().contains(n) || !data.getGroups().contains(from))
			{
				return false;
			}
		}
		mutate(now ->
		{
			data.getGroups().set(data.getGroups().indexOf(from), n);
			data.getTasks().stream().filter(t -> from.equals(t.getGroup())).forEach(t -> t.setGroup(n));
			return null;
		});
		return true;
	}

	/** Removes a group; its tasks move to the first remaining group. The last group can't be removed. */
	public void deleteGroup(String name)
	{
		mutate(now ->
		{
			if (data.getGroups().size() <= 1 || !data.getGroups().remove(name))
			{
				return null;
			}
			String target = data.getGroups().get(0);
			data.getTasks().stream().filter(t -> name.equals(t.getGroup())).forEach(t -> t.setGroup(target));
			return null;
		});
	}

	public void moveGroup(String name, int direction)
	{
		mutate(now ->
		{
			List<String> g = data.getGroups();
			int i = g.indexOf(name);
			int j = i + direction;
			if (i >= 0 && j >= 0 && j < g.size())
			{
				g.set(i, g.get(j));
				g.set(j, name);
			}
			return null;
		});
	}

	// ---- tasks and sub-steps ----

	/** A task to track: a list task, or the task behind a checklist step of one. */
	private static final class Node
	{
		final Task task;
		final Task parent;
		final Subtask step;

		Node(Task task, Task parent, Subtask step)
		{
			this.task = task;
			this.parent = parent;
			this.step = step;
		}

		boolean open()
		{
			return !task.isDone() && (parent == null || (!parent.isDone() && !parent.isWaiting(step)));
		}
	}

	private List<Node> nodes()
	{
		List<Node> out = new ArrayList<>();
		for (Task t : data.getTasks())
		{
			out.add(new Node(t, null, null));
			for (Subtask s : t.getSubtasks())
			{
				if (s.getTask() != null)
				{
					out.add(new Node(s.getTask(), t, s));
				}
			}
		}
		return out;
	}

	/** In an in-order checklist, the first open step's task starts counting from now. */
	private static void startNextStep(Task parent)
	{
		if (!parent.isInOrder())
		{
			return;
		}
		Subtask next = parent.nextSubtask();
		if (next != null && next.getTask() != null && !next.getTask().isDone())
		{
			next.getTask().startCounting();
		}
	}

	/** Finishes a complete task; for a sub-step that ticks the step and maybe completes the checklist. */
	private Task finish(Node n, long now)
	{
		if (n.parent == null)
		{
			return checkCompletion(n.task, now);
		}
		if (n.task.isDone() || !n.task.isComplete())
		{
			return null;
		}
		n.task.setDone(true);
		n.task.setDoneAt(now);
		n.step.setDone(true);
		startNextStep(n.parent);
		return checkCompletion(n.parent, now);
	}

	/**
	 * Attaches a task to a checklist step (null removes it; index = step count appends a new step).
	 * The step is renamed to the task's title.
	 */
	public void setStepTask(String parentId, int index, Task stepTask)
	{
		mutate(now ->
		{
			Task t = find(parentId);
			if (t == null || index < 0 || index > t.getSubtasks().size())
			{
				return null;
			}
			if (index == t.getSubtasks().size())
			{
				if (stepTask == null)
				{
					return null;
				}
				t.getSubtasks().add(new Subtask("", false));
			}
			Subtask s = t.getSubtasks().get(index);
			if (stepTask == null)
			{
				s.setTask(null);
				return null;
			}
			Task c = blank(stepTask);
			c.setId(UUID.randomUUID().toString());
			Task old = s.getTask();
			if (old != null && old.getKind() == c.getKind() && java.util.Objects.equals(old.getTarget(), c.getTarget())
				&& old.getCountMode() == c.getCountMode())
			{
				// editing the same goal (e.g. a new amount) keeps what was counted so far
				c.setProgress(old.getProgress());
				c.setBaseline(old.getBaseline());
				c.setCounted(old.isCounted());
				c.setDetail(old.getDetail());
				for (ItemGoal g : c.getItems())
				{
					old.getItems().stream().filter(o -> o.getItemId() == g.getItemId()).findFirst().ifPresent(o ->
					{
						g.setHave(o.getHave());
						g.setBaseline(o.getBaseline());
						g.setCounted(o.isCounted());
					});
				}
			}
			c.setRepeat(com.loyalisti.tasklist.model.Repeat.NONE);
			c.setSubtasks(new ArrayList<>());
			s.setTask(c);
			s.setTitle(TaskText.title(c));
			s.setDone(false);
			if (t.isDone() && !t.isComplete())
			{
				reopen(t);
			}
			return null;
		});
	}

	// ---- item counts ----

	/** True while an open item task has items that were never counted (just added). */
	public synchronized boolean hasUncountedItems()
	{
		return data != null && nodes().stream()
			.anyMatch(n -> n.open() && n.task.getItems().stream().anyMatch(i -> !i.isCounted()));
	}

	/**
	 * Applies new item counts to item tasks. Client thread.
	 *
	 * @param bankJustLoaded the bank was seen for the first time: the jump in counts isn't a gain
	 */
	public void updateItemCounts(ItemTracker tracker, boolean bankJustLoaded)
	{
		List<Task> completed = new ArrayList<>();
		synchronized (this)
		{
			if (data == null)
			{
				return;
			}
			long now = System.currentTimeMillis();
			boolean changed = false;
			for (Node n : nodes())
			{
				Task t = n.task;
				if (t.getKind() != TaskKind.ITEMS || (n.parent != null && n.parent.isWaiting(n.step)))
				{
					continue;
				}
				for (ItemGoal g : t.getItems())
				{
					int c = tracker.count(g.getItemId(), t.isCountVariants());
					if (c < 0)
					{
						continue;
					}
					if (!g.isCounted())
					{
						g.setHave(c);
						g.setBaseline(c);
						g.setCounted(true);
						changed = true;
					}
					else if (c != g.getHave())
					{
						if (bankJustLoaded || !n.open())
						{
							// not a gain: newly visible bank items, or changes while the task sits in Done
							g.setBaseline(g.getBaseline() + c - g.getHave());
						}
						g.setHave(c);
						changed = true;
					}
				}
				if (n.open())
				{
					changed |= n.parent != null && n.task.isComplete();
					Task done = finish(n, now);
					if (done != null)
					{
						completed.add(done);
					}
				}
			}
			if (!changed && completed.isEmpty())
			{
				return;
			}
			save();
		}
		completed.forEach(t -> listeners.forEach(l -> l.completed(t)));
		fireChanged();
	}

	// ---- tracked tasks ----

	/** True while an open task of this kind hasn't been read from the game yet. */
	public synchronized boolean hasUncounted(TaskKind kind)
	{
		return data != null && nodes().stream()
			.anyMatch(n -> n.task.getKind() == kind && n.open() && !n.task.isCounted());
	}

	public synchronized boolean hasOpen(TaskKind kind)
	{
		return data != null && nodes().stream().anyMatch(n -> n.task.getKind() == kind && n.open());
	}

	/** A contract task is open, or filed under Done while its crop grows. */
	public synchronized boolean hasContractTask()
	{
		return data != null && nodes().stream().anyMatch(n -> n.task.getKind() == TaskKind.FARMING_CONTRACT
			&& (n.open() || (n.parent == null && n.task.isDone())));
	}

	/**
	 * Updates the (ongoing) farming contract tasks. While the crop grows a top-level one is filed under
	 * Done; the grow timer ({@code readyAt}) brings it back ("Task is back") when it's grown, and it
	 * also comes back as soon as the contract needs the player (diseased, dead, new contract...).
	 *
	 * @param growing true = growing, false = needs the player, null = status unknown (no change)
	 */
	public void updateContracts(TrackedUpdate update, Boolean growing)
	{
		synchronized (this)
		{
			if (data == null)
			{
				return;
			}
			long now = System.currentTimeMillis();
			boolean changed = false;
			for (Node n : nodes())
			{
				Task t = n.task;
				boolean filed = n.parent == null && t.isDone();
				if (t.getKind() != TaskKind.FARMING_CONTRACT || !(n.open() || filed))
				{
					continue;
				}
				changed |= update.apply(t);
				if (n.parent != null || growing == null)
				{
					continue;
				}
				// a grow timer that already ran out stays open (the patch status lags a little)
				if (growing && !t.isDone() && (t.getReadyAt() <= 0 || t.getReadyAt() > now + 60_000))
				{
					t.setDone(true);
					t.setDoneAt(now);
					t.setReadyNotified(false);
					if (t.getId().equals(data.getCurrentTaskId()))
					{
						data.setCurrentTaskId(nextOpenAfter(t));
					}
					changed = true;
				}
				else if (!growing && t.isDone())
				{
					t.setDone(false);
					t.setDoneAt(0);
					changed = true;
				}
			}
			if (!changed)
			{
				return;
			}
			save();
		}
		fireChanged();
	}

	public interface TrackedUpdate
	{
		/** Updates an open task from game state; returns true if something changed. */
		boolean apply(Task task);
	}

	/** Runs {@code update} on every open task of {@code kind}, then finishes completed ones. */
	public void updateTracked(TaskKind kind, TrackedUpdate update)
	{
		List<Task> completed = new ArrayList<>();
		synchronized (this)
		{
			if (data == null)
			{
				return;
			}
			long now = System.currentTimeMillis();
			boolean changed = false;
			for (Node n : nodes())
			{
				if (n.task.getKind() != kind || !n.open())
				{
					continue;
				}
				changed |= update.apply(n.task);
				changed |= n.parent != null && n.task.isComplete();
				Task done = finish(n, now);
				if (done != null)
				{
					completed.add(done);
				}
			}
			if (!changed && completed.isEmpty())
			{
				return;
			}
			save();
		}
		completed.forEach(t -> listeners.forEach(l -> l.completed(t)));
		fireChanged();
	}

	/** An open checklist has a step that ticks from a game check (diary tasks). */
	public synchronized boolean hasOpenChecks()
	{
		return data != null && data.getTasks().stream().anyMatch(t -> !t.isDone()
			&& t.getSubtasks().stream().anyMatch(s -> !s.isDone() && s.getCheck() != null));
	}

	/** Ticks the open checklist steps whose check passes, with their tracked task. */
	public void tickChecks(java.util.function.Predicate<String> passes)
	{
		List<Task> completed = new ArrayList<>();
		synchronized (this)
		{
			if (data == null)
			{
				return;
			}
			long now = System.currentTimeMillis();
			boolean changed = false;
			for (Task t : data.getTasks())
			{
				if (t.isDone())
				{
					continue;
				}
				boolean ticked = false;
				for (Subtask s : t.getSubtasks())
				{
					if (s.isDone() || s.getCheck() == null || !passes.test(s.getCheck()))
					{
						continue;
					}
					s.setDone(true);
					s.setDoneAt(now);
					if (s.getTask() != null && !s.getTask().isDone())
					{
						s.getTask().setDone(true);
						s.getTask().setDoneAt(now);
					}
					ticked = true;
				}
				if (!ticked)
				{
					continue;
				}
				changed = true;
				startNextStep(t);
				Task done = checkCompletion(t, now);
				if (done != null)
				{
					completed.add(done);
				}
			}
			if (!changed)
			{
				return;
			}
			save();
		}
		completed.forEach(t -> listeners.forEach(l -> l.completed(t)));
		fireChanged();
	}

	/**
	 * Adds a slayer task for a new assignment unless one is open or this assignment was already
	 * added once (the player may have deleted it).
	 */
	public void autoAddSlayerTask(String assignment)
	{
		synchronized (this)
		{
			// an open slayer task follows the assignment already; a repeating one in Done comes back for it
			if (data == null || assignment.equals(data.getLastSlayerAssignment())
				|| data.getTasks().stream().anyMatch(t -> t.getKind() == TaskKind.SLAYER
					&& (!t.isDone() || t.getRepeat() != com.loyalisti.tasklist.model.Repeat.NONE)))
			{
				return;
			}
		}
		Task t = new Task();
		t.setKind(TaskKind.SLAYER);
		t.setTitle("Slayer task");
		addTask(t);
		mutate(now ->
		{
			data.setLastSlayerAssignment(assignment);
			return null;
		});
	}

	// ---- runs (auto-ticking checklists) ----

	/**
	 * Ticks a run step for an XP drop at {@code pos}. Any open run counts, not just the current task:
	 * the current one first, then a run already started, then list order; one run per drop.
	 *
	 * @param sameVisit the player is still near the place of the previous tick: learn the region
	 *                  for that step instead of ticking another one
	 */
	public void tickRunStep(com.loyalisti.tasklist.model.AutoTick source, net.runelite.api.coords.WorldPoint pos, boolean sameVisit)
	{
		mutate(now ->
		{
			List<Task> runs = openRuns(source);
			if (source == com.loyalisti.tasklist.model.AutoTick.HUNTER_XP)
			{
				for (Task t : runs)
				{
					// other Hunter XP mustn't tick a run nobody is doing: away from the birdhouses only the current one
					if (t.getId().equals(data.getCurrentTaskId()) || nearBirdhouse(pos))
					{
						Subtask next = t.nextSubtask();
						if (next != null)
						{
							next.setDone(true);
							next.setDoneAt(now);
						}
						return checkCompletion(t, now);
					}
				}
				return null;
			}
			int region = pos.getRegionID();
			java.util.Map<String, List<Integer>> learned = data.getLearnedRegions();
			if (sameVisit)
			{
				// a patch area spanning two map regions: remember this one for the step just ticked
				Task last = find(lastTickedTask);
				Subtask step = last == null ? null : lastDone(last.getSubtasks());
				if (step != null)
				{
					List<Integer> regions = learned.computeIfAbsent(step.getTitle().toLowerCase(), k -> new ArrayList<>());
					if (!regions.contains(region))
					{
						regions.add(region);
					}
				}
				return null;
			}
			for (Task t : runs)
			{
				Subtask pick = pickRunStep(t.getSubtasks(), learned, pos);
				if (pick != null)
				{
					pick.setDone(true);
					pick.setDoneAt(now);
					lastTicked = pick.getTitle();
					lastTickedTask = t.getId();
					return checkCompletion(t, now);
				}
			}
			return null;
		});
	}

	/** Open runs ticked by {@code source}: the current task, then started ones, then list order. */
	private List<Task> openRuns(com.loyalisti.tasklist.model.AutoTick source)
	{
		List<Task> runs = new ArrayList<>();
		for (Task t : data.getTasks())
		{
			if (!t.isDone() && t.getKind() == TaskKind.CHECKLIST && t.getAutoTick() == source)
			{
				runs.add(t);
			}
		}
		String current = data.getCurrentTaskId();
		runs.sort(java.util.Comparator.comparingInt(t -> t.getId().equals(current) ? 0
			: t.getSubtasks().stream().anyMatch(Subtask::isDone) ? 1 : 2));
		return runs;
	}

	private static boolean nearBirdhouse(net.runelite.api.coords.WorldPoint pos)
	{
		return pos != null && com.loyalisti.tasklist.data.FarmingData.BIRDHOUSE_POINTS.stream().anyMatch(p -> p.distanceTo2D(pos) <= 64);
	}

	/**
	 * The farming run step that XP gained at {@code pos} belongs to, or null. Learns the map region
	 * for a custom step (no known patch location) picked by order.
	 */
	static Subtask pickRunStep(List<Subtask> steps, java.util.Map<String, List<Integer>> learned, net.runelite.api.coords.WorldPoint pos)
	{
		int region = pos.getRegionID();
		// steps of known patch locations: by the patch's map region (exact region before a neighbouring
		// one, then list order). Learning by order used to swap places visited in a different order than
		// the list (Weiss / Troll Stronghold), so known locations never use learned regions.
		Subtask pick = null;
		int best = Integer.MAX_VALUE;
		for (Subtask s : steps)
		{
			int m = s.isDone() ? -1 : com.loyalisti.tasklist.data.FarmingData.matchStep(s.getTitle(), region);
			if (m >= 0 && m < best)
			{
				best = m;
				pick = s;
			}
		}
		// custom steps: the one learned for this region, else the next one without a learned place
		for (Subtask s : steps)
		{
			List<Integer> regions = learned.get(s.getTitle().toLowerCase());
			if (pick == null && !s.isDone() && com.loyalisti.tasklist.data.FarmingData.ofStep(s.getTitle()) == null
				&& regions != null && regions.contains(region))
			{
				pick = s;
			}
		}
		// XP at a known patch (whose step is done or not in this run) never teaches a custom step
		if (pick == null && !com.loyalisti.tasklist.data.FarmingData.isPatchRegion(region))
		{
			for (Subtask s : steps)
			{
				if (!s.isDone() && com.loyalisti.tasklist.data.FarmingData.ofStep(s.getTitle()) == null
					&& !learned.containsKey(s.getTitle().toLowerCase()))
				{
					pick = s;
					break;
				}
			}
			if (pick != null)
			{
				learned.computeIfAbsent(pick.getTitle().toLowerCase(), k -> new ArrayList<>()).add(region);
			}
		}
		return pick;
	}

	private String lastTicked;
	private String lastTickedTask;

	private Subtask lastDone(List<Subtask> steps)
	{
		for (Subtask s : steps)
		{
			if (s.isDone() && s.getTitle().equals(lastTicked))
			{
				return s;
			}
		}
		return null;
	}

	/** Forgets the places learned for farming run steps (when they got mixed up). */
	public void forgetLearnedRegions()
	{
		mutate(now ->
		{
			data.getLearnedRegions().clear();
			return null;
		});
	}

	public synchronized java.util.Map<String, List<String>> getFarmingPresets()
	{
		return data == null ? java.util.Map.of() : new java.util.LinkedHashMap<>(data.getFarmingPresets());
	}

	public void saveFarmingPreset(String name, List<String> entries)
	{
		mutate(now ->
		{
			data.getFarmingPresets().put(name, new ArrayList<>(entries));
			return null;
		});
	}

	/** The farming route: every location once, in the player's order (new locations at their default place). */
	public synchronized List<String> getFarmingRoute()
	{
		List<String> saved = data == null ? List.of() : data.getFarmingRoute();
		List<String> out = new ArrayList<>();
		for (String name : saved)
		{
			if (com.loyalisti.tasklist.data.FarmingData.location(name) != null && !out.contains(name))
			{
				out.add(name);
			}
		}
		// locations the saved route doesn't know (new in a plugin update) go after their default predecessor
		List<com.loyalisti.tasklist.data.FarmingData.Location> all = com.loyalisti.tasklist.data.FarmingData.LOCATIONS;
		for (int i = 0; i < all.size(); i++)
		{
			String name = all.get(i).getName();
			if (out.contains(name))
			{
				continue;
			}
			int at = 0;
			for (int j = i - 1; j >= 0; j--)
			{
				int k = out.indexOf(all.get(j).getName());
				if (k >= 0)
				{
					at = k + 1;
					break;
				}
			}
			out.add(at, name);
		}
		return out;
	}

	/** Note for a farming location: the player's, else the built-in default (may be empty). */
	public synchronized String getFarmingNote(String location)
	{
		String n = data == null ? null : data.getFarmingNotes().get(location);
		return n != null ? n : com.loyalisti.tasklist.data.FarmingData.defaultNote(location);
	}

	public void saveFarmingRoute(List<String> route, java.util.Map<String, String> notes)
	{
		mutate(now ->
		{
			data.setFarmingRoute(new ArrayList<>(route));
			for (java.util.Map.Entry<String, String> e : notes.entrySet())
			{
				String def = com.loyalisti.tasklist.data.FarmingData.defaultNote(e.getKey());
				String v = e.getValue() == null ? "" : e.getValue().trim();
				if (v.equals(def))
				{
					data.getFarmingNotes().remove(e.getKey());
				}
				else
				{
					data.getFarmingNotes().put(e.getKey(), v);
				}
			}
			return null;
		});
	}

	public void deleteFarmingPreset(String name)
	{
		mutate(now ->
		{
			data.getFarmingPresets().remove(name);
			return null;
		});
	}

	// ---- import / export ----

	private static final String EXPORT_MARKER = "task-list-export";

	@lombok.Data
	private static class Export
	{
		private String format = EXPORT_MARKER;
		private int version = 1;
		private String group;
		private List<Task> tasks = new ArrayList<>();
	}

	/** One list as JSON (titles, kinds, goals, steps; no progress) for the clipboard. */
	public synchronized String exportGroup(String group)
	{
		Export e = new Export();
		e.setGroup(group);
		if (data != null)
		{
			for (Task t : data.getTasks())
			{
				if (group.equals(t.getGroup()))
				{
					e.getTasks().add(blank(t));
				}
			}
		}
		return gson.toJson(e);
	}

	/** Adds the tasks of an exported list (into a list of the same name, created if missing). */
	public int importGroup(String json)
	{
		Export e = gson.fromJson(json, Export.class);
		if (e == null || !EXPORT_MARKER.equals(e.getFormat()) || e.getTasks() == null)
		{
			throw new JsonParseException("not a task list export");
		}
		String group = e.getGroup() == null || e.getGroup().trim().isEmpty() ? "Imported" : e.getGroup().trim();
		addGroup(group);
		int n = 0;
		for (Task t : e.getTasks())
		{
			if (t == null || t.getKind() == null)
			{
				continue;
			}
			Task b = blank(t);
			b.setGroup(group);
			if (b.getSubtasks() == null)
			{
				b.setSubtasks(new ArrayList<>());
			}
			if (b.getItems() == null)
			{
				b.setItems(new ArrayList<>());
			}
			addTask(b);
			n++;
		}
		return n;
	}

	/** A copy without progress or state: what makes sense to share. */
	private static Task blank(Task t)
	{
		Task b = t.copy();
		b.setId(null);
		b.setDone(false);
		b.setDoneAt(0);
		b.setReadyAt(0);
		b.setReadyNotified(false);
		b.setCounted(false);
		b.setDetail(null);
		b.setBaseline(0);
		b.setProgress(0);
		if (b.getSubtasks() != null)
		{
			b.getSubtasks().forEach(s ->
			{
				s.setDone(false);
				if (s.getTask() != null)
				{
					s.setTask(blank(s.getTask()));
				}
			});
		}
		if (b.getItems() != null)
		{
			b.getItems().forEach(i ->
			{
				i.setHave(0);
				i.setBaseline(0);
				i.setCounted(false);
			});
		}
		return b;
	}

	// ---- timers ----

	/** Runs out timers; called about once a second. */
	public void tick()
	{
		List<Task> ready = new ArrayList<>();
		List<Task> returned = new ArrayList<>();
		synchronized (this)
		{
			if (data == null)
			{
				return;
			}
			long now = System.currentTimeMillis();
			if (dirty && now - lastFlush >= FLUSH_INTERVAL_MS)
			{
				flush();
			}
			for (Task t : data.getTasks())
			{
				if (t.getReadyAt() <= 0 || now < t.getReadyAt())
				{
					continue;
				}
				if (t.isDone())
				{
					// a finished repeating task comes back into its list
					t.setDone(false);
					t.setDoneAt(0);
					t.setReadyAt(0);
					t.setReadyNotified(false);
					t.resetProgress();
					returned.add(t.copy());
				}
				else if (!t.isReadyNotified())
				{
					t.setReadyNotified(true);
					ready.add(t.copy());
				}
			}
			if (ready.isEmpty() && returned.isEmpty())
			{
				return;
			}
			save();
		}
		for (Listener l : listeners)
		{
			ready.forEach(t -> l.ready(t, false));
			returned.forEach(t -> l.ready(t, true));
			l.changed();
		}
	}

	// ---- internals ----

	private interface Change
	{
		/** @return a task that just got completed, or null */
		Task apply(long now);
	}

	private void mutate(Change change)
	{
		Task completed;
		synchronized (this)
		{
			if (data == null)
			{
				return;
			}
			completed = change.apply(System.currentTimeMillis());
			save();
		}
		if (completed != null)
		{
			listeners.forEach(l -> l.completed(completed));
		}
		fireChanged();
	}

	/** Marks the task done when its progress is complete; returns a copy of it if it just finished. */
	private Task checkCompletion(Task t, long now)
	{
		if (t.isDone() || !t.isComplete())
		{
			return null;
		}
		return complete(t, now);
	}

	private Task complete(Task t, long now)
	{
		t.setDone(true);
		t.setDoneAt(now);
		t.setReadyAt(t.getRepeat() == Repeat.INTERVAL && t.getAutoTick() == AutoTick.FARMING_XP
			? farmingRunReadyAt(t, now) : Resets.returnTime(t, now));
		t.setReadyNotified(false);
		if (t.getId().equals(data.getCurrentTaskId()))
		{
			data.setCurrentTaskId(nextOpenAfter(t));
		}
		return t.copy();
	}

	/**
	 * When a finished farming run is ready again: every patch step's slowest crop grown, counted in
	 * farming ticks from when the step was ticked (Time Tracking's per-account tick offset when it has
	 * measured one). Custom steps (no known patch) still use the run's "comes back after" minutes.
	 */
	private long farmingRunReadyAt(Task t, long now)
	{
		Integer offset = timeTrackingInt(FARM_TICK_OFFSET);
		Integer precision = timeTrackingInt(FARM_TICK_OFFSET_PRECISION);
		long ready = 0;
		boolean custom = false;
		for (Subtask s : t.getSubtasks())
		{
			java.util.Set<FarmingData.PatchType> types = FarmingData.stepTypes(s.getTitle());
			if (types.isEmpty())
			{
				custom = true;
				continue;
			}
			// the step ticks on the first XP there, planting comes a little later
			long planted = (s.getDoneAt() > 0 ? s.getDoneAt() : now) + PLANT_DELAY_MS;
			ready = Math.max(ready, FarmingData.readyAt(types, planted, offset, precision));
		}
		return custom || ready == 0 ? Math.max(ready, Resets.returnTime(t, now)) : ready;
	}

	private Integer timeTrackingInt(String key)
	{
		if (profileKey == null)
		{
			return null;
		}
		try
		{
			return configManager.getConfiguration(TIME_TRACKING_GROUP, profileKey, key, Integer.class);
		}
		catch (RuntimeException e)
		{
			return null;
		}
	}

	/** The next open task after {@code t} in its group (wrapping to earlier ones), else any open task. */
	private String nextOpenAfter(Task t)
	{
		List<Task> all = data.getTasks();
		int i = all.indexOf(t);
		for (int k = 1; k < all.size(); k++)
		{
			Task o = all.get((i + k) % all.size());
			if (!o.isDone() && o.getGroup().equals(t.getGroup()))
			{
				return o.getId();
			}
		}
		return all.stream().filter(o -> !o.isDone()).map(Task::getId).findFirst().orElse(null);
	}

	private static void reopen(Task t)
	{
		t.setDone(false);
		t.setDoneAt(0);
		t.setReadyAt(0);
		t.setReadyNotified(false);
	}

	private Task find(String id)
	{
		if (data == null || id == null)
		{
			return null;
		}
		for (Task t : data.getTasks())
		{
			if (id.equals(t.getId()))
			{
				return t;
			}
		}
		return null;
	}

	/** Marks the data changed; {@link #tick} / {@link #flush} write it. */
	private void save()
	{
		dirty = true;
	}

	/** Writes pending changes to the config now (shutdown, profile switch). */
	public synchronized void flush()
	{
		if (dirty && data != null && profileKey != null)
		{
			configManager.setConfiguration(TaskListConfig.GROUP, profileKey, KEY_DATA, gson.toJson(data));
			lastFlush = System.currentTimeMillis();
		}
		dirty = false;
	}

	private void fireChanged()
	{
		listeners.forEach(Listener::changed);
	}
}
