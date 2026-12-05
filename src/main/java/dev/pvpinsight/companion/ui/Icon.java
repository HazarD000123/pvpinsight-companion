package dev.pvpinsight.companion.ui;

import dev.pvpinsight.companion.logic.Metric;

/** Lucide icons (lucide.dev, ISC licence, see LICENSE_lucide.txt), white in one atlas in this order and tinted when drawn. */
public enum Icon {
	HOUSE, SWORDS, TRENDING, BOOK, SETTINGS, SEARCH, STAR, FLAME, TARGET, HEART, TROPHY, FOOTPRINTS, RULER, CROSSHAIR, PIN, SPARKLES, EXTERNAL,
	LIGHTBULB, HISTORY, ARROW_LEFT, BELL, PALETTE, CALCULATOR, EYE, GRADUATION;

	public static Icon of(Metric.Group g) {
		return switch (g) {
			case OUTCOME -> TROPHY;
			case OFFENCE -> SWORDS;
			case AIM -> CROSSHAIR;
			case SPACING -> RULER;
			case MOVEMENT -> FOOTPRINTS;
		};
	}
}
