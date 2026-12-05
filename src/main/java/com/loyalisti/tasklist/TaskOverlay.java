package com.loyalisti.tasklist;

import com.loyalisti.tasklist.model.ItemGoal;
import com.loyalisti.tasklist.model.Resets;
import com.loyalisti.tasklist.model.Subtask;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.ProgressBarComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/**
 * The current task in the game view. The components are built once per change ({@link #markStale})
 * and reused every frame; only the countdown line is recomputed, once per second.
 */
class TaskOverlay extends OverlayPanel
{
	private static final Color READY = new Color(0x4CAF50);
	private static final Color TIMER = new Color(0xFFB74D);
	private static final int MAX_ITEM_LINES = 10;
	private static final Color NOTE = new Color(0x90CAF9);

	private final TaskListConfig config;
	private final TaskStore store;

	private volatile boolean stale = true;
	private List<LayoutableRenderableEntity> before = List.of();
	private List<LayoutableRenderableEntity> after = List.of();
	private long readyAt;
	private LineComponent timerLine;
	private long timerSecond = -1;

	@Inject
	TaskOverlay(TaskListPlugin plugin, TaskListConfig config, TaskStore store)
	{
		super(plugin);
		this.config = config;
		this.store = store;
		setPosition(OverlayPosition.TOP_LEFT);
	}

	/** The tasks or the overlay settings changed; rebuilt on the next frame. Any thread. */
	void markStale()
	{
		stale = true;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showOverlay())
		{
			return null;
		}
		if (stale)
		{
			stale = false;
			rebuild();
		}
		if (before.isEmpty())
		{
			return null;
		}
		panelComponent.setPreferredSize(new Dimension(170, 0));
		panelComponent.getChildren().addAll(before);
		if (readyAt > 0)
		{
			panelComponent.getChildren().add(timerLine());
		}
		panelComponent.getChildren().addAll(after);
		return super.render(graphics);
	}

	private LineComponent timerLine()
	{
		long now = System.currentTimeMillis();
		long second = now / 1000;
		if (timerLine == null || second != timerSecond)
		{
			timerSecond = second;
			long left = readyAt - now;
			timerLine = LineComponent.builder()
				.left("Timer:")
				.right(left <= 0 ? "Ready" : Resets.formatDuration(left))
				.rightColor(left <= 0 ? READY : TIMER)
				.build();
		}
		return timerLine;
	}

	private void rebuild()
	{
		Task task = store.getCurrentTask();
		List<LayoutableRenderableEntity> top = new ArrayList<>();
		List<LayoutableRenderableEntity> bottom = new ArrayList<>();
		before = top;
		after = bottom;
		timerLine = null;
		readyAt = 0;
		if (task == null)
		{
			before = List.of();
			return;
		}
		readyAt = task.getReadyAt();

		top.add(TitleComponent.builder().text(TaskText.title(task)).color(Color.WHITE).build());
		String label = TaskText.progress(task);
		if (task.getKind() != TaskKind.CHECK && task.effectiveGoal() > 0)
		{
			ProgressBarComponent bar = new ProgressBarComponent();
			bar.setMaximum(task.effectiveGoal());
			bar.setValue(task.effectiveProgress());
			if (label != null)
			{
				bar.setLabelDisplayMode(ProgressBarComponent.LabelDisplayMode.TEXT_ONLY);
				bar.setCenterLabel(label);
			}
			else
			{
				bar.setLabelDisplayMode(ProgressBarComponent.LabelDisplayMode.FULL);
			}
			top.add(bar);
		}
		else if (label != null)
		{
			top.add(LineComponent.builder().left(label).build());
		}
		if (TaskText.detail(task) != null)
		{
			top.add(LineComponent.builder().left(TaskText.detail(task)).leftColor(Color.LIGHT_GRAY).build());
		}

		if (task.getKind() == TaskKind.ITEMS)
		{
			List<ItemGoal> items = task.getItems();
			int shown = Math.min(items.size(), MAX_ITEM_LINES);
			for (int i = 0; i < shown; i++)
			{
				ItemGoal g = items.get(i);
				int p = g.progress(task.getItemMode());
				top.add(LineComponent.builder()
					.left(g.getName())
					.right(g.isCounted() ? p + "/" + g.getGoal() : "?/" + g.getGoal())
					.rightColor(p >= g.getGoal() ? READY : Color.WHITE)
					.build());
			}
			if (items.size() > shown)
			{
				top.add(LineComponent.builder().left("+" + (items.size() - shown) + " more").leftColor(Color.LIGHT_GRAY).build());
			}
		}

		Subtask next = task.getKind() == TaskKind.CHECKLIST ? task.nextSubtask() : null;
		if (next != null)
		{
			top.add(LineComponent.builder().left("Next:").right(next.getTitle()).build());
			if (next.getTask() != null)
			{
				top.add(LineComponent.builder().left("").right(TaskText.shortProgress(next.getTask())).rightColor(TIMER).build());
			}
			if (next.getNote() != null && !next.getNote().isEmpty())
			{
				top.add(LineComponent.builder().left(next.getNote()).leftColor(NOTE).build());
			}
		}

		int n = config.overlayNextTasks();
		if (n > 0)
		{
			for (Task t : store.getOpenTasks())
			{
				if (n == 0)
				{
					break;
				}
				if (t.getId().equals(task.getId()))
				{
					continue;
				}
				n--;
				bottom.add(LineComponent.builder()
					.left("• " + TaskText.title(t))
					.leftColor(Color.LIGHT_GRAY)
					.right(t.getKind() == TaskKind.CHECK || t.getKind() == TaskKind.QUEST ? ""
						: t.getKind() == TaskKind.FARMING_CONTRACT ? String.valueOf(t.effectiveProgress())
						: t.effectiveProgress() + "/" + t.effectiveGoal())
					.build());
			}
		}
	}
}
