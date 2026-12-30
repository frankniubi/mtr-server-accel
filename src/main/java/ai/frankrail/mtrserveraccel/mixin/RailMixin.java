package ai.frankrail.mtrserveraccel.mixin;

import ai.frankrail.mtrserveraccel.RailAccel;
import ai.frankrail.mtrserveraccel.SimulatorRailTracker;
import org.mtr.core.data.Client;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.SignalModification;
import org.mtr.core.generated.data.RailSchema;
import org.mtr.core.serializer.ReaderBase;
import org.mtr.core.simulation.Simulator;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2LongAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongIterator;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Rail.class, remap = false)
public abstract class RailMixin extends RailSchema implements RailAccel {

	@Unique
	private static final IntAVLTreeSet mtrAccel$EMPTY_SIGNAL_COLORS = new IntAVLTreeSet();

	@Unique
	private transient IntAVLTreeSet mtrAccel$cachedSignalColors;

	@Unique
	private transient boolean mtrAccel$blockedDirty;

	@Unique
	private transient boolean mtrAccel$manualDirty;

	@Shadow
	private long manualBlockCooldown;

	@Shadow
	@Final
	private ObjectOpenHashSet<Rail> connectedRails1;

	@Shadow
	@Final
	private ObjectOpenHashSet<Rail> connectedRails2;

	@Shadow
	@Final
	@Mutable
	private Long2LongAVLTreeMap preBlockedVehicleIds;

	@Shadow
	@Final
	@Mutable
	private Long2LongAVLTreeMap currentlyBlockedVehicleIds;

	@Shadow
	@Final
	@Mutable
	private Long2LongAVLTreeMap preBlockedVehicleIdsOld;

	@Shadow
	@Final
	@Mutable
	private Long2LongAVLTreeMap currentlyBlockedVehicleIdsOld;

	@Shadow
	@Final
	private LongArrayList manualBlockColors;

	protected RailMixin(ReaderBase readerBase) {
		super(readerBase);
	}

	@Shadow
	public abstract boolean closeTo(Position position, double radius);

	/**
	 * @author FrankRailAI
	 * @reason Cache immutable IntAVLTreeSet view of signalColors; eliminates ~143 MB/s IntAVLTreeSet/boolean[] allocation.
	 */
	@Overwrite
	public IntAVLTreeSet getSignalColors() {
		if (signalColors.isEmpty()) {
			return mtrAccel$EMPTY_SIGNAL_COLORS;
		}
		IntAVLTreeSet cached = mtrAccel$cachedSignalColors;
		if (cached == null) {
			cached = new IntAVLTreeSet();
			for (int i = 0, n = signalColors.size(); i < n; i++) {
				cached.add((int) signalColors.getLong(i));
			}
			mtrAccel$cachedSignalColors = cached;
		}
		return cached;
	}

	@Inject(method = "copySignalColors", at = @At("TAIL"))
	private void mtrAccel$onCopySignalColors(Rail rail, CallbackInfo ci) {
		mtrAccel$cachedSignalColors = null;
	}

	@Inject(method = "applyModification", at = @At("TAIL"))
	private void mtrAccel$onApplyModification(SignalModification signalModification, CallbackInfo ci) {
		mtrAccel$cachedSignalColors = null;
	}

	@Inject(method = "blockRail", at = @At("TAIL"))
	private void mtrAccel$onBlockRail(LongArrayList colors, CallbackInfo ci) {
		SimulatorRailTracker.markManualBlocked((Rail) (Object) this);
	}

	/**
	 * @author FrankRailAI
	 * @reason Replace LongStream allocation with direct zero-alloc iterator check.
	 */
	@Overwrite
	private static boolean isNotBlocked(Long2LongAVLTreeMap blockedVehicleIds, long vehicleId) {
		if (blockedVehicleIds.isEmpty()) {
			return true;
		}
		final LongIterator it = blockedVehicleIds.values().iterator();
		while (it.hasNext()) {
			if (it.nextLong() != vehicleId) {
				return false;
			}
		}
		return true;
	}

	/**
	 * @author FrankRailAI
	 * @reason Track blocked rails in Simulator's dirty set and avoid recursive forEach lambda allocations.
	 */
	@Overwrite
	private static void reserveRail(long vehicleId, long color, ObjectOpenHashSet<Rail> visitedRails, Rail rail, boolean currentlyBlocked) {
		final RailMixin self = (RailMixin) (Object) rail;
		if (!visitedRails.contains(rail) && self.signalColors.contains(color)) {
			(currentlyBlocked ? self.currentlyBlockedVehicleIds : self.preBlockedVehicleIds).put(color, vehicleId);
			SimulatorRailTracker.markBlocked(rail);
			visitedRails.add(rail);
			if (!self.connectedRails1.isEmpty()) {
				for (final Rail connectedRail : self.connectedRails1) {
					reserveRail(vehicleId, color, visitedRails, connectedRail, currentlyBlocked);
				}
			}
			if (!self.connectedRails2.isEmpty()) {
				for (final Rail connectedRail : self.connectedRails2) {
					reserveRail(vehicleId, color, visitedRails, connectedRail, currentlyBlocked);
				}
			}
		}
	}

	@Unique
	private static boolean mtrAccel$sameKeys(Long2LongAVLTreeMap a, Long2LongAVLTreeMap b) {
		final int size = a.size();
		if (size != b.size()) {
			return false;
		}
		if (size == 0) {
			return true;
		}
		final LongIterator it = a.keySet().iterator();
		while (it.hasNext()) {
			if (!b.containsKey(it.nextLong())) {
				return false;
			}
		}
		return true;
	}

	@Override
	public void mtrAccel$invalidateSignalColors() {
		mtrAccel$cachedSignalColors = null;
	}

	@Override
	public boolean mtrAccel$fastTick1(Simulator simulator, boolean hasClients) {
		final boolean preEmpty = preBlockedVehicleIds.isEmpty();
		final boolean preOldEmpty = preBlockedVehicleIdsOld.isEmpty();
		final boolean curEmpty = currentlyBlockedVehicleIds.isEmpty();
		final boolean curOldEmpty = currentlyBlockedVehicleIdsOld.isEmpty();
		final boolean anyBlocked = !preEmpty || !preOldEmpty || !curEmpty || !curOldEmpty;

		if (hasClients) {
			final boolean needsUpdate = anyBlocked && (!mtrAccel$sameKeys(preBlockedVehicleIds, preBlockedVehicleIdsOld)
					|| !mtrAccel$sameKeys(currentlyBlockedVehicleIds, currentlyBlockedVehicleIdsOld));
			final Rail self = (Rail) (Object) this;
			for (final Client client : simulator.clients) {
				if (closeTo(client.getPosition(), client.getUpdateRadius())) {
					client.update(self, needsUpdate);
				}
			}
		}

		if (!anyBlocked) {
			mtrAccel$blockedDirty = false;
			return false;
		}

		if (!preEmpty || !preOldEmpty) {
			preBlockedVehicleIdsOld.clear();
			final Long2LongAVLTreeMap tmpPre = preBlockedVehicleIdsOld;
			preBlockedVehicleIdsOld = preBlockedVehicleIds;
			preBlockedVehicleIds = tmpPre;
		}

		if (!curEmpty || !curOldEmpty) {
			currentlyBlockedVehicleIdsOld.clear();
			final Long2LongAVLTreeMap tmpCur = currentlyBlockedVehicleIdsOld;
			currentlyBlockedVehicleIdsOld = currentlyBlockedVehicleIds;
			currentlyBlockedVehicleIds = tmpCur;
		}

		final boolean stillActive = !preBlockedVehicleIdsOld.isEmpty() || !currentlyBlockedVehicleIdsOld.isEmpty();
		mtrAccel$blockedDirty = stillActive;
		return stillActive;
	}

	@Override
	public boolean mtrAccel$fastTick2(long millisElapsed) {
		if (manualBlockCooldown > 0) {
			if (isNotBlocked(preBlockedVehicleIds, 0)
					&& isNotBlocked(currentlyBlockedVehicleIds, 0)
					&& isNotBlocked(preBlockedVehicleIdsOld, 0)
					&& isNotBlocked(currentlyBlockedVehicleIdsOld, 0)) {
				final Rail self = (Rail) (Object) this;
				for (int i = 0, n = manualBlockColors.size(); i < n; i++) {
					reserveRail(0, manualBlockColors.getLong(i), new ObjectOpenHashSet<>(), self, true);
				}
			}
			manualBlockCooldown = Math.max(0, manualBlockCooldown - millisElapsed);
			if (manualBlockCooldown > 0) {
				return true;
			}
		}
		mtrAccel$manualDirty = false;
		return false;
	}

	@Override
	public boolean mtrAccel$isBlockedDirty() {
		return mtrAccel$blockedDirty;
	}

	@Override
	public void mtrAccel$setBlockedDirty(boolean dirty) {
		mtrAccel$blockedDirty = dirty;
	}

	@Override
	public boolean mtrAccel$isManualDirty() {
		return mtrAccel$manualDirty;
	}

	@Override
	public void mtrAccel$setManualDirty(boolean dirty) {
		mtrAccel$manualDirty = dirty;
	}
}
