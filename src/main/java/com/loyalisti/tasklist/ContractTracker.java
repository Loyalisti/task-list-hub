package com.loyalisti.tasklist;

import com.loyalisti.tasklist.model.TaskKind;
import java.util.Objects;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.eventbus.Subscribe;
import java.util.function.Supplier;
import lombok.Setter;
import net.runelite.client.plugins.timetracking.SummaryState;
import net.runelite.client.plugins.timetracking.farming.CropState;
import net.runelite.client.plugins.timetracking.farming.FarmingContractManager;
import net.runelite.client.plugins.timetracking.farming.Produce;

/**
 * Farming Guild contracts, from the same varbits the core Time Tracking plugin reads (contract crop,
 * "grown" flag) plus the completed-contracts counter. The patch status (empty, growing, diseased,
 * dead, grown) and the grow time come from Time Tracking's contract manager, the same data as its
 * contract info box; it can only see disease or death when the player is at the Farming Guild. While the crop
 * grows the task is filed under Done until it's grown. A contract counts when it's turned in: the
 * counter goes up, or the "grown" flag clears without a new crop being grown.
 */
@Singleton
public class ContractTracker
{
	private static final int CHECK_EVERY_TICKS = 3;

	private final Client client;
	private final TaskStore store;
	private int ticks;
	/** Values seen earlier this session; -1 = not read yet. */
	private int lastCount = -1;
	private int lastComplete = -1;

	@Inject
	ContractTracker(Client client, TaskStore store)
	{
		this.client = client;
		this.store = store;
	}

	private long sessionStart = System.currentTimeMillis();

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (e.getGameState() == GameState.LOGIN_SCREEN || e.getGameState() == GameState.HOPPING)
		{
			lastCount = -1;
			lastComplete = -1;
			sessionStart = Long.MAX_VALUE;
		}
		else if (e.getGameState() == GameState.LOGGED_IN && sessionStart == Long.MAX_VALUE)
		{
			sessionStart = System.currentTimeMillis();
		}
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		if (client.getGameState() != GameState.LOGGED_IN || !store.hasContractTask())
		{
			return;
		}
		if (++ticks < CHECK_EVERY_TICKS && !store.hasUncounted(TaskKind.FARMING_CONTRACT))
		{
			return;
		}
		ticks = 0;
		if (System.currentTimeMillis() - sessionStart < AccountTracker.SESSION_SETTLE_MS)
		{
			return; // varbits may not be the account's real values yet
		}

		int count = client.getVarbitValue(VarbitID.FARMGUILD_CONTRACT_COUNT);
		int complete = client.getVarbitValue(VarbitID.FARMGUILD_CONTRACT_COMPLETE);
		int type = client.getVarbitValue(VarbitID.FARMGUILD_CONTRACT_TYPE);
		int turnedIn = 0;
		if (lastCount >= 0)
		{
			if (count > lastCount)
			{
				turnedIn = count - lastCount;
			}
			else if (lastComplete > 0 && complete == 0)
			{
				turnedIn = 1;
			}
		}
		lastCount = count;
		lastComplete = complete;

		long readyAt = 0;
		Boolean growing = false;
		String detail;
		if (complete > 0)
		{
			detail = "Grown: turn it in to Guildmaster Jane";
		}
		else if (type <= 0)
		{
			detail = "Get a contract from Guildmaster Jane";
		}
		else
		{
			String crop = cropName(type);
			FarmingContractManager tt = contractManager == null ? null : contractManager.get();
			if (tt == null || tt.getContract() == null)
			{
				growing = null;
				detail = "Grow " + crop + " (turn on Time Tracking for the patch status)";
			}
			else
			{
				SummaryState summary = tt.getSummary();
				CropState state = tt.getContractCropState();
				long done = tt.getCompletionTime();
				switch (summary == null ? SummaryState.UNKNOWN : summary)
				{
					case EMPTY:
						detail = "Plant " + crop + " (the patch is empty)";
						break;
					case OCCUPIED:
						detail = "The patch has another crop: clear it, then plant " + crop;
						break;
					case COMPLETED:
						detail = crop + " is grown: harvest it, then see Jane";
						break;
					case IN_PROGRESS:
						if (state == CropState.DEAD)
						{
							detail = crop + " died: dig up the patch and plant again";
						}
						else if (state == CropState.DISEASED)
						{
							detail = crop + " is diseased: cure it (plant cure) or it dies";
						}
						else
						{
							boolean known = done > 0 && done != Long.MAX_VALUE;
							readyAt = known ? done * 1000 : 0;
							growing = true;
							detail = crop + " growing (disease only shows when you visit the guild)";
						}
						break;
					default:
						growing = null;
						detail = "Grow " + crop + " (visit the Farming Guild to update the patch status)";
				}
			}
		}
		int turned = turnedIn;
		long ready = readyAt;
		store.updateContracts(t ->
		{
			boolean changed = !t.isCounted() || turned > 0 || !Objects.equals(detail, t.getDetail());
			t.setCounted(true);
			t.setProgress(t.getProgress() + turned);
			t.setDetail(detail);
			// the grow timer as the task's countdown: "ready in ..." and a notification when grown;
			// small changes of the estimate don't reset the notification
			if (Math.abs(ready - t.getReadyAt()) > 60_000)
			{
				t.setReadyAt(ready);
				t.setReadyNotified(false);
				changed = true;
			}
			return changed;
		}, growing);
	}

	/** The core Time Tracking plugin's contract tracker (patch status), or null when it isn't running. */
	@Setter
	private Supplier<FarmingContractManager> contractManager;

	/** "Magic tree (Tree patch)", using the core Time Tracking plugin's crop list. */
	private static String cropName(int contractValue)
	{
		for (Produce p : Produce.values())
		{
			if (p.getContractVarbitValue() == contractValue)
			{
				return p.getName() + " (" + p.getPatchImplementation().getName() + " patch)";
			}
		}
		return "the contract crop";
	}
}
