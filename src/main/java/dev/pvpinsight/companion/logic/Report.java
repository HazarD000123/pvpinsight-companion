package dev.pvpinsight.companion.logic;

import java.util.List;

/** A readable Markdown report of some fights. */
public final class Report {
	private Report() {}

	public static String markdown(String title, List<Fight> fights) {
		var s = new StringBuilder("# ").append(title).append("\n\n");
		int[] r = Stats.record(fights);
		s.append(fights.size()).append(" fights: ").append(r[0]).append(" wins, ").append(r[1]).append(" losses, ").append(r[2])
				.append(" draws, ").append(r[3]).append(" with no result.\n\n## Averages\n\n| Statistic | Value | Based on |\n|---|---|---|\n");
		for (Metric m : Metric.values()) {
			Stats.Average a = Stats.average(fights, m);
			if (a == null) continue;
			s.append("| ").append(m.label).append(" | ").append(m.format(a.value())).append(" | ")
					.append(m.counted ? Math.round(a.count()) + " of " + Math.round(a.of()) : a.fights() + " fights").append(" |\n");
		}
		s.append("\n## What stands out\n\n");
		var findings = Coach.review(fights);
		if (findings.isEmpty()) s.append("Nothing clear enough to report yet.\n");
		for (Coach.Finding f : findings) {
			s.append("- **").append(f.title()).append(".** ").append(f.evidence()).append(" (").append(f.confidence()).append(".) General advice: ").append(f.advice()).append('\n');
		}
		s.append("\n## Fights\n\n| Opponent | Kit | Result | Length | Landed |\n|---|---|---|---|---|\n");
		for (Fight f : fights) {
			Fight.Sample l = f.values().get(Metric.LANDED);
			s.append("| ").append(f.opponent().replace("|", "/")).append(" | ").append(f.kitLabel()).append(" | ").append(f.outcomeLabel())
					.append(f.inferred() ? " (inferred)" : "").append(" | ").append(f.length()).append(" | ")
					.append(l == null ? "not measured" : Metric.LANDED.format(l.value())).append(" |\n");
		}
		return s.append("\nNumbers come from PvPInsight's own recordings. Hits are what your client saw, not proof of damage.\n").toString();
	}
}
