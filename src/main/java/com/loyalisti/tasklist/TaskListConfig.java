package com.loyalisti.tasklist;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Notification;
import net.runelite.client.config.Range;

@ConfigGroup(TaskListConfig.GROUP)
public interface TaskListConfig extends Config
{
	String GROUP = "task-list";

	enum MenuOption
	{
		OFF,
		SHIFT,
		ALWAYS
	}

	@ConfigItem(
		keyName = "itemMenuOption",
		name = "\"Add to task list\" option",
		description = "Right-click option on items (inventory, equipment, bank) and monsters that starts a task for them",
		position = 5
	)
	default MenuOption itemMenuOption()
	{
		return MenuOption.SHIFT;
	}

	@ConfigItem(
		keyName = "autoSlayerTask",
		name = "Add slayer tasks automatically",
		description = "Add a slayer task to the first list when you get a new assignment",
		position = 6
	)
	default boolean autoSlayerTask()
	{
		return true;
	}

	@ConfigItem(
		keyName = "runMapMarkers",
		name = "Run patches on world map",
		description = "Mark the remaining patches / bird houses of the current farming or birdhouse run on the world map",
		position = 7
	)
	default boolean runMapMarkers()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showOverlay",
		name = "Show current task",
		description = "Show the current task (marked with a star in the list) in an overlay",
		position = 1
	)
	default boolean showOverlay()
	{
		return true;
	}

	@ConfigItem(
		keyName = "overlayNextTasks",
		name = "Upcoming tasks in overlay",
		description = "How many of the following open tasks to list under the current task",
		position = 2
	)
	@Range(max = 5)
	default int overlayNextTasks()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "chatMessages",
		name = "Chat messages",
		description = "Game chat message when a task is finished or a timer runs out",
		position = 3
	)
	default boolean chatMessages()
	{
		return true;
	}

	@ConfigItem(
		keyName = "notifyReady",
		name = "Notify when ready",
		description = "Notification when a task's timer runs out or a repeating task comes back",
		position = 4
	)
	default Notification notifyReady()
	{
		return Notification.ON;
	}
}
