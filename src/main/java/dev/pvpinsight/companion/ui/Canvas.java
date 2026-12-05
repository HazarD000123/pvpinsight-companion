package dev.pvpinsight.companion.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
//#if MC >= 1.21.9
import net.minecraft.network.chat.FontDescription;
//#endif
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Draws in real screen pixels, with coordinates given in layout units of {@link #u} pixels each. Independent of
 * Minecraft's GUI scale. Shapes queue up; {@link #flush()} runs before anything that must sit above them.
 */
public final class Canvas {
	/** Font files exist for these pixel sizes, so text is always drawn 1:1 and stays sharp. */
	private static final int[] SIZES = {8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 24, 26, 28, 32, 36, 40, 48, 56, 64};
	private static final Identifier GLOW = texture("glow"), ICONS = texture("icons"), ICONS_SMALL = texture("icons_small");
	private record Key(String s, int px, boolean strong) {}

	/** A text ready to draw, and its width once it was asked for. */
	private static final class Ready {
		final Component text;
		int width = -1;

		Ready(Component text) {
			this.text = text;
		}
	}

	private static final Style[] STYLES = new Style[130];
	private static final Map<Key, Ready> READY = new HashMap<>();

	public final GuiGraphics g;
	public final float u;
	private final Font font = Minecraft.getInstance().font;
	private final int guiScale = Minecraft.getInstance().getWindow().getGuiScale();
	private final int winW = Minecraft.getInstance().getWindow().getWidth(), winH = Minecraft.getInstance().getWindow().getHeight();
	private ShapeBatch shapes = new ShapeBatch();
	private boolean silent;
	private Canvas quiet;
	private final ArrayDeque<float[]> clips = new ArrayDeque<>();

	private static Identifier texture(String name) {
		return Identifier.fromNamespaceAndPath("pvpinsight_companion", "textures/gui/" + name + ".png");
	}

	public Canvas(GuiGraphics g, float u) {
		this.g = g;
		this.u = u;
		g.pose().pushMatrix();
		g.pose().scale(1f / guiScale, 1f / guiScale);
	}

	/** The same canvas, measuring text but drawing nothing. */
	public Canvas silent() {
		if (quiet == null) {
			quiet = new Canvas(g, u, true);
		}
		return quiet;
	}


	private Canvas(GuiGraphics g, float u, boolean silent) {
		this.g = g;
		this.u = u;
		this.silent = silent;
	}

	public void end() {
		flush();
		g.pose().popMatrix();
	}

	public void flush() {
		if (shapes.isEmpty()) return;
		int[] clip = null;
		if (!clips.isEmpty()) {
			float[] c = clips.peekLast();
			int x = (int) (c[0] / guiScale), y = (int) (c[1] / guiScale);
			clip = new int[] {x, y, (int) Math.ceil(c[2] / guiScale) - x, (int) Math.ceil(c[3] / guiScale) - y};
		}
		shapes.submit(g, clip);
		shapes = new ShapeBatch();
	}

	public void rect(float x, float y, float w, float h, float r, int argb) {
		if (silent) return;
		Paint.roundedRect(shapes, x * u, y * u, w * u, h * u, r * u, argb);
	}

	public void rect(float x, float y, float w, float h, float r, int top, int bottom) {
		if (silent) return;
		Paint.roundedRect(shapes, x * u, y * u, w * u, h * u, r * u, top, bottom);
	}

	public void ring(float x, float y, float w, float h, float r, float thick, int argb) {
		if (silent) return;
		Paint.roundedRing(shapes, x * u, y * u, w * u, h * u, r * u, Math.max(1f, thick * u), argb, argb);
	}

	public void dot(float cx, float cy, float r, int argb) {
		rect(cx - r, cy - r, r * 2, r * 2, r, argb);
	}

	/** A straight line with soft edges, {@code thick} units wide. */
	public void line(float x0, float y0, float x1, float y1, float thick, int argb) {
		if (silent) return;
		x0 *= u;
		y0 *= u;
		x1 *= u;
		y1 *= u;
		float dx = x1 - x0, dy = y1 - y0;
		boolean steep = Math.abs(dy) > Math.abs(dx);
		float len = steep ? Math.abs(dy) : Math.abs(dx);
		if (len < 1) return;
		// Straight-across thickness grows as the line tilts, so it looks equally thick at any angle.
		float half = Math.max(1f, thick * u) / 2f * (float) Math.sqrt(dx * dx + dy * dy) / len;
		for (int i = 0; i < len; i++) {
			float t = (i + 0.5f) / len, across = steep ? x0 + dx * t : y0 + dy * t;
			int along = (int) Math.floor(steep ? y0 + dy * t : x0 + dx * t);
			float a = across - half, b = across + half;
			int from = (int) Math.floor(a), to = (int) Math.floor(b);
			for (int p = from; p <= to; p++) {
				int c = Paint.alpha(argb, Math.min(b, p + 1) - Math.max(a, p));
				if (steep) shapes.fill(p, along, p + 1, along + 1, c);
				else shapes.fill(along, p, along + 1, p + 1, c);
			}
		}
	}

	/** A soft round light. */
	public void glow(float cx, float cy, float rx, float ry, int argb) {
		if (silent) return;
		flush();
		g.blit(RenderPipelines.GUI_TEXTURED, GLOW, Math.round((cx - rx) * u), Math.round((cy - ry) * u), 0f, 0f, Math.round(rx * 2 * u), Math.round(ry * 2 * u), 256, 256, 256, 256, argb);
	}

	/** A soft shadow under a raised thing. Its layers are so faint that smooth edges would not be seen, so they have none. */
	public void shadow(float x, float y, float w, float h, float r) {
		if (silent) return;
		for (int i = 4; i >= 1; i--) {
			float grow = i * 1.8f;
			Paint.plainRound(shapes, (x - grow) * u, (y - grow + 3.5f) * u, (w + 2 * grow) * u, (h + 2 * grow) * u, (r + grow) * u, 0x17000000);
		}
	}

	/** A whole texture in a rectangle. */
	public void image(Identifier tex, float x, float y, float w, float h, int texW, int texH) {
		if (silent) return;
		flush();
		g.blit(RenderPipelines.GUI_TEXTURED, tex, Math.round(x * u), Math.round(y * u), 0f, 0f, Math.round(w * u), Math.round(h * u), texW, texH, texW, texH, 0xFFFFFFFF);
	}

	public void icon(Icon icon, float cx, float cy, float size, int argb) {
		if (silent) return;
		flush();
		int ps = Math.round(size * u), cell = ps <= 28 ? 24 : 64, all = Icon.values().length;
		g.blit(RenderPipelines.GUI_TEXTURED, ps <= 28 ? ICONS_SMALL : ICONS, Math.round(cx * u - ps / 2f), Math.round(cy * u - ps / 2f), icon.ordinal() * cell, 0f, ps, ps, cell, cell, cell * all, cell, argb);
	}

	/** Part of a ring, clockwise from the top; {@code t} is how much of the circle. Drawn row by row in one colour. */
	public void arc(float cx, float cy, float r, float thick, float t, int argb) {
		if (silent) return;
		cx *= u;
		cy *= u;
		float outer = (r + thick / 2) * u, inner = (r - thick / 2) * u, end = t >= 1 ? 9 : t * (float) (Math.PI * 2);
		int y0 = (int) Math.floor(cy - outer - 1), y1 = (int) Math.ceil(cy + outer + 1);
		for (int y = y0; y < y1; y++) {
			float dy = y + 0.5f - cy, reach = (outer + 1) * (outer + 1) - dy * dy;
			if (reach <= 0) continue;
			int x0 = (int) Math.floor(cx - (float) Math.sqrt(reach)), x1 = (int) Math.ceil(cx + (float) Math.sqrt(reach)), from = 0, run = 0;
			for (int x = x0; x <= x1; x++) {
				float dx = x + 0.5f - cx, d = (float) Math.sqrt(dx * dx + dy * dy);
				float cover = Math.max(0, Math.min(1, outer - d + 0.5f)) * Math.max(0, Math.min(1, d - inner + 0.5f));
				if (cover > 0 && end < 7) {
					float angle = (float) Math.atan2(dx, -dy);
					if (angle < 0) angle += (float) (Math.PI * 2);
					cover *= Math.max(0, Math.min(1, (end - angle) * d + 0.5f));
				}
				// Neighbouring pixels with the same strength become one shape.
				int c = cover <= 0.01f ? 0 : Paint.alpha(argb, cover);
				if (c == run) continue;
				if (run != 0) shapes.fill(from, y, x, y + 1, run);
				from = x;
				run = c;
			}
			if (run != 0) shapes.fill(from, y, x1 + 1, y + 1, run);
		}
	}

	private static int nearest(float px) {
		int best = SIZES[0];
		for (int s : SIZES) if (Math.abs(s - px) < Math.abs(best - px)) best = s;
		return best;
	}

	private static Ready ready(String s, int px, boolean strong) {
		Key key = new Key(s, px, strong);
		Ready r = READY.get(key);
		if (r != null) return r;
		if (READY.size() > 3000) READY.clear();
		int at = px * 2 + (strong ? 1 : 0);
		if (STYLES[at] == null) {
			Identifier font = Identifier.fromNamespaceAndPath("pvpinsight_companion", (strong ? "s" : "r") + px);
			//#if MC >= 1.21.9
			STYLES[at] = Style.EMPTY.withFont(new FontDescription.Resource(font));
			//#else
			STYLES[at] = Style.EMPTY.withFont(font);
			//#endif
		}
		r = new Ready(Component.literal(s).withStyle(STYLES[at]));
		READY.put(key, r);
		return r;
	}

	/** Text with its left edge at x and its capitals centred on cy. */
	public void text(String s, float x, float cy, float size, boolean strong, int argb) {
		if (silent) return;
		if (s.isEmpty() || (argb >>> 24) < 4) return;
		flush();
		int px = nearest(size * u);
		// Minecraft puts a font's baseline 7 pixels below the y it is given; Geist capitals are 0.71 em tall.
		int y = Math.round(cy * u + px * 0.355f) - 7;
		g.drawString(font, ready(s, px, strong).text, Math.round(x * u), y, argb, false);
	}

	public float width(String s, float size, boolean strong) {
		Ready r = ready(s, nearest(size * u), strong);
		if (r.width < 0) r.width = font.width(r.text);
		return r.width / u;
	}

	/** Fonts changed (resource reload), so measured widths may be wrong. */
	public static void forget() {
		READY.clear();
	}

	/** Everything until {@link #unclip()} stays inside this rectangle. */
	public void clip(float x, float y, float w, float h) {
		if (silent) return;
		flush();
		float x0 = Math.max(0, x * u), y0 = Math.max(0, y * u), x1 = Math.min(winW, (x + w) * u), y1 = Math.min(winH, (y + h) * u);
		float[] outer = clips.peekLast();
		if (outer != null) {
			x0 = Math.max(x0, outer[0]);
			y0 = Math.max(y0, outer[1]);
			x1 = Math.min(x1, outer[2]);
			y1 = Math.min(y1, outer[3]);
		}
		// Minecraft stores clips in whole GUI units and crashes on an empty one.
		x0 = (float) Math.floor(x0 / guiScale) * guiScale;
		y0 = (float) Math.floor(y0 / guiScale) * guiScale;
		x1 = Math.max(x0 + guiScale, (float) Math.ceil(x1 / guiScale) * guiScale);
		y1 = Math.max(y0 + guiScale, (float) Math.ceil(y1 / guiScale) * guiScale);
		clips.addLast(new float[] {x0, y0, x1, y1});
		g.enableScissor((int) x0, (int) y0, (int) x1, (int) y1);
	}

	public void unclip() {
		if (silent) return;
		flush();
		clips.pollLast();
		g.disableScissor();
	}
}
