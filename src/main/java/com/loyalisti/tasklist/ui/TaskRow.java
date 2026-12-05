package com.loyalisti.tasklist.ui;

import com.loyalisti.tasklist.TaskStore;
import com.loyalisti.tasklist.TaskText;
import com.loyalisti.tasklist.model.ItemGoal;
import com.loyalisti.tasklist.model.ItemMode;
import com.loyalisti.tasklist.model.Resets;
import com.loyalisti.tasklist.model.Subtask;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.components.ProgressBar;

/** One task in the sidebar list (open or finished). */
class TaskRow extends JPanel
{
	static final Color READY_COLOR = new Color(0x4CAF50);
	static final Color TIMER_COLOR = new Color(0xFFB74D);

	private final Task task;
	private final TaskStore store;
	private final TaskListPanel panel;
	private final JLabel timerLabel = new JLabel();

	TaskRow(Task task, boolean current, boolean expanded, TaskStore store, TaskListPanel panel)
	{
		this.task = task;
		this.store = store;
		this.panel = panel;

		setLayout(new BorderLayout(4, 0));
		setBackground(current && !task.isDone() ? ColorScheme.DARK_GRAY_HOVER_COLOR : ColorScheme.DARKER_GRAY_COLOR);
		setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 6));

		JCheckBox check = new JCheckBox();
		check.setSelected(task.isDone());
		check.setOpaque(false);
		check.setToolTipText(task.isDone() ? "Put back into the list" : "Mark done");
		check.addActionListener(e -> store.toggle(task.getId()));
		JPanel west = new JPanel(new BorderLayout());
		west.setOpaque(false);
		west.add(check, BorderLayout.NORTH);
		add(west, BorderLayout.WEST);

		JPanel body = new JPanel();
		body.setOpaque(false);
		body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

		JPanel top = new JPanel(new BorderLayout(4, 0));
		top.setOpaque(false);
		JLabel title = new JLabel(titleHtml(current));
		title.setFont(FontManager.getRunescapeSmallFont());
		title.setForeground(task.isDone() ? ColorScheme.LIGHT_GRAY_COLOR.darker() : Color.WHITE);
		title.setToolTipText(tooltip());
		top.add(title, BorderLayout.CENTER);
		timerLabel.setFont(FontManager.getRunescapeSmallFont());
		top.add(timerLabel, BorderLayout.EAST);
		top.setAlignmentX(LEFT_ALIGNMENT);
		body.add(top);
		updateTimer();

		String detail = TaskText.detail(task);
		if (detail != null && !task.isDone())
		{
			body.add(smallLine(detail));
		}
		if (!task.isDone() && task.getKind() != TaskKind.CHECK && task.effectiveGoal() > 0)
		{
			body.add(progressLine());
		}
		else if (!task.isDone() && TaskText.progress(task) != null)
		{
			body.add(smallLine(TaskText.progress(task)));
		}

		if (!task.isDone() && task.getKind() == TaskKind.ITEMS && expanded)
		{
			for (ItemGoal g : task.getItems())
			{
				body.add(itemLine(g));
			}
			if (!panel.isBankKnown())
			{
				JLabel hint = new JLabel("<html>Open your bank once to count banked items.</html>");
				hint.setFont(FontManager.getRunescapeSmallFont());
				hint.setForeground(TIMER_COLOR);
				hint.setAlignmentX(LEFT_ALIGNMENT);
				body.add(hint);
			}
		}

		if (!task.isDone() && task.getKind() == TaskKind.CHECKLIST && expanded)
		{
			List<Subtask> subs = task.getSubtasks();
			for (int i = 0; i < subs.size(); i++)
			{
				body.add(subtaskLine(subs.get(i), i));
			}
		}
		add(body, BorderLayout.CENTER);

		MouseAdapter mouse = new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (e.isPopupTrigger())
				{
					showMenu(e);
				}
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				if (e.isPopupTrigger())
				{
					showMenu(e);
				}
			}

			@Override
			public void mouseClicked(MouseEvent e)
			{
				if (!SwingUtilities.isLeftMouseButton(e))
				{
					return;
				}
				if (e.getClickCount() == 2)
				{
					panel.openEditor(task);
				}
				else if ((task.getKind() == TaskKind.CHECKLIST || task.getKind() == TaskKind.ITEMS) && !task.isDone())
				{
					panel.toggleExpanded(task.getId());
				}
			}
		};
		addMouseListener(mouse);
		title.addMouseListener(mouse);
		top.addMouseListener(mouse);
	}

	private String titleHtml(boolean current)
	{
		String t = escape(TaskText.title(task));
		if (task.isDone())
		{
			t = "<s>" + t + "</s>";
		}
		if (current && !task.isDone())
		{
			t = "<font color='#FFD54F'>&#9733;</font> " + t;
		}
		if (task.getKind() == TaskKind.CHECKLIST && !task.isDone())
		{
			t += " <font color='#9E9E9E'>" + task.effectiveProgress() + "/" + task.effectiveGoal() + "</font>";
		}
		if (task.getKind() == TaskKind.ITEMS && !task.isDone() && task.getItems().size() > 1)
		{
			long ok = task.getItems().stream().filter(g -> g.progress(task.getItemMode()) >= g.getGoal()).count();
			t += " <font color='#9E9E9E'>" + ok + "/" + task.getItems().size() + " items</font>";
		}
		return "<html>" + t + "</html>";
	}

	private String tooltip()
	{
		StringBuilder sb = new StringBuilder("<html>").append(escape(TaskText.title(task)));
		if (task.getNotes() != null && !task.getNotes().isEmpty())
		{
			sb.append("<br>").append(escape(task.getNotes()).replace("\n", "<br>"));
		}
		if (task.getKind() == TaskKind.CHECKLIST)
		{
			sb.append("<br><i>Click to show/hide steps</i>");
		}
		if (task.getKind() == TaskKind.ITEMS)
		{
			sb.append("<br>").append(task.getItemMode().getLabel())
				.append(task.getItemMode() == ItemMode.HAVE ? " (inventory, equipment, bank)" : "")
				.append("<br><i>Click to show/hide items</i>");
		}
		return sb.append("<br><i>Double-click to edit, right-click for more</i></html>").toString();
	}

	private JPanel progressLine()
	{
		JPanel line = new JPanel(new BorderLayout(2, 0));
		line.setOpaque(false);
		line.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
		line.setAlignmentX(LEFT_ALIGNMENT);

		ProgressBar bar = new ProgressBar();
		bar.setMaximumValue(task.effectiveGoal());
		bar.setValue(task.effectiveProgress());
		bar.setForeground(new Color(0x2E7D32));
		bar.setBackground(ColorScheme.DARK_GRAY_COLOR);
		String label = TaskText.progress(task);
		bar.setCenterLabel(label != null ? label : task.effectiveProgress() + " / " + task.effectiveGoal());
		bar.setPreferredSize(new Dimension(80, 14));
		line.add(bar, BorderLayout.CENTER);

		if (task.getKind() == TaskKind.COUNTER)
		{
			JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 1, 0));
			buttons.setOpaque(false);
			buttons.add(smallButton("-", "Remove 1", () -> store.addProgress(task.getId(), -1)));
			buttons.add(smallButton("+", "Add 1", () -> store.addProgress(task.getId(), 1)));
			line.add(buttons, BorderLayout.EAST);
		}
		line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 18));
		return line;
	}

	private static JLabel smallLine(String text)
	{
		JLabel l = new JLabel("<html>" + escape(text) + "</html>");
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		l.setAlignmentX(LEFT_ALIGNMENT);
		return l;
	}

	private JPanel itemLine(ItemGoal g)
	{
		JPanel line = new JPanel(new BorderLayout(4, 0));
		line.setOpaque(false);
		line.setAlignmentX(LEFT_ALIGNMENT);
		JLabel icon = new JLabel();
		icon.setPreferredSize(new Dimension(36, 32));
		panel.getItemManager().getImage(g.getItemId()).addTo(icon);
		line.add(icon, BorderLayout.WEST);
		JLabel name = new JLabel("<html>" + escape(g.getName()) + "</html>");
		name.setFont(FontManager.getRunescapeSmallFont());
		line.add(name, BorderLayout.CENTER);
		int p = g.progress(task.getItemMode());
		JLabel count = new JLabel(g.isCounted() ? p + "/" + g.getGoal() : "?/" + g.getGoal());
		count.setFont(FontManager.getRunescapeSmallFont());
		count.setForeground(p >= g.getGoal() ? READY_COLOR : ColorScheme.LIGHT_GRAY_COLOR);
		line.add(count, BorderLayout.EAST);
		line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
		return line;
	}

	private JPanel subtaskLine(Subtask s, int index)
	{
		JPanel line = new JPanel(new BorderLayout());
		line.setOpaque(false);
		line.setAlignmentX(LEFT_ALIGNMENT);
		// fixed width so long steps ("Farming Guild: Herbs, Trees, ...") wrap inside the sidebar
		JCheckBox box = new JCheckBox("<html><body style='width:135px'>"
			+ (s.isDone() ? "<s>" + escape(s.getTitle()) + "</s>" : escape(s.getTitle())) + "</body></html>");
		box.setSelected(s.isDone());
		box.setOpaque(false);
		box.setFont(FontManager.getRunescapeSmallFont());
		box.setForeground(s.isDone() ? ColorScheme.LIGHT_GRAY_COLOR.darker() : ColorScheme.LIGHT_GRAY_COLOR);
		box.addActionListener(e -> store.toggleSubtask(task.getId(), index));
		StringBuilder tip = new StringBuilder("<html>");
		if (s.getNote() != null && !s.getNote().isEmpty())
		{
			tip.append(escape(s.getNote())).append("<br>");
		}
		Task sub = s.getTask();
		if (sub != null)
		{
			String full = TaskText.progress(sub);
			tip.append(escape(sub.getKind().getLabel())).append(full != null ? ": " + escape(full) : "").append("<br>");
			boolean waiting = task.isWaiting(s) && !s.isDone();
			JLabel progress = new JLabel(waiting ? "waits" : TaskText.shortProgress(sub));
			progress.setFont(FontManager.getRunescapeSmallFont());
			progress.setForeground(waiting ? ColorScheme.LIGHT_GRAY_COLOR.darker() : sub.isDone() ? READY_COLOR : TIMER_COLOR);
			if (waiting)
			{
				tip.append("<i>Starts counting when the steps before it are done.</i><br>");
			}
			line.add(progress, BorderLayout.EAST);
		}
		tip.append("<i>Right-click: ").append(sub == null ? "track this step" : "edit or stop tracking").append("</i></html>");
		box.setToolTipText(tip.toString());
		box.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (e.isPopupTrigger())
				{
					stepMenu(e, s, index);
				}
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				if (e.isPopupTrigger())
				{
					stepMenu(e, s, index);
				}
			}
		});
		line.add(box, BorderLayout.CENTER);
		return line;
	}

	private void stepMenu(MouseEvent e, Subtask s, int index)
	{
		JPopupMenu menu = new JPopupMenu();
		if (s.getTask() == null)
		{
			menu.add(item("Track this step...", () -> panel.openStepEditor(task, index, s)));
		}
		else
		{
			menu.add(item("Edit tracking...", () -> panel.openStepEditor(task, index, s)));
			menu.add(item("Stop tracking (plain step)", () -> store.setStepTask(task.getId(), index, null)));
		}
		menu.show(e.getComponent(), e.getX(), e.getY());
	}

	private static JButton smallButton(String text, String tip, Runnable action)
	{
		JButton b = new JButton(text);
		b.setToolTipText(tip);
		b.setFont(FontManager.getRunescapeSmallFont());
		b.setMargin(new java.awt.Insets(0, 4, 0, 4));
		b.setPreferredSize(new Dimension(20, 16));
		b.setFocusable(false);
		b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		b.addActionListener(e -> action.run());
		return b;
	}

	/** Refreshes the countdown text; called every second. */
	void updateTimer()
	{
		long now = System.currentTimeMillis();
		if (task.isDone())
		{
			if (task.getReadyAt() > 0)
			{
				timerLabel.setText("back in " + Resets.formatDuration(task.getReadyAt() - now));
				timerLabel.setForeground(TIMER_COLOR);
			}
			else
			{
				timerLabel.setText(new SimpleDateFormat("d MMM").format(new Date(task.getDoneAt())));
				timerLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR.darker());
			}
		}
		else if (task.getReadyAt() > 0)
		{
			boolean ready = now >= task.getReadyAt();
			timerLabel.setText(ready ? "Ready" : "⏱ " + Resets.formatDuration(task.getReadyAt() - now));
			timerLabel.setForeground(ready ? READY_COLOR : TIMER_COLOR);
		}
		else
		{
			timerLabel.setText("");
		}
	}

	private void showMenu(MouseEvent e)
	{
		JPopupMenu menu = new JPopupMenu();
		if (!task.isDone())
		{
			menu.add(item("Set as current task", () -> store.setCurrent(task.getId())));
		}
		menu.add(item("Edit", () -> panel.openEditor(task)));
		if (task.isDone())
		{
			menu.add(item("Put back into the list", () -> store.toggle(task.getId())));
		}
		else
		{
			if (task.getKind() == TaskKind.COUNTER)
			{
				menu.add(item("Add amount...", () ->
				{
					String s = JOptionPane.showInputDialog(panel, "Amount to add (negative removes):", "1");
					Integer n = parseInt(s);
					if (n != null)
					{
						store.addProgress(task.getId(), n);
					}
				}));
			}
			if (task.getKind() == TaskKind.CHECKLIST)
			{
				menu.add(item("Add tracked step...", () -> panel.openStepEditor(task, task.getSubtasks().size(), null)));
			}
			JMenu timer = new JMenu("Start timer");
			timer.add(item("15 minutes", () -> store.startTimer(task.getId(), 15 * 60_000L)));
			timer.add(item("30 minutes", () -> store.startTimer(task.getId(), 30 * 60_000L)));
			timer.add(item("50 minutes (birdhouses)", () -> store.startTimer(task.getId(), 50 * 60_000L)));
			timer.add(item("80 minutes (herbs)", () -> store.startTimer(task.getId(), 80 * 60_000L)));
			timer.add(item("Custom...", () ->
			{
				String s = JOptionPane.showInputDialog(panel, "Minutes until ready:", "60");
				Integer n = parseInt(s);
				if (n != null && n > 0)
				{
					store.startTimer(task.getId(), n * 60_000L);
				}
			}));
			menu.add(timer);
			if (task.getReadyAt() > 0)
			{
				menu.add(item("Clear timer", () -> store.clearTimer(task.getId())));
			}
			menu.addSeparator();
			menu.add(item("Move up", () -> store.moveTask(task.getId(), -1)));
			menu.add(item("Move down", () -> store.moveTask(task.getId(), 1)));
			JMenu move = new JMenu("Move to list");
			for (String g : store.getGroups())
			{
				if (!g.equals(task.getGroup()))
				{
					move.add(item(g, () -> store.moveToGroup(task.getId(), g)));
				}
			}
			move.setEnabled(move.getItemCount() > 0);
			menu.add(move);
		}
		menu.addSeparator();
		menu.add(item("Delete", () ->
		{
			int ok = JOptionPane.showConfirmDialog(panel, "Delete \"" + TaskText.title(task) + "\"?", "Delete task",
				JOptionPane.YES_NO_OPTION);
			if (ok == JOptionPane.YES_OPTION)
			{
				store.deleteTask(task.getId());
			}
		}));
		menu.show(e.getComponent(), e.getX(), e.getY());
	}

	static JMenuItem item(String text, Runnable action)
	{
		JMenuItem i = new JMenuItem(text);
		i.addActionListener(e -> action.run());
		return i;
	}

	static Integer parseInt(String s)
	{
		if (s == null)
		{
			return null;
		}
		try
		{
			return Integer.parseInt(s.trim());
		}
		catch (NumberFormatException e)
		{
			return null;
		}
	}

	static String escape(String s)
	{
		if (s == null)
		{
			return "";
		}
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
