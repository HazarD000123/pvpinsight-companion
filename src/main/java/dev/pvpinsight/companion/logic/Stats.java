package dev.pvpinsight.companion.logic;

import java.util.Arrays;
import java.util.List;

/**
 * Averages and "is this different from usual" checks. PvPInsight has no public benchmark, so a number is only
 * ever compared with the same player's other fights.
 */
public final class Stats {
	/** Below this many tries a rate is too shaky to judge. */
	public static final int MIN_TRIES = 15;
	/** Uncounted values need this many other fights to know what is normal. */
	public static final int MIN_FIGHTS = 5;

	public enum Verdict {
		BETTER("Better than your usual"), WORSE("Worse than your usual"), HIGHER("Higher than your usual"), LOWER("Lower than your usual"),
		USUAL("Normal for you"), UNKNOWN("Not enough data yet");
		public final String label;
		Verdict(String label) { this.label = label; }
	}

	/** {@code low}/{@code high}: the range the true rate plausibly sits in (95%), or the value itself when not counted. */
	public record Average(double value, double low, double high, double count, double of, int fights) {}

	private Stats() {}

	/** Null when no fight measured it. Counted rates are pooled; others are a plain mean over fights. */
	public static Average average(List<Fight> fights, Metric m) {
		double count = 0, of = 0, sum = 0;
		int n = 0;
		for (Fight f : fights) {
			Fight.Sample s = f.values().get(m);
			if (s == null) continue;
			n++;
			sum += s.value();
			count += s.count();
			of += s.of();
		}
		if (n == 0) return null;
		if (!m.counted) return new Average(sum / n, sum / n, sum / n, 0, 0, n);
		double[] ci = wilson(count, of);
		return new Average(100 * count / of, 100 * ci[0], 100 * ci[1], count, of, n);
	}

	/** Wilson 95% interval for a rate, as fractions. */
	public static double[] wilson(double count, double of) {
		if (of <= 0) return new double[] {0, 1};
		double z = 1.96, p = count / of, d = 1 + z * z / of;
		double mid = (p + z * z / (2 * of)) / d, half = z * Math.sqrt(p * (1 - p) / of + z * z / (4 * of * of)) / d;
		return new double[] {Math.max(0, mid - half), Math.min(1, mid + half)};
	}

	/** Compares some fights with the player's other fights. Anything chance could easily explain is USUAL. */
	public static Verdict compare(List<Fight> these, List<Fight> usual, Metric m) {
		Average a = average(these, m), b = average(usual, m);
		if (a == null || b == null) return Verdict.UNKNOWN;
		int sign;
		if (m.counted) {
			if (a.of() < MIN_TRIES || b.of() < MIN_TRIES) return Verdict.UNKNOWN;
			double p = (a.count() + b.count()) / (a.of() + b.of());
			double se = Math.sqrt(p * (1 - p) * (1 / a.of() + 1 / b.of()));
			double z = se == 0 ? 0 : (a.value() - b.value()) / 100 / se;
			sign = z > 1.96 ? 1 : z < -1.96 ? -1 : 0;
		} else {
			if (b.fights() < MIN_FIGHTS) return Verdict.UNKNOWN;
			double[] v = usual.stream().map(f -> f.values().get(m)).filter(s -> s != null).mapToDouble(Fight.Sample::value).sorted().toArray();
			sign = a.value() > v[(int) Math.floor((v.length - 1) * 0.9)] ? 1 : a.value() < v[(int) Math.ceil((v.length - 1) * 0.1)] ? -1 : 0;
		}
		if (sign == 0) return Verdict.USUAL;
		return switch (m.better) {
			case NEITHER -> sign > 0 ? Verdict.HIGHER : Verdict.LOWER;
			case HIGHER -> sign > 0 ? Verdict.BETTER : Verdict.WORSE;
			case LOWER -> sign > 0 ? Verdict.WORSE : Verdict.BETTER;
		};
	}

	/** The other fights to compare with: the same kit when there are enough of them. */
	public static Baseline baseline(List<Fight> all, List<Fight> except) {
		var others = all.stream().filter(f -> !except.contains(f)).toList();
		String[] kits = except.stream().map(Fight::kit).distinct().toArray(String[]::new);
		if (kits.length == 1) {
			var same = others.stream().filter(f -> f.kit().equals(kits[0]) && f.substantial()).toList();
			if (same.size() >= 3) return new Baseline(same, "your other " + except.getFirst().kitLabel() + " fights");
		}
		return new Baseline(others.stream().filter(Fight::substantial).toList(), "all your other fights");
	}

	public record Baseline(List<Fight> fights, String label) {}

	public static int[] record(List<Fight> fights) {
		int[] r = new int[4];
		fights.forEach(f -> r[f.outcome().ordinal()]++);
		return Arrays.copyOf(r, 4);
	}
}
