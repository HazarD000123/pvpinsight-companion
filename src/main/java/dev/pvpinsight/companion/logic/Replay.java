package dev.pvpinsight.companion.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Where both players were each tick, and what happened, for drawing a fight from above. Ticks count from the fight's start. */
public final class Replay {
	public enum Kind { HIT, TAKEN, MISS_FAR, MISS_AIM, EAT, POP }

	/** {@code value}: reach distance for a far miss, or when an eaten item was finished; otherwise 0. */
	public record Event(int tick, Kind kind, float value) {}

	/** One player. Positions are NaN before they were first seen; {@code seen} is the tick of the newest real position. */
	public static final class Track {
		public final float[] x, y, z, yaw;
		public final int[] seen;

		Track(int n) {
			x = new float[n];
			y = new float[n];
			z = new float[n];
			yaw = new float[n];
			seen = new int[n];
			for (float[] a : new float[][] {x, y, z, yaw}) java.util.Arrays.fill(a, Float.NaN);
			java.util.Arrays.fill(seen, -1);
		}

		/** A moving server: too far for one step, so it must jump and not slide. */
		boolean jumps(int from, int to) {
			return Math.hypot(x[to] - x[from], z[to] - z[from]) > 8;
		}

		private void fill() {
			int last = -1;
			for (int t = 0; t < x.length; t++) {
				if (Float.isNaN(x[t])) continue;
				if (last >= 0 && t - last > 1 && t - last <= 6 && !jumps(last, t)) {
					for (int i = last + 1; i < t; i++) {
						float k = (i - last) / (float) (t - last);
						x[i] = x[last] + (x[t] - x[last]) * k;
						y[i] = y[last] + (y[t] - y[last]) * k;
						z[i] = z[last] + (z[t] - z[last]) * k;
						seen[i] = last;
					}
				} else if (last >= 0) hold(last, t);
				seen[t] = t;
				last = t;
			}
			if (last >= 0) hold(last, x.length);
			float turn = Float.NaN;
			for (int t = 0; t < yaw.length; t++) {
				if (Float.isNaN(yaw[t])) yaw[t] = turn;
				turn = yaw[t];
			}
		}

		/** Servers only send a player's position when it changes, so in between they are where they last were. */
		private void hold(int last, int to) {
			for (int i = last + 1; i < to; i++) {
				x[i] = x[last];
				y[i] = y[last];
				z[i] = z[last];
				seen[i] = last;
			}
		}
	}

	public final int ticks;
	/** PvPInsight's own count at tick 0. */
	public final long start;
	public final Track me, them;
	/** Health with absorption, in hearts, each tick. */
	public final float[] hearts;
	public final List<Event> events;

	private Replay(long start, int ticks, Track me, Track them, float[] hearts, List<Event> events) {
		this.start = start;
		this.ticks = ticks;
		this.me = me;
		this.them = them;
		this.hearts = hearts;
		this.events = events;
	}

	/** Null when the record has no usable positions. */
	public static Replay from(JsonObject record) {
		JsonObject window = record.getAsJsonObject("capture_window");
		int start = window.get("start_tick").getAsInt(), n = window.get("end_tick").getAsInt() - start + 1;
		if (n < 2 || n > 72_000) return null; // an hour; anything longer is not one fight
		String self = record.getAsJsonObject("fight").get("self_uuid").getAsString(), other = opponent(record, self);
		if (other == null) return null;
		Track me = new Track(n), them = new Track(n);
		for (JsonObject o : rows(record, "movement")) {
			int t = tick(o) - start;
			if (t < 0 || t >= n || !str(o, "phase").equals("POST_MOVEMENT")) continue;
			String who = str(o, "entity_uuid");
			Track track = who.equals(self) ? me : who.equals(other) ? them : null;
			if (track == null) continue;
			if (str(o, "kind").equals("POSITION")) {
				track.x[t] = num(o, "x");
				track.y[t] = num(o, "y");
				track.z[t] = num(o, "z");
			} else if (str(o, "kind").equals("ROTATION")) track.yaw[t] = num(o, "yaw");
		}
		if (record.get("reconstruction_visuals") instanceof JsonObject v) for (JsonObject o : rows(v, "samples")) {
			int t = tick(o) - start;
			if (t >= 0 && t < n && str(o, "participant_uuid").equals(other)) them.yaw[t] = num(o, "head_yaw");
		}
		me.fill();
		them.fill();

		float[] hearts = new float[n];
		java.util.Arrays.fill(hearts, Float.NaN);
		for (JsonObject o : rows(record, "self_vitals")) {
			int t = Math.max(0, tick(o) - start);
			if (t >= n || Float.isNaN(num(o, "health"))) continue;
			float extra = num(o, "absorption");
			hearts[t] = (num(o, "health") + (Float.isNaN(extra) ? 0 : extra)) / 2;
		}
		for (int t = 1; t < n; t++) if (Float.isNaN(hearts[t])) hearts[t] = hearts[t - 1];

		var events = new ArrayList<Event>();
		for (JsonObject o : rows(record, "hits")) add(events, tick(o) - start, n, Kind.HIT, 0);
		for (JsonObject o : rows(record, "hurts")) {
			if (str(o, "proof").equals("SELF_HURT_OBSERVED") && str(o, "player_attack").equals("true")) add(events, tick(o) - start, n, Kind.TAKEN, 0);
		}
		if (record.get("physical_swings") instanceof JsonObject s) for (JsonObject o : rows(s, "swings")) {
			switch (str(o, "classification")) {
				case "BEYOND_VANILLA_REACH" -> add(events, tick(o) - start, n, Kind.MISS_FAR, num(o, "eye_to_nearest_aabb"));
				case "COMBAT_MISS" -> add(events, tick(o) - start, n, Kind.MISS_AIM, 0);
				default -> { }
			}
		}
		for (JsonObject o : rows(record, "resource_events")) {
			if (str(o, "kind").equals("TOTEM_POP")) add(events, tick(o) - start, n, Kind.POP, 0);
			float began = num(o, "action_client_tick"), done = num(o, "completion_client_tick");
			if (str(o, "kind").equals("CONSUME") && !Float.isNaN(began) && !Float.isNaN(done)) add(events, (int) began - start, n, Kind.EAT, done - start);
		}
		events.sort(Comparator.comparingInt(Event::tick));
		boolean anyone = false;
		for (int t = 0; t < n && !anyone; t++) anyone = !Float.isNaN(me.x[t]) && !Float.isNaN(them.x[t]);
		return anyone ? new Replay(start, n, me, them, hearts, events) : null;
	}

	/** Feet-to-feet distance along the ground, or NaN when someone wasn't seen. */
	public float distance(int t) {
		return (float) Math.hypot(me.x[t] - them.x[t], me.z[t] - them.z[t]);
	}

	/** Every heart lost between two ticks, healing not subtracted. */
	public float lost(int from, int to) {
		float sum = 0;
		for (int t = Math.max(1, from); t <= Math.min(ticks - 1, to); t++) if (hearts[t] < hearts[t - 1]) sum += hearts[t - 1] - hearts[t];
		return sum;
	}

	/** The other player: the one the fight's record names as remote. */
	private static String opponent(JsonObject record, String self) {
		if (record.get("participants") instanceof JsonArray a) for (JsonElement e : a) {
			if (e instanceof JsonObject o && !str(o, "uuid").isEmpty() && !str(o, "uuid").equals(self)) return str(o, "uuid");
		}
		return null;
	}

	private static void add(List<Event> out, int t, int n, Kind kind, float value) {
		if (t >= 0 && t < n) out.add(new Event(t, kind, value));
	}

	private static int tick(JsonObject o) {
		return o.get("client_tick").getAsInt();
	}

	private static float num(JsonObject o, String k) {
		return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsFloat() : Float.NaN;
	}

	private static String str(JsonObject o, String k) {
		return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
	}

	private static List<JsonObject> rows(JsonObject o, String name) {
		var out = new ArrayList<JsonObject>();
		if (o.get(name) instanceof JsonArray a) for (JsonElement e : a) {
			if (e instanceof JsonObject row && row.has("client_tick") && !row.get("client_tick").isJsonNull()) out.add(row);
		}
		return out;
	}
}
