package ai.frankrail.mtrserveraccel.mixin;

import org.mtr.core.data.Depot;
import org.mtr.core.data.VehicleExtraData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.UUID;

@Mixin(value = VehicleExtraData.class, remap = false)
public interface VehicleExtraDataInvoker {

	@Invoker("checkForUpdate")
	boolean mtrAccel$checkForUpdate();

	@Invoker("hasRidingEntity")
	boolean mtrAccel$hasRidingEntity(UUID uuid);

	@Invoker("setRoutePlatformInfo")
	void mtrAccel$setRoutePlatformInfo(Depot depot, int currentIndex);
}
