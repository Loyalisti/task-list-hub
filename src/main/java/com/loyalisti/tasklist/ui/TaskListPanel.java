package com.loyalisti.tasklist.ui;

import com.loyalisti.tasklist.ItemSearch;
import com.loyalisti.tasklist.ItemTracker;
import com.loyalisti.tasklist.DiaryPlanner;
import com.loyalisti.tasklist.QuestPlanner;
import com.loyalisti.tasklist.TaskStore;
import com.loyalisti.tasklist.data.FarmingData;
import com.loyalisti.tasklist.data.GoalSource;
import com.loyalisti.tasklist.model.AutoTick;
import com.loyalisti.tasklist.model.ItemGoal;
import com.loyalisti.tasklist.model.Repeat;
import com.loyalisti.tasklist.model.Subtask;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import lombok.Getter;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/** Sidebar: the remaining tasks per list, the Done list, and the add/edit form. */
public class TaskListPanel extends PluginPanel
{
	private final TaskStore store;
	@Getter
	private final ItemManager itemManager;
	private final ItemSearch itemSearch;
	private final ItemTracker itemTracker;
	private final java.util.function.Supplier<List<String>> knownBosses;
	private final QuestPlanner planner;
	private final DiaryPlanner diaryPlanner;
	private final JPanel content = new JPanel();
	private final Set<String> collapsedGroups = new HashSet<>();
	private final Set<String> expandedTasks = new HashSet<>();
	private final List<TaskRow> rows = new ArrayList<>();
	private final Timer secondTimer;
	private boolean doneCollapsed = true;
	private final java.util.concurrent.atomic.AtomicBoolean refreshPending = new java.util.concurrent.atomic.AtomicBoolean();
	/** The panel is open in the sidebar. */
	private boolean active;
	/** Data changed while the panel was hidden. */
	private boolean stale;
	private TaskEditor editor;
	private FarmingRunBuilder builder;

	public TaskListPanel(TaskStore store, ItemManager itemManager, ItemSearch itemSearch, ItemTracker itemTracker,
		QuestPlanner planner, DiaryPlanner diaryPlanner, java.util.function.Supplier<List<String>> knownBosses)
	{
		super(true);
		this.planner = planner;
		this.diaryPlanner = diaryPlanner;
		this.knownBosses = knownBosses;
		this.store = store;
		this.itemManager = itemManager;
		this.itemSearch = itemSearch;
		this.itemTracker = itemTracker;
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		setLayout(new BorderLayout());
		content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
		add(content, BorderLayout.NORTH);

		// countdowns + timer expiry; the store notifies us when something changes
		secondTimer = new Timer(1000, e ->
		{
			store.tick();
			if (active)
			{
				rows.forEach(TaskRow::updateTimer);
			}
		});
	}

	public void start()
	{
		secondTimer.start();
		rebuild();
	}

	public void stop()
	{
		secondTimer.stop();
		if (editor != null)
		{
			editor.stopTimers();
		}
	}

	boolean isBankKnown()
	{
		return itemTracker.isBankKnown();
	}

	/** From the in-game monster menu: starts a "kill monsters" task. */
	public void addNpcFromGame(String name)
	{
		if (!store.isLoaded())
		{
			return;
		}
		openEditor(null);
		editor.setNpc(name);
	}

	/** From the in-game item menu: adds the item to an open item form, or starts a new item task. */
	public void addItemFromGame(int itemId, String name, int amount)
	{
		if (!store.isLoaded())
		{
			return;
		}
		if (editor == null || !editor.isItemTask())
		{
			Task t = new Task();
			t.setKind(TaskKind.ITEMS);
			openEditor(t);
		}
		editor.addItem(itemId, name, amount);
	}

	/**
	 * Re-renders from the store; safe to call from any thread. Many changes in a row (XP drops, item
	 * counts) collapse into one rebuild, and nothing is rebuilt while the panel isn't shown.
	 */
	public void refresh()
	{
		if (refreshPending.compareAndSet(false, true))
		{
			SwingUtilities.invokeLater(() ->
			{
				refreshPending.set(false);
				if (!active)
				{
					stale = true;
				}
				else if (editor == null && builder == null)
				{
					rebuild();
				}
			});
		}
	}

	@Override
	public void onActivate()
	{
		active = true;
		if (stale && editor == null && builder == null)
		{
			rebuild();
		}
		stale = false;
	}

	@Override
	public void onDeactivate()
	{
		active = false;
	}

	void openEditor(Task task)
	{
		if (editor != null)
		{
			editor.stopTimers();
		}
		builder = null;
		editor = new TaskEditor(store, itemManager, itemSearch, planner, knownBosses.get(), task, this::closeEditor);
		TaskEditor opened = editor;
		planner.refreshFinished(finished ->
		{
			if (editor == opened)
			{
				opened.setFinishedQuests(finished);
			}
		});
		content.removeAll();
		rows.clear();
		content.add(editor);
		revalidate();
		repaint();
	}

	/**
	 * Form for the task behind a checklist step (a sub-step), e.g. Items: 40 unidentified minerals.
	 *
	 * @param index the step, or the step count to add a new step
	 */
	void openStepEditor(Task parent, int index, Subtask step)
	{
		Task t;
		if (step != null && step.getTask() != null)
		{
			t = step.getTask().copy();
		}
		else
		{
			t = new Task();
			t.setKind(TaskKind.ITEMS);
			t.setTitle(step == null ? "" : step.getTitle());
		}
		t.setId(null);
		openEditor(t);
		editor.asStepEditor(parent.getTitle(), out -> store.setStepTask(parent.getId(), index, out));
		expandedTasks.add(parent.getId());
	}

	private void closeEditor()
	{
		editor.stopTimers();
		editor = null;
		rebuild();
	}

	void toggleExpanded(String id)
	{
		if (!expandedTasks.remove(id))
		{
			expandedTasks.add(id);
		}
		rebuild();
	}

	private void rebuild()
	{
		content.removeAll();
		rows.clear();
		content.add(header());
		content.add(Box.createVerticalStrut(6));

		if (!store.isLoaded())
		{
			content.add(note("Log in to see this account's task list."));
			revalidate();
			repaint();
			return;
		}

		List<Task> tasks = store.getTasks();
		Task current = store.getCurrentTask();
		String currentId = current == null ? null : current.getId();

		for (String group : store.getGroups())
		{
			List<Task> open = tasks.stream()
				.filter(t -> !t.isDone() && group.equals(t.getGroup()))
				.collect(Collectors.toList());
			long doneCount = tasks.stream().filter(t -> t.isDone() && group.equals(t.getGroup())).count();
			boolean collapsed = collapsedGroups.contains(group);
			content.add(groupHeader(group, open.size(), (int) (open.size() + doneCount), collapsed));
			if (!collapsed)
			{
				if (open.isEmpty())
				{
					content.add(note("Nothing to do here."));
				}
				for (Task t : open)
				{
					boolean expanded = expandedTasks.contains(t.getId()) || t.getId().equals(currentId);
					addRow(new TaskRow(t, t.getId().equals(currentId), expanded, store, this));
				}
			}
			content.add(Box.createVerticalStrut(8));
		}

		List<Task> done = tasks.stream().filter(Task::isDone).collect(Collectors.toList());
		if (!done.isEmpty())
		{
			content.add(doneHeader(done.size()));
			if (!doneCollapsed)
			{
				// tasks that come back soonest first, then the most recently finished
				done.sort((a, b) ->
				{
					if ((a.getReadyAt() > 0) != (b.getReadyAt() > 0))
					{
						return a.getReadyAt() > 0 ? -1 : 1;
					}
					if (a.getReadyAt() > 0)
					{
						return Long.compare(a.getReadyAt(), b.getReadyAt());
					}
					return Long.compare(b.getDoneAt(), a.getDoneAt());
				});
				done.forEach(t -> addRow(new TaskRow(t, false, false, store, this)));
				if (done.stream().anyMatch(t -> t.getReadyAt() == 0))
				{
					JButton clear = new JButton("Clear finished");
					clear.setToolTipText("Delete finished tasks that don't repeat");
					clear.setAlignmentX(LEFT_ALIGNMENT);
					clear.addActionListener(e -> store.clearFinished());
					content.add(Box.createVerticalStrut(4));
					content.add(clear);
				}
			}
		}

		revalidate();
		repaint();
	}

	private void addRow(TaskRow row)
	{
		row.setAlignmentX(LEFT_ALIGNMENT);
		rows.add(row);
		content.add(row);
		content.add(Box.createVerticalStrut(2));
	}

	private JPanel header()
	{
		JPanel p = new JPanel(new BorderLayout(0, 4));
		p.setAlignmentX(LEFT_ALIGNMENT);
		JLabel title = new JLabel("Task List");
		title.setFont(FontManager.getRunescapeBoldFont());
		p.add(title, BorderLayout.NORTH);

		JPanel buttons = new JPanel(new GridLayout(1, 0, 3, 0));
		JButton add = new JButton("+ Task");
		add.setToolTipText("Add a task");
		add.setFocusable(false);
		add.setEnabled(store.isLoaded());
		add.addActionListener(e -> openEditor(null));
		buttons.add(add);

		JButton templates = new JButton("Templates");
		templates.setToolTipText("Farming/birdhouse runs, dailies, diaries, account goals...");
		templates.setFocusable(false);
		templates.setEnabled(store.isLoaded());
		// the Sailing quests submenu hides finished quests: read them first
		templates.addActionListener(e -> planner.refreshFinished(f -> templateMenu().show(templates, 0, templates.getHeight())));
		buttons.add(templates);

		JButton more = new JButton("\u22EF");
		more.setToolTipText("Lists, import / export");
		more.setFocusable(false);
		more.setEnabled(store.isLoaded());
		more.addActionListener(e -> moreMenu().show(more, 0, more.getHeight()));
		buttons.add(more);
		p.add(buttons, BorderLayout.CENTER);
		p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
		return p;
	}

	/** Goals with an amount: each opens the editor to pick it. */
	private JMenu goalMenu(String title, GoalSource.Category category)
	{
		JMenu menu = new JMenu(title);
		for (GoalSource g : GoalSource.all(category))
		{
			menu.add(TaskRow.item(g.getName() + "...", () ->
			{
				Task t = new Task();
				t.setKind(TaskKind.ACCOUNT);
				t.setTarget(g.getId());
				t.setGoal(g.getDefaultGoal());
				openEditor(t);
			}));
		}
		return menu;
	}

	private JPopupMenu templateMenu()
	{
		JPopupMenu menu = new JPopupMenu();
		JMenu runs = new JMenu("Runs");
		runs.add(TaskRow.item("Farming run...", this::openFarmingBuilder));
		runs.add(TaskRow.item("Compost bin run...", () ->
		{
			openFarmingBuilder();
			builder.preselect("Compost bin run", FarmingData.PatchType.COMPOST);
		}));
		runs.add(TaskRow.item("Farming contracts...", () ->
		{
			Task t = new Task();
			t.setKind(TaskKind.FARMING_CONTRACT);
			t.setGoal(0);
			openEditor(t);
		}));
		runs.add(TaskRow.item("Birdhouse run (Fossil Island)", () ->
		{
			Task t = new Task();
			t.setKind(TaskKind.CHECKLIST);
			t.setAutoTick(AutoTick.HUNTER_XP);
			t.setTitle("Birdhouse run");
			FarmingData.BIRDHOUSES.forEach(b -> t.getSubtasks().add(new Subtask(b, false)));
			t.setRepeat(Repeat.INTERVAL);
			t.setRepeatMinutes(FarmingData.BIRDHOUSE_MINUTES);
			t.setNotes("Steps tick on each Hunter XP drop at the birdhouses (anywhere while this is the current task).");
			store.addTask(t);
		}));
		menu.add(runs);

		JMenu daily = new JMenu("Daily");
		for (GoalSource g : GoalSource.all(GoalSource.Category.DAILY))
		{
			daily.add(TaskRow.item(g.getName(), () -> addGoal(g, g.getDefaultGoal(), Repeat.DAILY)));
		}
		menu.add(daily);

		// dailies the game has no readable "done" flag for: ticked by hand, back at the reset
		daily.addSeparator();
		for (String manual : MANUAL_DAILIES)
		{
			daily.add(TaskRow.item(manual + " (tick yourself)", () -> addSimple(manual, Repeat.DAILY)));
		}

		JMenu weekly = new JMenu("Weekly");
		// Tears of Guthix opens again 7 days after the last visit, not at the weekly reset (OSRS Wiki)
		weekly.add(TaskRow.item("Tears of Guthix (7 days after your visit)", () ->
		{
			Task t = new Task();
			t.setTitle("Tears of Guthix");
			t.setRepeat(Repeat.INTERVAL);
			t.setRepeatMinutes(7 * 24 * 60);
			t.setNotes("Needs 1 quest point or 100k XP gained since the last visit.");
			store.addTask(t);
		}));
		weekly.add(TaskRow.item("Custom weekly task...", () ->
		{
			Task t = new Task();
			t.setRepeat(Repeat.WEEKLY);
			openEditor(t);
		}));
		menu.add(weekly);

		JMenu diaries = new JMenu("Achievement diaries");
		JMenu area = null;
		String areaName = null;
		for (GoalSource g : GoalSource.all(GoalSource.Category.DIARY))
		{
			String a = g.getName().substring(0, g.getName().lastIndexOf(' ', g.getName().length() - " diary".length() - 1));
			if (!a.equals(areaName))
			{
				areaName = a;
				area = new JMenu(a);
				diaries.add(area);
			}
			// the tasks still missing, each ticking itself (kill tasks count kills)
			area.add(TaskRow.item(g.getName().substring(a.length() + 1), () -> diaryPlanner.addDiary(g,
				msg -> JOptionPane.showMessageDialog(this, msg))));
		}
		menu.add(diaries);

		menu.add(goalMenu("Account goals", GoalSource.Category.ACCOUNT));
		menu.add(goalMenu("Minigame points", GoalSource.Category.MINIGAME));

		JMenu goals = new JMenu("Goals");
		goals.add(TaskRow.item("Expert mining gloves (180 minerals)", this::addExpertMiningGloves));
		menu.add(goals);

		JMenu sailing = new JMenu("Sailing");
		sailing.add(TaskRow.item("Sailing level...", () ->
		{
			Task t = new Task();
			t.setKind(TaskKind.SKILL);
			t.setTarget("SAILING");
			t.setGoal(net.runelite.api.Experience.getXpForLevel(99));
			openEditor(t);
		}));
		GoalSource charting = GoalSource.get("SAILING_CHARTING");
		sailing.add(TaskRow.item("Chart every sea (" + charting.getDefaultGoal() + " tasks)",
			() -> addGoal(charting, charting.getDefaultGoal(), Repeat.NONE)));
		JMenu sailingQuests = new JMenu("Quest + its requirements");
		for (net.runelite.api.Quest q : planner.sailingQuests())
		{
			sailingQuests.add(TaskRow.item(q.getName(), () -> planner.addWithRequirements(q,
				msg -> JOptionPane.showMessageDialog(this, msg))));
		}
		sailing.add(sailingQuests);
		menu.add(sailing);

		JMenu miniquests = new JMenu("Miniquests (tick yourself)");
		for (String mq : UNTRACKED_MINIQUESTS)
		{
			miniquests.add(TaskRow.item(mq, () -> addSimple(mq, Repeat.NONE)));
		}
		menu.add(miniquests);

		menu.add(TaskRow.item("Quest with requirements...", () ->
		{
			Task t = new Task();
			t.setKind(TaskKind.QUEST);
			openEditor(t);
		}));

		menu.addSeparator();
		for (TaskKind k : new TaskKind[]{TaskKind.SLAYER, TaskKind.SKILL, TaskKind.QUEST, TaskKind.KILL_COUNT,
			TaskKind.NPC_KILLS, TaskKind.ITEMS, TaskKind.CHECKLIST, TaskKind.COUNTER})
		{
			menu.add(TaskRow.item(k.getLabel() + "...", () ->
			{
				Task t = new Task();
				t.setKind(k);
				openEditor(t);
			}));
		}
		return menu;
	}

	/** OSRS Wiki "Repeatable events" dailies without a readable game flag. */
	private static final String[] MANUAL_DAILIES = {
		"Manage Miscellania (kingdom)",
		"Explorer's ring free alchs",
		"Falador shield prayer restore",
		"Agility cape run restore",
		"Fletching cape crossbow search",
		"Hunter cape teleports",
		"Magic cape spellbook swaps",
	};

	/** Miniquests the game's quest list (and RuneLite's Quest enum) doesn't track. */
	private static final String[] UNTRACKED_MINIQUESTS = {
		"Knight Waves Training Ground",
		"Natural History Quiz",
		"Rogue Trader",
		"Sacred Bone Burner restoration",
		"Ancient key (Tombs of Amascut)",
		"Spirit of Adventure",
		"Lost Lover",
	};

	/**
	 * Mining Guild gloves (OSRS Wiki): mining gloves 40 minerals, superior 100, combining them 40.
	 * An in-order checklist, so each mineral step counts what's left after the previous purchase.
	 */
	private void addExpertMiningGloves()
	{
		Task t = new Task();
		t.setKind(TaskKind.CHECKLIST);
		t.setInOrder(true);
		t.setTitle("Expert mining gloves");
		t.setNotes("Belona, Mining Guild (60 Mining). Minerals from mining in the guild / Motherlode Mine.");
		t.getSubtasks().add(itemStep("40 minerals for mining gloves", ItemID.MGUILD_MINERALS, "Unidentified minerals", 40));
		t.getSubtasks().add(itemStep("Buy mining gloves", ItemID.MGUILD_GLOVES, "Mining gloves", 1));
		t.getSubtasks().add(itemStep("100 minerals for superior gloves", ItemID.MGUILD_MINERALS, "Unidentified minerals", 100));
		t.getSubtasks().add(itemStep("Buy superior mining gloves", ItemID.MGUILD_GLOVES_SUPERIOR, "Superior mining gloves", 1));
		t.getSubtasks().add(itemStep("40 minerals to combine them", ItemID.MGUILD_MINERALS, "Unidentified minerals", 40));
		t.getSubtasks().add(itemStep("Combine at Belona", ItemID.MGUILD_GLOVES_EXPERT, "Expert mining gloves", 1));
		store.addTask(t);
	}

	private static Subtask itemStep(String title, int itemId, String itemName, int amount)
	{
		Task items = new Task();
		items.setKind(TaskKind.ITEMS);
		items.setTitle(title);
		ItemGoal g = new ItemGoal();
		g.setItemId(itemId);
		g.setName(itemName);
		g.setGoal(amount);
		items.getItems().add(g);
		return new Subtask(title, false, null, items);
	}

	private void addGoal(GoalSource g, int goal, Repeat repeat)
	{
		Task t = new Task();
		t.setKind(TaskKind.ACCOUNT);
		t.setTarget(g.getId());
		t.setGoal(goal);
		t.setRepeat(repeat);
		t.setTitle(g.getName());
		if (g.getCategory() == GoalSource.Category.DAILY && g.getHint() != null)
		{
			t.setNotes("Needs: " + g.getHint());
		}
		store.addTask(t);
	}

	private void addSimple(String title, Repeat repeat)
	{
		Task t = new Task();
		t.setTitle(title);
		t.setRepeat(repeat);
		store.addTask(t);
	}

	private JPopupMenu moreMenu()
	{
		JPopupMenu menu = new JPopupMenu();
		menu.add(TaskRow.item("New list...", () ->
		{
			String name = JOptionPane.showInputDialog(this, "Name of the new list:");
			if (name != null && !store.addGroup(name))
			{
				JOptionPane.showMessageDialog(this, "That name is empty or already used.");
			}
		}));
		JMenu export = new JMenu("Copy list to clipboard");
		for (String g : store.getGroups())
		{
			export.add(TaskRow.item(g, () ->
			{
				Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(store.exportGroup(g)), null);
				JOptionPane.showMessageDialog(this, "\"" + g + "\" was copied. Paste it to a friend or another account, "
					+ "then use \"Import list from clipboard\".");
			}));
		}
		menu.add(export);
		menu.add(TaskRow.item("Import list from clipboard", () ->
		{
			try
			{
				String text = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
				int n = store.importGroup(text);
				JOptionPane.showMessageDialog(this, "Imported " + n + " task(s).");
			}
			catch (Exception ex)
			{
				JOptionPane.showMessageDialog(this, "The clipboard doesn't contain a copied task list.");
			}
		}));
		menu.addSeparator();
		menu.add(TaskRow.item("Forget learned farming patch places", () ->
		{
			int ok = JOptionPane.showConfirmDialog(this, "Farming run steps learn where their patches are from your "
				+ "Farming XP. Forget them (if steps tick wrongly)?", "Farming runs", JOptionPane.YES_NO_OPTION);
			if (ok == JOptionPane.YES_OPTION)
			{
				store.forgetLearnedRegions();
			}
		}));
		return menu;
	}

	private void openFarmingBuilder()
	{
		if (editor != null)
		{
			editor.stopTimers();
			editor = null;
		}
		builder = new FarmingRunBuilder(store, this::closeBuilder);
		content.removeAll();
		rows.clear();
		content.add(builder);
		revalidate();
		repaint();
	}

	private void closeBuilder()
	{
		builder = null;
		rebuild();
	}

	private JPanel groupHeader(String group, int open, int total, boolean collapsed)
	{
		JPanel p = new JPanel(new BorderLayout());
		p.setAlignmentX(LEFT_ALIGNMENT);
		p.setBackground(ColorScheme.DARK_GRAY_COLOR);
		p.setBorder(BorderFactory.createEmptyBorder(3, 4, 3, 4));
		JLabel name = new JLabel((collapsed ? "▶ " : "▼ ") + group);
		name.setFont(FontManager.getRunescapeBoldFont());
		p.add(name, BorderLayout.WEST);
		JLabel count = new JLabel((total - open) + "/" + total);
		count.setFont(FontManager.getRunescapeSmallFont());
		count.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		p.add(count, BorderLayout.EAST);
		p.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		p.setToolTipText("Click to collapse, right-click for list options");
		p.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (e.isPopupTrigger())
				{
					groupMenu(group, e);
				}
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				if (e.isPopupTrigger())
				{
					groupMenu(group, e);
				}
				else if (SwingUtilities.isLeftMouseButton(e))
				{
					if (!collapsedGroups.remove(group))
					{
						collapsedGroups.add(group);
					}
					rebuild();
				}
			}
		});
		p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
		return p;
	}

	private void groupMenu(String group, MouseEvent e)
	{
		JPopupMenu menu = new JPopupMenu();
		menu.add(TaskRow.item("Add task here", () ->
		{
			Task t = new Task();
			t.setGroup(group);
			openEditor(t);
		}));
		menu.add(TaskRow.item("Rename...", () ->
		{
			String name = JOptionPane.showInputDialog(this, "New name:", group);
			if (name != null && !name.trim().equals(group) && !store.renameGroup(group, name))
			{
				JOptionPane.showMessageDialog(this, "That name is empty or already used.");
			}
		}));
		menu.add(TaskRow.item("Move up", () -> store.moveGroup(group, -1)));
		menu.add(TaskRow.item("Move down", () -> store.moveGroup(group, 1)));
		if (store.getGroups().size() > 1)
		{
			menu.addSeparator();
			menu.add(TaskRow.item("Delete list", () ->
			{
				int ok = JOptionPane.showConfirmDialog(this,
					"Delete the list \"" + group + "\"? Its tasks move to the first list.", "Delete list",
					JOptionPane.YES_NO_OPTION);
				if (ok == JOptionPane.YES_OPTION)
				{
					store.deleteGroup(group);
				}
			}));
		}
		menu.show(e.getComponent(), e.getX(), e.getY());
	}

	private JPanel doneHeader(int count)
	{
		JPanel p = new JPanel(new BorderLayout());
		p.setAlignmentX(LEFT_ALIGNMENT);
		p.setBackground(ColorScheme.DARK_GRAY_COLOR);
		p.setBorder(BorderFactory.createEmptyBorder(3, 4, 3, 4));
		JLabel name = new JLabel((doneCollapsed ? "▶ " : "▼ ") + "Done (" + count + ")");
		name.setFont(FontManager.getRunescapeBoldFont());
		name.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		p.add(name, BorderLayout.WEST);
		p.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		p.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseReleased(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e))
				{
					doneCollapsed = !doneCollapsed;
					rebuild();
				}
			}
		});
		p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
		return p;
	}

	private static JLabel note(String text)
	{
		JLabel l = new JLabel("<html>" + text + "</html>");
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(ColorScheme.LIGHT_GRAY_COLOR.darker());
		l.setBorder(BorderFactory.createEmptyBorder(3, 4, 3, 4));
		l.setAlignmentX(LEFT_ALIGNMENT);
		return l;
	}
}
