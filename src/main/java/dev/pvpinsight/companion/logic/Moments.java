package dev.pvpinsight.companion.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Finds the parts of a fight worth watching again. Costs are hearts really lost in the recording. Texts say what came
 * after what, never that one thing caused another; advice is kept apart.
 */
public final class Moments {
	/** {@code from}/{@code to} are the ticks to replay; {@code at} is where it starts to matter. */
	public record Moment(String title, String facts, String advice, int from, int at, int to, float hearts, boolean good) {}

	/** A break this long ends a run of hits. */
	private static final int RUN_GAP = 30;
	private static final int LEAD = 30, TAIL = 20, SHOWN = 3;

	private Moments() {}

	/** Up to three costly moments, the costliest first, then your best one when there is one. */
	public static List<Moment> find(Replay r) {
		var found = new ArrayList<Moment>();
		runs(r, found);
		eating(r, found);
		whiffs(r, found);
		pops(r, found);
		found.removeIf(m -> crossesTeleport(r, m));
		var out = new ArrayList<Moment>();
		found.stream().filter(m -> !m.good).sorted(Comparator.comparingDouble(m -> -m.hearts)).forEach(m -> {
			// Two names for the same few seconds would only repeat themselves.
			if (out.size() < SHOWN && m.hearts >= 1 && out.stream().noneMatch(o -> m.at <= o.to - TAIL && o.at <= m.to - TAIL)) out.add(m);
		});
		found.stream().filter(m -> m.good).max(Comparator.comparingDouble(m -> m.hearts)).ifPresent(out::add);
		return out;
	}

	private static void runs(Replay r, List<Moment> out) {
		int n = 0, first = 0, last = 0;
		Replay.Kind side = null;
		for (int i = 0; i <= r.events.size(); i++) {
			Replay.Event e = i < r.events.size() ? r.events.get(i) : null;
			if (e != null && e.kind() != Replay.Kind.HIT && e.kind() != Replay.Kind.TAKEN) continue;
			if (e != null && e.kind() == side && e.tick() - last <= RUN_GAP) {
				n++;
				last = e.tick();
				continue;
			}
			if (n >= 3) {
				boolean good = side == Replay.Kind.HIT;
				float lost = r.lost(first - 1, last + 2);
				String time = seconds(last - first);
				if (good) out.add(moment(r, "Your best run: " + n + " hits in a row", "You landed " + n + " hits over " + time + " without being hit." + range(r, first, last),
						"Remember how this started. It is a pattern that worked for you.", first, last, n, true));
				else out.add(moment(r, n + " hits taken in a row", "They hit you " + n + " times over " + time + " without you landing one. You lost " + hearts(lost) + "." + misses(r, first, last) + range(r, first, last),
						"When you take two in a row, step out and reset instead of swinging back.", first, last, lost, false));
			}
			if (e == null) break;
			side = e.kind();
			n = 1;
			first = last = e.tick();
		}
	}

	private static void eating(Replay r, List<Moment> out) {
		for (Replay.Event e : r.events) {
			if (e.kind() != Replay.Kind.EAT) continue;
			int done = Math.min(r.ticks - 1, (int) e.value());
			long hits = count(r, Replay.Kind.TAKEN, e.tick(), done);
			float lost = r.lost(e.tick() - 1, done);
			if (hits < 1 || done <= e.tick()) continue;
			float d = r.distance(e.tick());
			out.add(moment(r, "Hit while eating", "You took " + times(hits) + " and lost " + hearts(lost) + " while eating."
					+ (Float.isNaN(d) ? "" : String.format(Locale.ROOT, " They were %.1f blocks away when you started.", d)),
					"Make space before you eat, for example right after a sprint hit.", e.tick(), done, lost, false));
		}
	}

	private static void whiffs(Replay r, List<Moment> out) {
		for (Replay.Event e : r.events) {
			if (e.kind() != Replay.Kind.MISS_FAR && e.kind() != Replay.Kind.MISS_AIM) continue;
			int end = Math.min(r.ticks - 1, e.tick() + 20);
			long hits = count(r, Replay.Kind.TAKEN, e.tick() + 1, end);
			if (hits < 1 || count(r, Replay.Kind.HIT, e.tick() + 1, end) > 0) continue;
			float lost = r.lost(e.tick(), end);
			boolean far = e.kind() == Replay.Kind.MISS_FAR;
			out.add(moment(r, far ? "Swung too early, then got hit" : "Missed, then got hit",
					(far ? "Your swing was out of reach" + (Float.isNaN(e.value()) ? "." : String.format(Locale.ROOT, " (%.1f blocks from your eyes to them).", e.value())) : "Your swing missed them in range.")
							+ " Within a second you took " + times(hits) + " and lost " + hearts(lost) + ".",
					far ? Metric.REACH_MISS.advice : "After a miss, move away until your attack is charged again.", e.tick(), end, lost, false));
		}
	}

	private static void pops(Replay r, List<Moment> out) {
		for (Replay.Event e : r.events) {
			if (e.kind() != Replay.Kind.POP) continue;
			int from = Math.max(0, e.tick() - 60);
			float lost = r.lost(from, e.tick());
			if (lost < 1) continue;
			// Weighted up: a pop is worth a whole health bar, whatever was left when it happened.
			out.add(moment(r, "Your totem popped", "In the 3 seconds before, you took " + times(count(r, Replay.Kind.TAKEN, from, e.tick())) + ", landed "
					+ count(r, Replay.Kind.HIT, from, e.tick()) + " and lost " + hearts(lost) + "." + misses(r, from, e.tick()),
					"Look for the last point where you could have stepped out to heal.", from, e.tick(), lost + 5, false));
		}
	}

	private static Moment moment(Replay r, String title, String facts, String advice, int first, int last, float hearts, boolean good) {
		return new Moment(title, facts, advice, Math.max(0, first - LEAD), first, Math.min(r.ticks - 1, last + TAIL), hearts, good);
	}

	/** A round reset or server move inside a moment would make its picture nonsense. */
	private static boolean crossesTeleport(Replay r, Moment m) {
		boolean seen = false;
		for (int t = m.from; t <= m.to; t++) {
			if (Float.isNaN(r.me.x[t]) || Float.isNaN(r.them.x[t])) continue;
			seen = true;
			if (t > m.from && (r.me.jumps(t - 1, t) || r.them.jumps(t - 1, t))) return true;
		}
		return !seen;
	}

	private static long count(Replay r, Replay.Kind k, int from, int to) {
		return r.events.stream().filter(e -> e.kind() == k && e.tick() >= from && e.tick() <= to).count();
	}

	private static String misses(Replay r, int from, int to) {
		long far = count(r, Replay.Kind.MISS_FAR, from, to), aim = count(r, Replay.Kind.MISS_AIM, from, to);
		if (far + aim == 0) return "";
		return " You missed " + (far + aim) + (far + aim == 1 ? " swing" : " swings") + (far == 0 ? "." : far == far + aim ? ", out of reach." : ", " + far + " out of reach.");
	}

	private static String range(Replay r, int from, int to) {
		float sum = 0;
		int n = 0;
		for (int t = from; t <= to; t++) if (!Float.isNaN(r.distance(t))) {
			sum += r.distance(t);
			n++;
		}
		return n == 0 ? "" : String.format(Locale.ROOT, " You were %.1f blocks apart on average.", sum / n);
	}

	private static String hearts(float h) {
		return String.format(Locale.ROOT, "%.1f hearts", h);
	}

	private static String seconds(int ticks) {
		return String.format(Locale.ROOT, "%.1f seconds", ticks / 20f);
	}

	private static String times(long n) {
		return n == 1 ? "1 hit" : n + " hits";
	}
}
