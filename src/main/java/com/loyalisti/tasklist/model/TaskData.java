package com.loyalisti.tasklist.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Everything stored for one account (RuneScape profile). */
@Data
public class TaskData
{
	private List<String> groups = new ArrayList<>();
	private List<Task> tasks = new ArrayList<>();
	private String currentTaskId;
	/** The slayer assignment a task was last auto-added for, so a deleted one isn't added again. */
	private String lastSlayerAssignment;
	/** Farming run steps (lower-case title) → map regions where the player gained Farming XP for them. */
	private java.util.Map<String, java.util.List<Integer>> learnedRegions = new java.util.HashMap<>();
	/** The player's farming run order (location names); empty = the built-in order. */
	private java.util.List<String> farmingRoute = new java.util.ArrayList<>();
	/** Notes per farming location ("Fairy ring ALQ"); missing = the built-in default note. */
	private java.util.Map<String, String> farmingNotes = new java.util.HashMap<>();
	/** Saved farming run selections: name → "TYPE|Location" entries. */
	private java.util.Map<String, java.util.List<String>> farmingPresets = new java.util.LinkedHashMap<>();
}
