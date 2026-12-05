package dev.pvpinsight.companion.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Turns fights into a short list of things worth working on. Every finding carries the numbers it came from;
 * the advice is kept apart because it is general PvP advice and not something the data proves.
 */
public final class Coach {
	/** {@code strength} only orders findings. */
	public record Finding(String id, Metric metric, String title, String evidence, String advice, int sample, double strength, boolean good) {
		public String confidence() {
			return sample >= 100 ? "Lots of data" : sample >= 30 ? "Some data" : "Little data, so treat this as a hint";
		}
	}

	private Coach() {}

	public static List<Finding> review(List<Fight> fights) {
		var out = new ArrayList<Finding>();
		Stats.Average landed = Stats.average(fights, Metric.LANDED), aim = Stats.average(fights, Metric.AIM);
		int off = 0, far = 0, left = 0, right = 0, above = 0, below = 0;
		for (Fight f : fights) {
			if (!f.values().containsKey(Metric.LANDED)) continue;
			off += f.misses().offTarget();
			far += f.misses().tooFar();
			left += f.misses().left();
			right += f.misses().right();
			above += f.misses().above();
			below += f.misses().below();
		}
		int misses = off + far;
		if (misses >= 10) {
			if (far >= off) out.add(new Finding("reach", Metric.REACH_MISS, "You swing from too far away",
					far + " of the " + misses + " misses PvPInsight explained were out of reach.",
					Metric.REACH_MISS.advice, misses, (double) far / misses, false));
			else out.add(new Finding("aim", Metric.AIM, "Most misses are aim, not distance",
					off + " of the " + misses + " misses PvPInsight explained were in range but off target.",
					Metric.AIM.advice, misses, (double) off / misses * 0.9, false));
		}
		int sides = left + right + above + below;
		if (sides >= 10) {
			int top = Math.max(Math.max(left, right), Math.max(above, below));
			// A side has to clearly beat an even split before it is called a pattern.
			if (Stats.wilson(top, sides)[0] > 0.30) {
				String side = top == left ? "left" : top == right ? "right" : top == above ? "above" : "below";
				String where = side.equals("left") || side.equals("right") ? "to the " + side + " of" : side;
				String fix = switch (side) {
					case "left" -> "Aim slightly further right as they strafe, and settle on them before you click.";
					case "right" -> "Aim slightly further left as they strafe, and settle on them before you click.";
					case "above" -> "Lower your crosshair to chest height.";
					default -> "Raise your crosshair to chest height, above all when they are knocked up.";
				};
				out.add(new Finding("side", Metric.AIM, "You often miss " + where + " them",
						top + " of your " + sides + " measured misses passed " + where + " them. A corner miss counts on both sides.",
						fix, sides, 0.6 * top / sides + 0.2, false));
			}
		}
		Stats.Average first = Stats.average(fights, Metric.FIRST_HIT);
		if (first != null && first.of() >= 5) {
			if (first.high() < 50) out.add(new Finding("opening", Metric.FIRST_HIT, "The other player usually hits first",
					"They hit first in " + whole(first.of() - first.count()) + " of " + whole(first.of()) + " fights where PvPInsight could tell.",
					Metric.FIRST_HIT.advice, (int) first.of(), 0.75, false));
			else if (first.low() > 50) out.add(new Finding("opening_good", Metric.FIRST_HIT, "You usually hit first",
					"You hit first in " + whole(first.count()) + " of " + whole(first.of()) + " fights where PvPInsight could tell.", "Keep opening the same way.",
					(int) first.of(), 0.5, true));
		}
		Stats.Average share = Stats.average(fights, Metric.HIT_SHARE);
		if (share != null && share.of() >= 30) {
			String count = whole(share.count()) + " of the " + whole(share.of()) + " hits exchanged were yours (" + Metric.HIT_SHARE.format(share.value()) + "). This counts hits, not damage.";
			if (share.high() < 45) out.add(new Finding("trades", Metric.HIT_SHARE, "You take more hits than you give", count,
					Metric.HIT_SHARE.advice, (int) share.of(), 0.5 + (50 - share.value()) / 50, false));
			else if (share.low() > 55) out.add(new Finding("trades_good", Metric.HIT_SHARE, "You win most exchanges", count,
					"Keep choosing your moments the way you do now.", (int) share.of(), 0.6, true));
		}
		if (aim != null && landed != null && aim.of() >= 30 && landed.of() >= 30 && aim.low() - landed.high() > 5) {
			out.add(new Finding("gap", Metric.LANDED, "Your aim is better than your results",
					String.format(Locale.ROOT, "Your crosshair was on them for %s of swings judged, but %s of swings landed.", Metric.AIM.format(aim.value()), Metric.LANDED.format(landed.value())),
					"Aim is not the main gap. Look at distance and timing first.", (int) landed.of(), 0.65, false));
		}
		out.sort(Comparator.comparingDouble((Finding f) -> -f.strength()));
		return out;
	}

	/** What differs between wins and losses. A pattern in the player's own fights, never a cause. */
	public static List<String> winPatterns(List<Fight> fights) {
		var wins = fights.stream().filter(f -> f.outcome() == Fight.Outcome.WIN && f.substantial()).toList();
		var losses = fights.stream().filter(f -> f.outcome() == Fight.Outcome.LOSS && f.substantial()).toList();
		var out = new ArrayList<String>();
		if (wins.size() < 5 || losses.size() < 5) return out;
		for (Metric m : Metric.values()) {
			Stats.Verdict v = Stats.compare(wins, losses, m);
			if (v == Stats.Verdict.USUAL || v == Stats.Verdict.UNKNOWN) continue;
			out.add(m.label + ": " + m.format(Stats.average(wins, m).value()) + " in wins, " + m.format(Stats.average(losses, m).value()) + " in losses.");
		}
		return out;
	}

	/** One or two plain sentences about a fight. */
	public static String recap(Fight f) {
		if (!f.substantial()) return "Too little happened in this fight to judge it.";
		var s = new StringBuilder();
		Fight.Sample landed = f.values().get(Metric.LANDED);
		// A couple of swings says nothing about how the fight went.
		if (landed != null && landed.of() >= 5) s.append("You landed ").append(whole(landed.count())).append(" of ").append(whole(landed.of())).append(" swings. ");
		if (f.values().containsKey(Metric.HIT_SHARE)) s.append(f.hits() == f.hitsTaken() ? "You both hit equally often." : f.hits() > f.hitsTaken()
				? "You hit them more than they hit you (" + f.hits() + " to " + f.hitsTaken() + ")."
				: "They hit you more than you hit them (" + f.hitsTaken() + " to " + f.hits() + ").");
		return s.toString().trim();
	}

	private static String whole(double v) {
		return Long.toString(Math.round(v));
	}
}
