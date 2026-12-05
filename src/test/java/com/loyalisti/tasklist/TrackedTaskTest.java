package com.loyalisti.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.loyalisti.tasklist.model.ItemMode;
import com.loyalisti.tasklist.model.Task;
import com.loyalisti.tasklist.model.TaskKind;
import net.runelite.api.Experience;
import org.junit.Test;

public class TrackedTaskTest
{
	@Test
	public void skillGoalProgressFromStartXp()
	{
		Task t = new Task();
		t.setKind(TaskKind.SKILL);
		t.setGoal(Experience.getXpForLevel(85));
		assertFalse("not counted yet", t.isComplete());
		t.setBaseline(Experience.getXpForLevel(80));
		t.setProgress(Experience.getXpForLevel(80));
		t.setCounted(true);
		assertEquals(0, t.effectiveProgress());
		t.setProgress(Experience.getXpForLevel(85));
		assertTrue(t.isComplete());
	}

	@Test
	public void skillAlreadyPastTargetCompletes()
	{
		Task t = new Task();
		t.setKind(TaskKind.SKILL);
		t.setGoal(1000);
		t.setBaseline(5000);
		t.setProgress(5000);
		t.setCounted(true);
		assertTrue(t.isComplete());
	}

	@Test
	public void killCountModes()
	{
		Task t = new Task();
		t.setKind(TaskKind.KILL_COUNT);
		t.setGoal(50);
		t.setBaseline(40);
		t.setProgress(45);
		t.setCounted(true);
		assertEquals(45, t.effectiveProgress());
		t.setCountMode(ItemMode.GAIN);
		t.setGoal(10);
		assertEquals(5, t.effectiveProgress());
		t.setProgress(50);
		assertTrue(t.isComplete());
		// coming back as a repeating task starts from the current KC
		t.resetProgress();
		assertEquals(0, t.effectiveProgress());
	}

	@Test
	public void slayerWithoutAssignmentIsNotComplete()
	{
		Task t = new Task();
		t.setKind(TaskKind.SLAYER);
		t.setGoal(0);
		assertFalse(t.isComplete());
		t.setGoal(180);
		t.setProgress(180);
		assertTrue(t.isComplete());
	}

	@Test
	public void questStates()
	{
		Task t = new Task();
		t.setKind(TaskKind.QUEST);
		t.setProgress(1);
		assertFalse(t.isComplete());
		t.setProgress(2);
		assertTrue(t.isComplete());
	}

	@Test
	public void repeatingSlayerTaskComesBackWithoutTheOldAssignment()
	{
		Task t = new Task();
		t.setKind(TaskKind.SLAYER);
		t.setTarget("Abyssal demons");
		t.setGoal(180);
		t.setProgress(180);
		t.setCounted(true);
		assertTrue(t.isComplete());
		t.resetProgress();
		assertFalse("must not finish again right away", t.isComplete());
		assertEquals(null, t.getTarget());
		assertEquals("No task - get one from a master", TaskText.progress(t));
	}

	@Test
	public void goalsThatStayReachedCannotRepeat()
	{
		Task skill = new Task();
		skill.setKind(TaskKind.SKILL);
		assertFalse(TaskRules.canRepeat(skill));
		Task kc = new Task();
		kc.setKind(TaskKind.KILL_COUNT);
		assertFalse(TaskRules.canRepeat(kc));
		kc.setCountMode(ItemMode.GAIN);
		assertTrue(TaskRules.canRepeat(kc));
		Task daily = new Task();
		daily.setKind(TaskKind.ACCOUNT);
		daily.setTarget("DAILY_ZAFF");
		assertTrue(TaskRules.canRepeat(daily));
		Task diary = new Task();
		diary.setKind(TaskKind.ACCOUNT);
		diary.setTarget("DIARY_VARROCK_EASY");
		assertFalse(TaskRules.canRepeat(diary));
		Task slayer = new Task();
		slayer.setKind(TaskKind.SLAYER);
		assertTrue(TaskRules.canRepeat(slayer));
	}

	@Test
	public void repeatingKillsStartFromZero()
	{
		for (TaskKind k : new TaskKind[]{TaskKind.NPC_KILLS, TaskKind.COUNTER})
		{
			Task t = new Task();
			t.setKind(k);
			t.setGoal(3);
			t.setProgress(3);
			t.setCounted(true);
			assertTrue(k + " complete", t.isComplete());
			t.resetProgress();
			assertFalse(k + " must start over", t.isComplete());
		}
	}

	@Test
	public void farmingContractsAreOngoing()
	{
		Task t = new Task();
		t.setKind(TaskKind.FARMING_CONTRACT);
		t.setProgress(25);
		t.setCounted(true);
		assertFalse("contract task never completes", t.isComplete());
		assertTrue(t.effectiveProgress() == 25);
		assertTrue(TaskText.progress(t).equals("25 contracts turned in"));
	}

	@Test
	public void subStepsResetWithTheirChecklist()
	{
		Task gloves = new Task();
		gloves.setKind(TaskKind.CHECKLIST);
		Task minerals = new Task();
		minerals.setKind(TaskKind.NPC_KILLS);
		minerals.setGoal(40);
		minerals.setProgress(40);
		minerals.setCounted(true);
		minerals.setDone(true);
		gloves.getSubtasks().add(new com.loyalisti.tasklist.model.Subtask("40 minerals", true, null, minerals));
		gloves.getSubtasks().add(new com.loyalisti.tasklist.model.Subtask("Mining gloves", true));
		assertTrue(gloves.isComplete());
		Task copy = gloves.copy();
		assertTrue("copy keeps the step's task", copy.getSubtasks().get(0).getTask() != null);
		gloves.resetProgress();
		assertFalse(gloves.isComplete());
		assertFalse(gloves.getSubtasks().get(0).getTask().isDone());
		assertEquals(0, gloves.getSubtasks().get(0).getTask().effectiveProgress());
	}

	@Test
	public void inOrderStepsWait()
	{
		Task t = new Task();
		t.setKind(TaskKind.CHECKLIST);
		t.setInOrder(true);
		com.loyalisti.tasklist.model.Subtask a = new com.loyalisti.tasklist.model.Subtask("40 minerals", false);
		com.loyalisti.tasklist.model.Subtask b = new com.loyalisti.tasklist.model.Subtask("Buy gloves", false);
		t.getSubtasks().add(a);
		t.getSubtasks().add(b);
		assertFalse(t.isWaiting(a));
		assertTrue(t.isWaiting(b));
		a.setDone(true);
		assertFalse(t.isWaiting(b));
		t.setInOrder(false);
		a.setDone(false);
		assertFalse("without the option nothing waits", t.isWaiting(b));
	}
}
