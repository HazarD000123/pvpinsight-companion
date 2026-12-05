package dev.pvpinsight.companion.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** When hits happened in a fight and how your health moved, from PvPInsight's full fight record. */
public record Timeline(int ticks, List<Event> events, List<Health> health) {
	public enum Kind { HIT, TAKEN, POP, OPPONENT_POP }

	public record Event(int tick, Kind kind) {}

	public record Health(int tick, float hearts) {}

	public static Timeline from(JsonObject record) {
		JsonObject window = record.getAsJsonObject("capture_window");
		int start = window.get("start_tick").getAsInt(), end = window.get("end_tick").getAsInt();
		var events = new ArrayList<Event>();
		for (JsonObject o : rows(record, "hits")) add(events, o, start, Kind.HIT);
		for (JsonObject o : rows(record, "hurts")) {
			if (o.has("proof") && o.get("proof").getAsString().equals("SELF_HURT_OBSERVED") && o.has("player_attack") && o.get("player_attack").getAsBoolean()) {
				add(events, o, start, Kind.TAKEN);
			}
		}
		for (JsonObject o : rows(record, "resource_events")) if (kind(o).equals("TOTEM_POP")) add(events, o, start, Kind.POP);
		for (JsonObject o : rows(record, "opponent_resource_events")) if (kind(o).equals("TOTEM_POP")) add(events, o, start, Kind.OPPONENT_POP);
		events.sort(Comparator.comparingInt(Event::tick));
		var health = new ArrayList<Health>();
		for (JsonObject o : rows(record, "self_vitals")) {
			if (!o.has("health") || o.get("health").isJsonNull()) continue;
			health.add(new Health(Math.max(0, o.get("client_tick").getAsInt() - start), o.get("health").getAsFloat() / 2f));
		}
		return new Timeline(Math.max(1, end - start), events, health);
	}

	/** The longest run of one side's hits without the other side landing one: {yours, theirs}. */
	public int[] streaks() {
		int mine = 0, theirs = 0, bestMine = 0, bestTheirs = 0;
		for (Event e : events) {
			if (e.kind == Kind.HIT) {
				bestMine = Math.max(bestMine, ++mine);
				theirs = 0;
			} else if (e.kind == Kind.TAKEN) {
				bestTheirs = Math.max(bestTheirs, ++theirs);
				mine = 0;
			}
		}
		return new int[] {bestMine, bestTheirs};
	}

	/** Hits minus hits taken in each third of the fight: where it was won or lost. */
	public int[] thirds() {
		int[] out = new int[3];
		for (Event e : events) {
			int part = Math.min(2, Math.max(0, e.tick * 3 / ticks));
			if (e.kind == Kind.HIT) out[part]++;
			else if (e.kind == Kind.TAKEN) out[part]--;
		}
		return out;
	}

	private static void add(List<Event> out, JsonObject o, int start, Kind kind) {
		out.add(new Event(Math.max(0, o.get("client_tick").getAsInt() - start), kind));
	}

	private static String kind(JsonObject o) {
		return o.has("kind") && !o.get("kind").isJsonNull() ? o.get("kind").getAsString() : "";
	}

	private static List<JsonObject> rows(JsonObject o, String name) {
		var out = new ArrayList<JsonObject>();
		if (o.get(name) instanceof JsonArray a) for (JsonElement e : a) if (e instanceof JsonObject row && row.has("client_tick")) out.add(row);
		return out;
	}
}
