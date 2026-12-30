package ai.frankrail.mtrserveraccel;

import org.mtr.core.simulation.Simulator;

public interface RailAccel {

	void mtrAccel$invalidateSignalColors();

	boolean mtrAccel$fastTick1(Simulator simulator, boolean hasClients);

	boolean mtrAccel$fastTick2(long millisElapsed);

	boolean mtrAccel$isBlockedDirty();

	void mtrAccel$setBlockedDirty(boolean dirty);

	boolean mtrAccel$isManualDirty();

	void mtrAccel$setManualDirty(boolean dirty);
}
