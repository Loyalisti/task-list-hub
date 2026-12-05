package com.loyalisti.tasklist.data;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.coords.WorldPoint;

/**
 * Farming patch locations by patch type, in a common run order. The location/type list matches the
 * core Time Tracking plugin's farming world (whose classes are internal, so it's repeated here);
 * coordinates are from the OSRS Wiki's patch tables (looked up once, not fetched at runtime).
 */
public final class FarmingData
{
	private FarmingData()
	{
	}

	/**
	 * Patch types with the growth of their slowest crop: it grows one stage on each farming tick of
	 * {@code cycleMinutes}, {@code cycles} times (OSRS Wiki patch tables, e.g. coral 4×40 min; same as
	 * the core Time Tracking plugin's Produce table, checked by FarmingDataTest).
	 */
	@Getter
	@RequiredArgsConstructor
	public enum PatchType
	{
		HERB("Herbs", 20, 4),
		ALLOTMENT("Allotments", 10, 8),
		FLOWER("Flowers", 5, 4),
		HOPS("Hops", 20, 5),
		BUSH("Bushes", 20, 8),
		TREE("Trees", 40, 12),
		FRUIT_TREE("Fruit trees", 160, 6),
		HARDWOOD("Hardwood trees", 640, 9),
		SPIRIT_TREE("Spirit trees", 320, 12),
		CALQUAT("Calquat", 160, 8),
		CELASTRUS("Celastrus", 160, 5),
		REDWOOD("Redwood", 640, 10),
		CACTUS("Cactus", 80, 7),
		MUSHROOM("Mushroom", 40, 6),
		BELLADONNA("Belladonna", 80, 4),
		SEAWEED("Seaweed", 10, 4),
		GRAPES("Grapes", 5, 7),
		CRYSTAL_TREE("Crystal tree", 80, 6),
		ANIMA("Anima", 640, 8),
		HESPORI("Hespori", 640, 3),
		CORAL("Coral", 40, 4),
		COMPOST("Compost bins", 40, 2);

		private final String label;
		private final int cycleMinutes;
		private final int cycles;

		/** Longest time until grown (planted right after a farming tick). */
		public int getGrowMinutes()
		{
			return cycleMinutes * cycles;
		}
	}

	/**
	 * When the {@code cycles}-th farming tick of {@code cycleMinutes} after {@code time} happens (epoch
	 * ms). Ticks are aligned to the epoch, shifted by the account's farming tick offset that Time
	 * Tracking measures ({@code null}s = unknown, no shift); the offset is used under the same
	 * condition as Time Tracking's FarmingTracker#getTickTime.
	 */
	public static long growthTick(int cycleMinutes, int cycles, long time, Integer offsetMinutes, Integer offsetPrecision)
	{
		long cycle = cycleMinutes * 60L;
		long offset = 0;
		if (offsetMinutes != null && offsetPrecision != null && (offsetPrecision >= cycleMinutes || offsetPrecision >= 40))
		{
			offset = (offsetMinutes % cycleMinutes) * 60L;
		}
		long t = time / 1000 + offset;
		return (t - t % cycle + cycles * cycle - offset) * 1000;
	}

	/** When patches of these types planted at {@code plantedAt} are all grown (epoch ms). */
	public static long readyAt(Set<PatchType> types, long plantedAt, Integer offsetMinutes, Integer offsetPrecision)
	{
		long ready = 0;
		for (PatchType t : types)
		{
			ready = Math.max(ready, growthTick(t.getCycleMinutes(), t.getCycles(), plantedAt, offsetMinutes, offsetPrecision));
		}
		return ready;
	}

	@Getter
	@RequiredArgsConstructor
	public static final class Location
	{
		private final String name;
		/** Main patch of the location (world map marker); from the OSRS Wiki's patch tables. */
		private final WorldPoint point;
		private final Set<PatchType> types;
	}

	private static Location loc(String name, int x, int y, PatchType first, PatchType... rest)
	{
		return new Location(name, new WorldPoint(x, y, 0), EnumSet.of(first, rest));
	}

	public static Location location(String name)
	{
		for (Location l : LOCATIONS)
		{
			if (l.getName().equalsIgnoreCase(name))
			{
				return l;
			}
		}
		return null;
	}

	/** Map regions where a location's patches of some types are (main region first). */
	@Getter
	@RequiredArgsConstructor
	private static final class PatchRegion
	{
		private final String location;
		private final int main;
		private final int[] extra;
		private final Set<PatchType> types;

		boolean contains(int region)
		{
			if (region == main)
			{
				return true;
			}
			for (int r : extra)
			{
				if (r == region)
				{
					return true;
				}
			}
			return false;
		}
	}

	private static PatchRegion region(String location, int main, int[] extra, PatchType first, PatchType... rest)
	{
		return new PatchRegion(location, main, extra, EnumSet.of(first, rest));
	}

	/**
	 * Patch map regions, copied from the core Time Tracking plugin's FarmingWorld (internal there):
	 * the region of each patch group plus the neighbouring regions it counts as "at the patch".
	 * Regenerate from its bytecode when RuneLite adds patches.
	 */
	private static final List<PatchRegion> PATCH_REGIONS = List.of(
		region("Al Kharid", 13106, new int[]{13362, 13105}, PatchType.CACTUS),
		region("Aldarin", 5421, new int[]{5165, 5166, 5422, 5677, 5678}, PatchType.HOPS),
		region("Anglers' Retreat", 9770, new int[]{}, PatchType.HARDWOOD),
		region("Ardougne", 10290, new int[]{10546}, PatchType.BUSH),
		region("Ardougne", 10548, new int[]{}, PatchType.ALLOTMENT, PatchType.COMPOST, PatchType.FLOWER, PatchType.HERB),
		region("Nemus Retreat (Auburnvale)", 5427, new int[]{5428, 5684}, PatchType.BELLADONNA, PatchType.TREE),
		region("Locus Oasis (Avium Savannah)", 6702, new int[]{6446}, PatchType.HARDWOOD),
		region("Brimhaven", 11058, new int[]{11057}, PatchType.FRUIT_TREE, PatchType.SPIRIT_TREE),
		region("Catherby", 11062, new int[]{11061, 11318, 11317}, PatchType.ALLOTMENT, PatchType.COMPOST, PatchType.FLOWER, PatchType.HERB),
		region("Catherby", 11317, new int[]{}, PatchType.FRUIT_TREE),
		region("Ortus Farm (Civitas)", 6192, new int[]{6447, 6448, 6449, 6191, 6193}, PatchType.ALLOTMENT, PatchType.COMPOST, PatchType.FLOWER, PatchType.HERB),
		region("Champions' Guild", 12596, new int[]{}, PatchType.BUSH),
		region("Draynor Manor", 12340, new int[]{}, PatchType.BELLADONNA),
		region("Entrana", 11060, new int[]{11316}, PatchType.HOPS),
		region("Etceteria", 10300, new int[]{}, PatchType.BUSH, PatchType.SPIRIT_TREE),
		region("Falador", 11828, new int[]{12084}, PatchType.TREE),
		region("Falador", 12083, new int[]{}, PatchType.ALLOTMENT, PatchType.COMPOST, PatchType.FLOWER, PatchType.HERB),
		region("Fossil Island", 14651, new int[]{14907, 14908, 15164, 14652, 14906, 14650, 15162, 15163}, PatchType.HARDWOOD),
		region("Fossil Island underwater", 15008, new int[]{}, PatchType.SEAWEED),
		region("Gnome Stronghold", 9781, new int[]{9782, 9526, 9525}, PatchType.FRUIT_TREE, PatchType.TREE),
		region("Great Conch (Summer Shore)", 12581, new int[]{12325, 12326, 12327, 12580, 12581, 12582, 12583, 12836, 12837, 12838, 12839, 13092, 13093, 13194}, PatchType.CALQUAT, PatchType.CORAL),
		region("Harmony Island", 15148, new int[]{}, PatchType.ALLOTMENT, PatchType.HERB),
		region("Kastori", 5423, new int[]{5167, 5424}, PatchType.CALQUAT, PatchType.FLOWER, PatchType.FRUIT_TREE),
		region("Hosidius", 6967, new int[]{6711}, PatchType.ALLOTMENT, PatchType.COMPOST, PatchType.FLOWER, PatchType.HERB, PatchType.SPIRIT_TREE),
		region("Hosidius vinery", 7223, new int[]{}, PatchType.GRAPES),
		region("Lletya", 9265, new int[]{11103}, PatchType.FRUIT_TREE),
		region("Lumbridge", 12851, new int[]{}, PatchType.HOPS),
		region("Lumbridge", 12594, new int[]{12850}, PatchType.TREE),
		region("Canifis", 13622, new int[]{13878}, PatchType.MUSHROOM),
		region("Port Phasmatys", 14391, new int[]{14390}, PatchType.ALLOTMENT, PatchType.COMPOST, PatchType.FLOWER, PatchType.HERB),
		region("Port Sarim", 12082, new int[]{12083}, PatchType.SPIRIT_TREE),
		region("Rimmington", 11570, new int[]{11826}, PatchType.BUSH),
		region("Seers' Village", 10551, new int[]{10550}, PatchType.HOPS),
		region("Tai Bwo Wannai", 11056, new int[]{}, PatchType.CALQUAT),
		region("Taverley", 11573, new int[]{11829}, PatchType.TREE),
		region("Tree Gnome Village", 9777, new int[]{10033}, PatchType.FRUIT_TREE),
		region("Troll Stronghold", 11321, new int[]{}, PatchType.HERB),
		region("Varrock", 12854, new int[]{12853}, PatchType.TREE),
		region("Yanille", 10288, new int[]{}, PatchType.HOPS),
		region("Weiss", 11325, new int[]{}, PatchType.HERB),
		region("Farming Guild", 5021, new int[]{}, PatchType.HESPORI),
		region("Farming Guild", 4922, new int[]{5177, 5178, 5179, 4921, 4923, 4665, 4666, 4667}, PatchType.ALLOTMENT, PatchType.ANIMA, PatchType.BUSH, PatchType.CACTUS, PatchType.CELASTRUS, PatchType.COMPOST, PatchType.FLOWER, PatchType.FRUIT_TREE, PatchType.HERB, PatchType.REDWOOD, PatchType.SPIRIT_TREE, PatchType.TREE),
		region("Prifddinas", 13151, new int[]{12895, 12894, 13150, 12994, 12993, 12737, 12738, 12126, 12127, 13250}, PatchType.ALLOTMENT, PatchType.COMPOST, PatchType.CRYSTAL_TREE, PatchType.FLOWER)
	);

	/**
	 * How well a map region matches a farming run step: 0 = the step's patch region, 1 = a region next
	 * to it, -1 = not there (or a custom step). Only the patch types named in the step count
	 * ("Lumbridge: Hops" is north of town, its tree patch elsewhere); none named = all of the location.
	 */
	public static int matchStep(String title, int region)
	{
		Location l = ofStep(title);
		if (l == null)
		{
			return -1;
		}
		Set<PatchType> types = typesOf(title);
		int best = -1;
		for (PatchRegion r : PATCH_REGIONS)
		{
			if (r.getLocation().equals(l.getName()) && (types.isEmpty() || types.stream().anyMatch(r.getTypes()::contains))
				&& r.contains(region))
			{
				int m = r.getMain() == region ? 0 : 1;
				best = best < 0 ? m : Math.min(best, m);
			}
		}
		return best;
	}

	/** True when the region is at (or next to) any known farming patch. */
	public static boolean isPatchRegion(int region)
	{
		return PATCH_REGIONS.stream().anyMatch(r -> r.contains(region));
	}

	/** Patch types of a farming run step ("Location: Herbs, Allotments"); empty for a custom step. */
	public static Set<PatchType> stepTypes(String title)
	{
		return ofStep(title) == null ? EnumSet.noneOf(PatchType.class) : typesOf(title);
	}

	private static Set<PatchType> typesOf(String title)
	{
		Set<PatchType> out = EnumSet.noneOf(PatchType.class);
		int colon = title.indexOf(':');
		if (colon < 0)
		{
			return out;
		}
		for (String part : title.substring(colon + 1).split(","))
		{
			for (PatchType t : PatchType.values())
			{
				if (t.getLabel().equalsIgnoreCase(part.trim()))
				{
					out.add(t);
				}
			}
		}
		return out;
	}

	/** The location of a farming run step ("Location: Herbs, Allotments"), or null for a custom step. */
	public static Location ofStep(String title)
	{
		int colon = title.indexOf(':');
		return location(colon > 0 ? title.substring(0, colon) : title);
	}

	public static final List<Location> LOCATIONS = List.of(
		// herb run order
		loc("Falador", 3055, 3308, PatchType.HERB, PatchType.ALLOTMENT, PatchType.FLOWER, PatchType.TREE, PatchType.COMPOST),
		loc("Port Phasmatys", 3602, 3526, PatchType.HERB, PatchType.ALLOTMENT, PatchType.FLOWER, PatchType.COMPOST),
		loc("Catherby", 2810, 3464, PatchType.HERB, PatchType.ALLOTMENT, PatchType.FLOWER, PatchType.FRUIT_TREE, PatchType.COMPOST),
		loc("Ardougne", 2667, 3375, PatchType.HERB, PatchType.ALLOTMENT, PatchType.FLOWER, PatchType.BUSH, PatchType.COMPOST),
		loc("Hosidius", 1735, 3555, PatchType.HERB, PatchType.ALLOTMENT, PatchType.FLOWER, PatchType.SPIRIT_TREE, PatchType.COMPOST),
		loc("Farming Guild", 1239, 3727, PatchType.HERB, PatchType.ALLOTMENT, PatchType.FLOWER, PatchType.BUSH, PatchType.TREE,
			PatchType.FRUIT_TREE, PatchType.CACTUS, PatchType.SPIRIT_TREE, PatchType.CELASTRUS, PatchType.REDWOOD,
			PatchType.ANIMA, PatchType.HESPORI, PatchType.COMPOST),
		loc("Troll Stronghold", 2828, 3696, PatchType.HERB),
		loc("Weiss", 2847, 3933, PatchType.HERB),
		loc("Harmony Island", 3794, 2836, PatchType.HERB, PatchType.ALLOTMENT),
		loc("Ortus Farm (Civitas)", 1586, 3099, PatchType.HERB, PatchType.ALLOTMENT, PatchType.FLOWER, PatchType.COMPOST),
		loc("Prifddinas", 3291, 6100, PatchType.ALLOTMENT, PatchType.FLOWER, PatchType.CRYSTAL_TREE, PatchType.COMPOST),
		// trees
		loc("Lumbridge", 3193, 3231, PatchType.TREE, PatchType.HOPS),
		loc("Varrock", 3229, 3459, PatchType.TREE),
		loc("Taverley", 2936, 3438, PatchType.TREE),
		loc("Gnome Stronghold", 2436, 3415, PatchType.TREE, PatchType.FRUIT_TREE),
		loc("Nemus Retreat (Auburnvale)", 1366, 3321, PatchType.TREE, PatchType.BELLADONNA),
		// fruit trees
		loc("Tree Gnome Village", 2490, 3180, PatchType.FRUIT_TREE),
		loc("Brimhaven", 2765, 3213, PatchType.FRUIT_TREE, PatchType.SPIRIT_TREE),
		loc("Lletya", 2347, 3162, PatchType.FRUIT_TREE),
		loc("Kastori", 1350, 3057, PatchType.FRUIT_TREE, PatchType.CALQUAT, PatchType.FLOWER),
		// hops
		loc("Seers' Village", 2667, 3526, PatchType.HOPS),
		loc("Yanille", 2576, 3105, PatchType.HOPS),
		loc("Entrana", 2811, 3337, PatchType.HOPS),
		loc("Aldarin", 1365, 2939, PatchType.HOPS),
		// bushes
		loc("Champions' Guild", 3182, 3358, PatchType.BUSH),
		loc("Rimmington", 2941, 3222, PatchType.BUSH),
		loc("Etceteria", 2592, 3864, PatchType.BUSH, PatchType.SPIRIT_TREE),
		// hardwood, special
		loc("Fossil Island", 3709, 3836, PatchType.HARDWOOD),
		loc("Fossil Island underwater", 3734, 10271, PatchType.SEAWEED),
		loc("Anglers' Retreat", 2471, 2703, PatchType.HARDWOOD),
		loc("Locus Oasis (Avium Savannah)", 1687, 2972, PatchType.HARDWOOD),
		loc("Tai Bwo Wannai", 2796, 3101, PatchType.CALQUAT),
		loc("Great Conch (Summer Shore)", 3128, 2405, PatchType.CORAL, PatchType.CALQUAT),
		loc("Port Sarim", 3060, 3258, PatchType.SPIRIT_TREE),
		loc("Al Kharid", 3316, 3203, PatchType.CACTUS),
		loc("Canifis", 3452, 3473, PatchType.MUSHROOM),
		loc("Draynor Manor", 3087, 3355, PatchType.BELLADONNA),
		loc("Hosidius vinery", 1808, 3556, PatchType.GRAPES)
	);

	/** Default step notes: the closest teleports from the OSRS Wiki's patch tables (editable in the run steps). */
	private static final java.util.Map<String, String> DEFAULT_NOTES = java.util.Map.ofEntries(
		java.util.Map.entry("Falador", "Falador Teleport / Explorer's ring"),
		java.util.Map.entry("Port Phasmatys", "Ectophial / Fairy ring ALQ"),
		java.util.Map.entry("Catherby", "Catherby or Camelot Teleport"),
		java.util.Map.entry("Ardougne", "Fairy ring BLR / Ardougne Teleport"),
		java.util.Map.entry("Hosidius", "Fairy ring AKR / Tithe Farm teleport"),
		java.util.Map.entry("Farming Guild", "Skills necklace / Fairy ring CIR"),
		java.util.Map.entry("Troll Stronghold", "Stony basalt / Trollheim Teleport"),
		java.util.Map.entry("Weiss", "Icy basalt / Fairy ring DKS"),
		java.util.Map.entry("Harmony Island", "Harmony Island Teleport"),
		java.util.Map.entry("Ortus Farm (Civitas)", "Quetzal whistle to the Hunter Guild"),
		java.util.Map.entry("Prifddinas", "Teleport crystal"),
		java.util.Map.entry("Lumbridge", "Lumbridge Teleport"),
		java.util.Map.entry("Varrock", "Varrock Teleport / Ring of wealth (GE)"),
		java.util.Map.entry("Taverley", "Falador Teleport / Combat bracelet"),
		java.util.Map.entry("Gnome Stronghold", "Royal seed pod / Gnome glider"),
		java.util.Map.entry("Nemus Retreat (Auburnvale)", "Pendant of Ates to Nemus Retreat"),
		java.util.Map.entry("Tree Gnome Village", "Spirit tree / Fairy ring CIQ"),
		java.util.Map.entry("Brimhaven", "Charter ship / Brimhaven house portal"),
		java.util.Map.entry("Lletya", "Teleport crystal"),
		java.util.Map.entry("Kastori", "Pendant of Ates / Quetzal to Kastori"),
		java.util.Map.entry("Seers' Village", "Camelot Teleport / Fairy ring ALS"),
		java.util.Map.entry("Yanille", "Watchtower Teleport (Yanille)"),
		java.util.Map.entry("Entrana", "Boat from Port Sarim (no weapons/armour)"),
		java.util.Map.entry("Aldarin", "Fairy ring CKQ / Quetzal to Aldarin"),
		java.util.Map.entry("Champions' Guild", "Combat bracelet to Champions' Guild"),
		java.util.Map.entry("Rimmington", "Rimmington house portal / Crafting Guild"),
		java.util.Map.entry("Etceteria", "Ring of wealth to Miscellania / Fairy ring CIP"),
		java.util.Map.entry("Fossil Island", "Digsite pendant (House on the Hill)"),
		java.util.Map.entry("Fossil Island underwater", "Digsite pendant, then dive"),
		java.util.Map.entry("Tai Bwo Wannai", "Tai Bwo Wannai teleport"),
		java.util.Map.entry("Port Sarim", "Explorer's ring / Glory to Draynor"),
		java.util.Map.entry("Al Kharid", "Ring of dueling (Emir's Arena) / Glory"),
		java.util.Map.entry("Canifis", "Kharyrll / Fenkenstrain's Castle Teleport"),
		java.util.Map.entry("Draynor Manor", "Draynor Manor Teleport"),
		java.util.Map.entry("Hosidius vinery", "Fairy ring AKR")
	);

	/** Locations with a default note (for tests). */
	public static java.util.Set<String> notedLocations()
	{
		return DEFAULT_NOTES.keySet();
	}

	public static String defaultNote(String location)
	{
		return DEFAULT_NOTES.getOrDefault(location, "");
	}

	/** Fossil Island bird house spots (OSRS Wiki "Bird house trapping"). */
	public static final List<String> BIRDHOUSES = List.of(
		"Verdant Valley 1",
		"Verdant Valley 2",
		"Mushroom Forest",
		"Tar Swamp"
	);

	public static final List<WorldPoint> BIRDHOUSE_POINTS = List.of(
		new WorldPoint(3763, 3755, 0),
		new WorldPoint(3768, 3761, 0),
		new WorldPoint(3677, 3882, 0),
		new WorldPoint(3678, 3815, 0)
	);

	public static final int BIRDHOUSE_MINUTES = 50;
}
