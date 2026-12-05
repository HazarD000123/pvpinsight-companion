package dev.pvpinsight.companion.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.EnumMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads one line of PvPInsight's {@code insight-sealed-index.jsonl}. */
public final class FightParser {
	private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");
	private static final Pattern PAIR = Pattern.compile("(\\d+) [/:] (\\d+)");

	private FightParser() {}

	/** Null when the line is not a fight this version understands. */
	public static Fight parse(String line) {
		try {
			JsonObject row = JsonParser.parseString(line).getAsJsonObject();
			JsonObject overlay = JsonParser.parseString(str(row, "overlay_json")).getAsJsonObject();
			JsonObject f = obj(overlay, "last_fight");
			String key = str(row, "store_key");
			if (key.isBlank() || f.size() == 0) return null;
			JsonObject combat = obj(f, "combat"), aim = obj(f, "aim"), dynamics = obj(f, "combat_dynamics"), why = obj(combat, "not_landed_breakdown");
			var values = new EnumMap<Metric, Fight.Sample>(Metric.class);

			int hits = 0, tooFar = number(display(why, "beyond_reach"), 0), excluded = number(display(why, "excluded_out_of_range"), 0);
			int[] landed = pair(display(combat, "swings_landed"));
			if (landed != null) {
				hits = landed[0];
				// Swings PvPInsight set aside as far from anyone are left out of averages, like its own coach does.
				int relevant = landed[1] - excluded;
				if (relevant > 0 && landed[0] <= relevant) {
					values.put(Metric.LANDED, Fight.Sample.rate(landed[0], relevant));
					values.put(Metric.REACH_MISS, Fight.Sample.rate(Math.min(tooFar, relevant), relevant));
				}
			}
			int[] onTarget = pair(display(combat, "aim"));
			if (onTarget != null && onTarget[1] > 0) values.put(Metric.AIM, Fight.Sample.rate(onTarget[0], onTarget[1]));
			share(values, Metric.CRITS, display(combat, "critical_hits"), hits);
			share(values, Metric.SPRINT_HITS, display(combat, "sprint_hits"), hits);
			plain(values, Metric.CENTER_ERROR, display(aim, "center_error"));
			plain(values, Metric.SPACING, display(dynamics, "attack_spacing"));

			int taken = 0;
			int[] balance = pair(display(dynamics, "observed_hit_balance"));
			if (balance != null && balance[0] + balance[1] > 0) {
				taken = balance[1];
				values.put(Metric.HIT_SHARE, Fight.Sample.rate(balance[0], balance[0] + balance[1]));
			}
			String opening = display(dynamics, "opening_hit");
			if (opening.equals("Local first")) values.put(Metric.FIRST_HIT, Fight.Sample.rate(1, 1));
			else if (opening.equals("Opponent first")) values.put(Metric.FIRST_HIT, Fight.Sample.rate(0, 1));

			JsonObject m = obj(row, "movement");
			plain(values, Metric.W_TAP, str(m, "wtap"));
			plain(values, Metric.S_TAP, str(m, "stap"));
			plain(values, Metric.SPRINT_RESTORE, str(m, "sprint_retention"));
			plain(values, Metric.JUMP_RESET, str(m, "jump_reset"));

			JsonObject sides = obj(obj(aim, "miss_directions"), "display");
			var misses = new Fight.Misses(number(display(why, "geometric_misses"), 0), tooFar,
					number(str(sides, "left"), 0), number(str(sides, "right"), 0), number(str(sides, "above"), 0), number(str(sides, "below"), 0));

			String result = str(row, "result");
			JsonElement time = row.get("source_mtime_ms");
			return new Fight(key, str(row, "capture_launch_id"), orElse(str(row, "opponent"), "Unknown player"), str(row, "kit"),
					outcome(result), result, seconds(str(row, "duration")),
					time == null || time.isJsonNull() ? 0 : time.getAsLong(), values, misses, hits, taken, regions(dynamics));
		} catch (RuntimeException e) {
			return null; // a half-written or newer line; PvPInsight rewrites the file as a whole
		}
	}

	private static Fight.Regions regions(JsonObject dynamics) {
		JsonElement n = obj(dynamics, "hitbox_head").get("samples");
		double[] v = new double[3];
		String[] names = {"hitbox_head", "hitbox_torso", "hitbox_legs"};
		for (int i = 0; i < 3; i++) {
			Matcher x = NUMBER.matcher(display(dynamics, names[i]));
			if (!x.lookingAt()) return null;
			v[i] = Double.parseDouble(x.group());
		}
		return n == null || n.isJsonNull() ? null : new Fight.Regions(v[0], v[1], v[2], n.getAsInt());
	}

	static Fight.Outcome outcome(String text) {
		String t = text.toUpperCase(Locale.ROOT);
		// "Provisional" results are PvPInsight saying it is not sure yet, so they are not counted.
		if (t.contains("PROVISIONAL")) return Fight.Outcome.NONE;
		if (t.startsWith("WIN")) return Fight.Outcome.WIN;
		if (t.startsWith("LOSS")) return Fight.Outcome.LOSS;
		if (t.startsWith("DRAW")) return Fight.Outcome.DRAW;
		return Fight.Outcome.NONE;
	}

	private static void share(EnumMap<Metric, Fight.Sample> out, Metric m, String text, int hits) {
		int n = number(text, -1);
		if (n >= 0 && hits > 0 && n <= hits) out.put(m, Fight.Sample.rate(n, hits));
	}

	private static void plain(EnumMap<Metric, Fight.Sample> out, Metric m, String text) {
		Matcher x = NUMBER.matcher(text);
		if (x.lookingAt()) out.put(m, Fight.Sample.plain(Double.parseDouble(x.group())));
	}

	private static int number(String text, int missing) {
		Matcher x = NUMBER.matcher(text);
		return x.lookingAt() ? (int) Double.parseDouble(x.group()) : missing;
	}

	private static int[] pair(String text) {
		Matcher x = PAIR.matcher(text);
		return x.lookingAt() ? new int[] {Integer.parseInt(x.group(1)), Integer.parseInt(x.group(2))} : null;
	}

	private static int seconds(String text) {
		int total = 0;
		for (String part : text.split(":")) {
			if (!part.matches("\\d+")) return 0;
			total = total * 60 + Integer.parseInt(part);
		}
		return total;
	}

	private static String orElse(String s, String other) {
		return s.isBlank() ? other : s;
	}

	private static JsonObject obj(JsonObject o, String name) {
		return o.get(name) instanceof JsonObject x ? x : new JsonObject();
	}

	private static String display(JsonObject o, String name) {
		return str(obj(o, name), "display");
	}

	private static String str(JsonObject o, String name) {
		JsonElement e = o.get(name);
		return e == null || e.isJsonNull() || e instanceof JsonArray || e instanceof JsonObject ? "" : e.getAsString();
	}
}
