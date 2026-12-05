package com.loyalisti.tasklist.ui;

import com.loyalisti.tasklist.TaskStore;
import com.loyalisti.tasklist.data.FarmingData;
import com.loyalisti.tasklist.data.FarmingData.Location;
import com.loyalisti.tasklist.data.FarmingData.PatchType;
import com.loyalisti.tasklist.model.AutoTick;
import com.loyalisti.tasklist.model.Repeat;
import com.loyalisti.tasklist.model.Subtask;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/**
 * Builds a farming run checklist: pick patch types and locations, get one step per location in
 * run order. The run ticks its steps from Farming XP while it's open.
 */
class FarmingRunBuilder extends JPanel
{
	private static final String NO_PRESET = "(no preset)";

	private final TaskStore store;
	private final Runnable onClose;
	/** "TYPE|Location" → checkbox */
	private final Map<String, JCheckBox> boxes = new LinkedHashMap<>();
	/** Patch type → its "select all" header checkbox. */
	private final Map<PatchType, JCheckBox> headers = new LinkedHashMap<>();
	private final JTextField title = new JTextField("Farming run");
	private final JComboBox<String> preset = new JComboBox<>();
	private final JComboBox<String> group;
	private final JCheckBox repeat = new JCheckBox("Comes back when everything is grown");
	private final JSpinner repeatMinutes = new JSpinner(new SpinnerNumberModel(80, 1, 60 * 24 * 7, 5));
	private boolean minutesTouched;
	private final JPanel selection = new JPanel();
	/** Every location in run order (the player's route), edited in the steps view. */
	private final List<String> route;
	private final Map<String, String> notes = new LinkedHashMap<>();

	FarmingRunBuilder(TaskStore store, Runnable onClose)
	{
		this.store = store;
		this.onClose = onClose;
		setLayout(new java.awt.BorderLayout());
		selection.setLayout(new BoxLayout(selection, BoxLayout.Y_AXIS));
		add(selection, java.awt.BorderLayout.NORTH);
		route = new ArrayList<>(store.getFarmingRoute());
		for (Location l : FarmingData.LOCATIONS)
		{
			notes.put(l.getName(), store.getFarmingNote(l.getName()));
		}
		group = new JComboBox<>(store.getGroups().toArray(new String[0]));

		JLabel heading = new JLabel("Farming run");
		heading.setFont(FontManager.getRunescapeBoldFont());
		selection.add(left(heading));
		selection.add(left(info("One step per location. Steps tick themselves when you gain Farming XP there. "
			+ "When two open runs share a place, your current task (★) goes first.")));
		selection.add(Box.createVerticalStrut(6));

		selection.add(TaskEditor.field("Title", title));
		JPanel presetRow = new JPanel(new BorderLayout(4, 0));
		presetRow.setOpaque(false);
		presetRow.add(preset, BorderLayout.CENTER);
		JPanel presetButtons = new JPanel(new GridLayout(1, 0, 2, 0));
		presetButtons.setOpaque(false);
		JButton save = new JButton("Save");
		save.setToolTipText("Save the selection as a preset");
		save.addActionListener(e -> savePreset());
		JButton delete = new JButton("Del");
		delete.setToolTipText("Delete the selected preset");
		delete.addActionListener(e -> deletePreset());
		presetButtons.add(save);
		presetButtons.add(delete);
		presetRow.add(presetButtons, BorderLayout.EAST);
		selection.add(TaskEditor.field("Preset", presetRow));
		fillPresets(null);
		preset.addActionListener(e -> loadPreset());

		for (PatchType type : PatchType.values())
		{
			selection.add(left(typeSection(type)));
		}

		repeat.setOpaque(false);
		repeat.setSelected(true);
		repeat.setFont(FontManager.getRunescapeSmallFont());
		selection.add(left(repeat));
		repeatMinutes.addChangeListener(e -> minutesTouched = true);
		selection.add(TaskEditor.field("Comes back when grown (custom steps: minutes)", repeatMinutes));
		selection.add(TaskEditor.field("List", group));

		JPanel buttons = new JPanel(new GridLayout(1, 0, 4, 0));
		JButton cancel = new JButton("Cancel");
		cancel.addActionListener(e -> onClose.run());
		JButton steps = new JButton("Run steps...");
		steps.setToolTipText("Order of the locations and a note for each (teleport, fairy ring code...)");
		steps.addActionListener(e -> showSteps());
		JButton create = new JButton("Create run");
		create.addActionListener(e -> create());
		buttons.add(cancel);
		buttons.add(create);
		JPanel stepsRow = new JPanel(new GridLayout(1, 1));
		stepsRow.add(steps);
		selection.add(Box.createVerticalStrut(6));
		selection.add(left(stepsRow));
		selection.add(Box.createVerticalStrut(4));
		selection.add(left(buttons));
	}

	private JPanel typeSection(PatchType type)
	{
		JPanel p = new JPanel(new BorderLayout());
		p.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		p.setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));
		List<Location> locations = FarmingData.LOCATIONS.stream()
			.filter(l -> l.getTypes().contains(type))
			.collect(Collectors.toList());

		JCheckBox all = new JCheckBox(type.getLabel() + " (" + locations.size() + ")");
		all.setFont(FontManager.getRunescapeBoldFont());
		all.setOpaque(false);
		headers.put(type, all);

		JPanel grid = new JPanel(new GridLayout(0, 2, 2, 0));
		grid.setOpaque(false);
		List<JCheckBox> mine = new ArrayList<>();
		for (Location l : locations)
		{
			JCheckBox b = new JCheckBox("<html>" + TaskRow.escape(l.getName()) + "</html>");
			b.setFont(FontManager.getRunescapeSmallFont());
			b.setOpaque(false);
			b.addActionListener(e -> selectionChanged());
			boxes.put(type.name() + "|" + l.getName(), b);
			mine.add(b);
			grid.add(b);
		}
		grid.setVisible(false);
		p.add(grid, BorderLayout.CENTER);
		all.addActionListener(e ->
		{
			mine.forEach(b -> b.setSelected(all.isSelected()));
			grid.setVisible(true);
			selectionChanged();
			revalidate();
		});
		// click the header label area to show/hide the locations without changing them
		JButton toggle = new JButton("▾");
		toggle.setToolTipText("Show / hide locations");
		toggle.setMargin(new java.awt.Insets(0, 4, 0, 4));
		toggle.addActionListener(e ->
		{
			grid.setVisible(!grid.isVisible());
			revalidate();
		});
		JPanel head = new JPanel(new BorderLayout());
		head.setOpaque(false);
		head.add(all, BorderLayout.CENTER);
		head.add(toggle, BorderLayout.EAST);
		p.add(head, BorderLayout.NORTH);
		return p;
	}

	/** Starts the builder as a run of only these patch types (e.g. a compost bin run). */
	void preselect(String runTitle, PatchType... types)
	{
		title.setText(runTitle);
		for (PatchType type : types)
		{
			boxes.forEach((k, b) ->
			{
				if (k.startsWith(type.name() + "|"))
				{
					b.setSelected(true);
				}
			});
			JCheckBox header = headers.get(type);
			if (header != null)
			{
				header.setSelected(true);
			}
		}
		minutesTouched = false;
		selectionChanged();
	}

	private List<String> selection()
	{
		return boxes.entrySet().stream().filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey)
			.collect(Collectors.toList());
	}

	private void selectionChanged()
	{
		if (minutesTouched)
		{
			return;
		}
		int max = 0;
		for (String key : selection())
		{
			max = Math.max(max, PatchType.valueOf(key.substring(0, key.indexOf('|'))).getGrowMinutes());
		}
		if (max > 0)
		{
			repeatMinutes.setValue(max);
			minutesTouched = false;
		}
	}

	private void fillPresets(String select)
	{
		preset.removeAllItems();
		preset.addItem(NO_PRESET);
		store.getFarmingPresets().keySet().forEach(preset::addItem);
		preset.setSelectedItem(select == null ? NO_PRESET : select);
	}

	private void loadPreset()
	{
		Object name = preset.getSelectedItem();
		if (name == null || NO_PRESET.equals(name))
		{
			return;
		}
		List<String> entries = store.getFarmingPresets().get(name.toString());
		if (entries == null)
		{
			return;
		}
		boxes.forEach((k, b) -> b.setSelected(entries.contains(k)));
		title.setText(name.toString());
		minutesTouched = false;
		selectionChanged();
	}

	private void savePreset()
	{
		List<String> sel = selection();
		if (sel.isEmpty())
		{
			JOptionPane.showMessageDialog(this, "Select some patches first.");
			return;
		}
		String name = JOptionPane.showInputDialog(this, "Preset name:", title.getText().trim());
		if (name == null || name.trim().isEmpty() || NO_PRESET.equals(name.trim()))
		{
			return;
		}
		store.saveFarmingPreset(name.trim(), sel);
		fillPresets(name.trim());
	}

	private void deletePreset()
	{
		Object name = preset.getSelectedItem();
		if (name != null && !NO_PRESET.equals(name))
		{
			store.deleteFarmingPreset(name.toString());
			fillPresets(null);
		}
	}

	private void create()
	{
		List<String> sel = selection();
		if (sel.isEmpty())
		{
			JOptionPane.showMessageDialog(this, "Select at least one patch.");
			return;
		}
		Task t = new Task();
		t.setKind(TaskKind.CHECKLIST);
		t.setAutoTick(AutoTick.FARMING_XP);
		t.setTitle(title.getText().trim().isEmpty() ? "Farming run" : title.getText().trim());
		t.setGroup((String) group.getSelectedItem());
		for (String name : route)
		{
			Location l = FarmingData.location(name);
			List<String> types = new ArrayList<>();
			for (PatchType type : l.getTypes())
			{
				if (sel.contains(type.name() + "|" + l.getName()))
				{
					types.add(type.getLabel());
				}
			}
			if (!types.isEmpty())
			{
				String note = notes.getOrDefault(l.getName(), "");
				t.getSubtasks().add(new Subtask(l.getName() + ": " + String.join(", ", types), false,
					note.isEmpty() ? null : note));
			}
		}
		if (repeat.isSelected())
		{
			t.setRepeat(Repeat.INTERVAL);
			t.setRepeatMinutes((Integer) repeatMinutes.getValue());
		}
		store.saveFarmingRoute(route, notes);
		store.addTask(t);
		onClose.run();
	}

	/** Locations with at least one selected patch, in route order. */
	private List<String> selectedLocations()
	{
		List<String> sel = selection();
		List<String> out = new ArrayList<>();
		for (String name : route)
		{
			if (sel.stream().anyMatch(k -> k.endsWith("|" + name)))
			{
				out.add(name);
			}
		}
		return out;
	}

	private void showSteps()
	{
		List<String> shown = selectedLocations();
		if (shown.isEmpty())
		{
			JOptionPane.showMessageDialog(this, "Select some patches first.");
			return;
		}
		JPanel steps = new JPanel();
		steps.setLayout(new BoxLayout(steps, BoxLayout.Y_AXIS));
		JLabel heading = new JLabel("Run steps");
		heading.setFont(FontManager.getRunescapeBoldFont());
		steps.add(left(heading));
		steps.add(left(info("The order you visit the locations in, and a note for each step (shown in the overlay "
			+ "and on hover). Saved for all your farming runs.")));
		steps.add(Box.createVerticalStrut(6));

		for (int i = 0; i < shown.size(); i++)
		{
			String name = shown.get(i);
			JPanel row = new JPanel(new BorderLayout(2, 2));
			row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			row.setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));
			JLabel label = new JLabel("<html><body style='width:120px'>" + (i + 1) + ". " + TaskRow.escape(name) + "</body></html>");
			label.setFont(FontManager.getRunescapeSmallFont());
			row.add(label, BorderLayout.CENTER);
			JPanel arrows = new JPanel(new GridLayout(1, 0, 2, 0));
			arrows.setOpaque(false);
			JButton up = new JButton("\u25B2");
			up.setToolTipText("Earlier");
			up.setMargin(new java.awt.Insets(0, 3, 0, 3));
			up.setEnabled(i > 0);
			int index = i;
			up.addActionListener(e -> move(shown, index, -1));
			JButton down = new JButton("\u25BC");
			down.setToolTipText("Later");
			down.setMargin(new java.awt.Insets(0, 3, 0, 3));
			down.setEnabled(i < shown.size() - 1);
			down.addActionListener(e -> move(shown, index, 1));
			arrows.add(up);
			arrows.add(down);
			row.add(arrows, BorderLayout.EAST);
			JTextField note = new JTextField(notes.getOrDefault(name, ""));
			note.setToolTipText("Note for this step, e.g. Fairy ring ALQ");
			note.getDocument().addDocumentListener(new javax.swing.event.DocumentListener()
			{
				private void changed()
				{
					notes.put(name, note.getText());
				}

				@Override
				public void insertUpdate(javax.swing.event.DocumentEvent e)
				{
					changed();
				}

				@Override
				public void removeUpdate(javax.swing.event.DocumentEvent e)
				{
					changed();
				}

				@Override
				public void changedUpdate(javax.swing.event.DocumentEvent e)
				{
					changed();
				}
			});
			row.add(note, BorderLayout.SOUTH);
			steps.add(left(row));
			steps.add(Box.createVerticalStrut(2));
		}

		JPanel buttons = new JPanel(new GridLayout(1, 0, 4, 0));
		JButton reset = new JButton("Default order");
		reset.addActionListener(e ->
		{
			route.clear();
			FarmingData.LOCATIONS.forEach(l -> route.add(l.getName()));
			showSteps();
		});
		JButton back = new JButton("Done");
		back.addActionListener(e ->
		{
			store.saveFarmingRoute(route, notes);
			removeAll();
			add(selection, BorderLayout.NORTH);
			revalidate();
			repaint();
		});
		buttons.add(reset);
		buttons.add(back);
		steps.add(Box.createVerticalStrut(6));
		steps.add(left(buttons));

		removeAll();
		add(steps, BorderLayout.NORTH);
		revalidate();
		repaint();
	}

	/** Moves a shown location before/after its shown neighbour; hidden locations keep their places. */
	private void move(List<String> shown, int index, int direction)
	{
		String a = shown.get(index);
		String b = shown.get(index + direction);
		int ia = route.indexOf(a);
		int ib = route.indexOf(b);
		route.set(ia, b);
		route.set(ib, a);
		showSteps();
	}

	private static JComponent info(String text)
	{
		JLabel l = new JLabel("<html><body style='width:170px'>" + text + "</body></html>");
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		return l;
	}

	private static <T extends JComponent> T left(T c)
	{
		c.setAlignmentX(Component.LEFT_ALIGNMENT);
		return c;
	}
}
