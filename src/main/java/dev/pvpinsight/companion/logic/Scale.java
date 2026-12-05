package dev.pvpinsight.companion.logic;

/** Picks how many screen pixels one layout unit takes, so text stays readable and the layout always fits. */
public final class Scale {
	/** The smallest layout the screens are designed for, in units. */
	public static final float MIN_W = 320, MIN_H = 200;

	private Scale() {}

	/**
	 * @param width      framebuffer pixels
	 * @param dpr        framebuffer pixels per window point (2 on Retina)
	 * @param guiScale   Minecraft's current GUI scale
	 * @param maxScale   the largest GUI scale Minecraft allows at this size
	 * @param preference the player's own multiplier, 1 = automatic
	 */
	public static float pick(int width, int height, float dpr, int guiScale, int maxScale, float preference) {
		// A 960x540 layout at any size...
		float base = Math.min(width / 960f, height / 540f);
		// ...but large screens get more room rather than only bigger things...
		if (base > 2) base = 2 + (base - 2) * 0.7f;
		// ...and someone who plays with a big or small GUI keeps some of that choice.
		float lean = maxScale <= 1 ? 1 : 0.9f + 0.2f * Math.min(1f, (guiScale - 1f) / (maxScale - 1f));
		float want = base * lean;
		// Body text is 10 units, so this keeps it at 10 real points or more.
		want = Math.max(want, dpr);
		want *= preference;
		// Fitting on screen always wins over the preference.
		return Math.max(0.75f, Math.min(want, Math.min(width / MIN_W, height / MIN_H)));
	}
}
