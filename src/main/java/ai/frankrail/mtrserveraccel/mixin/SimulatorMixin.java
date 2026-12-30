package ai.frankrail.mtrserveraccel.mixin;

import ai.frankrail.mtrserveraccel.RailAccel;
import ai.frankrail.mtrserveraccel.SimulatorRailTracker;
import org.mtr.core.Main;
import org.mtr.core.data.Client;
import org.mtr.core.data.Data;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Lift;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Siding;
import org.mtr.core.data.VehiclePosition;
import org.mtr.core.directions.DirectionsFinder;
import org.mtr.core.servlet.MessageQueue;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.core.servlet.QueueObject;
import org.mtr.core.simulation.Simulator;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArraySet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = Simulator.class, remap = false)
public abstract class SimulatorMixin extends Data {

	@Unique
	private final SimulatorRailTracker.Context mtrAccel$ctx = new SimulatorRailTracker.Context();

	@Shadow
	private long lastMillis;

	@Shadow
	private boolean autoSave;

	@Shadow
	@Final
	public ObjectArraySet<Client> clients;

	@Shadow
	@Final
	public DirectionsFinder directionsFinder;

	@Shadow
	@Final
	private MessageQueue<Runnable> queuedRuns;

	@Shadow
	@Final
	private ObjectImmutableList<ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>>> vehiclePositions;

	@Shadow
	@Final
	private MessageQueue<QueueObject> messageQueueC2S;

	@Shadow
	protected abstract void save(boolean useReducedHash);

	/**
	 * @author FrankRailAI
	 * @reason Eliminate O(13k rails) idle tick1/tick2 loops + CallbackInfo churn, pool VehiclePosition maps, and avoid per-tick capturing lambdas.
	 */
	@Overwrite
	private void tick(long millisElapsed) {
		lastMillis = getCurrentMillis();
		setCurrentMillis(lastMillis + millisElapsed);

		final Simulator self = (Simulator) (Object) this;
		SimulatorRailTracker.enter(mtrAccel$ctx);
		try {
			// 1. Rotate vehiclePositions in-place, recycling outer/inner maps and VehiclePosition objects
			for (int i = 0, n = vehiclePositions.size(); i < n; i++) {
				final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> list = vehiclePositions.get(i);
				if (!list.isEmpty()) {
					final Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>> recycled = list.remove(0);
					SimulatorRailTracker.recycleOuterMap(recycled, mtrAccel$ctx);
					list.add(recycled);
				} else {
					list.add(new Object2ObjectAVLTreeMap<>());
				}
			}

			// 2. Rail tick1: full scan only when clients are connected; otherwise O(active blocked rails)
			final boolean hasClients = !clients.isEmpty();
			final ObjectArrayList<Rail> dirtyBlocked = mtrAccel$ctx.dirtyBlockedRails;
			if (hasClients) {
				for (final Rail rail : rails) {
					((RailAccel) (Object) rail).mtrAccel$fastTick1(self, true);
				}
				// Compact dirtyBlocked to match cleared flags
				for (int i = dirtyBlocked.size() - 1; i >= 0; i--) {
					if (!((RailAccel) (Object) dirtyBlocked.get(i)).mtrAccel$isBlockedDirty()) {
						final int last = dirtyBlocked.size() - 1;
						if (i != last) {
							dirtyBlocked.set(i, dirtyBlocked.get(last));
						}
						dirtyBlocked.remove(last);
					}
				}
			} else {
				for (int i = dirtyBlocked.size() - 1; i >= 0; i--) {
					final Rail rail = dirtyBlocked.get(i);
					if (!((RailAccel) (Object) rail).mtrAccel$fastTick1(self, false)) {
						final int last = dirtyBlocked.size() - 1;
						if (i != last) {
							dirtyBlocked.set(i, dirtyBlocked.get(last));
						}
						dirtyBlocked.remove(last);
					}
				}
			}

			// 3. Rail tick2: O(manually blocked rails), usually 0
			final ObjectArrayList<Rail> dirtyManual = mtrAccel$ctx.dirtyManualRails;
			for (int i = dirtyManual.size() - 1; i >= 0; i--) {
				final Rail rail = dirtyManual.get(i);
				if (!((RailAccel) (Object) rail).mtrAccel$fastTick2(millisElapsed)) {
					final int last = dirtyManual.size() - 1;
					if (i != last) {
						dirtyManual.set(i, dirtyManual.get(last));
					}
					dirtyManual.remove(last);
				}
			}

			// 4. Depots
			for (final Depot depot : depots) {
				depot.tick();
			}

			// 5. Sidings tick & cleanup
			if (sidings.removeIf(Siding::tick)) {
				sync();
			}

			// 6. Simulate trains
			for (final Siding siding : sidings) {
				siding.simulateTrain(millisElapsed, vehiclePositions.get(siding.getTransportModeOrdinal()));
			}

			// 7. Client updates
			if (hasClients) {
				for (final Client client : clients) {
					client.sendUpdates(self);
				}
			}

			// 8. Autosave
			if (autoSave) {
				save(true);
				autoSave = false;
			}

			// 9. Lifts
			for (final Lift lift : lifts) {
				lift.tick(millisElapsed);
			}

			// 10. Queued runs, directions, C2S messages
			queuedRuns.process(Runnable::run);
			directionsFinder.tick();
			messageQueueC2S.process(queueObject -> queueObject.runCallback(OperationProcessor.process(queueObject.key, queueObject.data, self)));
		} catch (Throwable e) {
			Main.LOGGER.fatal("", e);
		} finally {
			SimulatorRailTracker.exit();
		}
	}
}
