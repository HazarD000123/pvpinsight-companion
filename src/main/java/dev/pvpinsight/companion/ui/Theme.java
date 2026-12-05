package dev.pvpinsight.companion.ui;

import dev.pvpinsight.companion.Settings;
import dev.pvpinsight.companion.logic.Fight;
import dev.pvpinsight.companion.logic.Metric;
import dev.pvpinsight.companion.logic.Stats;

/** Colours. Each look is a whole warm or cool room; meaning colours always come with words or a shape. */
public final class Theme {
	/** {@code deep} and {@code accent} make gradients; {@code ink} is readable on both. */
	public record Palette(int top, int bottom, int glow, int glow2, int card, int cardLow, int raised, int line, int text, int muted, int subtle, int accent, int deep, int ink) {}

	private Theme() {}

	private static Palette p() { return Settings.get().look.palette; }

	private static boolean hc() { return Settings.get().highContrast; }

	private static int solid(int rgb) { return Settings.get().solid * 255 / 100 << 24 | rgb & 0xFFFFFF; }

	public static int top() { return solid(p().top); }
	public static int bottom() { return solid(p().bottom); }
	public static int glow() { return p().glow; }
	public static int glow2() { return p().glow2; }
	public static int card() { return p().card; }
	public static int cardLow() { return p().cardLow; }
	public static int raised() { return p().raised; }
	public static int hover() { return Paint.lerpColor(p().raised, p().text, 0.12f); }
	public static int track() { return Paint.lerpColor(p().cardLow, 0xFF000000, 0.30f); }
	public static int nav() { return 0x22000000; }
	public static int line() { return hc() ? p().muted : p().line; }
	public static int text() { return hc() ? 0xFFFFFFFF : p().text; }
	public static int muted() { return hc() ? 0xFFF2EAE2 : p().muted; }
	public static int subtle() { return hc() ? 0xFFE0D6CC : p().subtle; }
	public static int accent() { return p().accent; }
	public static int deep() { return p().deep; }
	public static int ink() { return p().ink; }
	public static int good() { return Settings.get().colourSafe ? 0xFF84B0DB : 0xFF9CC2A4; }
	public static int bad() { return Settings.get().colourSafe ? 0xFFDBAA70 : 0xFFCF9189; }
	public static int you() { return p().accent; }
	public static int gold() { return 0xFFD9BE85; }

	public static int tint(Metric.Group g) {
		return switch (g) {
			case OUTCOME -> 0xFFCDB48A;
			case OFFENCE -> 0xFFC99C90;
			case AIM -> 0xFF93B0CB;
			case SPACING -> 0xFF9BBBA9;
			case MOVEMENT -> 0xFFB1A5C9;
		};
	}

	public static int outcome(Fight.Outcome o) {
		return o == Fight.Outcome.WIN ? good() : o == Fight.Outcome.LOSS ? bad() : subtle();
	}

	/** A steady colour for a player's badge. */
	public static int person(String name) {
		int[] c = {0xFF8C7767, 0xFF85696F, 0xFF776C88, 0xFF667A90, 0xFF64817B, 0xFF75826A, 0xFF877B5F};
		return c[Math.floorMod(name.hashCode(), c.length)];
	}

	public static int verdict(Stats.Verdict v) {
		return switch (v) {
			case BETTER -> good();
			case WORSE -> bad();
			case HIGHER, LOWER -> text();
			case USUAL, UNKNOWN -> subtle();
		};
	}
}
