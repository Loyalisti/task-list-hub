package com.loyalisti.tasklist.ui;

import com.loyalisti.tasklist.QuestTracker;
import com.loyalisti.tasklist.SkillTracker;
import com.loyalisti.tasklist.TaskText;
import com.loyalisti.tasklist.data.GoalSource;
import com.loyalisti.tasklist.model.ItemMode;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import java.awt.BorderLayout;
import java.awt.Component;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import net.runelite.api.Experience;
import net.runelite.api.Quest;
import net.runelite.api.Skill;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/** Form fields of the game-tracked task kinds (slayer, skill, quest, kill count, monster kills). */
class TrackedFields extends JPanel
{
	private static final String[] GOAL_TYPES = {"Level", "XP"};
	private static final String[] KC_MODES = {"Reach a total kill count", "Get more kills from now"};

	private final JPanel slayer = section();
	private final JPanel skill = section();
	private final JPanel quest = section();
	private final JPanel killCount = section();
	private final JPanel npcKills = section();
	private final JPanel account = section();
	private final JPanel contract = section();
	private final JComboBox<GoalSource.Category> accountCategory = new JComboBox<>(GoalSource.Category.values());
	private final JComboBox<GoalSource> accountSource = new JComboBox<>();
	private final JSpinner accountGoal = new JSpinner(new SpinnerNumberModel(100, 1, Integer.MAX_VALUE, 1));
	private final JPanel accountGoalField;
	private final JLabel accountHint = new JLabel();

	private final JComboBox<Skill> skillBox = new JComboBox<>(Arrays.stream(Skill.values())
		.filter(s -> !"OVERALL".equals(s.name()))
		.toArray(Skill[]::new));
	private final JComboBox<String> goalType = new JComboBox<>(GOAL_TYPES);
	private final JSpinner level = new JSpinner(new SpinnerNumberModel(99, 2, Experience.MAX_VIRT_LEVEL, 1));
	private final JSpinner xp = new JSpinner(new SpinnerNumberModel(13_034_431, 1, Experience.MAX_SKILL_XP, 10_000));
	private final JPanel levelField;
	private final JPanel xpField;

	private final JComboBox<Quest> questBox = new JComboBox<>(Arrays.stream(Quest.values())
		.sorted(Comparator.comparing(Quest::getName))
		.toArray(Quest[]::new));

	private final javax.swing.JCheckBox withRequirements = new javax.swing.JCheckBox("Also add missing requirements (new list)");
	private final JComboBox<String> boss;
	private final JComboBox<String> kcMode = new JComboBox<>(KC_MODES);
	private final JSpinner kcAmount = new JSpinner(new SpinnerNumberModel(50, 1, Integer.MAX_VALUE, 1));

	private final JTextField npcName = new JTextField();
	private final JSpinner npcAmount = new JSpinner(new SpinnerNumberModel(100, 1, Integer.MAX_VALUE, 1));

	TrackedFields(List<String> knownBosses)
	{
		setOpaque(false);
		setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));

		slayer.add(info("Follows your current slayer assignment: creature, amount and location come from the game. "
			+ "When it's done, the next assignment can be added automatically (plugin settings)."));
		add(slayer);

		skillBox.setRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus)
			{
				return super.getListCellRendererComponent(list, value == null ? "" : ((Skill) value).getName(), index, sel, focus);
			}
		});
		skill.add(TaskEditor.field("Skill", skillBox));
		skill.add(TaskEditor.field("Goal", goalType));
		levelField = TaskEditor.field("Level", level);
		xpField = TaskEditor.field("XP", xp);
		skill.add(levelField);
		skill.add(xpField);
		goalType.addActionListener(e -> updateGoalType());
		add(skill);

		questBox.setRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus)
			{
				return super.getListCellRendererComponent(list, value == null ? "" : ((Quest) value).getName(), index, sel, focus);
			}
		});
		quest.add(TaskEditor.field("Quest", questBox));
		withRequirements.setSelected(true);
		withRequirements.setOpaque(false);
		withRequirements.setFont(FontManager.getRunescapeSmallFont());
		withRequirements.setToolTipText("Unfinished prerequisite quests, skill levels, diaries etc. (data from the OSRS Wiki, "
			+ "built into the plugin), checked against your account");
		quest.add(withRequirements);
		add(quest);

		boss = new JComboBox<>(knownBosses.stream().map(TaskText::capitalize).toArray(String[]::new));
		boss.setEditable(true);
		boss.setSelectedItem("");
		killCount.add(TaskEditor.field("Boss / activity (as in \"Your X kill count is\")", boss));
		killCount.add(TaskEditor.field("Goal", kcMode));
		killCount.add(TaskEditor.field("Amount", kcAmount));
		killCount.add(info("Kill counts come from RuneLite's Chat Commands plugin (keep it on). "
			+ "The list shows bosses it has seen on this account."));
		add(killCount);

		npcName.setToolTipText("Exact monster name; or shift + right-click a monster in game");
		npcKills.add(TaskEditor.field("Monster name", npcName));
		npcKills.add(TaskEditor.field("Kills", npcAmount));
		npcKills.add(info("Counts kills that drop loot. Tip: shift + right-click a monster in game."));
		add(npcKills);

		accountCategory.setRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus)
			{
				String text = value == GoalSource.Category.ACCOUNT ? "Account" : value == GoalSource.Category.DIARY
					? "Achievement diary" : value == GoalSource.Category.MINIGAME ? "Minigame points" : "Daily collection";
				return super.getListCellRendererComponent(list, text, index, sel, focus);
			}
		});
		accountSource.setRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus)
			{
				return super.getListCellRendererComponent(list, value == null ? "" : ((GoalSource) value).getName(), index, sel, focus);
			}
		});
		account.add(TaskEditor.field("Kind", accountCategory));
		account.add(TaskEditor.field("Goal", accountSource));
		accountGoalField = TaskEditor.field("Target", accountGoal);
		account.add(accountGoalField);
		accountHint.setFont(FontManager.getRunescapeSmallFont());
		accountHint.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		accountHint.setAlignmentX(LEFT_ALIGNMENT);
		account.add(accountHint);
		accountCategory.addActionListener(e -> fillSources());
		accountSource.addActionListener(e ->
		{
			updateAccount();
			onChange.run();
		});
		kcMode.addActionListener(e -> onChange.run());
		add(account);
		fillSources();

		contract.add(info("Farming Guild contracts from Guildmaster Jane. An ongoing task: it never completes, "
			+ "it always shows what to do next (get a contract, the crop to grow, turn it in) and counts the "
			+ "contracts you turn in."));
		add(contract);

		updateGoalType();
	}

	private void fillSources()
	{
		accountSource.removeAllItems();
		for (GoalSource g : GoalSource.all((GoalSource.Category) accountCategory.getSelectedItem()))
		{
			accountSource.addItem(g);
		}
		updateAccount();
	}

	private void updateAccount()
	{
		GoalSource g = (GoalSource) accountSource.getSelectedItem();
		boolean needsGoal = g != null && g.getCategory().hasAmount();
		accountGoalField.setVisible(needsGoal);
		String hint = g == null ? null : g.getCategory() == GoalSource.Category.DAILY
			? "Needs: " + g.getHint() + ". Tip: set Repeat to Daily reset." : g.getHint();
		accountHint.setText(hint == null ? "" : "<html><body style='width:170px'>" + hint + "</body></html>");
		revalidate();
	}

	private Runnable onChange = () ->
	{
	};

	/** Called when a field that decides whether the task may repeat changes (kill count mode, goal). */
	void setOnChange(Runnable r)
	{
		onChange = r;
	}

	void showFor(TaskKind kind)
	{
		slayer.setVisible(kind == TaskKind.SLAYER);
		skill.setVisible(kind == TaskKind.SKILL);
		quest.setVisible(kind == TaskKind.QUEST);
		killCount.setVisible(kind == TaskKind.KILL_COUNT);
		npcKills.setVisible(kind == TaskKind.NPC_KILLS);
		account.setVisible(kind == TaskKind.ACCOUNT);
		contract.setVisible(kind == TaskKind.FARMING_CONTRACT);
	}

	void fill(Task t)
	{
		switch (t.getKind())
		{
			case SKILL:
			{
				Skill s = SkillTracker.skillOf(t.getTarget());
				if (s != null)
				{
					skillBox.setSelectedItem(s);
				}
				goalType.setSelectedIndex(t.isTargetIsXp() ? 1 : 0);
				if (t.isTargetIsXp())
				{
					xp.setValue(Math.max(1, t.getGoal()));
				}
				else
				{
					level.setValue(Math.max(2, Experience.getLevelForXp(t.getGoal())));
				}
				break;
			}
			case QUEST:
			{
				Quest q = QuestTracker.questOf(t.getTarget());
				if (q != null)
				{
					questBox.setSelectedItem(q);
				}
				break;
			}
			case KILL_COUNT:
				boss.setSelectedItem(TaskText.capitalize(t.getTarget()));
				kcMode.setSelectedIndex(t.getCountMode() == ItemMode.GAIN ? 1 : 0);
				kcAmount.setValue(Math.max(1, t.getGoal()));
				break;
			case NPC_KILLS:
				npcName.setText(t.getTarget() == null ? "" : t.getTarget());
				npcAmount.setValue(Math.max(1, t.getGoal()));
				break;
			case ACCOUNT:
			{
				GoalSource g = GoalSource.get(t.getTarget());
				if (g != null)
				{
					accountCategory.setSelectedItem(g.getCategory());
					accountSource.setSelectedItem(g);
					accountGoal.setValue(Math.max(1, t.getGoal() > 1 ? t.getGoal() : g.getDefaultGoal()));
				}
				break;
			}
			default:
		}
	}

	/** Hides finished quests from the picker; the quest of an edited task stays. */
	void setFinishedQuests(java.util.Set<Quest> finished, boolean keepSelection)
	{
		Quest selected = (Quest) questBox.getSelectedItem();
		questBox.removeAllItems();
		Arrays.stream(Quest.values())
			.filter(q -> !finished.contains(q) || (keepSelection && q == selected))
			.sorted(Comparator.comparing(Quest::getName))
			.forEach(questBox::addItem);
		if (selected != null && (keepSelection || !finished.contains(selected)))
		{
			questBox.setSelectedItem(selected);
		}
	}

	/** Quest to add with its requirements, or null. */
	Quest questWithRequirements(boolean isNew)
	{
		return isNew && quest.isVisible() && withRequirements.isSelected() ? (Quest) questBox.getSelectedItem() : null;
	}

	void hideRequirementsOption()
	{
		withRequirements.setVisible(false);
	}

	void setNpc(String name)
	{
		npcName.setText(name);
	}

	/** Writes the fields into {@code out}; returns an error message, or null. */
	String apply(Task out)
	{
		switch (out.getKind())
		{
			case SLAYER:
				out.setGoal(Math.max(0, out.getGoal()));
				return null;
			case SKILL:
				if (skillBox.getSelectedItem() == null)
				{
					return "Pick a skill.";
				}
				out.setTarget(((Skill) skillBox.getSelectedItem()).name());
				out.setTargetIsXp(goalType.getSelectedIndex() == 1);
				out.setGoal(out.isTargetIsXp() ? (Integer) xp.getValue() : Experience.getXpForLevel((Integer) level.getValue()));
				return null;
			case QUEST:
				if (questBox.getSelectedItem() == null)
				{
					return "Pick a quest.";
				}
				out.setTarget(((Quest) questBox.getSelectedItem()).name());
				out.setGoal(2);
				return null;
			case KILL_COUNT:
			{
				Object b = boss.getEditor().getItem();
				String name = b == null ? "" : b.toString().trim();
				if (name.isEmpty())
				{
					return "Enter a boss or activity name.";
				}
				out.setTarget(name.toLowerCase());
				out.setCountMode(kcMode.getSelectedIndex() == 1 ? ItemMode.GAIN : ItemMode.HAVE);
				out.setGoal((Integer) kcAmount.getValue());
				return null;
			}
			case NPC_KILLS:
			{
				String name = npcName.getText().trim();
				if (name.isEmpty())
				{
					return "Enter a monster name.";
				}
				out.setTarget(name);
				out.setGoal((Integer) npcAmount.getValue());
				return null;
			}
			case FARMING_CONTRACT:
				out.setGoal(0);
				return null;
			case ACCOUNT:
			{
				GoalSource g = (GoalSource) accountSource.getSelectedItem();
				if (g == null)
				{
					return "Pick a goal.";
				}
				out.setTarget(g.getId());
				out.setGoal(g.getCategory().hasAmount() ? (Integer) accountGoal.getValue() : g.getDefaultGoal());
				return null;
			}
			default:
				return null;
		}
	}

	private void updateGoalType()
	{
		boolean isXp = goalType.getSelectedIndex() == 1;
		levelField.setVisible(!isXp);
		xpField.setVisible(isXp);
		revalidate();
	}

	private static JPanel section()
	{
		JPanel p = new JPanel();
		p.setOpaque(false);
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		p.setAlignmentX(LEFT_ALIGNMENT);
		return p;
	}

	private static JComponent info(String text)
	{
		// fixed width so the text wraps inside the sidebar
		JLabel l = new JLabel("<html><body style='width:170px'>" + text + "</body></html>");
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		l.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
		JPanel p = new JPanel(new BorderLayout());
		p.setOpaque(false);
		p.add(l, BorderLayout.CENTER);
		p.setAlignmentX(LEFT_ALIGNMENT);
		return p;
	}
}
