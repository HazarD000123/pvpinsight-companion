package dev.pvpinsight.companion.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.Reader;
import java.util.Set;

/**
 * Reads only the parts of a fight record that {@link Timeline} and {@link Replay} use. A record is mostly terrain and
 * raw movement; loading all of it took up to 200 MB of memory for one fight.
 */
public final class RecordReader {
	private static final Set<String> WHOLE = Set.of("capture_window", "fight", "participants", "hits", "hurts", "resource_events", "opponent_resource_events", "self_vitals");
	/** The fields used from each row of a long list. */
	private static final Set<String> MOVE = Set.of("kind", "phase", "entity_uuid", "client_tick", "x", "y", "z", "yaw"), LOOK = Set.of("participant_uuid", "client_tick", "head_yaw"),
			SWING = Set.of("client_tick", "classification", "eye_to_nearest_aabb");

	private RecordReader() {}

	public static JsonObject read(Reader in) throws IOException {
		var out = new JsonObject();
		var r = new JsonReader(in);
		r.beginObject();
		while (r.hasNext()) {
			String name = r.nextName();
			switch (name) {
				case "movement" -> out.add(name, rows(r, MOVE));
				case "reconstruction_visuals" -> out.add(name, inside(r, "samples", LOOK));
				case "physical_swings" -> out.add(name, inside(r, "swings", SWING));
				default -> {
					if (WHOLE.contains(name)) out.add(name, JsonParser.parseReader(r));
					else r.skipValue();
				}
			}
		}
		r.endObject();
		return out;
	}

	private static JsonObject inside(JsonReader r, String list, Set<String> fields) throws IOException {
		var out = new JsonObject();
		if (r.peek() != JsonToken.BEGIN_OBJECT) {
			r.skipValue();
			return out;
		}
		r.beginObject();
		while (r.hasNext()) {
			if (r.nextName().equals(list)) out.add(list, rows(r, fields));
			else r.skipValue();
		}
		r.endObject();
		return out;
	}

	private static JsonArray rows(JsonReader r, Set<String> fields) throws IOException {
		var out = new JsonArray();
		if (r.peek() != JsonToken.BEGIN_ARRAY) {
			r.skipValue();
			return out;
		}
		r.beginArray();
		while (r.hasNext()) {
			if (r.peek() != JsonToken.BEGIN_OBJECT) {
				r.skipValue();
				continue;
			}
			var row = new JsonObject();
			boolean wanted = true;
			r.beginObject();
			while (r.hasNext()) {
				String field = r.nextName();
				if (!wanted || !fields.contains(field)) {
					r.skipValue();
					continue;
				}
				JsonElement v = JsonParser.parseReader(r);
				// Each tick is saved three times and with sprint and sneak rows; one position and one look are enough.
				if (fields == MOVE && field.equals("phase")) wanted = v.getAsString().equals("POST_MOVEMENT");
				else if (fields == MOVE && field.equals("kind")) wanted = v.getAsString().equals("POSITION") || v.getAsString().equals("ROTATION");
				row.add(field, v);
			}
			r.endObject();
			if (wanted) out.add(row);
		}
		r.endArray();
		return out;
	}
}
