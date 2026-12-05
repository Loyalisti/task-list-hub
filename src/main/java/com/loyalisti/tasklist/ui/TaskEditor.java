package com.loyalisti.tasklist.ui;

import com.loyalisti.tasklist.ItemSearch;
import com.loyalisti.tasklist.QuestPlanner;
import com.loyalisti.tasklist.TaskRules;
import com.loyalisti.tasklist.TaskStore;
import com.loyalisti.tasklist.TaskText;
import com.loyalisti.tasklist.model.ItemGoal;
import com.loyalisti.tasklist.model.ItemMode;
import com.loyalisti.tasklist.model.Repeat;
import com.loyalisti.tasklist.model.Subtask;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/** Add / edit form shown in place of the list. */
class TaskEditor extends JPanel
{
	private final TaskStore store;
	private final Task original;
	private final boolean isNew;
	private final Runnable onClose;

	private final JTextField title = new JTextField();
	private final JComboBox<TaskKind> kind = new JComboBox<>(TaskKind.values());
	private final JSpinner goal = new JSpinner(new SpinnerNumberModel(10, 1, Integer.MAX_VALUE, 1));
	private final JSpinner progress = new JSpinner(new SpinnerNumberModel(0, 0, Integer.MAX_VALUE, 1));
	private final JTextArea steps = new JTextArea(5, 10);
	private final JComboBox<String> group;
	private final JComboBox<Repeat> repeat = new JComboBox<>(Repeat.values());
	private final JSpinner repeatMinutes = new JSpinner(new SpinnerNumberModel(60, 1, 60 * 24 * 30, 5));
	private final JSpinner timerMinutes = new JSpinner(new SpinnerNumberModel(0, 0, 60 * 24 * 30, 5));
	private final JTextArea notes = new JTextArea(3, 10);

	private final ItemManager itemManager;
	private final ItemSearch itemSearch;
	private final List<ItemGoal> items = new ArrayList<>();
	private final JComboBox<ItemMode> itemMode = new JComboBox<>(ItemMode.values());
	private final JCheckBox countVariants = new JCheckBox("Count variants (doses, charges...)");
	private final JPanel itemList = new JPanel();
	private final JTextField itemQuery = new JTextField();
	private final JPanel itemResults = new JPanel();
	private JScrollPane resultsScroll;
	private final Timer searchDelay;
	private final JPanel itemFields = new JPanel();

	private final JPanel counterFields = new JPanel(new GridLayout(0, 1, 0, 2));
	private final JPanel checklistFields = new JPanel(new BorderLayout());
	private final JCheckBox inOrder = new JCheckBox("Do steps in order (later steps wait)");
	private final JPanel repeatMinutesField = new JPanel(new BorderLayout());

	/** @param task the task to edit, a partly filled new task (no id), or null */
	private final TrackedFields tracked;
	private final JLabel heading;
	private JPanel groupField;
	private JPanel repeatField;
	private JPanel timerField;
	/** Set when this form edits the task behind a checklist step instead of a list task. */
	private java.util.function.Consumer<Task> stepSaver;

	private final QuestPlanner planner;

	TaskEditor(TaskStore store, ItemManager itemManager, ItemSearch itemSearch, QuestPlanner planner, List<String> knownBosses,
		Task task, Runnable onClose)
	{
		this.planner = planner;
		this.store = store;
		this.itemManager = itemManager;
		this.itemSearch = itemSearch;
		this.isNew = task == null || task.getId() == null;
		this.original = task == null ? new Task() : task.copy();
		this.onClose = onClose;

		setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		group = new JComboBox<>(store.getGroups().toArray(new String[0]));

		heading = new JLabel(isNew ? "New task" : "Edit task");
		heading.setFont(FontManager.getRunescapeBoldFont());
		add(left(heading));
		add(Box.createVerticalStrut(8));

		add(field("Title", title));
		add(field("Type", kind));
		tracked = new TrackedFields(knownBosses);
		tracked.setOnChange(() -> updateRepeatAllowed());
		add(left(tracked));
		if (!isNew)
		{
			tracked.hideRequirementsOption();
		}

		counterFields.setOpaque(false);
		counterFields.add(field("Goal", goal));
		counterFields.add(field("Done so far", progress));
		add(left(counterFields));

		checklistFields.setOpaque(false);
		steps.setLineWrap(true);
		steps.setWrapStyleWord(true);
		checklistFields.add(field("Steps (one per line; \"step | note\")", new JScrollPane(steps)), BorderLayout.CENTER);
		inOrder.setOpaque(false);
		inOrder.setFont(FontManager.getRunescapeSmallFont());
		inOrder.setToolTipText("<html>A step's tracked task (e.g. 40 minerals) only starts counting when the steps "
			+ "before it are done.<br>Use it when steps need the same items one after another.</html>");
		checklistFields.add(inOrder, BorderLayout.SOUTH);
		add(left(checklistFields));

		buildItemFields();
		add(left(itemFields));

		groupField = field("List", group);
		add(groupField);
		repeatField = field("Repeat", repeat);
		add(repeatField);
		repeatMinutesField.setOpaque(false);
		repeatMinutesField.add(field("Comes back after (minutes)", repeatMinutes));
		add(left(repeatMinutesField));
		timerField = field("Ready in (minutes, 0 = no timer)", timerMinutes);
		add(timerField);

		notes.setLineWrap(true);
		notes.setWrapStyleWord(true);
		add(field("Notes", new JScrollPane(notes)));

		JPanel buttons = new JPanel(new GridLayout(1, 0, 4, 0));
		JButton save = new JButton(isNew ? "Add" : "Save");
		save.addActionListener(e -> save());
		JButton cancel = new JButton("Cancel");
		cancel.addActionListener(e -> onClose.run());
		buttons.add(cancel);
		buttons.add(save);
		add(Box.createVerticalStrut(6));
		add(left(buttons));

		fill();
		kind.addActionListener(e -> updateVisibility());
		repeat.addActionListener(e -> updateVisibility());
		updateVisibility();
		searchDelay = new Timer(250, e -> itemSearch.search(itemQuery.getText(), this::showResults));
		searchDelay.setRepeats(false);
		SwingUtilities.invokeLater(title::requestFocusInWindow);
		title.addActionListener(e -> save());
	}

	private void fill()
	{
		title.setText(original.getTitle() == null ? "" : original.getTitle());
		kind.setSelectedItem(original.getKind());
		goal.setValue(Math.max(1, original.getKind() == TaskKind.COUNTER ? original.getGoal() : 10));
		progress.setValue(original.getProgress());
		StringBuilder sb = new StringBuilder();
		original.getSubtasks().forEach(s -> sb.append(s.getTitle())
			.append(s.getNote() == null || s.getNote().isEmpty() ? "" : " | " + s.getNote()).append('\n'));
		steps.setText(sb.toString().trim());
		inOrder.setSelected(original.isInOrder());
		if (original.getGroup() != null)
		{
			group.setSelectedItem(original.getGroup());
		}
		repeat.setSelectedItem(original.getRepeat());
		repeatMinutes.setValue(Math.max(1, original.getRepeatMinutes()));
		long now = System.currentTimeMillis();
		if (!original.isDone() && original.getReadyAt() > now)
		{
			timerMinutes.setValue((int) Math.ceil((original.getReadyAt() - now) / 60_000.0));
		}
		notes.setText(original.getNotes() == null ? "" : original.getNotes());
		tracked.fill(original);
		original.getItems().forEach(i -> items.add(i.copy()));
		itemMode.setSelectedItem(original.getItemMode());
		countVariants.setSelected(original.isCountVariants());
		renderItems();
	}

	private void buildItemFields()
	{
		itemFields.setOpaque(false);
		itemFields.setLayout(new BoxLayout(itemFields, BoxLayout.Y_AXIS));
		itemMode.setToolTipText("<html>Have in total: inventory + equipment + bank.<br>"
			+ "Get more from now: counts what you gain after adding the task.</html>");
		itemFields.add(field("Count", itemMode));
		countVariants.setOpaque(false);
		countVariants.setFont(FontManager.getRunescapeSmallFont());
		countVariants.setToolTipText("e.g. Prayer potion(4) and (3) count as the same item");
		itemFields.add(left(countVariants));

		itemList.setOpaque(false);
		itemList.setLayout(new BoxLayout(itemList, BoxLayout.Y_AXIS));
		itemList.setAlignmentX(LEFT_ALIGNMENT);
		itemFields.add(itemList);

		itemQuery.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				searchDelay.restart();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				searchDelay.restart();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				searchDelay.restart();
			}
		});
		itemQuery.setToolTipText("Type part of an item name, or shift + right-click an item in game");
		itemFields.add(field("Add item", itemQuery));
		itemResults.setOpaque(false);
		itemResults.setLayout(new BoxLayout(itemResults, BoxLayout.Y_AXIS));
		// results scroll on their own (about 7 rows) so the form below doesn't jump around
		resultsScroll = new JScrollPane(itemResults)
		{
			@Override
			public Dimension getPreferredSize()
			{
				Dimension d = itemResults.getPreferredSize();
				return new Dimension(10, Math.min(d.height + 2, 240));
			}
		};
		resultsScroll.setBorder(BorderFactory.createEmptyBorder());
		resultsScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
		resultsScroll.getVerticalScrollBar().setUnitIncrement(16);
		resultsScroll.setVisible(false);
		itemFields.add(left(resultsScroll));
	}

	/** Adds an item line (or raises its amount if it's already there). Used by the search and the game menu. */
	/** Turns the form into the editor of a checklist step's task (no list, repeat or timer). */
	void asStepEditor(String parentTitle, java.util.function.Consumer<Task> saver)
	{
		stepSaver = saver;
		heading.setText("<html>Track a step of " + TaskRow.escape(parentTitle) + "</html>");
		groupField.setVisible(false);
		repeatField.setVisible(false);
		repeatMinutesField.setVisible(false);
		timerField.setVisible(false);
		tracked.hideRequirementsOption();
		revalidate();
	}

	void setFinishedQuests(java.util.Set<net.runelite.api.Quest> finished)
	{
		// editing an existing quest task keeps its quest even if it's finished
		tracked.setFinishedQuests(finished, !isNew || original.getTarget() != null);
	}

	void setNpc(String name)
	{
		kind.setSelectedItem(TaskKind.NPC_KILLS);
		tracked.setNpc(name);
	}

	void addItem(int itemId, String name, int amount)
	{
		kind.setSelectedItem(TaskKind.ITEMS);
		for (ItemGoal g : items)
		{
			if (g.getItemId() == itemId)
			{
				renderItems();
				return;
			}
		}
		ItemGoal g = new ItemGoal();
		g.setItemId(itemId);
		g.setName(name);
		g.setGoal(Math.max(1, amount));
		items.add(g);
		renderItems();
	}

	boolean isItemTask()
	{
		return kind.getSelectedItem() == TaskKind.ITEMS;
	}

	private void renderItems()
	{
		itemList.removeAll();
		for (ItemGoal g : items)
		{
			JPanel row = new JPanel(new BorderLayout(4, 0));
			row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			row.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
			JLabel icon = new JLabel();
			itemManager.getImage(g.getItemId()).addTo(icon);
			row.add(icon, BorderLayout.WEST);
			JLabel name = new JLabel("<html>" + TaskRow.escape(g.getName()) + "</html>");
			name.setFont(FontManager.getRunescapeSmallFont());
			row.add(name, BorderLayout.CENTER);

			JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 4));
			east.setOpaque(false);
			JSpinner amount = new JSpinner(new SpinnerNumberModel(g.getGoal(), 1, Integer.MAX_VALUE, 1));
			amount.setPreferredSize(new Dimension(64, 22));
			amount.addChangeListener(e -> g.setGoal((Integer) amount.getValue()));
			east.add(amount);
			JButton remove = new JButton("x");
			remove.setToolTipText("Remove");
			remove.setMargin(new java.awt.Insets(0, 4, 0, 4));
			remove.addActionListener(e ->
			{
				items.remove(g);
				renderItems();
			});
			east.add(remove);
			row.add(east, BorderLayout.EAST);
			itemList.add(left(row));
			itemList.add(Box.createVerticalStrut(2));
		}
		revalidate();
		repaint();
	}

	private void showResults(List<ItemSearch.Result> results)
	{
		itemResults.removeAll();
		for (ItemSearch.Result r : results)
		{
			JPanel row = new JPanel(new BorderLayout(4, 0));
			row.setBackground(ColorScheme.DARK_GRAY_COLOR);
			row.setBorder(BorderFactory.createEmptyBorder(1, 2, 1, 2));
			row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			JLabel icon = new JLabel();
			itemManager.getImage(r.getId()).addTo(icon);
			row.add(icon, BorderLayout.WEST);
			JLabel name = new JLabel("<html>" + TaskRow.escape(r.getName()) + "</html>");
			name.setFont(FontManager.getRunescapeSmallFont());
			row.add(name, BorderLayout.CENTER);
			row.setToolTipText("Add " + r.getName() + " (item " + r.getId() + ")");
			row.addMouseListener(new MouseAdapter()
			{
				@Override
				public void mouseClicked(MouseEvent e)
				{
					addItem(r.getId(), r.getName(), 1);
					itemQuery.setText("");
					showResults(List.of());
				}

				@Override
				public void mouseEntered(MouseEvent e)
				{
					row.setBackground(ColorScheme.DARK_GRAY_HOVER_COLOR);
				}

				@Override
				public void mouseExited(MouseEvent e)
				{
					row.setBackground(ColorScheme.DARK_GRAY_COLOR);
				}
			});
			itemResults.add(left(row));
		}
		if (results.isEmpty() && itemQuery.getText().trim().length() >= 2)
		{
			JLabel none = new JLabel("No items found");
			none.setFont(FontManager.getRunescapeSmallFont());
			itemResults.add(left(none));
		}
		resultsScroll.setVisible(itemResults.getComponentCount() > 0);
		resultsScroll.getVerticalScrollBar().setValue(0);
		revalidate();
		repaint();
	}

	/** Blocks Repeat for goals that stay reached (skill levels, quests, total kill counts, diaries). */
	private void updateRepeatAllowed()
	{
		Task probe = original.copy();
		probe.setKind((TaskKind) kind.getSelectedItem());
		tracked.apply(probe);
		boolean allowed = TaskRules.canRepeat(probe);
		if (!allowed)
		{
			repeat.setSelectedItem(Repeat.NONE);
		}
		repeat.setEnabled(allowed);
		repeat.setToolTipText(allowed ? null : TaskRules.whyNoRepeat(probe));
	}

	private void updateVisibility()
	{
		TaskKind k = (TaskKind) kind.getSelectedItem();
		counterFields.setVisible(k == TaskKind.COUNTER);
		checklistFields.setVisible(k == TaskKind.CHECKLIST);
		itemFields.setVisible(k == TaskKind.ITEMS);
		tracked.showFor(k);
		updateRepeatAllowed();
		repeatMinutesField.setVisible(stepSaver == null && repeat.getSelectedItem() == Repeat.INTERVAL);
		revalidate();
		repaint();
	}

	private void save()
	{
		String t = title.getText().trim();
		TaskKind k = (TaskKind) kind.getSelectedItem();
		if (k == TaskKind.ITEMS && items.isEmpty())
		{
			JOptionPane.showMessageDialog(this, "Add at least one item.");
			return;
		}
		Task out = original.copy();
		out.setKind(k);
		String error = tracked.apply(out);
		if (error != null)
		{
			JOptionPane.showMessageDialog(this, error);
			return;
		}
		if (t.isEmpty() && k.isTracked() && k != TaskKind.ITEMS)
		{
			t = TaskText.defaultTitle(out);
		}
		if (t.isEmpty() && k == TaskKind.ITEMS)
		{
			t = items.size() == 1 ? items.get(0).getGoal() + " x " + items.get(0).getName() : "Items (" + items.size() + ")";
		}
		if (t.isEmpty())
		{
			JOptionPane.showMessageDialog(this, "Give the task a title.");
			return;
		}

		out.setTitle(t);
		out.setKind(k);
		out.setNotes(notes.getText().trim());
		out.setGroup((String) group.getSelectedItem());
		out.setRepeat((Repeat) repeat.getSelectedItem());
		out.setRepeatMinutes((Integer) repeatMinutes.getValue());
		if (k == TaskKind.COUNTER)
		{
			out.setGoal((Integer) goal.getValue());
			out.setProgress((Integer) progress.getValue());
		}

		// keep the ticks (and tracked tasks, game checks) of steps whose text didn't change
		// (steps with the same name are matched in order)
		Map<String, java.util.Deque<Subtask>> before = new HashMap<>();
		original.getSubtasks().forEach(s -> before.computeIfAbsent(s.getTitle(), x -> new java.util.ArrayDeque<>()).add(s));
		List<Subtask> subs = new ArrayList<>();
		if (k == TaskKind.CHECKLIST)
		{
			for (String line : steps.getText().split("\n"))
			{
				// "Step title | note"
				int bar = line.indexOf('|');
				String s = (bar >= 0 ? line.substring(0, bar) : line).trim();
				String note = bar >= 0 ? line.substring(bar + 1).trim() : "";
				if (!s.isEmpty())
				{
					java.util.Deque<Subtask> same = before.get(s);
					Subtask prev = same == null ? null : same.poll();
					Subtask sub = new Subtask(s, prev != null && prev.isDone(), note.isEmpty() ? null : note,
						prev != null && prev.getTask() != null ? prev.getTask().copy() : null);
					sub.setDoneAt(sub.isDone() ? prev.getDoneAt() : 0);
					sub.setCheck(prev == null ? null : prev.getCheck());
					subs.add(sub);
				}
			}
			if (subs.isEmpty())
			{
				JOptionPane.showMessageDialog(this, "A checklist needs at least one step.");
				return;
			}
		}
		out.setSubtasks(subs);
		out.setInOrder(k == TaskKind.CHECKLIST && inOrder.isSelected());
		out.setItems(new ArrayList<>());
		if (k == TaskKind.ITEMS)
		{
			items.forEach(g -> out.getItems().add(g.copy()));
		}
		out.setItemMode((ItemMode) itemMode.getSelectedItem());
		out.setCountVariants(countVariants.isSelected());

		int minutes = (Integer) timerMinutes.getValue();
		long now = System.currentTimeMillis();
		if (!out.isDone())
		{
			long oldMinutes = original.getReadyAt() > now ? (long) Math.ceil((original.getReadyAt() - now) / 60_000.0) : 0;
			if (minutes == 0)
			{
				out.setReadyAt(original.getReadyAt() > 0 && original.getReadyAt() <= now ? original.getReadyAt() : 0);
			}
			else if (minutes != oldMinutes)
			{
				out.setReadyAt(now + minutes * 60_000L);
			}
		}

		if (stepSaver != null)
		{
			out.setRepeat(Repeat.NONE);
			out.setReadyAt(0);
			stepSaver.accept(out);
			onClose.run();
			return;
		}
		if (!TaskRules.canRepeat(out))
		{
			out.setRepeat(Repeat.NONE);
		}
		net.runelite.api.Quest withReqs = tracked.questWithRequirements(isNew);
		if (withReqs != null)
		{
			planner.addWithRequirements(withReqs, msg -> JOptionPane.showMessageDialog(getParent(), msg));
		}
		else if (isNew)
		{
			store.addTask(out);
		}
		else
		{
			store.updateTask(out);
		}
		onClose.run();
	}

	static JPanel field(String label, JComponent input)
	{
		JPanel p = new JPanel(new BorderLayout(0, 2));
		p.setOpaque(false);
		p.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
		JLabel l = new JLabel(label);
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		p.add(l, BorderLayout.NORTH);
		p.add(input, BorderLayout.CENTER);
		return left(p);
	}

	void stopTimers()
	{
		searchDelay.stop();
	}

	/**
	 * Left-aligns for the BoxLayout. No fixed maximum size: sections like the item list grow, and the
	 * form always gets its preferred height inside the panel's scroll pane, so nothing is stretched.
	 */
	private static <T extends JComponent> T left(T c)
	{
		c.setAlignmentX(Component.LEFT_ALIGNMENT);
		return c;
	}
}
