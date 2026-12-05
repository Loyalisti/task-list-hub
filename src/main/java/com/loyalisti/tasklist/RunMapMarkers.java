package com.loyalisti.tasklist;

import com.loyalisti.tasklist.data.FarmingData;
import com.loyalisti.tasklist.model.AutoTick;
import com.loyalisti.tasklist.model.Subtask;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;

/**
 * World map markers for the remaining steps of the current farming or birdhouse run. The next step
 * snaps to the map edge and jumps there when clicked.
 */
@Singleton
public class RunMapMarkers
{
	private static final BufferedImage NEXT = dot(new Color(0x4CAF50), 14);
	private static final BufferedImage LATER = dot(new Color(0xA5D6A7), 10);

	private final WorldMapPointManager worldMapPointManager;
	private final ClientThread clientThread;
	private final TaskStore store;
	private final TaskListConfig config;
	private final List<WorldMapPoint> points = new ArrayList<>();
	/** What the markers show now, to skip rebuilding when nothing relevant changed. */
	private String shown = "";

	@Inject
	RunMapMarkers(WorldMapPointManager worldMapPointManager, ClientThread clientThread, TaskStore store, TaskListConfig config)
	{
		this.worldMapPointManager = worldMapPointManager;
		this.clientThread = clientThread;
		this.store = store;
		this.config = config;
	}

	/** Called on task changes; cheap when the current run didn't change. Any thread. */
	public void update()
	{
		Task t = config.runMapMarkers() ? store.getCurrentTask() : null;
		List<WorldMapPoint> wanted = new ArrayList<>();
		StringBuilder key = new StringBuilder();
		if (t != null && t.getKind() == TaskKind.CHECKLIST && t.getAutoTick() != AutoTick.NONE)
		{
			boolean first = true;
			List<Subtask> steps = t.getSubtasks();
			for (int i = 0; i < steps.size(); i++)
			{
				Subtask s = steps.get(i);
				if (s.isDone())
				{
					continue;
				}
				WorldPoint p = pointOf(t.getAutoTick(), s.getTitle(), i);
				if (p == null)
				{
					continue;
				}
				key.append(s.getTitle()).append('|').append(s.getNote()).append('|');
				wanted.add(WorldMapPoint.builder()
					.worldPoint(p)
					.image(first ? NEXT : LATER)
					.name(s.getTitle())
					.tooltip((first ? "Next: " : "") + s.getTitle()
						+ (s.getNote() == null || s.getNote().isEmpty() ? "" : " - " + s.getNote()))
					.snapToEdge(first)
					.jumpOnClick(first)
					.build());
				first = false;
			}
		}
		String k = key.toString();
		if (k.equals(shown))
		{
			return;
		}
		shown = k;
		clientThread.invokeLater(() ->
		{
			points.forEach(worldMapPointManager::remove);
			points.clear();
			points.addAll(wanted);
			points.forEach(worldMapPointManager::add);
		});
	}

	public void clear()
	{
		shown = "";
		clientThread.invokeLater(() ->
		{
			points.forEach(worldMapPointManager::remove);
			points.clear();
		});
	}

	private static WorldPoint pointOf(AutoTick kind, String step, int index)
	{
		if (kind == AutoTick.HUNTER_XP)
		{
			int i = FarmingData.BIRDHOUSES.indexOf(step);
			return i >= 0 ? FarmingData.BIRDHOUSE_POINTS.get(i) : null;
		}
		FarmingData.Location l = FarmingData.ofStep(step);
		return l == null ? null : l.getPoint();
	}

	private static BufferedImage dot(Color color, int size)
	{
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(color);
		g.fillOval(1, 1, size - 2, size - 2);
		g.setColor(Color.BLACK);
		g.setStroke(new BasicStroke(1.2f));
		g.drawOval(1, 1, size - 2, size - 2);
		g.dispose();
		return img;
	}
}
