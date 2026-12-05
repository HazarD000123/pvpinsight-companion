package dev.pvpinsight.companion.ui;

import dev.pvpinsight.companion.Companion;
import dev.pvpinsight.companion.Settings;
import dev.pvpinsight.companion.logic.Fight;
import dev.pvpinsight.companion.logic.Metric;
import dev.pvpinsight.companion.logic.Stats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/** An optional short line after a fight, about the one thing being practised. Off by default. */
public final class FightMessage {
	private String title, text;
	private long until;

	public void show(Fight f) {
		Settings s = Settings.get();
		if (!s.fightMessage || !f.substantial()) return;
		Metric m = s.focus == null ? Metric.LANDED : s.focus;
		Fight.Sample now = f.values().get(m);
		if (now == null) return;
		var usual = Stats.baseline(Companion.STORE.fights().stream().filter(s::counts).toList(), List.of(f));
		Stats.Average avg = Stats.average(usual.fights(), m);
		title = m.label + ": " + m.format(now.value());
		text = avg == null ? "Fight against " + f.opponent() + " saved."
				: Stats.compare(List.of(f), usual.fights(), m).label + " (usual " + m.format(avg.value()) + ")";
		until = System.currentTimeMillis() + s.messageSeconds * 1000L;
	}

	/** Lets the settings page show what it will look like. */
	public void preview() {
		title = "Swings landed: 72%";
		text = "Normal for you (example)";
		until = System.currentTimeMillis() + Settings.get().messageSeconds * 1000L;
	}

	public void draw(GuiGraphics g) {
		Settings s = Settings.get();
		var mc = Minecraft.getInstance();
		boolean message = System.currentTimeMillis() < until, reminder = s.reminder && s.focus != null;
		//#if MC >= 26.2
		boolean hidden = mc.gui.hud.isHidden();
		//#else
		boolean hidden = mc.options.hideGui;
		//#endif
		if (hidden || !message && !reminder) return;
		String top = message ? title : "Focus: " + s.focus.label, below = message ? text : null;
		var w = mc.getWindow();
		Canvas c = new Canvas(g, CompanionScreen.scale());
		float width = Math.max(c.width(top, Ui.BODY, true), below == null ? 0 : c.width(below, Ui.SMALL, false)) + 24, height = below == null ? 22 : 38;
		boolean right = s.corner == Settings.Corner.TOP_RIGHT || s.corner == Settings.Corner.BOTTOM_RIGHT, low = s.corner == Settings.Corner.BOTTOM_LEFT || s.corner == Settings.Corner.BOTTOM_RIGHT;
		float x = right ? w.getWidth() / c.u - width - 10 : 10, y = low ? w.getHeight() / c.u - height - 10 : 10;
		c.rect(x, y, width, height, 8, Paint.alpha(Theme.card(), message ? 0.94f : 0.7f));
		c.ring(x, y, width, height, 8, 0.5f, Theme.line());
		c.text(top, x + 12, y + (below == null ? 11 : 12), Ui.BODY, true, Theme.text());
		if (below != null) c.text(below, x + 12, y + 26, Ui.SMALL, false, Theme.muted());
		c.end();
	}
}
