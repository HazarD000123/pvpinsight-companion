package dev.pvpinsight.companion.mixin;

import dev.pvpinsight.companion.replay.AimRecorder;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While PvPInsight's replay shows your own view, uses the look recorded every frame. PvPInsight answers at the start of
 * these methods too, so this has to be put in before it (low priority).
 */
@Mixin(value = LocalPlayer.class, priority = 500)
public abstract class SmoothAimMixin {
	@Inject(method = "getViewYRot", at = @At("HEAD"), cancellable = true, require = 0)
	private void companion$yaw(float part, CallbackInfoReturnable<Float> cir) {
		float[] v = AimRecorder.view(part);
		if (v != null) cir.setReturnValue(v[0]);
	}

	@Inject(method = "getViewXRot", at = @At("HEAD"), cancellable = true, require = 0)
	private void companion$pitch(float part, CallbackInfoReturnable<Float> cir) {
		float[] v = AimRecorder.view(part);
		if (v != null) cir.setReturnValue(v[1]);
	}
}
