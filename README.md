# Task List
Plan and track your OSRS to-dos in a sidebar list, with the current task in an overlay. Progress
is read from the game wherever possible.

<p>
  <img src="docs/images/task-list-panel.png" alt="Task list sidebar with lists, progress bars and a collection log checklist" height="600">
  <img src="docs/images/task-list-done.png" alt="Task list with finished tasks in the Done section and when repeating ones come back" height="600">
</p>

The current task in an overlay, with time to goal:

<img src="docs/images/overlay-skill-goal.png" alt="Overlay showing a skill goal with XP left and time to goal">

## Task types

<img src="docs/images/new-task-types.png" alt="New task dialog with the list of task types" align="right" width="244">

- **Checkbox, counter, checklist**: manual tasks; any task can repeat (daily reset, weekly reset or a timer after it's done) and have a "ready in" countdown.
- **Items**: one or more items with amounts, counted in inventory + equipment + bank (the bank as last seen). "Have in total" or "Get more from now"; potion doses / charged versions count together.
- **Slayer task**: follows your assignment (creature, kills left, Konar location, boss tasks); new assignments can be added automatically.
- **Skill goal**: target level or XP, with time to goal from the XP Tracker's rate.
- **Quest**: not started / in progress / finished.
- **Boss kill count**: from the Chat Commands plugin's saved kill counts; total or "more from now".
- **Kill monsters**: kills of a named monster that drop loot.
- **Account goal / diary / daily**: total level, combat level, quest points, collection log slots, combat achievement points, slayer points, achievement diary tiers, and daily collections (Zaff, Bert, Cromperty, Lundail, Flax keeper, Rantz, Robin, Thirus, NMZ herb boxes).
- **Quest with requirements**: adds a quest plus everything still missing for it (unfinished prerequisite quests in a doable order, skill levels, diaries, combat level / quest points, other notes) into a list named after the quest. Requirement data comes from the OSRS Wiki and is built into the plugin.
- **Sailing**: Sailing level, charting progress (358 tasks), Sailing quests with their requirements.

## Templates

Farming run builder (patch types × locations, presets, steps tick from Farming XP while the run is
the current task), birdhouse run (ticks on Hunter XP), dailies, weekly, achievement diaries, account goals.

<p>
  <img src="docs/images/templates-menu.png" alt="Templates menu: runs, daily, weekly, achievement diaries, account goals, minigame points, sailing and more" valign="top">
  <img src="docs/images/farming-run-builder.png" alt="Farming run builder with patch types and locations" height="600" valign="top">
</p>

## Other

- Finished tasks move to Done; repeating ones show when they come back.
- The remaining patches / bird houses of the current run are marked on the world map (the next one snaps to the map edge).
- Shift + right-click items or monsters → "Add to task list".
- Lists can be copied to the clipboard and imported on another account.
- Everything is stored per account in your RuneLite profile. The plugin makes no web requests; wiki data (quest requirements, patch coordinates) was looked up during development and is bundled.

## Data sources and credits

The plugin ships with data that was collected once during development; nothing is downloaded while it runs.

- Quest requirements (`quest-requirements.json`), achievement diary task texts and requirements (`diary-tasks.json`), farming patch locations and other reference facts come from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki/), whose text is licensed under [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/). The derived data files are shared under the same license.
- The game flags (varps/varbits) used to tick off achievement diary tasks were taken from [Quest Helper](https://github.com/Zoinkwiz/quest-helper) (BSD 2-Clause, Copyright (c) 2020, Zoinkwiz); see `THIRD_PARTY_NOTICES.md`.

Old School RuneScape is a trademark of Jagex Ltd. This plugin is not affiliated with or endorsed by Jagex.
