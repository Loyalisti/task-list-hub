package com.loyalisti.tasklist;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.SwingUtilities;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.ItemComposition;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemVariationMapping;

/**
 * Item name search over the game cache (all items, also untradeable ones), like the chatbox item
 * search of the core client. The name index is built once on the client thread.
 */
@Slf4j
@Singleton
public class ItemSearch
{
	private static final int MAX_RESULTS = 30;

	@Value
	public static class Result
	{
		int id;
		String name;
	}

	@Value
	private static class Entry
	{
		int id;
		String name;
		String lower;
	}

	private final Client client;
	private final ClientThread clientThread;
	private final ItemManager itemManager;
	private List<Entry> index;

	@Inject
	ItemSearch(Client client, ClientThread clientThread, ItemManager itemManager)
	{
		this.client = client;
		this.clientThread = clientThread;
		this.itemManager = itemManager;
	}

	/** Searches on the client thread and hands the results to {@code callback} on the Swing thread. */
	public void search(String query, Consumer<List<Result>> callback)
	{
		String q = query.trim().toLowerCase(Locale.ROOT);
		if (q.length() < 2)
		{
			callback.accept(List.of());
			return;
		}
		clientThread.invokeLater(() ->
		{
			if (client.getGameState().ordinal() < GameState.LOGIN_SCREEN.ordinal())
			{
				return false; // cache not ready yet, try again next tick
			}
			if (index == null)
			{
				index = buildIndex();
			}
			List<Result> results = index.stream()
				.filter(e -> e.lower.contains(q))
				.sorted(Comparator.comparingInt((Entry e) -> rank(e.lower, q)).thenComparingInt(e -> e.lower.length()))
				.limit(MAX_RESULTS)
				.map(e -> new Result(e.id, e.name))
				.collect(Collectors.toList());
			SwingUtilities.invokeLater(() -> callback.accept(results));
			return true;
		});
	}

	private static int rank(String name, String q)
	{
		return name.equals(q) ? 0 : name.startsWith(q) ? 1 : 2;
	}

	private List<Entry> buildIndex()
	{
		List<Entry> out = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (int id = 0; id < client.getItemCount(); id++)
		{
			ItemComposition c = itemManager.getItemComposition(id);
			String name = c.getName();
			if (name == null || name.isEmpty() || name.equalsIgnoreCase("null")
				|| c.getNote() != -1 || c.getPlaceholderTemplateId() != -1)
			{
				continue;
			}
			// one entry per name and variant family: "Prayer potion(4)" ids collapse, but unrelated items
			// that share a name (quest "Key"s etc.) stay separate
			if (seen.add(name.toLowerCase(Locale.ROOT) + "|" + ItemVariationMapping.map(id)))
			{
				out.add(new Entry(id, name, name.toLowerCase(Locale.ROOT)));
			}
		}
		log.debug("Item search index: {} entries from {} item definitions", out.size(), client.getItemCount());
		return out;
	}
}
