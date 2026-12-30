package ai.frankrail.mtrserveraccel.mixin;

import ai.frankrail.mtrserveraccel.RailAccel;
import org.mtr.core.generated.data.RailSchema;
import org.mtr.core.serializer.ReaderBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RailSchema.class, remap = false)
public abstract class RailSchemaMixin {

	@Inject(method = "updateData", at = @At("TAIL"))
	private void mtrAccel$onUpdateData(ReaderBase readerBase, CallbackInfo ci) {
		if ((Object) this instanceof RailAccel accel) {
			accel.mtrAccel$invalidateSignalColors();
		}
	}
}
