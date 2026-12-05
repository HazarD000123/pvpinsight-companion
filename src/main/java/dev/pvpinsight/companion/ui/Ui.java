package dev.pvpinsight.companion.ui;

import dev.pvpinsight.companion.Settings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The component kit. Pages draw themselves every frame with these; each component also registers what a click on it
 * does. Coordinates are layout units. Components return the y below them, so pages stack them top to bottom.
 */
public final class Ui {
	public static final float BODY = 10, SMALL = 9, TITLE = 12, HERO = 17;

	/** Something clickable. {@code clip} is the visible part of the page it sits in. */
	public record Hit(float x, float y, float w, float h, float[] clip, String label, Runnable action, Drag drag) {
		boolean at(float mx, float my) {
			return mx >= x && mx < x + w && my >= y && my < y + h && (clip == null || mx >= clip[0] && mx < clip[0] + clip[2] && my >= clip[1] && my < clip[1] + clip[3]);
		}
	}

	/** Called with 0..1 along the component while it is dragged. */
	public interface Drag { void to(float t); }

	private record Wrap(String s, float size, boolean strong, float w, float u) {}

	private static final Map<Wrap, List<String>> WRAPS = new HashMap<>();

	public Canvas c;
	public float mx, my;
	public float[] clip;
	/** Registered this frame, and the finished list of the last frame that input goes to. */
	public List<Hit> hits = new ArrayList<>(), live = new ArrayList<>();
	public int focus = -1;
	private int measuring;
	private String tip;
	private String lastTip;
	private long tipSince;
	private final Map<String, Float> eased = new HashMap<>();
	private float dt;
	private long lastFrame;
	private int cards;
	/** When the page opened, for cards arriving one after another. */
	public long openedAt;
	/** When true nothing on the page reacts (something is open above it). */
	public boolean blocked;
	/** The mouse button is down. */
	public boolean pressed;
	/** Text boxes: what is typed goes to this one. */
	public TextBox typing;

	public static final class TextBox {
		public String text = "";
		public Runnable changed = () -> {};
	}

	public void begin(Canvas c, float mx, float my) {
		this.c = c;
		this.mx = mx;
		this.my = my;
		hits = new ArrayList<>();
		tip = null;
		clip = null;
		cards = 0;
		long now = System.nanoTime();
		dt = Math.min(0.1f, (now - lastFrame) / 1e9f);
		lastFrame = now;
	}

	public void finish(float w, float h) {
		live = hits;
		if (tip == null) lastTip = null;
		// Not at once: passing over something should not make things pop up.
		if (tip != null && System.currentTimeMillis() - tipSince > 350) {
			List<String> lines = wrap(tip, SMALL, false, Math.min(190, w - 24));
			float tw = 0;
			for (String l : lines) tw = Math.max(tw, c.width(l, SMALL, false));
			float th = lines.size() * 13 + 9, x = Math.max(4, Math.min(mx + 8, w - tw - 20)), y = my + 14 + th > h ? my - th - 6 : my + 14;
			c.shadow(x, y, tw + 14, th, 6);
			c.rect(x, y, tw + 14, th, 6, Theme.raised());
			c.ring(x, y, tw + 14, th, 6, 0.5f, Theme.line());
			for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), x + 7, y + 11 + i * 13, SMALL, false, Theme.text());
		}
	}

	public boolean drawing() {
		return measuring == 0;
	}

	public float gap() {
		return Settings.get().compact ? 8 : 14;
	}

	public float pad() {
		return Settings.get().compact ? 11 : 18;
	}

	// ---- text ----

	public List<String> wrap(String s, float size, boolean strong, float w) {
		if (WRAPS.size() > 2000) WRAPS.clear();
		// Looked up every frame, so the key is small and nothing is joined together for it.
		return WRAPS.computeIfAbsent(new Wrap(s, size, strong, w, c.u), k -> {
			var out = new ArrayList<String>();
			for (String para : s.split("\n", -1)) {
				var line = new StringBuilder();
				for (String word : para.split(" ")) {
					String next = line.isEmpty() ? word : line + " " + word;
					if (!line.isEmpty() && c.width(next, size, strong) > w) {
						out.add(line.toString());
						line.setLength(0);
						line.append(word);
					} else {
						line.setLength(0);
						line.append(next);
					}
				}
				out.add(line.toString());
			}
			return out;
		});
	}

	public static void forget() {
		WRAPS.clear();
		Canvas.forget();
	}

	public float para(String s, float x, float y, float w, float size, boolean strong, int colour) {
		float step = Math.round(size * 1.6f);
		for (String l : wrap(s, size, strong, w)) {
			if (drawing() && visible(y, step)) c.text(l, x, y + step / 2, size, strong, colour);
			y += step;
		}
		return y;
	}

	public float body(String s, float x, float y, float w) {
		return para(s, x, y, w, BODY, false, Theme.muted());
	}

	public float title(String s, float x, float y, float w) {
		return para(s, x, y, w, TITLE, false, Theme.text()) + 3;
	}

	public float hero(String s, String sub, float x, float y, float w) {
		y = para(s, x, y, w, HERO, false, Theme.text()) + 1;
		if (sub != null) y = body(sub, x, y, w);
		return y + gap();
	}

	/** A small heading above a group of things. */
	public float label(String s, float x, float y, float w) {
		return para(s, x, y, w, SMALL, false, Theme.subtle()) + 3;
	}

	/** Text on one line, cut short with dots when it doesn't fit. */
	public void line(String s, float x, float cy, float w, float size, boolean strong, int colour) {
		if (!drawing() || !visible(cy - size, size * 2)) return;
		if (c.width(s, size, strong) > w) {
			while (s.length() > 1 && c.width(s + "…", size, strong) > w) s = s.substring(0, s.length() - 1);
			s = s.stripTrailing() + "…";
		}
		c.text(s, x, cy, size, strong, colour);
	}

	public void right(String s, float right, float cy, float size, boolean strong, int colour) {
		if (drawing() && visible(cy - size, size * 2)) c.text(s, right - c.width(s, size, strong), cy, size, strong, colour);
	}

	private boolean visible(float y, float h) {
		return clip == null || y + h > clip[1] && y < clip[1] + clip[3];
	}

	// ---- interaction ----

	public boolean hover(float x, float y, float w, float h) {
		return drawing() && !blocked && new Hit(x, y, w, h, clip, "", null, null).at(mx, my);
	}

	public void tip(float x, float y, float w, float h, String text) {
		if (!hover(x, y, w, h)) return;
		tip = text;
		if (!text.equals(lastTip)) {
			lastTip = text;
			tipSince = System.currentTimeMillis();
		}
	}

	/** Makes an area clickable and reachable with Tab. Returns true while the mouse is over it. */
	public boolean hit(float x, float y, float w, float h, String label, Runnable action) {
		return hit(x, y, w, h, label, action, null);
	}

	/** An area that follows the mouse while it is held. */
	public boolean drag(String label, float x, float y, float w, float h, Drag drag) {
		return hit(x, y, w, h, label, null, drag);
	}

	private boolean hit(float x, float y, float w, float h, String label, Runnable action, Drag drag) {
		if (!drawing() || blocked) return false;
		Hit hit = new Hit(x, y, w, h, clip, label, action, drag);
		hits.add(hit);
		if (hits.size() - 1 == focus) c.ring(x - 2, y - 2, w + 4, h + 4, 7, 1.2f, 0xFFFFFFFF);
		return hit.at(mx, my);
	}

	// ---- components ----

	/** The quiet panel cards sit on. */
	public void surface(float x, float y, float w, float h, boolean over) {
		if (!drawing() || !visible(y - 10, h + 20)) return;
		c.rect(x, y, w, h, 9, over ? Paint.lerpColor(Theme.card(), Theme.text(), 0.05f) : Theme.card());
		if (Settings.get().highContrast) c.ring(x, y, w, h, 9, 0.6f, Theme.line());
	}

	/** A card title with its icon. Returns the y below it. */
	public float heading(Icon icon, int colour, String s, float[] r, float y) {
		if (drawing() && visible(y, 16)) c.icon(icon, r[0] + 6, y + 7, 12, colour);
		line(s, r[0] + 19, y + 7, r[2] - 19, 11.5f, false, Theme.text());
		return y + 28;
	}

	/** A player's badge with their initial. */
	public void badge(String name, float cx, float cy, float r) {
		if (!drawing() || !visible(cy - r, r * 2)) return;
		int col = Theme.person(name);
		c.rect(cx - r, cy - r, r * 2, r * 2, r * 0.45f, col);
		String i = name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.ROOT);
		c.text(i, cx - c.width(i, r, true) / 2, cy, r * 0.95f, false, 0xFFF0ECE8);
	}

	/** A ring that fills up, with a number in it and an optional mark. */
	public void gauge(float t, float mark, String value, float cx, float cy, float r, int from, int to) {
		if (!drawing() || !visible(cy - r - 5, r * 2 + 10)) return;
		t *= grow("g" + cx + value, 1);
		float th = Math.max(2.4f, r * 0.11f);
		c.arc(cx, cy, r, th, 1, Theme.track());
		if (t > 0.005f) c.arc(cx, cy, r, th, Math.min(1, t), Paint.lerpColor(from, to, 0.6f));
		if (mark >= 0) {
			double a = Math.PI * 2 * mark - Math.PI / 2;
			c.dot(cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, th * 0.9f, Theme.text());
		}
		float size = r * 0.55f;
		c.text(value, cx - c.width(value, size, false) / 2, cy, size, false, Theme.text());
	}

	/** Two sides pulling on one bar. */
	public float tug(String left, int a, String right, int b, float x, float y, float w) {
		if (drawing() && a + b > 0) {
			float in = grow("tug" + a + "/" + b, 1), split = (0.5f + (a / (float) (a + b) - 0.5f) * in) * (w - 3);
			if (a > 0) c.rect(x, y + 16, Math.max(3, split), 6, 3, Theme.accent());
			if (b > 0) c.rect(x + split + 3, y + 16, w - split - 3, 6, 3, Paint.alpha(Theme.bad(), 0.8f));
			line(left + "  " + a, x, y + 6, w / 2 - 6, BODY, false, Theme.accent());
			String s = b + "  " + right;
			right(s.length() > 26 ? s.substring(0, 25) + "…" : s, x + w, y + 6, BODY, false, Theme.bad());
		}
		return y + 29;
	}

	/** PvPInsight's own mark: its shape on a 96-unit grid, as its menu draws it. */
	public void logo(float x, float y, float size) {
		if (!drawing()) return;
		float k = size / 96;
		float[][] p = {{20, 66}, {38, 34}, {50, 54}, {60, 42}, {76, 66}};
		c.rect(x, y, size, size, size * 0.24f, 0xFF000000);
		c.ring(x, y, size, size, size * 0.24f, 0.5f, 0x40FFFFFF);
		for (int i = 0; i + 1 < p.length; i++) c.line(x + p[i][0] * k, y + p[i][1] * k, x + p[i + 1][0] * k, y + p[i + 1][1] * k, 6 * k, 0xFFF5F6FA);
		for (float[] q : p) c.dot(x + q[0] * k, y + q[1] * k, 3 * k, 0xFFF5F6FA);
		c.rect(x + 34 * k, y + 30 * k, 8 * k, 8 * k, 0, 0xFFF5F6FA);
		c.rect(x + 56 * k, y + 38 * k, 8 * k, 8 * k, 0, 0xFFF5F6FA);
	}

	/** Seconds since the last frame. */
	public float frame() {
		return dt;
	}

	/** Moves towards a target a little each frame, the same at any frame rate. */
	public float ease(String key, float target, float speed) {
		if (Settings.get().reducedMotion) return target;
		if (eased.size() > 500) eased.clear();
		float now = eased.getOrDefault(key, target);
		now += (target - now) * (1 - (float) Math.exp(-speed * dt));
		if (Math.abs(target - now) < 0.002f) now = target;
		eased.put(key, now);
		return now;
	}

	/** Grows from nothing to its value when a page opens. */
	public float grow(String key, float target) {
		if (Settings.get().reducedMotion) return target;
		eased.putIfAbsent(key + openedAt, 0f);
		return ease(key + openedAt, target, 7);
	}

	/** Tabs with a line that slides under the open one. Returns the y below. */
	public float tabs(String id, List<String> names, int open, float x, float y, float w, java.util.function.IntConsumer pick) {
		float cx = x;
		for (int i = 0; i < names.size(); i++) {
			int n = i;
			float tw = c.width(names.get(i), BODY, false);
			if (drawing()) {
				boolean over = hit(cx - 5, y, tw + 10, 24, names.get(i) + (i == open ? ", open" : ""), () -> pick.accept(n));
				c.text(names.get(i), cx, y + 10, BODY, false, i == open ? Theme.text() : over ? Theme.muted() : Theme.subtle());
				if (i == open) c.rect(ease(id + "x", cx, 16), y + 21.5f, ease(id + "w", tw, 16), 1.6f, 0.8f, Theme.accent());
			}
			cx += tw + 22;
		}
		divider(x, y + 23, w);
		return y + 24 + gap();
	}

	/** Grey shapes where something will be, with a slow shine, while it loads. */
	public float loading(float x, float y, float w) {
		if (drawing()) {
			float shine = Settings.get().reducedMotion ? 0.5f : (float) (Math.sin(System.currentTimeMillis() % 1800 / 1800.0 * Math.PI * 2) + 1) / 2;
			int col = Paint.lerpColor(Theme.card(), Theme.raised(), 0.35f + 0.5f * shine);
			c.rect(x, y, w, 90, 7, col);
			c.rect(x, y + 102, w * 0.7f, 8, 4, col);
			c.rect(x, y + 120, w * 0.45f, 8, 4, col);
		}
		return y + 130;
	}

	/** A card as tall as its content. The content is measured first, so nothing jumps. */
	public float card(float x, float y, float w, Function<float[], Float> content) {
		return card(x, y, w, null, null, content);
	}

	public float card(float x, float y, float w, String label, Runnable click, Function<float[], Float> content) {
		float p = pad();
		measuring++;
		float bottom = content.apply(new float[] {x + p, y + p, w - 2 * p}) + p;
		measuring--;
		if (drawing() && visible(y, bottom - y)) {
			boolean over = click != null && hit(x, y, w, bottom - y, label, click);
			float lift = click == null ? 0 : 1 * ease("card" + label, over ? 1 : 0, 14), dy = arrive() - lift;
			surface(x, y + dy, w, bottom - y, over);
			content.apply(new float[] {x + p, y + dy + p, w - 2 * p});
		} else if (drawing()) {
			// Off screen: nothing is drawn, but Tab still has to reach what is in it.
			Canvas real = c;
			c = c.silent();
			content.apply(new float[] {x + p, y + p, w - 2 * p});
			c = real;
		}
		return bottom + gap();
	}

	/** Cards side by side when there is room, each going under the shorter column. */
	public float columns(List<CompanionScreen.Content> cards, float x, float y, float w) {
		if (w < 470) {
			for (var card : cards) y = card.draw(this, x, y, w);
			return y;
		}
		float half = (w - gap()) / 2, left = y, right = y;
		for (var card : cards) {
			if (left <= right) left = card.draw(this, x, left, half);
			else right = card.draw(this, x + half + gap(), right, half);
		}
		return Math.max(left, right);
	}

	/** How far below its place a card still is: each starts a moment after the one above. */
	private float arrive() {
		if (measuring > 0 || Settings.get().reducedMotion) return 0;
		float t = Math.max(0, Math.min(1, (System.currentTimeMillis() - openedAt - cards++ * 25) / 240f));
		return (1 - t) * (1 - t) * (1 - t) * 6;
	}

	public float buttonWidth(String s) {
		return c.width(s, BODY, false) + 26;
	}

	/** A button; returns its right edge plus a gap, for placing the next one. */
	public float button(String s, float x, float y, boolean main, Runnable action) {
		float w = buttonWidth(s);
		if (drawing()) {
			boolean over = hit(x, y, w, 24, s, action);
			int fill = main ? over ? Paint.lerpColor(Theme.accent(), 0xFFFFFFFF, 0.18f) : Theme.accent() : over ? Theme.hover() : Theme.raised();
			float down = ease("press" + s + x, over && pressed ? 1 : 0, 30);
			c.rect(x + down, y + down, w - 2 * down, 24 - 2 * down, 7, fill);
			c.text(s, x + 13, y + 12, BODY, false, main ? Theme.ink() : Theme.text());
		}
		return x + w + 9;
	}

	public record Chip(String label, boolean on, Runnable action, String tip) {}

	/** Pills that wrap onto new lines. */
	public float chips(List<Chip> chips, float x, float y, float w) {
		float cx = x;
		for (Chip chip : chips) {
			float cw = Math.min(w, c.width(chip.label, SMALL, false) + 20);
			if (cx > x && cx + cw > x + w) {
				cx = x;
				y += 27;
			}
			if (drawing()) {
				boolean over = hit(cx, y, cw, 21, chip.label + (chip.on ? ", selected" : ""), chip.action);
				c.rect(cx, y, cw, 21, 6, chip.on ? Paint.lerpColor(Theme.raised(), Theme.accent(), 0.38f) : over ? Theme.hover() : Theme.raised());
				line(chip.label, cx + 10, y + 10.5f, cw - 18, SMALL, false, chip.on ? Theme.text() : Theme.muted());
				if (chip.tip != null) tip(cx, y, cw, 21, chip.tip);
			}
			cx += cw + 7;
		}
		return y + 21 + gap();
	}

	public float toggle(String s, String help, boolean on, float x, float y, float w, Runnable action) {
		float end = para(s, x, y, w - 44, BODY, false, Theme.text());
		end = para(help, x, end, w - 44, SMALL, false, Theme.subtle());
		if (drawing()) {
			float tx = x + w - 27, ty = y + 2, pos = ease("t" + s, on ? 1 : 0, 16);
			hit(x, y - 2, w, end - y + 4, s + (on ? ", on" : ", off"), action);
			c.rect(tx, ty, 27, 14, 7, Paint.lerpColor(Theme.raised(), Theme.deep(), pos));
			c.dot(tx + 7 + 13 * pos, ty + 7, 4.6f, Paint.lerpColor(Theme.subtle(), 0xFFF2F2F0, pos));
		}
		return end + gap();
	}

	public float slider(String s, String value, float t, float x, float y, float w, Drag drag) {
		line(s, x, y + 7, w - 60, BODY, false, Theme.text());
		right(value, x + w, y + 7, BODY, false, Theme.muted());
		if (drawing()) {
			hit(x, y + 14, w, 18, s + ", " + value, null, drag);
			c.rect(x, y + 22, w, 2, 1, Theme.track());
			c.rect(x, y + 22, Math.max(2, w * t), 2, 1, Theme.accent());
			c.dot(x + w * t, y + 23, 4.5f, 0xFFECECEA);
		}
		return y + 36 + gap() / 2;
	}

	public float textBox(TextBox box, String hint, float x, float y, float w) {
		if (drawing()) {
			hit(x, y, w, 24, hint, () -> typing = box);
			boolean on = typing == box;
			c.rect(x, y, w, 24, 7, Theme.raised());
			if (on || Settings.get().highContrast) c.ring(x, y, w, 24, 7, 0.8f, Theme.accent());
			String shown = box.text;
			while (!shown.isEmpty() && c.width(shown, BODY, false) > w - 24) shown = shown.substring(1);
			if (box.text.isEmpty()) line(hint, x + 12, y + 12, w - 24, BODY, false, Theme.subtle());
			else c.text(shown, x + 12, y + 12, BODY, false, Theme.text());
			if (on && (Settings.get().reducedMotion || System.currentTimeMillis() / 500 % 2 == 0)) {
				c.rect(x + 13 + (box.text.isEmpty() ? 0 : c.width(shown, BODY, false)), y + 6, 1, 12, 0, Theme.text());
			}
		}
		return y + 24 + gap();
	}

	/** A rate as a bar, with an optional mark (the player's usual). */
	public float bar(float t, float mark, float x, float y, float w, int colour) {
		if (drawing()) {
			c.rect(x, y, w, 5, 2.5f, Theme.track());
			if (t > 0) c.rect(x, y, Math.max(5, w * Math.min(1, t)), 5, 2.5f, colour);
			if (mark >= 0) c.rect(x + w * Math.min(1, mark) - 0.75f, y - 2.5f, 1.5f, 10, 0.5f, 0xFFFFFFFF);
		}
		return y + 5;
	}

	public void divider(float x, float y, float w) {
		if (drawing() && visible(y, 1)) c.rect(x, y, w, 0.5f, 0, Theme.line());
	}
}
