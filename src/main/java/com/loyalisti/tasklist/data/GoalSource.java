package com.loyalisti.tasklist.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;

/**
 * A number read from the game for account goals, achievement diaries and daily collections.
 * Daily flags are the ones the core Daily Task Indicator plugin checks.
 */
@Getter
public final class GoalSource
{
	public enum Category
	{
		ACCOUNT,
		DIARY,
		DAILY,
		MINIGAME;

		/** Goals the player picks an amount for ("500 Slayer points"); the others are done/not done. */
		public boolean hasAmount()
		{
			return this == ACCOUNT || this == MINIGAME;
		}
	}

	private final String id;
	private final String name;
	private final Category category;
	/** Default goal; account goals ask the player for one. */
	private final int defaultGoal;
	private final ToIntFunction<Client> reader;
	/** Shown in the form, e.g. when the value only updates in certain places. */
	private final String hint;

	private GoalSource(String id, String name, Category category, int defaultGoal, ToIntFunction<Client> reader, String hint)
	{
		this.id = id;
		this.name = name;
		this.category = category;
		this.defaultGoal = defaultGoal;
		this.reader = reader;
		this.hint = hint;
	}

	/** Current value, or -1 when it can't be read right now. Client thread. */
	public int read(Client client)
	{
		return reader.applyAsInt(client);
	}

	private static final Map<String, GoalSource> BY_ID = new LinkedHashMap<>();

	public static GoalSource get(String id)
	{
		return id == null ? null : BY_ID.get(id);
	}

	public static List<GoalSource> all(Category category)
	{
		List<GoalSource> out = new ArrayList<>();
		for (GoalSource s : BY_ID.values())
		{
			if (s.category == category)
			{
				out.add(s);
			}
		}
		return Collections.unmodifiableList(out);
	}

	private static void add(String id, String name, Category c, int goal, ToIntFunction<Client> reader, String hint)
	{
		BY_ID.put(id, new GoalSource(id, name, c, goal, reader, hint));
	}

	/** "Pest Points: 123" on the lander overlay, or -1 when not on a boat (keeps the last value). */
	private static int pestPoints(Client c)
	{
		net.runelite.api.widgets.Widget w = c.getWidget(net.runelite.api.gameval.InterfaceID.PestLanderOverlay.PEST_LANDER_OVER_POINTS);
		if (w == null || w.isHidden())
		{
			return -1;
		}
		String digits = w.getText().replaceAll("<[^>]*>", "").replaceAll("[^0-9]", "");
		return digits.isEmpty() ? -1 : Integer.parseInt(digits);
	}

	private static ToIntFunction<Client> varp(int varp)
	{
		return c -> c.getVarpValue(varp);
	}

	private static ToIntFunction<Client> varbit(int varbit)
	{
		return c -> c.getVarbitValue(varbit);
	}

	/** Combat achievement points: tasks completed per tier × the tier's points (1 easy ... 6 grandmaster). */
	private static int caPoints(Client c)
	{
		return c.getVarbitValue(VarbitID.CA_TOTAL_TASKS_COMPLETED_EASY)
			+ 2 * c.getVarbitValue(VarbitID.CA_TOTAL_TASKS_COMPLETED_MEDIUM)
			+ 3 * c.getVarbitValue(VarbitID.CA_TOTAL_TASKS_COMPLETED_HARD)
			+ 4 * c.getVarbitValue(VarbitID.CA_TOTAL_TASKS_COMPLETED_ELITE)
			+ 5 * c.getVarbitValue(VarbitID.CA_TOTAL_TASKS_COMPLETED_MASTER)
			+ 6 * c.getVarbitValue(VarbitID.CA_TOTAL_TASKS_COMPLETED_GRANDMASTER);
	}

	private static void diary(String area, int easy, int medium, int hard, int elite)
	{
		String key = area.toUpperCase().replace(' ', '_').replace("&", "AND");
		add("DIARY_" + key + "_EASY", area + " Easy diary", Category.DIARY, 1, varbit(easy), null);
		add("DIARY_" + key + "_MEDIUM", area + " Medium diary", Category.DIARY, 1, varbit(medium), null);
		add("DIARY_" + key + "_HARD", area + " Hard diary", Category.DIARY, 1, varbit(hard), null);
		add("DIARY_" + key + "_ELITE", area + " Elite diary", Category.DIARY, 1, varbit(elite), null);
	}

	/** Daily collection that is done when {@code varbit >= max} (1 for simple claimed flags). */
	private static void daily(String id, String name, int varbit, int max, String requirement)
	{
		add(id, name, Category.DAILY, 1, c -> c.getVarbitValue(varbit) >= max ? 1 : 0, requirement);
	}

	static
	{
		add("TOTAL_LEVEL", "Total level", Category.ACCOUNT, 1500, Client::getTotalLevel, null);
		add("COMBAT_LEVEL", "Combat level", Category.ACCOUNT, 100, c ->
		{
			Player p = c.getLocalPlayer();
			return p == null ? -1 : p.getCombatLevel();
		}, null);
		add("QUEST_POINTS", "Quest points", Category.ACCOUNT, 100, c -> c.getVarpValue(VarPlayerID.QP), null);
		add("COLLECTION_LOG", "Collection log slots", Category.ACCOUNT, 500, c ->
		{
			int v = c.getVarpValue(VarPlayerID.COLLECTION_COUNT);
			return v > 0 ? v : -1;
		}, "Updates when you open the collection log.");
		add("CA_POINTS", "Combat achievement points", Category.ACCOUNT, 100, GoalSource::caPoints, null);
		add("SLAYER_POINTS", "Slayer points", Category.ACCOUNT, 500, varbit(VarbitID.SLAYER_POINTS), null);
		add("SAILING_CHARTING", "Sailing charting tasks", Category.ACCOUNT, SailingCharting.TASKS.length,
			SailingCharting::charted, SailingCharting.TASKS.length + " in total.");

		// reward points (what the player has now, so spending them lowers the progress)
		add("MIXOLOGY_MOX", "Mixology Mox points", Category.MINIGAME, 5000, varp(VarPlayerID.MIXOLOGY_MOX_POINTS), null);
		add("MIXOLOGY_AGA", "Mixology Aga points", Category.MINIGAME, 5000, varp(VarPlayerID.MIXOLOGY_AGA_POINTS), null);
		add("MIXOLOGY_LYE", "Mixology Lye points", Category.MINIGAME, 5000, varp(VarPlayerID.MIXOLOGY_LYE_POINTS), null);
		add("PEST_CONTROL", "Pest Control points", Category.MINIGAME, 250, GoalSource::pestPoints,
			"Updates on a Pest Control boat (the game has no readable value elsewhere).");

		diary("Ardougne", VarbitID.ARDOUGNE_DIARY_EASY_COMPLETE, VarbitID.ARDOUGNE_DIARY_MEDIUM_COMPLETE,
			VarbitID.ARDOUGNE_DIARY_HARD_COMPLETE, VarbitID.ARDOUGNE_DIARY_ELITE_COMPLETE);
		diary("Desert", VarbitID.DESERT_DIARY_EASY_COMPLETE, VarbitID.DESERT_DIARY_MEDIUM_COMPLETE,
			VarbitID.DESERT_DIARY_HARD_COMPLETE, VarbitID.DESERT_DIARY_ELITE_COMPLETE);
		diary("Falador", VarbitID.FALADOR_DIARY_EASY_COMPLETE, VarbitID.FALADOR_DIARY_MEDIUM_COMPLETE,
			VarbitID.FALADOR_DIARY_HARD_COMPLETE, VarbitID.FALADOR_DIARY_ELITE_COMPLETE);
		diary("Fremennik", VarbitID.FREMENNIK_DIARY_EASY_COMPLETE, VarbitID.FREMENNIK_DIARY_MEDIUM_COMPLETE,
			VarbitID.FREMENNIK_DIARY_HARD_COMPLETE, VarbitID.FREMENNIK_DIARY_ELITE_COMPLETE);
		diary("Kandarin", VarbitID.KANDARIN_DIARY_EASY_COMPLETE, VarbitID.KANDARIN_DIARY_MEDIUM_COMPLETE,
			VarbitID.KANDARIN_DIARY_HARD_COMPLETE, VarbitID.KANDARIN_DIARY_ELITE_COMPLETE);
		diary("Karamja", VarbitID.ATJUN_EASY_DONE, VarbitID.ATJUN_MED_DONE,
			VarbitID.ATJUN_HARD_DONE, VarbitID.KARAMJA_DIARY_ELITE_COMPLETE);
		diary("Kourend & Kebos", VarbitID.KOUREND_DIARY_EASY_COMPLETE, VarbitID.KOUREND_DIARY_MEDIUM_COMPLETE,
			VarbitID.KOUREND_DIARY_HARD_COMPLETE, VarbitID.KOUREND_DIARY_ELITE_COMPLETE);
		diary("Lumbridge & Draynor", VarbitID.LUMBRIDGE_DIARY_EASY_COMPLETE, VarbitID.LUMBRIDGE_DIARY_MEDIUM_COMPLETE,
			VarbitID.LUMBRIDGE_DIARY_HARD_COMPLETE, VarbitID.LUMBRIDGE_DIARY_ELITE_COMPLETE);
		diary("Morytania", VarbitID.MORYTANIA_DIARY_EASY_COMPLETE, VarbitID.MORYTANIA_DIARY_MEDIUM_COMPLETE,
			VarbitID.MORYTANIA_DIARY_HARD_COMPLETE, VarbitID.MORYTANIA_DIARY_ELITE_COMPLETE);
		diary("Varrock", VarbitID.VARROCK_DIARY_EASY_COMPLETE, VarbitID.VARROCK_DIARY_MEDIUM_COMPLETE,
			VarbitID.VARROCK_DIARY_HARD_COMPLETE, VarbitID.VARROCK_DIARY_ELITE_COMPLETE);
		diary("Western Provinces", VarbitID.WESTERN_DIARY_EASY_COMPLETE, VarbitID.WESTERN_DIARY_MEDIUM_COMPLETE,
			VarbitID.WESTERN_DIARY_HARD_COMPLETE, VarbitID.WESTERN_DIARY_ELITE_COMPLETE);
		diary("Wilderness", VarbitID.WILDERNESS_DIARY_EASY_COMPLETE, VarbitID.WILDERNESS_DIARY_MEDIUM_COMPLETE,
			VarbitID.WILDERNESS_DIARY_HARD_COMPLETE, VarbitID.WILDERNESS_DIARY_ELITE_COMPLETE);

		daily("DAILY_ZAFF", "Battlestaves from Zaff", VarbitID.ZAFF_LAST_CLAIMED, 1, "Varrock Easy diary");
		daily("DAILY_ESSENCE", "Essence from Wizard Cromperty", VarbitID.ARDOUGNE_FREE_ESSENCE, 1, "Ardougne Medium diary");
		daily("DAILY_RUNES", "Runes from Lundail", VarbitID.LUNDAIL_LAST_CLAIMED, 1, "Wilderness Easy diary");
		daily("DAILY_SAND", "Buckets of sand from Bert", VarbitID.YANILLE_SAND_CLAIMED, 1, "The Hand in the Sand; not on ironmen");
		daily("DAILY_FLAX", "Flax to bowstrings (Flax keeper)", VarbitID.SEERS_FREE_FLAX, 1, "Kandarin Easy diary");
		daily("DAILY_ARROWS", "Ogre arrows from Rantz", VarbitID.WESTERN_RANTZ_ARROWS, 1, "Western Provinces Easy diary");
		daily("DAILY_DYNAMITE", "Dynamite from Thirus", VarbitID.KOUREND_FREE_DYNAMITE, 1, "Kourend & Kebos Medium diary");
		daily("DAILY_HERB_BOXES", "Herb boxes from Nightmare Zone (15)", VarbitID.NZONE_HERBBOXES_PURCHASED, 15, "Not on ironmen");
		add("DAILY_BONEMEAL", "Bonemeal and slime from Robin", Category.DAILY, 1, c ->
		{
			// buckets claimed today vs. the daily amount of the best Morytania diary tier (13/26/39)
			int max = c.getVarbitValue(VarbitID.MORYTANIA_DIARY_ELITE_COMPLETE) == 1 ? 39
				: c.getVarbitValue(VarbitID.MORYTANIA_DIARY_HARD_COMPLETE) == 1 ? 26 : 13;
			return c.getVarbitValue(VarbitID.MORYTANIA_SLIME_CLAIMED) >= max ? 1 : 0;
		}, "Morytania Medium diary");
	}
}
