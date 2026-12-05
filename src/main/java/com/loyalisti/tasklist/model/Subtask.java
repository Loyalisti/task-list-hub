package com.loyalisti.tasklist.model;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class Subtask
{
	private String title;
	private boolean done;
	/** Shown with the step (overlay, tooltip, map marker), e.g. "Fairy ring ALQ". */
	private String note;
	/**
	 * Optional task behind the step (a "sub-step"), e.g. Items: 40 unidentified minerals. Trackers
	 * update it like any task; when it's complete, the step ticks itself.
	 */
	private Task task;
	/** When the step was ticked (epoch ms, 0 = not done or unknown); farming runs time the patches from it. */
	private long doneAt;
	/** {@link com.loyalisti.tasklist.data.VarCheck} that ticks the step by itself (diary tasks), or null. */
	private String check;

	public Subtask(String title, boolean done, String note, Task task)
	{
		this.title = title;
		this.done = done;
		this.note = note;
		this.task = task;
	}

	public Subtask(String title, boolean done)
	{
		this(title, done, null, null);
	}

	public Subtask(String title, boolean done, String note)
	{
		this(title, done, note, null);
	}

	public Subtask copy()
	{
		Subtask s = new Subtask(title, done, note, task == null ? null : task.copy());
		s.doneAt = doneAt;
		s.check = check;
		return s;
	}
}
