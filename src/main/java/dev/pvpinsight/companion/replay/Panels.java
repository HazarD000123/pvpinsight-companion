package dev.pvpinsight.companion.replay;

import dev.pvpinsight.companion.Settings;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
//#if MC < 26.1
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
//#endif

/** PvPInsight's own replay panels, shown only when the clean controls are off. */
public final class Panels {
	private Panels() {}

	public static Object wrap(Object listener) {
		//#if MC < 26.1
		if (listener instanceof HudRenderCallback theirs && mine(listener)) {
			return (HudRenderCallback) (g, delta) -> {
				if (!hidden(theirs)) theirs.onHudRender(g, delta);
			};
		}
		//#endif
		return listener;
	}

	public static HudElement wrap(HudElement theirs) {
		if (!mine(theirs)) return theirs;
		//#if MC >= 26.1
		return (g, delta) -> {
			if (!hidden(theirs)) theirs.extractRenderState(g, delta);
		};
		//#else
		return theirs;
		//#endif
	}

	private static boolean mine(Object listener) {
		return listener.getClass().getName().startsWith("com.simplecore.");
	}

	private static boolean hidden(Object theirs) {
		return Settings.get().cleanReplay && PvpReplay.isPanel(theirs) && PvpReplay.current() != null;
	}
}
