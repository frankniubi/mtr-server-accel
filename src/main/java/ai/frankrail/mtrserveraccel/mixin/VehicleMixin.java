package ai.frankrail.mtrserveraccel.mixin;

import ai.frankrail.mtrserveraccel.SimulatorRailTracker;
import org.mtr.core.data.Client;
import org.mtr.core.data.Data;
import org.mtr.core.data.Depot;
import org.mtr.core.data.PathData;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Siding;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.Vehicle;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.core.data.VehiclePosition;
import org.mtr.core.generated.data.VehicleSchema;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntIterator;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = Vehicle.class, remap = false)
public abstract class VehicleMixin extends VehicleSchema {

	@Shadow
	@Final
	public VehicleExtraData vehicleExtraData;

	@Shadow
	@Final
	private Siding siding;

	protected VehicleMixin(TransportMode transportMode, Data data) {
		super(transportMode, data);
	}

	@Shadow
	public abstract boolean getIsOnRoute();

	@Shadow
	public abstract boolean closeToDepot();

	/**
	 * @author FrankRailAI
	 * @reason Eliminate Position.getMin/Max, DoubleDoubleImmutablePair, capturing lambda, and VehiclePosition allocations.
	 */
	@Overwrite
	private void writeVehiclePositions(
			int currentIndex,
			Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>> vehiclePositions
	) {
		final Simulator simulator = (siding != null && siding.area != null && data instanceof Simulator) ? (Simulator) data : null;
		final boolean hasClients = simulator != null && !simulator.clients.isEmpty();

		boolean hasBounds = false;
		long minX = Long.MAX_VALUE, minY = Long.MAX_VALUE, minZ = Long.MAX_VALUE;
		long maxX = Long.MIN_VALUE, maxY = Long.MIN_VALUE, maxZ = Long.MIN_VALUE;

		final double totalLength = vehicleExtraData.getTotalVehicleLength();
		final double lowerProgress = railProgress - totalLength;
		final double upperProgress = railProgress - 0.01;
		final boolean continuous = transportMode.continuousMovement;
		final boolean onRoute = getIsOnRoute();

		int index = currentIndex;
		while (index >= 0) {
			final PathData pathData = vehicleExtraData.immutablePath.get(index);
			final Position position1 = pathData.getOrderedPosition1();
			final Position position2 = pathData.getOrderedPosition2();

			if (hasClients) {
				final long x1 = position1.getX(), y1 = position1.getY(), z1 = position1.getZ();
				final long x2 = position2.getX(), y2 = position2.getY(), z2 = position2.getZ();
				if (!hasBounds) {
					minX = Math.min(x1, x2); maxX = Math.max(x1, x2);
					minY = Math.min(y1, y2); maxY = Math.max(y1, y2);
					minZ = Math.min(z1, z2); maxZ = Math.max(z1, z2);
					hasBounds = true;
				} else {
					if (x1 < minX) minX = x1; if (x2 < minX) minX = x2;
					if (x1 > maxX) maxX = x1; if (x2 > maxX) maxX = x2;
					if (y1 < minY) minY = y1; if (y2 < minY) minY = y2;
					if (y1 > maxY) maxY = y1; if (y2 > maxY) maxY = y2;
					if (z1 < minZ) minZ = z1; if (z2 < minZ) minZ = z2;
					if (z1 > maxZ) maxZ = z1; if (z2 > maxZ) maxZ = z2;
				}
			}

			final double endDist = pathData.getEndDistance();
			if (lowerProgress > endDist) {
				break;
			}

			if (!continuous && onRoute && index > 0) {
				final double startDist = pathData.getStartDistance();
				final double distFromStart = Utilities.clamp(lowerProgress, startDist, endDist) - startDist;
				final double distToEnd = endDist - Utilities.clamp(upperProgress, startDist, endDist);
				final double left = pathData.reversePositions ? distToEnd : distFromStart;
				final double right = (endDist - startDist) - (pathData.reversePositions ? distFromStart : distToEnd);
				if (right - left > 0.01) {
					Object2ObjectAVLTreeMap<Position, VehiclePosition> inner = vehiclePositions.get(position1);
					if (inner == null) {
						inner = SimulatorRailTracker.acquireInnerMap();
						vehiclePositions.put(position1, inner);
					}
					VehiclePosition vp = inner.get(position2);
					if (vp == null) {
						vp = SimulatorRailTracker.acquireVehiclePosition();
						inner.put(position2, vp);
					}
					vp.addSegment(left, right, id);
					pathData.isSignalBlocked(id, Rail.BlockReservation.CURRENTLY_RESERVE);
				}
			}

			index--;
		}

		if (siding != null) {
			final VehicleExtraDataInvoker extraInvoker = (VehicleExtraDataInvoker) (Object) vehicleExtraData;
			if (simulator != null) {
				final boolean needsUpdate = extraInvoker.mtrAccel$checkForUpdate();
				if (hasClients) {
					final int pathUpdateIndex = continuous ? 0 : Math.max(0, index + 1);
					final Vehicle self = (Vehicle) (Object) this;
					final boolean notCloseToDepot = !closeToDepot();
					for (final Client client : simulator.clients) {
						final Position position = client.getPosition();
						final double updateRadius = client.getUpdateRadius();
						if (!hasBounds
								? siding.area.inArea(position, updateRadius)
								: Utilities.isBetween(position, minX, minY, minZ, maxX, maxY, maxZ, updateRadius)
										|| (notCloseToDepot && extraInvoker.mtrAccel$hasRidingEntity(client.uuid))) {
							client.update(self, needsUpdate, pathUpdateIndex);
						}
					}
				}
			}

			extraInvoker.mtrAccel$setRoutePlatformInfo((Depot) siding.area, currentIndex);
		}
	}

	/**
	 * @author FrankRailAI
	 * @reason Inline getBlockedBounds arithmetic to eliminate DoubleDoubleImmutablePair allocations.
	 */
	@Overwrite
	private double railBlockedDistance(
			int currentIndex,
			double checkRailProgress,
			double checkDistance,
			ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> vehiclePositions,
			boolean reserveRail,
			boolean secondPass
	) {
		if (vehiclePositions == null) {
			return -1;
		}
		int index = currentIndex;
		final int pathSize = vehicleExtraData.immutablePath.size();
		final double checkRailProgressEnd = checkRailProgress + checkDistance + transportMode.stoppingSpace;

		while (index < pathSize) {
			final PathData pathData = vehicleExtraData.immutablePath.get(index);
			final double startDist = pathData.getStartDistance();

			if (startDist >= checkRailProgressEnd) {
				return -1;
			}

			final double blockedStartOffset = Math.max(0, startDist - checkRailProgress);

			if (checkAndBlockSignal(index, vehiclePositions, reserveRail, secondPass)) {
				return blockedStartOffset;
			} else {
				final double endDist = pathData.getEndDistance();
				if (Utilities.isIntersecting(startDist, endDist, checkRailProgress, checkRailProgressEnd)) {
					final double distFromStart = Utilities.clamp(checkRailProgress, startDist, endDist) - startDist;
					final double distToEnd = endDist - Utilities.clamp(checkRailProgressEnd, startDist, endDist);
					final double left = pathData.reversePositions ? distToEnd : distFromStart;
					final double right = (endDist - startDist) - (pathData.reversePositions ? distFromStart : distToEnd);
					final Position p1 = pathData.getOrderedPosition1();
					final Position p2 = pathData.getOrderedPosition2();
					for (int i = 0; i < 2; i++) {
						final VehiclePosition vehiclePosition = Data.tryGet(vehiclePositions.get(i), p1, p2);
						if (vehiclePosition != null) {
							final double closestOverlap = vehiclePosition.getClosestOverlap(left, right, pathData.reversePositions, id);
							if (closestOverlap >= 0) {
								return Math.max(0, blockedStartOffset + closestOverlap - transportMode.stoppingSpace);
							}
						}
					}
				}
			}

			index++;
		}

		return -1;
	}

	/**
	 * @author FrankRailAI
	 * @reason Early-exit on empty signals and replace IntStream.noneMatch with zero-allocation IntIterator loop.
	 */
	@Overwrite
	private boolean checkAndBlockSignal(
			int currentIndex,
			ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> vehiclePositions,
			boolean reserveRail,
			boolean secondPass
	) {
		final PathData firstPathData = vehicleExtraData.immutablePath.get(currentIndex);

		if (secondPass) {
			return firstPathData.isSignalBlocked(id, Rail.BlockReservation.DO_NOT_RESERVE);
		}

		final IntAVLTreeSet signalColors = firstPathData.getSignalColors();
		if (signalColors.isEmpty()) {
			return false;
		}

		final int pathSize = vehicleExtraData.immutablePath.size();
		int index = currentIndex + 1;

		while (index < pathSize) {
			final PathData pathData = vehicleExtraData.immutablePath.get(index);
			final IntAVLTreeSet nextColors = pathData.getSignalColors();

			boolean anyMatch = false;
			if (!nextColors.isEmpty()) {
				final IntIterator it = nextColors.iterator();
				while (it.hasNext()) {
					if (signalColors.contains(it.nextInt())) {
						anyMatch = true;
						break;
					}
				}
			}

			if (!anyMatch) {
				final double totalLen = vehicleExtraData.getTotalVehicleLength();
				final double blockedDist = railBlockedDistance(index, pathData.getStartDistance(), totalLen, vehiclePositions, false, true);
				return (blockedDist >= 0 && blockedDist < totalLen)
						|| firstPathData.isSignalBlocked(id, reserveRail ? Rail.BlockReservation.PRE_RESERVE : Rail.BlockReservation.DO_NOT_RESERVE);
			}

			index++;
		}

		return false;
	}
}
