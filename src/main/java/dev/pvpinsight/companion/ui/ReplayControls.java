package dev.pvpinsight.companion.ui;

import dev.pvpinsight.companion.Companion;
import dev.pvpinsight.companion.Settings;
import dev.pvpinsight.companion.data.FightStore;
import dev.pvpinsight.companion.logic.Fight;
import dev.pvpinsight.companion.logic.Moments;
import dev.pvpinsight.companion.replay.PvpReplay;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A clean control bar for PvPInsight's replay, with the fight's moments on it. */
public final class ReplayControls {
	private record Mark(long at, Moments.Moment moment) {}

	private static final float H = 46;
	private static Object replay;
	private static List<Mark> marks = List.of();
	private static String marksFor = "";
	private static long jump = -1;
	private static int inWorld;
	static boolean hidden;
	/** The free camera follows the mouse instead of the bar having it. */
	static boolean lookAround;

	private ReplayControls() {}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(ReplayControls::tick);
	}

	/** Opens a fight's replay, at a tick counted the way PvPInsight counts, or at its start when negative. */
	public static boolean watch(net.minecraft.client.gui.screens.Screen back, Fight f, long at) {
		jump = at;
		return PvpReplay.open(back, f.key());
	}

	private static void tick(Minecraft mc) {
		Object now = PvpReplay.current();
		if (now != replay) {
			replay = now;
			inWorld = 0;
			hidden = lookAround = false;
			marksFor = "";
			marks = List.of();
		}
		if (now == null) return;
		inWorld = mc.player == null ? 0 : inWorld + 1;
		// The world needs a moment to be there before it can be moved through.
		if (jump >= 0 && inWorld == 20) {
			PvpReplay.seek(now, jump);
			PvpReplay.pause(now, false);
			jump = -1;
		}
		if (!Settings.get().cleanReplay) return;
		if (!free()) lookAround = false;
		if (PvpReplay.isCursor(mc.screen)) {
			// Closed its own way first: otherwise PvPInsight keeps opening it again.
			mc.screen.onClose();
			mc.setScreen(new ReplayScreen());
		} else if (mc.screen == null && inWorld > 10 && !hidden && !lookAround) mc.setScreen(new ReplayScreen());
		if (inWorld % 20 == 1) findMarks(now);
	}

	static boolean free() {
		return replay != null && PvpReplay.camera(replay).equals("FREE");
	}

	static boolean active() {
		return replay != null && PvpReplay.current() == replay;
	}

	private static void findMarks(Object r) {
		long from = PvpReplay.start(r), to = PvpReplay.end(r);
		String launch = PvpReplay.launchOf(r), id = launch + from + "-" + to + Companion.STORE.fights().size();
		if (id.equals(marksFor)) return;
		var out = new ArrayList<Mark>();
		boolean waiting = false;
		int n = 0;
		for (Fight f : Companion.STORE.fights()) {
			if (!f.session().equals(launch) || !f.substantial() || n++ == 6) continue;
			FightStore.Detail d = Companion.STORE.detail(f);
			waiting |= d.loading();
			if (d.replay() == null) continue;
			for (Moments.Moment m : d.moments()) {
				long at = d.replay().start + m.at();
				if (at >= from && at <= to) out.add(new Mark(at, m));
			}
		}
		marks = out;
		if (!waiting) marksFor = id;
	}

	/** Without the mouse: while flying the free camera. */
	public static void hud(GuiGraphics g) {
		if (!Settings.get().cleanReplay || hidden || !active() || Minecraft.getInstance().screen != null) return;
		Canvas c = new Canvas(g, CompanionScreen.scale());
		Ui ui = new Ui();
		ui.begin(c, -1, -1);
		ui.blocked = true;
		bar(ui, Minecraft.getInstance().getWindow().getWidth() / c.u, Minecraft.getInstance().getWindow().getHeight() / c.u);
		c.end();
	}

	static void bar(Ui ui, float w, float h) {
		Object r = replay;
		Canvas c = ui.c;
		float bw = Math.min(640, w - 24), x = (w - bw) / 2, y = h - H - 62;
		long from = PvpReplay.start(r), to = Math.max(from + 1, PvpReplay.end(r));
		double now = PvpReplay.tick(r);
		boolean paused = PvpReplay.paused(r);
		if (free()) {
			String how = lookAround ? "Press C to use the bar again" : "Drag to look, WASD to fly, C to look with the mouse";
			float hw = c.width(how, Ui.SMALL, false);
			c.rect((w - hw) / 2 - 9, y - 24, hw + 18, 18, 6, Paint.alpha(Theme.card(), 0.85f));
			c.text(how, (w - hw) / 2, y - 15, Ui.SMALL, false, Theme.muted());
		}
		c.rect(x, y, bw, H, 11, Paint.alpha(Theme.card(), 0.92f));
		ui.drag("Position, " + clock(now - from), x + 14, y + 4, bw - 28, 16, t -> PvpReplay.seek(r, from + Math.round(t * (to - from))));
		float tx = x + 14, tw = bw - 28, ty = y + 12, t = (float) Math.max(0, Math.min(1, (now - from) / (to - from)));
		c.rect(tx, ty - 1.5f, tw, 3, 1.5f, Theme.track());
		c.rect(tx, ty - 1.5f, Math.max(3, tw * t), 3, 1.5f, Theme.accent());
		for (Mark m : marks) {
			float mx = tx + tw * (m.at - from) / (to - from);
			int col = m.moment.good() ? Theme.good() : Theme.bad();
			c.dot(mx, ty, 3.6f, col);
			ui.hit(mx - 5, ty - 7, 10, 14, m.moment.title(), () -> go(m.at));
			ui.tip(mx - 5, ty - 7, 10, 14, m.moment.title());
		}
		c.dot(tx + tw * t, ty, 4.6f, 0xFFECECEA);

		float by = y + 20, bx = x + 10;
		bx = button(ui, paused ? "Play" : "Pause", bx, by, true, () -> PvpReplay.pause(r, !paused));
		bx = button(ui, "-5s", bx, by, false, () -> PvpReplay.seek(r, (long) now - 100));
		bx = button(ui, "+5s", bx, by, false, () -> PvpReplay.seek(r, (long) now + 100));
		if (bw > 430 && !marks.isEmpty()) bx = button(ui, "Next moment", bx, by, false, () -> marks.stream().mapToLong(Mark::at).filter(a -> a - 40 > now + 1).min().ifPresent(ReplayControls::go));
		ui.line(clock(now - from) + " / " + clock(to - from), bx + 5, by + 11, 90, Ui.SMALL, false, Theme.muted());

		float end = x + bw - 10;
		String view = free() ? "Free camera" : PvpReplay.camera(r).equals("THIRD_PERSON") ? "Third person" : Minecraft.getInstance().getCameraEntity() == Minecraft.getInstance().player ? "Your view" : "Their view (estimated)";
		end = right(ui, "Panels", end, by, () -> {
			Settings.get().cleanReplay = false;
			Settings.get().save();
			Minecraft.getInstance().setScreen(null);
		}, "Back to PvPInsight's own panels. Turn this bar on again in the companion's settings.");
		if (bw > 380) end = right(ui, "Hide", end, by, () -> {
			hidden = true;
			Minecraft.getInstance().setScreen(null);
		}, "Hide everything. Press C to bring it back.");
		end = right(ui, view, end, by, () -> press("camera"), "Change the camera");
		float s = PvpReplay.speed(r);
		right(ui, (s == (int) s ? Integer.toString((int) s) : Float.toString(s)) + "x", end, by, () -> PvpReplay.faster(r, s >= 8 ? -10 : 1), "Faster; after 8x it starts again at the slowest");
	}

	private static void go(long at) {
		PvpReplay.seek(replay, at - 40);
		PvpReplay.pause(replay, false);
	}

	private static float button(Ui ui, String s, float x, float y, boolean main, Runnable r) {
		float w = ui.c.width(s, Ui.SMALL, false) + 16;
		boolean over = ui.hit(x, y, w, 20, s, r);
		ui.c.rect(x, y, w, 20, 6, main ? Theme.accent() : over ? Theme.hover() : Theme.raised());
		ui.c.text(s, x + 8, y + 10, Ui.SMALL, false, main ? Theme.ink() : Theme.text());
		return x + w + 5;
	}

	private static float right(Ui ui, String s, float end, float y, Runnable r, String tip) {
		float w = ui.c.width(s, Ui.SMALL, false) + 16;
		button(ui, s, end - w, y, false, r);
		ui.tip(end - w, y, w, 20, tip);
		return end - w - 5;
	}

	/** Presses one of PvPInsight's replay keys; those keep their names in every release. */
	static void press(String name) {
		KeyMapping key = KeyMapping.get("key.pvpinsight.replay." + name);
		if (key != null && !key.isUnbound()) KeyMapping.click(KeyBindingHelper.getBoundKeyOf(key));
	}

	private static String clock(double ticks) {
		int s = (int) Math.max(0, ticks / 20);
		return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
	}
}
