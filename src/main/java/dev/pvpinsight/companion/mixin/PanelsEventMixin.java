package dev.pvpinsight.companion.mixin;

import dev.pvpinsight.companion.replay.Panels;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Lets PvPInsight's replay panels be switched off where Fabric keeps them (Minecraft 1.21). */
@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.base.event.ArrayBackedEvent", remap = false)
public abstract class PanelsEventMixin {
	@ModifyVariable(method = "register", at = @At("HEAD"), argsOnly = true, require = 0, remap = false)
	private Object companion$wrap(Object listener) {
		return Panels.wrap(listener);
	}
}
