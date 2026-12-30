package ai.frankrail.mtrserveraccel.mixin;

import ai.frankrail.mtrserveraccel.VehiclePositionAccel;
import org.mtr.core.data.VehiclePosition;
import org.mtr.core.tool.Utilities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;

import java.util.Arrays;

@Mixin(value = VehiclePosition.class, remap = false)
public abstract class VehiclePositionMixin implements VehiclePositionAccel {

	@Unique
	private double[] mtrAccel$starts = new double[4];

	@Unique
	private double[] mtrAccel$ends = new double[4];

	@Unique
	private long[] mtrAccel$ids = new long[4];

	@Unique
	private int mtrAccel$count = 0;

	@Override
	public void mtrAccel$reset() {
		mtrAccel$count = 0;
	}

	/**
	 * @author FrankRailAI
	 * @reason Store blocked segments in reusable primitive arrays; eliminates BlockedSegment + ObjectArrayList allocation churn.
	 */
	@Overwrite
	public void addSegment(double startPosition, double endPosition, long vehicleId) {
		final int idx = mtrAccel$count;
		if (idx == mtrAccel$starts.length) {
			final int newLen = idx << 1;
			mtrAccel$starts = Arrays.copyOf(mtrAccel$starts, newLen);
			mtrAccel$ends = Arrays.copyOf(mtrAccel$ends, newLen);
			mtrAccel$ids = Arrays.copyOf(mtrAccel$ids, newLen);
		}
		mtrAccel$starts[idx] = startPosition;
		mtrAccel$ends[idx] = endPosition;
		mtrAccel$ids[idx] = vehicleId;
		mtrAccel$count = idx + 1;
	}

	/**
	 * @author FrankRailAI
	 * @reason Zero-allocation primitive loop over blocked segments.
	 */
	@Overwrite
	public double getClosestOverlap(double startPosition, double endPosition, boolean reversePositions, long vehicleId) {
		double minOverlap = Double.MAX_VALUE;
		boolean foundOverlap = false;
		final double[] starts = mtrAccel$starts;
		final double[] ends = mtrAccel$ends;
		final long[] ids = mtrAccel$ids;
		for (int i = 0, n = mtrAccel$count; i < n; i++) {
			if (vehicleId != ids[i]) {
				final double segStart = starts[i];
				final double segEnd = ends[i];
				if (Utilities.isIntersecting(startPosition, endPosition, segStart, segEnd)) {
					if (reversePositions) {
						minOverlap = Math.min(minOverlap, Math.max(0, endPosition - segEnd));
					} else {
						minOverlap = Math.min(minOverlap, Math.max(0, segStart - startPosition));
					}
					foundOverlap = true;
				}
			}
		}
		return foundOverlap ? minOverlap : -1;
	}
}
