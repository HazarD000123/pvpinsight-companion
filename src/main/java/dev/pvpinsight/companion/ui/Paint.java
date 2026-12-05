package dev.pvpinsight.companion.ui;

/**
 * Anti-aliased shape drawing into a {@link ShapeBatch}. All coordinates are in physical screen pixels (the
 * caller scales the pose by 1/guiScale), so curves are smooth instead of blocky GUI pixels.
 */
public final class Paint {
	private Paint() {}

	public static int alpha(int argb, float mul) {
		int a = Math.round(((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, mul)));
		return (a << 24) | (argb & 0xFFFFFF);
	}

	public static int lerpColor(int a, int b, float t) {
		int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF, aa = a >>> 24;
		int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF, ba = b >>> 24;
		return Math.round(aa + (ba - aa) * t) << 24 | Math.round(ar + (br - ar) * t) << 16
				| Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
	}

	/** Coverage of pixel (i, j) inside a corner of radius r whose arc is centred at (r, r). */
	public static float cornerCoverage(int i, int j, float r) {
		float dx = Math.max(r - (i + 0.5f), 0f);
		float dy = Math.max(r - (j + 0.5f), 0f);
		float d = (float) Math.sqrt(dx * dx + dy * dy);
		return Math.max(0f, Math.min(1f, r - d + 0.5f));
	}

	public static void roundedRect(ShapeBatch g, float x, float y, float w, float h, float radius, int argb) {
		roundedRect(g, x, y, w, h, radius, argb, argb);
	}

	/** A rounded rectangle with a vertical gradient from {@code top} to {@code bottom}. */
	public static void roundedRect(ShapeBatch g, float x, float y, float w, float h, float radius, int top, int bottom) {
		int x0 = Math.round(x), y0 = Math.round(y), x1 = Math.round(x + w), y1 = Math.round(y + h);
		int pw = x1 - x0, ph = y1 - y0;
		if (pw <= 0 || ph <= 0 || ((top | bottom) >>> 24) == 0) return;
		float r = Math.max(0f, Math.min(radius, Math.min(pw, ph) / 2f));
		int rc = (int) Math.ceil(r);

		if (ph - 2 * rc > 0) {
			g.fill(x0, y0 + rc, x1, y1 - rc, rowColor(top, bottom, rc, ph), rowColor(top, bottom, ph - rc, ph));
		}
		for (int j = 0; j < rc; j++) {
			int rowTop = y0 + j, rowBottom = y1 - 1 - j;
			if (rowBottom < rowTop) break;
			int solid = 0;
			while (solid <= rc && cornerCoverage(solid, j, r) < 1f) solid++;
			paintRow(g, x0, x1, rowTop, solid, j, r, pw, rowColor(top, bottom, j + 0.5f, ph));
			if (rowBottom != rowTop) paintRow(g, x0, x1, rowBottom, solid, j, r, pw, rowColor(top, bottom, ph - j - 0.5f, ph));
		}
	}

	private static void paintRow(ShapeBatch g, int x0, int x1, int y, int solid, int j, float r, int pw, int color) {
		for (int i = 0; i < solid && i < pw / 2; i++) {
			float cov = cornerCoverage(i, j, r);
			if (cov <= 0f) continue;
			int c = alpha(color, cov);
			pixel(g, x0 + i, y, c);
			pixel(g, x1 - 1 - i, y, c);
		}
		if (x0 + solid < x1 - solid) g.fill(x0 + solid, y, x1 - solid, y + 1, color);
	}

	/** A rounded border of the given thickness, inside the rectangle's bounds, with a vertical gradient. */
	public static void roundedRing(ShapeBatch g, float x, float y, float w, float h, float radius, float thickness, int top, int bottom) {
		int x0 = Math.round(x), y0 = Math.round(y), x1 = Math.round(x + w), y1 = Math.round(y + h);
		int pw = x1 - x0, ph = y1 - y0;
		if (pw <= 0 || ph <= 0 || ((top | bottom) >>> 24) == 0) return;
		float r = Math.max(0f, Math.min(radius, Math.min(pw, ph) / 2f));
		int rc = (int) Math.ceil(r);
		int t = Math.max(1, Math.round(thickness));
		float inner = Math.max(0f, r - t);

		// Straight left and right edges.
		if (ph - 2 * rc > 0) {
			int ct = rowColor(top, bottom, rc, ph), cb = rowColor(top, bottom, ph - rc, ph);
			g.fill(x0, y0 + rc, x0 + t, y1 - rc, ct, cb);
			g.fill(x1 - t, y0 + rc, x1, y1 - rc, ct, cb);
		}
		for (int j = 0; j < rc; j++) {
			int rowTop = y0 + j, rowBottom = y1 - 1 - j;
			if (rowBottom < rowTop) break;
			int ct = rowColor(top, bottom, j + 0.5f, ph), cb = rowColor(top, bottom, ph - j - 0.5f, ph);
			for (int i = 0; i < rc && i < pw / 2; i++) {
				// Ring coverage = outer arc minus the arc inset by the thickness.
				float outer = cornerCoverage(i, j, r);
				float in = (i < t || j < t) ? 0f : cornerCoverage(i - t, j - t, inner);
				float cov = outer - in;
				if (cov <= 0f) continue;
				pixel(g, x0 + i, rowTop, alpha(ct, cov));
				pixel(g, x1 - 1 - i, rowTop, alpha(ct, cov));
				if (rowBottom != rowTop) {
					pixel(g, x0 + i, rowBottom, alpha(cb, cov));
					pixel(g, x1 - 1 - i, rowBottom, alpha(cb, cov));
				}
			}
			// Straight top and bottom edges.
			if (j < t && x0 + rc < x1 - rc) {
				g.fill(x0 + rc, rowTop, x1 - rc, rowTop + 1, ct);
				if (rowBottom != rowTop) g.fill(x0 + rc, rowBottom, x1 - rc, rowBottom + 1, cb);
			}
		}
	}

	private static int rowColor(int top, int bottom, float row, int height) {
		return top == bottom ? top : lerpColor(top, bottom, Math.max(0f, Math.min(1f, row / height)));
	}

	private static void pixel(ShapeBatch g, int x, int y, int argb) {
		if ((argb >>> 24) != 0) g.fill(x, y, x + 1, y + 1, argb);
	}

	/** A rounded rectangle with hard edges: one shape per row of its corners. */
	public static void plainRound(ShapeBatch g, float x, float y, float w, float h, float r, int argb) {
		int rows = Math.round(Math.min(r, h / 2));
		g.fill(Math.round(x), Math.round(y) + rows, Math.round(x + w), Math.round(y + h) - rows, argb);
		for (int j = 0; j < rows; j++) {
			float d = r - j - 0.5f, in = r - (float) Math.sqrt(Math.max(0, r * r - d * d));
			int x0 = Math.round(x + in), x1 = Math.round(x + w - in);
			g.fill(x0, Math.round(y) + j, x1, Math.round(y) + j + 1, argb);
			g.fill(x0, Math.round(y + h) - j - 1, x1, Math.round(y + h) - j, argb);
		}
	}
}
