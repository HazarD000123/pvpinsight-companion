package dev.pvpinsight.companion.ui;

import dev.pvpinsight.companion.Settings;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** A small button on PvPInsight's own menu that opens the companion. Uses Fabric's screen events, no mixins. */
public final class PvPInsightButton {
	private static final String LABEL = "Explain my stats";

	private static float width;

	private PvPInsightButton() {}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			// Its class names are scrambled each release, but the package and the title are not.
			if (!screen.getClass().getName().startsWith("com.simplecore.") || !screen.getTitle().getString().equals("PvPInsight")) return;
			//#if MC >= 26.1
			ScreenEvents.afterExtract(screen)
			//#else
			ScreenEvents.afterRender(screen)
			//#endif
				.register((s, g, mx, my, delta) -> {
				if (!Settings.get().buttonInPvPInsight) return;
				Canvas c = new Canvas(g, CompanionScreen.scale());
				float[] b = box(c.u, c.width(LABEL, Ui.SMALL, true) + 20);
				boolean over = inside(b, mx * mc.getWindow().getGuiScale() / c.u, my * mc.getWindow().getGuiScale() / c.u);
				c.rect(b[0], b[1], b[2], b[3], 6, over ? 0xFFFFFFFF : Theme.accent());
				c.text(LABEL, b[0] + 10, b[1] + b[3] / 2, Ui.SMALL, true, Theme.ink());
				c.end();
				width = b[2];
			});
			//#if MC >= 1.21.9
			ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> {
				double x = e.x(), y = e.y();
			//#else
			ScreenMouseEvents.allowMouseClick(screen).register((s, x, y, button) -> {
			//#endif
				float u = CompanionScreen.scale(), k = mc.getWindow().getGuiScale() / u;
				if (!Settings.get().buttonInPvPInsight || !inside(box(u, width), (float) x * k, (float) y * k)) return true;
				mc.setScreen(new CompanionScreen(s));
				return false;
			});
		});
	}

	/** Bottom right corner. */
	private static float[] box(float u, float w) {
		var win = Minecraft.getInstance().getWindow();
		return new float[] {win.getWidth() / u - w - 6, win.getHeight() / u - 24, w, 18};
	}

	private static boolean inside(float[] b, float x, float y) {
		return x >= b[0] && x < b[0] + b[2] && y >= b[1] && y < b[1] + b[3];
	}
}
