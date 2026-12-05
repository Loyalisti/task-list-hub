package com.loyalisti.tasklist;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemVariationMapping;

/**
 * Counts items in inventory + equipment + bank. The bank is only readable while it's loaded, so its
 * last seen contents are kept in the RuneScape-profile config. Counting happens once per game tick
 * after a container changed, so a bank withdrawal (bank down, inventory up in the same tick) never
 * looks like a gain.
 */
@Slf4j
@Singleton
public class ItemTracker
{
	static final String KEY_BANK = "bank";

	private final Client client;
	private final ItemManager itemManager;
	private final ConfigManager configManager;
	private final Gson gson;
	private final TaskStore store;

	/** canonical item id → quantity of the last seen bank; null = never seen on this account. */
	private Map<Integer, Integer> bank;
	private String profileKey;
	private long lastBankSave;
	private static final long BANK_SAVE_INTERVAL_MS = 5_000;
	private boolean dirty;
	private boolean bankDirty;
	private boolean bankJustLoaded;

	/** Totals by canonical id and by variation base id; replaced as a whole, read from any thread. */
	private volatile Map<Integer, Integer> byId = Collections.emptyMap();
	private volatile Map<Integer, Integer> byBase = Collections.emptyMap();
	private volatile boolean counting;

	@Inject
	ItemTracker(Client client, ItemManager itemManager, ConfigManager configManager, Gson gson, TaskStore store)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.configManager = configManager;
		this.gson = gson;
		this.store = store;
	}

	/** Loads the bank cache of the current profile; call on startup and profile change. */
	public void load()
	{
		flush();
		bank = null;
		profileKey = configManager.getRSProfileKey();
		if (profileKey != null)
		{
			String json = configManager.getConfiguration(TaskListConfig.GROUP, profileKey, KEY_BANK);
			if (json != null)
			{
				try
				{
					int[][] pairs = gson.fromJson(json, int[][].class);
					bank = new HashMap<>();
					for (int[] p : pairs)
					{
						bank.put(p[0], p[1]);
					}
				}
				catch (JsonParseException | ArrayIndexOutOfBoundsException e)
				{
					log.debug("Unreadable bank cache", e);
				}
			}
		}
		counting = false;
		dirty = true;
	}

	public boolean isBankKnown()
	{
		return bank != null;
	}

	/** Current amount of an item; -1 while nothing has been counted yet (logged out). Client thread only. */
	public int count(int itemId, boolean variants)
	{
		if (!counting)
		{
			return -1;
		}
		int canon = itemManager.canonicalize(itemId);
		Map<Integer, Integer> m = variants ? byBase : byId;
		return m.getOrDefault(variants ? ItemVariationMapping.map(canon) : canon, 0);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (e.getGameState() != GameState.LOGGED_IN)
		{
			// until the inventory is loaded again, counts would be too low
			counting = false;
		}
		dirty = true;
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged e)
	{
		int id = e.getContainerId();
		if (id == InventoryID.BANK)
		{
			Map<Integer, Integer> b = new HashMap<>();
			for (Item item : e.getItemContainer().getItems())
			{
				if (item.getId() > 0 && item.getQuantity() > 0)
				{
					// canonical once here, not on every recount
					b.merge(itemManager.canonicalize(item.getId()), item.getQuantity(), Integer::sum);
				}
			}
			bankJustLoaded |= bank == null;
			bank = b;
			bankDirty = true;
			dirty = true;
		}
		else if (id == InventoryID.INV || id == InventoryID.WORN)
		{
			dirty = true;
		}
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		if (bankDirty && System.currentTimeMillis() - lastBankSave >= BANK_SAVE_INTERVAL_MS)
		{
			flush();
		}
		if (!dirty && !store.hasUncountedItems())
		{
			return;
		}
		ItemContainer inv = client.getItemContainer(InventoryID.INV);
		if (inv == null)
		{
			return;
		}
		dirty = false;

		Map<Integer, Integer> ids = new HashMap<>();
		addAll(ids, inv.getItems());
		ItemContainer worn = client.getItemContainer(InventoryID.WORN);
		if (worn != null)
		{
			addAll(ids, worn.getItems());
		}
		if (bank != null)
		{
			bank.forEach((id, qty) -> ids.merge(id, qty, Integer::sum));
		}
		Map<Integer, Integer> bases = new HashMap<>();
		ids.forEach((id, qty) -> bases.merge(ItemVariationMapping.map(id), qty, Integer::sum));
		byId = ids;
		byBase = bases;
		counting = true;

		boolean justLoaded = bankJustLoaded;
		bankJustLoaded = false;
		store.updateItemCounts(this, justLoaded);
	}

	private void addAll(Map<Integer, Integer> into, Item[] items)
	{
		for (Item item : items)
		{
			if (item.getId() > 0 && item.getQuantity() > 0)
			{
				into.merge(itemManager.canonicalize(item.getId()), item.getQuantity(), Integer::sum);
			}
		}
	}

	/** Writes a changed bank cache now (shutdown, profile switch); otherwise at most every 5 s. */
	public void flush()
	{
		if (!bankDirty)
		{
			return;
		}
		bankDirty = false;
		if (bank == null || profileKey == null)
		{
			return;
		}
		lastBankSave = System.currentTimeMillis();
		int[][] pairs = new int[bank.size()][];
		int i = 0;
		for (Map.Entry<Integer, Integer> en : bank.entrySet())
		{
			pairs[i++] = new int[]{en.getKey(), en.getValue()};
		}
		configManager.setConfiguration(TaskListConfig.GROUP, profileKey, KEY_BANK, gson.toJson(pairs));
	}
}
