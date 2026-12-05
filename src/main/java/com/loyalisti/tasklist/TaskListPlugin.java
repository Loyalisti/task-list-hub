package com.loyalisti.tasklist;

import com.google.inject.Provides;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.ui.TaskListPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.KeyCode;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.client.Notifier;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.hiscore.HiscoreSkill;
import net.runelite.client.hiscore.HiscoreSkillType;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.timetracking.TimeTrackingPlugin;
import net.runelite.client.plugins.timetracking.farming.FarmingContractManager;
import net.runelite.client.plugins.xptracker.XpTrackerPlugin;
import net.runelite.client.plugins.xptracker.XpTrackerService;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.Text;

@Slf4j
@PluginDependency(XpTrackerPlugin.class)
@PluginDescriptor(
	name = "Task List",
	description = "Plan and track your to-dos with automatic progress",
	tags = {"todo", "goals", "slayer", "farming", "checklist"}
)
public class TaskListPlugin extends Plugin implements TaskStore.Listener
{
	@Inject
	private Client client;

	@Inject
	private TaskListConfig config;

	@Inject
	private TaskStore store;

	@Inject
	private TaskOverlay overlay;

	@Inject
	private ItemTracker itemTracker;

	@Inject
	private ItemSearch itemSearch;

	@Inject
	private SlayerTracker slayerTracker;

	@Inject
	private SkillTracker skillTracker;

	@Inject
	private QuestTracker questTracker;

	@Inject
	private KillTracker killTracker;

	@Inject
	private ConfigManager configManager;

	@Inject
	private AccountTracker accountTracker;

	@Inject
	private RunTracker runTracker;

	@Inject
	private XpTrackerService xpTrackerService;

	@Inject
	private QuestPlanner questPlanner;

	@Inject
	private DiaryPlanner diaryPlanner;

	@Inject
	private ContractTracker contractTracker;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private RunMapMarkers runMapMarkers;

	@Inject
	private ItemManager itemManager;

	@Inject
	private EventBus eventBus;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private Notifier notifier;

	private TaskListPanel panel;
	private NavigationButton navButton;

	@Override
	protected void startUp()
	{
		panel = new TaskListPanel(store, itemManager, itemSearch, itemTracker, questPlanner, diaryPlanner, this::knownBosses);
		navButton = NavigationButton.builder()
			.tooltip("Task List")
			.icon(icon())
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		overlayManager.add(overlay);

		store.addListener(this);
		store.load();
		itemTracker.load();
		slayerTracker.reset();
		skillTracker.reset();
		skillTracker.setXpTracker(xpTrackerService);
		contractTracker.setContractManager(this::farmingContractManager);
		eventBus.register(itemTracker);
		eventBus.register(accountTracker);
		eventBus.register(contractTracker);
		eventBus.register(runTracker);
		eventBus.register(slayerTracker);
		eventBus.register(skillTracker);
		eventBus.register(questTracker);
		eventBus.register(killTracker);
		panel.start();
	}

	@Override
	protected void shutDown()
	{
		store.flush();
		itemTracker.flush();
		runMapMarkers.clear();
		eventBus.unregister(itemTracker);
		eventBus.unregister(accountTracker);
		eventBus.unregister(contractTracker);
		eventBus.unregister(runTracker);
		eventBus.unregister(slayerTracker);
		eventBus.unregister(skillTracker);
		eventBus.unregister(questTracker);
		eventBus.unregister(killTracker);
		store.removeListener(this);
		panel.stop();
		overlayManager.remove(overlay);
		clientToolbar.removeNavigation(navButton);
		panel = null;
		navButton = null;
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged e)
	{
		store.load();
		itemTracker.load();
		slayerTracker.reset();
	}

	/** The Time Tracking plugin's contract tracker (patch status), or null if that plugin isn't running. */
	private FarmingContractManager farmingContractManager()
	{
		for (Plugin p : pluginManager.getPlugins())
		{
			if (p instanceof TimeTrackingPlugin && pluginManager.isPluginActive(p) && p.getInjector() != null)
			{
				return p.getInjector().getInstance(FarmingContractManager.class);
			}
		}
		return null;
	}

	/** Bosses with a kill count stored by the Chat Commands plugin on this account, then all hiscore bosses. */
	private List<String> knownBosses()
	{
		String profile = configManager.getRSProfileKey();
		if (profile == null)
		{
			return List.of();
		}
		List<String> names = configManager.getRSProfileConfigurationKeys(KillTracker.KILLCOUNT_GROUP, profile, "").stream()
			.sorted()
			.collect(Collectors.toList());
		// then every boss on the hiscores (RuneLite's list), for bosses not killed yet on this account
		for (HiscoreSkill h : HiscoreSkill.values())
		{
			String key = h.getName().toLowerCase();
			if (h.getType() == HiscoreSkillType.BOSS && !names.contains(key))
			{
				names.add(key);
			}
		}
		return names;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (TaskListConfig.GROUP.equals(e.getGroup()))
		{
			overlay.markStale();
			runMapMarkers.update();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		// write pending progress when logging out / hopping
		if (e.getGameState() == GameState.LOGIN_SCREEN || e.getGameState() == GameState.HOPPING)
		{
			store.flush();
			itemTracker.flush();
		}
	}

	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded e)
	{
		// cheapest check first: this runs for every menu entry the client adds
		if (!"Examine".equals(e.getOption()))
		{
			return;
		}
		TaskListConfig.MenuOption mode = config.itemMenuOption();
		if (mode == TaskListConfig.MenuOption.OFF
			|| (mode == TaskListConfig.MenuOption.SHIFT && !client.isKeyPressed(KeyCode.KC_SHIFT)))
		{
			return;
		}
		MenuEntry examine = e.getMenuEntry();
		NPC npc = examine.getNpc();
		if (npc != null && npc.getName() != null && store.isLoaded())
		{
			String npcName = Text.removeTags(npc.getName());
			client.getMenu().createMenuEntry(1)
				.setOption("Add to task list")
				.setTarget(e.getTarget())
				.setType(MenuAction.RUNELITE)
				.onClick(me -> SwingUtilities.invokeLater(() ->
				{
					clientToolbar.openPanel(navButton);
					panel.addNpcFromGame(npcName);
				}));
			return;
		}
		int itemId = examine.getItemId();
		if (itemId <= 0 || examine.getWidget() == null || !store.isLoaded())
		{
			return;
		}
		// index 1 = just above "Cancel": never the left-click option. Only opens our panel, nothing goes to the server.
		client.getMenu().createMenuEntry(1)
			.setOption("Add to task list")
			.setTarget(e.getTarget())
			.setType(MenuAction.RUNELITE)
			.onClick(me ->
			{
				int id = itemManager.canonicalize(itemId);
				String name = itemManager.getItemComposition(id).getName();
				SwingUtilities.invokeLater(() ->
				{
					clientToolbar.openPanel(navButton);
					panel.addItemFromGame(id, name, 1);
				});
			});
	}

	// ---- TaskStore.Listener ----

	@Override
	public void changed()
	{
		overlay.markStale();
		runMapMarkers.update();
		if (panel != null)
		{
			panel.refresh();
		}
	}

	@Override
	public void completed(Task task)
	{
		chat("Task done: ", TaskText.title(task));
	}

	@Override
	public void ready(Task task, boolean returned)
	{
		String text = returned ? "Task is back: " : "Task is ready: ";
		chat(text, TaskText.title(task));
		notifier.notify(config.notifyReady(), text + TaskText.title(task));
	}

	private void chat(String prefix, String title)
	{
		if (!config.chatMessages() || client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		String message = new ChatMessageBuilder()
			.append(ChatColorType.HIGHLIGHT)
			.append(prefix)
			.append(ChatColorType.NORMAL)
			.append(title)
			.build();
		chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.GAMEMESSAGE)
			.runeLiteFormattedMessage(message)
			.build());
	}

	/** Toolbar icon: a small checklist, drawn instead of shipping a PNG. */
	private static BufferedImage icon()
	{
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(0xC8C8C8));
		g.fillRoundRect(2, 1, 12, 14, 3, 3);
		g.setColor(new Color(0x3A3A3A));
		g.fillRect(7, 4, 5, 1);
		g.fillRect(7, 8, 5, 1);
		g.fillRect(7, 12, 5, 1);
		g.setColor(new Color(0x2E7D32));
		g.setStroke(new BasicStroke(1.4f));
		g.drawLine(3, 4, 4, 5);
		g.drawLine(4, 5, 6, 3);
		g.drawLine(3, 8, 4, 9);
		g.drawLine(4, 9, 6, 7);
		g.setColor(new Color(0x3A3A3A));
		g.drawRect(3, 11, 2, 2);
		g.dispose();
		return img;
	}

	@Provides
	TaskListConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(TaskListConfig.class);
	}
}
