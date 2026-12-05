package dev.pvpinsight.companion;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pvpinsight.companion.data.FightStore;
import dev.pvpinsight.companion.ui.CompanionScreen;
import dev.pvpinsight.companion.ui.FightMessage;
import dev.pvpinsight.companion.replay.AimRecorder;
import dev.pvpinsight.companion.replay.PvpReplay;
import dev.pvpinsight.companion.ui.PvPInsightButton;
import dev.pvpinsight.companion.ui.ReplayControls;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Wires the companion together. */
public final class Companion implements ClientModInitializer {
	public static final String MOD_ID = "pvpinsight_companion", PVPINSIGHT = "simplecore_fabric_bridge";
	public static final Logger LOGGER = LoggerFactory.getLogger("PvPInsight Companion");
	public static final FightMessage MESSAGE = new FightMessage();
	public static final FightStore STORE = new FightStore(MESSAGE::show);
	public static KeyMapping open;
	private final boolean recording = installed();
	private int ticks;

	@Override
	public void onInitializeClient() {
		open = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.pvpinsight_companion.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K,
				//#if MC >= 1.21.9
				KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"))));
				//#else
				"key.category.pvpinsight_companion.main"));
				//#endif
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (open.consumeClick()) if (mc.screen == null) mc.setScreen(new CompanionScreen(null));
			// PvPInsight has no "fight saved" event to listen to, so its file time is checked every 2 seconds, off-thread.
			// Without PvPInsight nothing new can appear, so it is only looked at when the companion opens.
			if (ticks++ % 40 == 0 && (ticks == 1 || recording)) STORE.refresh();
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "fight_message"), (g, delta) -> {
			MESSAGE.draw(g);
			ReplayControls.hud(g);
			AimRecorder.sample(delta.getGameTimeDeltaPartialTick(false));
		});
		PvPInsightButton.register();
		if (recording) {
			STORE.run(PvpReplay::find);
			AimRecorder.register();
			ReplayControls.register();
		}
	}

	public static boolean installed() {
		return FabricLoader.getInstance().isModLoaded(PVPINSIGHT);
	}

	/** Presses PvPInsight's own menu key, so nothing depends on its internal classes. False when that key is unbound or missing. */
	public static boolean openPvPInsight() {
		KeyMapping key = KeyMapping.get("key.pvpinsight.menu");
		if (key == null || key.isUnbound()) return false;
		Minecraft.getInstance().setScreen(null);
		KeyMapping.click(KeyBindingHelper.getBoundKeyOf(key));
		return true;
	}
}
