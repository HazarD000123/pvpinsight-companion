package dev.pvpinsight.companion.logic;

import java.util.Map;

/** One finished fight, as PvPInsight summarised it. Anything PvPInsight did not measure is absent, never zero. */
public record Fight(String key, String session, String opponent, String kit, Outcome outcome, String resultText,
		int seconds, long endedAt, Map<Metric, Sample> values, Misses misses, int hits, int hitsTaken, Regions regions) {

	/** Where on their body your aim was when you hit, in percent. An estimate from aim, not a damage location. */
	public record Regions(double head, double torso, double legs, int hits) {}


	public enum Outcome { WIN, LOSS, DRAW, NONE }

	/** {@code of} is the count behind a rate, or 0 when PvPInsight doesn't give it. */
	public record Sample(double value, double count, double of) {
		public static Sample rate(double count, double of) {
			return new Sample(100 * count / of, count, of);
		}

		public static Sample plain(double value) {
			return new Sample(value, 0, 0);
		}
	}

	/** Why swings missed, and on which side. A side that was not measured is 0. */
	public record Misses(int offTarget, int tooFar, int left, int right, int above, int below) {
		public int sides() {
			return left + right + above + below;
		}
	}

	/** Enough happened for the numbers to mean something. */
	public boolean substantial() {
		return values.containsKey(Metric.LANDED) || hits + hitsTaken >= 5;
	}

	public String kitLabel() {
		if (kit == null || kit.isBlank() || kit.startsWith("Not ")) return "Unknown kit";
		var words = new StringBuilder();
		for (String w : kit.toLowerCase(java.util.Locale.ROOT).split("[_ ]+")) {
			if (w.isEmpty()) continue;
			if (!words.isEmpty()) words.append(' ');
			words.append(w.equals("uhc") || w.equals("smp") || w.equals("op") ? w.toUpperCase(java.util.Locale.ROOT)
					: Character.toUpperCase(w.charAt(0)) + w.substring(1));
		}
		return words.toString();
	}

	public String outcomeLabel() {
		return switch (outcome) {
			case WIN -> "Win";
			case LOSS -> "Loss";
			case DRAW -> "Draw";
			case NONE -> "No result";
		};
	}

	/** PvPInsight worked the result out from signs instead of seeing it. */
	public boolean inferred() {
		return resultText.toLowerCase(java.util.Locale.ROOT).contains("inferred") || resultText.contains("PROVISIONAL");
	}

	public String length() {
		return seconds / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", seconds % 60);
	}
}
