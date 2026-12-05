package dev.pvpinsight.companion.ui;

import dev.pvpinsight.companion.Settings;
import dev.pvpinsight.companion.logic.Moments;
import dev.pvpinsight.companion.logic.Replay;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The fight seen from above, playing one moment at a time. */
final class MomentView {
	private static final float HEIGHT = 210;
	private Replay replay;
	private int picked;
	private float tick;
	private boolean playing;
	private float speed = 0.5f;

	Moments.Moment current(List<Moments.Moment> all) {
		return all.get(Math.min(picked, all.size() - 1));
	}

	/** Where the slider is, for moving it with the arrow keys. */
	float progress() {
		return replay == null ? 0 : shown;
	}

	private float shown;

	float draw(Ui ui, Replay r, List<Moments.Moment> moments, float[] a, float y) {
		if (replay != r) {
			replay = r;
			picked = 0;
			tick = moments.getFirst().from();
			playing = !Settings.get().reducedMotion;
		}
		Moments.Moment m = moments.get(Math.min(picked, moments.size() - 1));
		var chips = new ArrayList<Ui.Chip>();
		for (int i = 0; i < moments.size(); i++) {
			int n = i;
			chips.add(new Ui.Chip(moments.get(i).good() ? "Best" : "Moment " + (i + 1), i == picked, () -> {
				picked = n;
				tick = moments.get(n).from();
				playing = true;
			}, moments.get(i).title()));
		}
		y = ui.chips(chips, a[0], y, a[2]);
		y = ui.para(m.title(), a[0], y, a[2], 12, false, m.good() ? Theme.good() : Theme.text()) + 8;
		if (ui.drawing()) {
			if (playing) {
				tick += ui.frame() * 20 * speed;
				if (tick > m.to() + 15) tick = m.from(); // a short hold on the last frame, then again
			}
			scene(ui, r, m, Math.max(m.from(), Math.min(tick, m.to())), a[0], y, a[2]);
		}
		y += HEIGHT + 14;
		shown = (Math.max(m.from(), Math.min(tick, m.to())) - m.from()) / Math.max(1, m.to() - m.from());
		y = ui.slider("Replay", String.format(Locale.ROOT, "%.1f s", (Math.min(tick, m.to()) - m.at()) / 20), shown, a[0], y, a[2], t -> {
			playing = false;
			tick = m.from() + t * (m.to() - m.from());
		});
		y = ui.chips(List.of(new Ui.Chip(playing ? "Pause" : "Play", false, () -> playing ^= true, null),
				new Ui.Chip("Slow", speed == 0.25f, () -> speed = 0.25f, "Quarter speed"), new Ui.Chip("Half", speed == 0.5f, () -> speed = 0.5f, null),
				new Ui.Chip("Normal", speed == 1, () -> speed = 1, null)), a[0], y, a[2]);
		y = ui.label("From this fight", a[0], y, a[2]);
		y = ui.body(m.facts(), a[0], y, a[2]) + 10;
		y = ui.label("General advice", a[0], y, a[2]);
		y = ui.body(m.advice(), a[0], y, a[2]) + 8;
		return ui.para("Seen from above, north at the top. The thin circle is about your reach. Their position is what your game was told, so it can be a little behind. Walls and blocks aren't drawn.", a[0], y, a[2], Ui.SMALL, false, Theme.subtle());
	}

	private void scene(Ui ui, Replay r, Moments.Moment m, float now, float x, float y, float w) {
		Canvas c = ui.c;
		c.rect(x, y, w, HEIGHT, 10, Theme.track());
		int t = (int) now;
		float k = now - t, half = 4;
		// One zoom for the whole moment, big enough for the furthest they get, so distances can be compared.
		for (int i = m.from(); i <= m.to(); i++) if (!Float.isNaN(r.distance(i))) half = Math.max(half, r.distance(i) / 2 + 2.5f);
		float px = Math.min(HEIGHT / 2 / half, 24);
		float mx = at(r.me.x, t, k), mz = at(r.me.z, t, k), ox = at(r.them.x, t, k), oz = at(r.them.z, t, k);
		boolean both = !Float.isNaN(mx) && !Float.isNaN(ox);
		float cx = both ? (mx + ox) / 2 : Float.isNaN(mx) ? ox : mx, cz = both ? (mz + oz) / 2 : Float.isNaN(mz) ? oz : mz;
		c.clip(x, y, w, HEIGHT);
		float left = x + w / 2, mid = y + HEIGHT / 2;
		if (!Float.isNaN(cx)) {
			// One dot per two blocks: shows movement even while the camera follows both players.
			float sx = (float) Math.floor((cx - w / 2 / px) / 2) * 2, sz = (float) Math.floor((cz - HEIGHT / 2 / px) / 2) * 2;
			for (float gx = sx; gx <= cx + w / 2 / px; gx += 2) for (float gz = sz; gz <= cz + HEIGHT / 2 / px; gz += 2) {
				c.rect(left + (gx - cx) * px, mid + (gz - cz) * px, 1.2f, 1.2f, 0.6f, Paint.alpha(Theme.text(), 0.16f));
			}
			trail(c, r.me, t, m.from(), cx, cz, left, mid, px, Theme.you());
			trail(c, r.them, t, m.from(), cx, cz, left, mid, px, Theme.bad());
		}
		float ax = left + (mx - cx) * px, ay = mid + (mz - cz) * px, bx = left + (ox - cx) * px, by = mid + (oz - cz) * px;
		if (!Float.isNaN(mx)) c.ring(ax - 3.3f * px, ay - 3.3f * px, 6.6f * px, 6.6f * px, 3.3f * px, 0.7f, Paint.alpha(Theme.you(), 0.22f));
		String said = null;
		int saidCol = Theme.text();
		for (Replay.Event e : r.events) {
			float age = now - e.tick();
			if (age < 0 || age > 12) continue;
			float fade = 1 - age / 12;
			switch (e.kind()) {
				case HIT -> {
					if (both) strike(c, ax, ay, bx, by, age, fade, Theme.you());
					said = "You hit them";
					saidCol = Theme.you();
				}
				case TAKEN -> {
					if (both) strike(c, bx, by, ax, ay, age, fade, Theme.bad());
					said = "They hit you";
					saidCol = Theme.bad();
				}
				case MISS_FAR, MISS_AIM -> {
					if (!Float.isNaN(mx)) c.ring(ax - 9 - age, ay - 9 - age, 18 + 2 * age, 18 + 2 * age, 9 + age, 1, Paint.alpha(Theme.subtle(), fade));
					said = e.kind() == Replay.Kind.MISS_FAR ? "You swung: out of reach" : "You swung: missed";
					saidCol = Theme.muted();
				}
				case EAT -> {
					said = "You started eating";
					saidCol = Theme.gold();
				}
				case POP -> {
					if (!Float.isNaN(mx)) c.glow(ax, ay, 34, 34, Paint.alpha(Theme.gold(), fade));
					said = "Your totem popped";
					saidCol = Theme.gold();
				}
			}
		}
		if (!Float.isNaN(ox)) player(c, bx, by, yaw(r.them, t, k), Theme.bad(), t - r.them.seen[t] > 20 ? 0.45f : 1, "Them");
		if (!Float.isNaN(mx)) player(c, ax, ay, yaw(r.me, t, k), Theme.you(), 1, "You");
		c.unclip();

		if (both) {
			String d = String.format(Locale.ROOT, "%.1f blocks apart", Math.hypot(mx - ox, mz - oz));
			c.text(d, x + 10, y + 13, Ui.SMALL, false, Theme.text());
		}
		float h = r.hearts[t];
		if (!Float.isNaN(h)) {
			ui.right(String.format(Locale.ROOT, "%.1f hearts", h), x + w - 24, y + 13, Ui.SMALL, false, Theme.text());
			c.icon(Icon.HEART, x + w - 14, y + 13, 10, Theme.bad());
		}
		if (said != null) c.text(said, x + (w - c.width(said, 10, false)) / 2, y + HEIGHT - 15, 10, false, saidCol);
		c.ring(x, y, w, HEIGHT, 10, 0.5f, Theme.line());
	}

	private static void trail(Canvas c, Replay.Track p, int t, int from, float cx, float cz, float left, float mid, float px, int col) {
		for (int i = Math.max(from + 1, t - 20); i <= t; i++) {
			if (Float.isNaN(p.x[i]) || Float.isNaN(p.x[i - 1])) continue;
			c.line(left + (p.x[i - 1] - cx) * px, mid + (p.z[i - 1] - cz) * px, left + (p.x[i] - cx) * px, mid + (p.z[i] - cz) * px, 1.6f, Paint.alpha(col, 0.5f * (1 - (t - i) / 21f)));
		}
	}

	private static void strike(Canvas c, float x0, float y0, float x1, float y1, float age, float fade, int col) {
		c.line(x0, y0, x1, y1, 2, Paint.alpha(col, fade * 0.8f));
		float r = 7 + age * 1.3f;
		c.ring(x1 - r, y1 - r, r * 2, r * 2, r, 1.5f, Paint.alpha(col, fade));
	}

	private static void player(Canvas c, float x, float y, float yaw, int col, float alpha, String name) {
		c.dot(x, y + 2, 7, 0x50000000);
		if (!Float.isNaN(yaw)) {
			// Minecraft yaw 0 looks towards +z, which is down here.
			double a = Math.toRadians(yaw);
			float dx = (float) -Math.sin(a), dy = (float) Math.cos(a);
			c.line(x, y, x + dx * 14, y + dy * 14, 2.6f, Paint.alpha(col, alpha));
		}
		c.dot(x, y, 6.5f, Paint.alpha(col, alpha));
		c.dot(x, y, 4, Paint.alpha(Paint.lerpColor(col, 0xFFFFFFFF, 0.35f), alpha));
		c.text(name, x - c.width(name, 8, true) / 2, y - 14, 8, true, Paint.alpha(col, alpha));
	}

	private static float at(float[] v, int t, float k) {
		if (t + 1 >= v.length || Float.isNaN(v[t + 1]) || Math.abs(v[t + 1] - v[t]) > 4) return v[t];
		return v[t] + (v[t + 1] - v[t]) * k;
	}

	private static float yaw(Replay.Track p, int t, float k) {
		if (t + 1 >= p.yaw.length || Float.isNaN(p.yaw[t + 1])) return p.yaw[t];
		float turn = ((p.yaw[t + 1] - p.yaw[t]) % 360 + 540) % 360 - 180; // the short way round
		return p.yaw[t] + turn * k;
	}
}
