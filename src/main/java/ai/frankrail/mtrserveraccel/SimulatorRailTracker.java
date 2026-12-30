package ai.frankrail.mtrserveraccel;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.VehiclePosition;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.concurrent.ConcurrentLinkedQueue;

public final class SimulatorRailTracker {

	private static final int MAX_VP_POOL = 4096;
	private static final int MAX_INNER_MAP_POOL = 2048;

	private static final ThreadLocal<Context> CURRENT = new ThreadLocal<>();
	private static final ConcurrentLinkedQueue<Rail> OFF_THREAD_MANUAL_RAILS = new ConcurrentLinkedQueue<>();

	private SimulatorRailTracker() {
	}

	public static final class Context {
		public final ObjectArrayList<Rail> dirtyBlockedRails = new ObjectArrayList<>();
		public final ObjectArrayList<Rail> dirtyManualRails = new ObjectArrayList<>();
		public final ObjectArrayList<VehiclePosition> vpPool = new ObjectArrayList<>();
		public final ObjectArrayList<Object2ObjectAVLTreeMap<Position, VehiclePosition>> innerMapPool = new ObjectArrayList<>();
	}

	public static void enter(Context ctx) {
		CURRENT.set(ctx);
		Rail pending;
		while ((pending = OFF_THREAD_MANUAL_RAILS.poll()) != null) {
			final RailAccel accel = (RailAccel) (Object) pending;
			if (!accel.mtrAccel$isManualDirty()) {
				accel.mtrAccel$setManualDirty(true);
				ctx.dirtyManualRails.add(pending);
			}
		}
	}

	public static void exit() {
		CURRENT.remove();
	}

	public static void markBlocked(Rail rail) {
		final Context ctx = CURRENT.get();
		if (ctx == null) {
			return;
		}
		final RailAccel accel = (RailAccel) (Object) rail;
		if (!accel.mtrAccel$isBlockedDirty()) {
			accel.mtrAccel$setBlockedDirty(true);
			ctx.dirtyBlockedRails.add(rail);
		}
	}

	public static void markManualBlocked(Rail rail) {
		final Context ctx = CURRENT.get();
		if (ctx == null) {
			OFF_THREAD_MANUAL_RAILS.add(rail);
			return;
		}
		final RailAccel accel = (RailAccel) (Object) rail;
		if (!accel.mtrAccel$isManualDirty()) {
			accel.mtrAccel$setManualDirty(true);
			ctx.dirtyManualRails.add(rail);
		}
	}

	public static VehiclePosition acquireVehiclePosition() {
		final Context ctx = CURRENT.get();
		if (ctx != null && !ctx.vpPool.isEmpty()) {
			return ctx.vpPool.pop();
		}
		return new VehiclePosition();
	}

	public static Object2ObjectAVLTreeMap<Position, VehiclePosition> acquireInnerMap() {
		final Context ctx = CURRENT.get();
		if (ctx != null && !ctx.innerMapPool.isEmpty()) {
			return ctx.innerMapPool.pop();
		}
		return new Object2ObjectAVLTreeMap<>();
	}

	public static void recycleOuterMap(
			Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>> outer,
			Context ctx
	) {
		if (outer.isEmpty()) {
			return;
		}
		for (final Object2ObjectAVLTreeMap<Position, VehiclePosition> inner : outer.values()) {
			if (!inner.isEmpty()) {
				for (final VehiclePosition vp : inner.values()) {
					if (ctx.vpPool.size() < MAX_VP_POOL) {
						((VehiclePositionAccel) vp).mtrAccel$reset();
						ctx.vpPool.add(vp);
					}
				}
				inner.clear();
			}
			if (ctx.innerMapPool.size() < MAX_INNER_MAP_POOL) {
				ctx.innerMapPool.add(inner);
			}
		}
		outer.clear();
	}
}
