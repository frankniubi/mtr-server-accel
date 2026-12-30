package ai.frankrail.mtrserveraccel.mixin;

import ai.frankrail.mtrserveraccel.MtrServerAccel;
import ai.frankrail.mtrserveraccel.ServerTickFilter;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityTicker;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.world.World;
import org.mtr.mapping.mapper.BlockWithEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockWithEntity.class)
public interface BlockWithEntityMixin {

	@Inject(method = "getTicker", at = @At("HEAD"), cancellable = true)
	default <T extends BlockEntity> void mtrAccel$skipNoopServerTicker(
			World world,
			BlockState state,
			BlockEntityType<T> type,
			CallbackInfoReturnable<BlockEntityTicker<T>> cir
	) {
		if (world != null && !world.isClient && MtrServerAccel.SKIP_NOOP_BE_TICKERS) {
			if (!ServerTickFilter.needsServerTick(type, state)) {
				cir.setReturnValue(null);
			}
		}
	}
}
