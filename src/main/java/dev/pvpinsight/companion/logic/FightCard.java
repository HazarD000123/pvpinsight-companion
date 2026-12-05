package dev.pvpinsight.companion.logic;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;

/** A fight as a shareable 1200x675 picture. Plain Java drawing, so it is the same on every Minecraft version. */
public final class FightCard {
	public static final int W = 1200, H = 675;

	/** Colours as 0xRRGGBB from the player's chosen look. */
	public record Look(int top, int bottom, int glow, int card, int text, int muted, int accent, int deep, int good, int bad) {}

	private FightCard() {}

	/**
	 * @param best  the fight's best moment in a few words, or null
	 * @param theirName  null hides who it was against
	 */
	public static byte[] png(Fight f, Timeline t, String best, String yourName, String theirName, String date, Look look) throws IOException {
		var img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		Graphics2D pen = img.createGraphics();
		try {
			pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			pen.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			pen.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
			Font regular = font("geist-regular.ttf"), strong = font("geist-semibold.ttf");
			pen.setPaint(new GradientPaint(0, 0, new Color(look.top), 0, H, new Color(look.bottom)));
			pen.fillRect(0, 0, W, H);
			pen.setPaint(new RadialGradientPaint(1000, 0, 720, new float[] {0, 1}, new Color[] {alpha(look.glow, 70), alpha(look.glow, 0)}));
			pen.fillRect(0, 0, W, H);

			logo(pen, 56, 44, 52);
			text(pen, "PvPInsight", strong, 26, look.text, 124, 78, 400);
			text(pen, "Companion", regular, 18, look.muted, 266, 78, 300);
			right(pen, date, regular, 20, look.muted, W - 56, 78);

			String who = theirName == null ? "Fight" : "vs " + theirName;
			text(pen, yourName + "  " + who, strong, 46, look.text, 56, 172, 780);
			String under = f.kitLabel() + "  ·  " + f.length() + (f.inferred() ? "  ·  result worked out, not seen" : "");
			text(pen, under, regular, 24, look.muted, 56, 212, 780);
			int col = f.outcome() == Fight.Outcome.WIN ? look.good : f.outcome() == Fight.Outcome.LOSS ? look.bad : look.muted;
			Font big = strong.deriveFont(30f);
			int ow = pen.getFontMetrics(big).stringWidth(f.outcomeLabel()) + 56;
			pen.setColor(alpha(col, 50));
			pen.fill(new RoundRectangle2D.Float(W - 56 - ow, 130, ow, 60, 60, 60));
			text(pen, f.outcomeLabel(), strong, 30, col, W - 56 - ow + 28, 171, 400);

			panel(pen, 56, 246, 520, 250, look);
			panel(pen, 600, 246, 544, 250, look);
			text(pen, "Hits", strong, 22, look.muted, 84, 290, 300);
			int total = Math.max(1, f.hits() + f.hitsTaken());
			text(pen, "You", regular, 24, look.accent, 84, 338, 100);
			text(pen, "" + f.hits(), strong, 60, look.accent, 84, 400, 200);
			right(pen, "Them", regular, 24, look.bad, 548, 338);
			right(pen, "" + f.hitsTaken(), strong, 60, look.bad, 548, 400);
			float mine = 464f * f.hits() / total;
			if (f.hits() > 0) bar(pen, 84, 428, mine - (f.hitsTaken() > 0 ? 3 : 0), 32, look.accent, look.deep);
			if (f.hitsTaken() > 0) bar(pen, 84 + mine + (f.hits() > 0 ? 3 : 0), 428, 464 - mine - (f.hits() > 0 ? 3 : 0), 32, look.bad, look.bad);

			Metric[] shown = {Metric.LANDED, Metric.AIM, Metric.CRITS};
			for (int i = 0; i < 3; i++) ring(pen, f.values().get(shown[i]), shown[i], 692 + i * 180, 356, regular, strong, look);

			panel(pen, 56, 520, 1088, 110, look);
			if (best != null) {
				text(pen, "Best moment", regular, 20, look.muted, 84, 562, 360);
				text(pen, best, strong, 26, look.text, 84, 600, 420);
			} else text(pen, "How it went", strong, 24, look.text, 84, 584, 360);
			if (t != null) strip(pen, t, best != null ? 520 : 300, 536, best != null ? 596 : 816, 78, look);
		} finally {
			pen.dispose();
		}
		var out = new ByteArrayOutputStream();
		// No caching to disk: the picture is small and the temp folder may not be writable.
		ImageIO.setUseCache(false);
		if (!ImageIO.write(img, "png", out)) throw new IOException("No PNG writer");
		return out.toByteArray();
	}

	private static void ring(Graphics2D pen, Fight.Sample s, Metric m, int cx, int cy, Font regular, Font strong, Look look) {
		int r = 58;
		pen.setStroke(new BasicStroke(14, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		pen.setColor(new Color(0, 0, 0, 90));
		pen.draw(new Arc2D.Float(cx - r, cy - r, r * 2, r * 2, 0, 360, Arc2D.OPEN));
		// Too few swings would make a misleading ring.
		boolean ok = s != null && s.of() >= 5;
		if (ok && s.value() > 0) {
			pen.setPaint(new GradientPaint(cx, cy - r, new Color(look.accent), cx, cy + r, new Color(look.deep)));
			pen.draw(new Arc2D.Float(cx - r, cy - r, r * 2, r * 2, 90, (float) (-3.6 * s.value()), Arc2D.OPEN));
		}
		centre(pen, ok ? m.format(s.value()) : "—", strong, 30, look.text, cx, cy + 11);
		centre(pen, m.label, regular, 20, look.muted, cx, cy + 102);
	}

	private static void strip(Graphics2D pen, Timeline t, int x, int y, int w, int h, Look look) {
		for (Timeline.Event e : t.events()) {
			float ex = x + (w - 4) * Math.min(1f, e.tick() / (float) t.ticks());
			if (e.kind() == Timeline.Kind.HIT) bar(pen, ex, y + 2, 4, h / 2f - 4, look.accent, look.accent);
			else if (e.kind() == Timeline.Kind.TAKEN) bar(pen, ex, y + h / 2f + 2, 4, h / 2f - 4, look.bad, look.bad);
		}
		pen.setColor(alpha(look.muted, 70));
		pen.fillRect(x, y + h / 2 - 1, w, 2);
	}

	private static void logo(Graphics2D pen, float x, float y, float size) {
		float k = size / 96;
		float[][] p = {{20, 66}, {38, 34}, {50, 54}, {60, 42}, {76, 66}};
		pen.setColor(Color.BLACK);
		pen.fill(new RoundRectangle2D.Float(x, y, size, size, size * 0.48f, size * 0.48f));
		pen.setColor(new Color(0xF5F6FA));
		pen.setStroke(new BasicStroke(6 * k, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		var path = new Path2D.Float();
		for (int i = 0; i < p.length; i++) {
			if (i == 0) path.moveTo(x + p[i][0] * k, y + p[i][1] * k);
			else path.lineTo(x + p[i][0] * k, y + p[i][1] * k);
		}
		pen.draw(path);
		for (float[] q : List.of(new float[] {34, 30}, new float[] {56, 38})) pen.fill(new RoundRectangle2D.Float(x + q[0] * k, y + q[1] * k, 8 * k, 8 * k, 0, 0));
	}

	private static void panel(Graphics2D pen, int x, int y, int w, int h, Look look) {
		pen.setColor(new Color(0, 0, 0, 40));
		pen.fill(new RoundRectangle2D.Float(x, y + 6, w, h, 36, 36));
		pen.setColor(new Color(look.card));
		pen.fill(new RoundRectangle2D.Float(x, y, w, h, 36, 36));
	}

	private static void bar(Graphics2D pen, float x, float y, float w, float h, int top, int bottom) {
		if (w <= 0) return;
		pen.setPaint(new GradientPaint(0, y, new Color(top), 0, y + h, new Color(bottom)));
		float r = Math.min(w, h);
		pen.fill(new RoundRectangle2D.Float(x, y, w, h, r, r));
	}

	private static Color alpha(int rgb, int a) {
		return new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, a);
	}

	/** Shrinks to fit, so a long name never runs off the card. */
	private static void text(Graphics2D pen, String s, Font font, float size, int rgb, float x, float y, int max) {
		Font f = pick(font, s).deriveFont(size);
		while (size > 12 && pen.getFontMetrics(f).stringWidth(s) > max) f = f.deriveFont(--size);
		pen.setFont(f);
		pen.setColor(new Color(rgb));
		pen.drawString(s, x, y);
	}

	private static void right(Graphics2D pen, String s, Font font, float size, int rgb, float x, float y) {
		text(pen, s, font, size, rgb, x - pen.getFontMetrics(pick(font, s).deriveFont(size)).stringWidth(s), y, W);
	}

	private static void centre(Graphics2D pen, String s, Font font, float size, int rgb, float x, float y) {
		text(pen, s, font, size, rgb, x - pen.getFontMetrics(pick(font, s).deriveFont(size)).stringWidth(s) / 2f, y, W);
	}

	/** Names can use letters Geist doesn't have. */
	private static Font pick(Font font, String s) {
		return font.canDisplayUpTo(s) < 0 ? font : new Font(Font.SANS_SERIF, Font.PLAIN, 12);
	}

	private static Font font(String file) throws IOException {
		try (InputStream in = FightCard.class.getResourceAsStream("/assets/pvpinsight_companion/font/" + file)) {
			if (in == null) throw new IOException("Missing font " + file);
			return Font.createFont(Font.TRUETYPE_FONT, in);
		} catch (FontFormatException e) {
			throw new IOException(e);
		}
	}

	public static String fileName(Fight f, boolean hideName) {
		String who = hideName ? "fight" : f.opponent().replaceAll("[^A-Za-z0-9_-]", "_");
		return String.format(Locale.ROOT, "fight-card-%s-%d.png", who, f.endedAt());
	}
}
