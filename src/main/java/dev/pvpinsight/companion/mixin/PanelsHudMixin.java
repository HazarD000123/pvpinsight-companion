package dev.pvpinsight.companion.mixin;

import dev.pvpinsight.companion.replay.Panels;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Lets PvPInsight's replay panels be switched off where Fabric keeps them (Minecraft 26). */
@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.client.rendering.hud.HudElementRegistryImpl", remap = false)
public abstract class PanelsHudMixin {
	@ModifyVariable(method = "addLast", at = @At("HEAD"), argsOnly = true, require = 0, remap = false)
	private static HudElement companion$wrap(HudElement element) {
		return Panels.wrap(element);
	}
}
