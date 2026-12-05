package dev.pvpinsight.companion.logic;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.*;

class LogicTest {
	static String line(String landed, String excluded, String result) {
		var overlay = JsonParser.parseString("""
				{"last_fight":{"combat":{"swings_landed":{"display":"%s"},"aim":{"display":"31 / 43"},"critical_hits":{"display":"Not captured"},
				"not_landed_breakdown":{"beyond_reach":{"display":"3"},"geometric_misses":{"display":"9"},"excluded_out_of_range":{"display":"%s"}}},
				"aim":{"center_error":{"display":"11.9 deg"},"miss_directions":{"display":{"left":"3","right":"Not captured"}}},
				"combat_dynamics":{"observed_hit_balance":{"display":"28 : 59"},"hitbox_head":{"display":"30.1%%","samples":28},"hitbox_torso":{"display":"61.6%%","samples":28},"hitbox_legs":{"display":"8.3%%","samples":28},"opening_hit":{"display":"Opponent first"}}}}""".formatted(landed, excluded)).toString();
		var row = new JsonObject();
		row.addProperty("store_key", "k");
		row.addProperty("opponent", "Someone");
		row.addProperty("kit", "NETH_POT");
		row.addProperty("result", result);
		row.addProperty("duration", "1:02");
		row.addProperty("overlay_json", overlay);
		return row.toString();
	}

	static Fight fight(String kit, int landed, int of) {
		var v = new EnumMap<Metric, Fight.Sample>(Metric.class);
		v.put(Metric.LANDED, Fight.Sample.rate(landed, of));
		return new Fight("k" + Math.random(), "s", "o", kit, Fight.Outcome.WIN, "WIN", 10, 0, v, new Fight.Misses(0, 0, 0, 0, 0, 0), landed, 0, null);
	}

	@Test void readsAFightLine() {
		Fight f = FightParser.parse(line("28 / 43", "3", "LOSS · inferred (5 server signals agree)"));
		assertEquals(62, f.seconds());
		assertEquals(Fight.Outcome.LOSS, f.outcome());
		assertTrue(f.inferred());
		assertEquals(70, f.values().get(Metric.LANDED).value(), 0.01);
		assertEquals(11.9, f.values().get(Metric.CENTER_ERROR).value(), 0.01);
		assertEquals(0, f.values().get(Metric.FIRST_HIT).value());
		assertEquals(61.6, f.regions().torso(), 0.01);
		assertEquals(28, f.regions().hits());
		assertEquals("Neth Pot", f.kitLabel());
	}

	@Test void whatWasNotCapturedIsAbsentNotZero() {
		Fight f = FightParser.parse(line("28 / 43", "3", "WIN"));
		assertFalse(f.values().containsKey(Metric.CRITS));
		assertFalse(f.values().containsKey(Metric.W_TAP));
	}

	@Test void swingsAllFarFromAnyoneAreNotAZeroPercentFight() {
		assertFalse(FightParser.parse(line("0 / 41", "41", "WIN")).values().containsKey(Metric.LANDED));
	}

	@Test void provisionalResultsAreNotCounted() {
		assertEquals(Fight.Outcome.NONE, FightParser.outcome("PROVISIONAL_WIN"));
		assertEquals(Fight.Outcome.NONE, FightParser.outcome("Disengaged · no result"));
		assertEquals(Fight.Outcome.WIN, FightParser.outcome("WIN · observed death"));
	}

	@Test void hidingThePopupChangesOnlyThatSetting() {
		var p = new java.util.Properties();
		p.setProperty("ui_opacity", "95");
		p.setProperty(PopupSwitch.RECORDING.key, "true");
		assertFalse(PopupSwitch.apply(p, java.util.Map.of()));
		var hide = java.util.Map.of(PopupSwitch.RECORDING, PopupSwitch.Want.HIDE);
		assertTrue(PopupSwitch.apply(p, hide));
		assertEquals("false", p.getProperty(PopupSwitch.RECORDING.key));
		assertFalse(PopupSwitch.apply(p, hide));
		assertTrue(PopupSwitch.apply(p, java.util.Map.of(PopupSwitch.RECORDING, PopupSwitch.Want.SHOW_AGAIN)));
		assertEquals("95", p.getProperty("ui_opacity"));
		assertEquals(2, p.size());
	}

	/** A small made-up fight: both stand 3 blocks apart for 10 seconds. */
	static JsonObject record(String hits, String hurts, String swings, String vitals, String resources, int teleportAt) {
		var move = new StringBuilder();
		for (int t = 0; t <= 200; t++) {
			float jump = teleportAt > 0 && t >= teleportAt ? 100 : 0;
			for (int p = 0; p < 2; p++) {
				if (p == 1 && t % 3 != 0) continue; // the other player is only seen now and then
				if (!move.isEmpty()) move.append(',');
				move.append("{\"kind\":\"POSITION\",\"phase\":\"POST_MOVEMENT\",\"entity_uuid\":\"").append(p == 0 ? "me" : "you").append("\",\"client_tick\":").append(1000 + t)
						.append(",\"x\":").append(jump + p * 3).append(",\"y\":64,\"z\":0}");
			}
		}
		return JsonParser.parseString("{\"capture_window\":{\"start_tick\":1000,\"end_tick\":1200},\"fight\":{\"self_uuid\":\"me\"},\"participants\":[{\"uuid\":\"me\"},{\"uuid\":\"you\"}],"
				+ "\"movement\":[" + move + "],\"hits\":[" + hits + "],\"hurts\":[" + hurts + "],\"physical_swings\":{\"swings\":[" + swings + "]},\"self_vitals\":[" + vitals + "],\"resource_events\":[" + resources + "]}").getAsJsonObject();
	}

	static String hurt(int t) {
		return "{\"client_tick\":" + t + ",\"proof\":\"SELF_HURT_OBSERVED\",\"player_attack\":true}";
	}

	static String health(int t, double h) {
		return "{\"client_tick\":" + t + ",\"health\":" + h + ",\"absorption\":0}";
	}

	private static final String THREE = hurt(1050) + "," + hurt(1060) + "," + hurt(1070),
			DROPS = health(1000, 20) + "," + health(1050, 16) + "," + health(1060, 12) + "," + health(1070, 8);

	@Test void findsARunOfHitsAndWhatItCost() {
		var m = Moments.find(Replay.from(record("", THREE, "", DROPS, "", 0)));
		assertEquals(1, m.size());
		assertEquals("3 hits taken in a row", m.getFirst().title());
		assertEquals(6, m.getFirst().hearts(), 0.01);
		assertTrue(m.getFirst().facts().contains("3.0 blocks apart"), m.getFirst().facts());
	}

	@Test void landingAHitBreaksTheRun() {
		assertTrue(Moments.find(Replay.from(record("{\"client_tick\":1065}", THREE, "", DROPS, "", 0))).isEmpty());
	}

	@Test void healingIsNotCountedAsHavingLostLess() {
		Replay r = Replay.from(record("", "", "", health(1000, 20) + "," + health(1010, 10) + "," + health(1020, 20) + "," + health(1030, 10), "", 0));
		assertEquals(10, r.lost(0, 40), 0.01);
	}

	@Test void aMissFollowedByAHitIsAMomentButOnlyWhenItCostHealth() {
		String far = "{\"client_tick\":1045,\"classification\":\"BEYOND_VANILLA_REACH\",\"eye_to_nearest_aabb\":3.6}";
		var m = Moments.find(Replay.from(record("", hurt(1050), far, health(1000, 20) + "," + health(1050, 14), "", 0)));
		assertEquals("Swung too early, then got hit", m.getFirst().title());
		assertTrue(Moments.find(Replay.from(record("", hurt(1050), far, health(1000, 20), "", 0))).isEmpty());
	}

	@Test void hitsWhileEatingAreFound() {
		String eat = "{\"client_tick\":1080,\"kind\":\"CONSUME\",\"action_client_tick\":1048,\"completion_client_tick\":1080}";
		assertEquals("Hit while eating", Moments.find(Replay.from(record("", hurt(1050), "", health(1000, 20) + "," + health(1050, 14), eat, 0))).getFirst().title());
	}

	@Test void momentsAcrossATeleportAreDropped() {
		assertTrue(Moments.find(Replay.from(record("", THREE, "", DROPS, "", 60))).isEmpty());
	}

	@Test void aRunOfYourOwnHitsIsTheBestMoment() {
		var m = Moments.find(Replay.from(record("{\"client_tick\":1050},{\"client_tick\":1060},{\"client_tick\":1070}", "", "", "", "", 0)));
		assertTrue(m.getFirst().good());
	}

	@Test void gapsInWhatWasSeenAreFilledSmoothlyOrHeld() {
		Replay r = Replay.from(record("", "", "", "", "", 0));
		assertEquals(3, r.distance(100), 0.01);
		assertEquals(99, r.them.seen[100]);
	}

	@Test void aFightCardIsAPictureEvenWithMissingNumbersAndOddNames() throws Exception {
		var look = new FightCard.Look(0x1B3145, 0x0E1727, 0x4FB6FF, 0x2B465E, 0xEFF8FF, 0xC6DAEA, 0x86D3FF, 0x4FA3E8, 0x8FD9A0, 0xFF8F82);
		byte[] png = FightCard.png(fight("NETH_POT", 10, 20), null, null, "AVeryLongNameIndeed", "\u5f88\u957f\u7684\u540d\u5b57\u5f88\u957f\u7684", "24 Nov", look);
		var img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
		assertEquals(FightCard.W, img.getWidth());
		assertEquals(FightCard.H, img.getHeight());
		assertEquals("fight-card-a_b-0.png", FightCard.fileName(new Fight("k", "s", "a/b", "K", Fight.Outcome.WIN, "WIN", 1, 0, java.util.Map.of(), new Fight.Misses(0, 0, 0, 0, 0, 0), 0, 0, null), false));
	}

	@Test void readingOnlyTheNeededPartsGivesTheSameFight() throws Exception {
		JsonObject full = record("{\"client_tick\":1065}", THREE, "{\"client_tick\":1045,\"classification\":\"COMBAT_MISS\",\"extra\":{\"a\":[1]}}", DROPS, "", 0);
		full.add("terrain", JsonParser.parseString("{\"blocks\":[1,2,{\"a\":3}]}"));
		full.add("reconstruction_visuals", JsonParser.parseString("{\"note\":[1],\"samples\":[{\"participant_uuid\":\"you\",\"client_tick\":1001,\"head_yaw\":90,\"pose\":\"X\"}]}"));
		full.getAsJsonArray("movement").add(JsonParser.parseString("{\"kind\":\"POSITION\",\"phase\":\"PRE_TICK\",\"entity_uuid\":\"me\",\"client_tick\":1001,\"x\":999}"));
		JsonObject lean = RecordReader.read(new java.io.StringReader(full.toString()));
		assertFalse(lean.has("terrain"));
		Replay a = Replay.from(full), b = Replay.from(lean);
		assertArrayEquals(a.me.x, b.me.x);
		assertArrayEquals(a.them.yaw, b.them.yaw);
		assertArrayEquals(a.hearts, b.hearts);
		assertEquals(a.events, b.events);
		assertEquals(Timeline.from(full), Timeline.from(lean));
	}

	@Test void aimIsJoinedSmoothlyAndOnlyWhereItWasRecorded() {
		var t = new AimTrack();
		t.add(10, 170, 0);
		t.add(11, -170, 10);
		t.add(30, 0, 0);
		assertEquals(180, t.at(10.5)[0], 0.01);
		assertEquals(5, t.at(10.5)[1], 0.01);
		assertNull(t.at(20));
		assertNull(t.at(9));
	}

	@Test void aimIsUsedOnlyWhenItMatchesTheReplay() {
		var t = new AimTrack();
		for (int i = 0; i < 4000; i++) t.add(i / 8.0, (float) (Math.sin(i / 60.0) * 80), (float) Math.cos(i / 90.0) * 20);
		double[][] same = new double[20][], other = new double[20][], still = new double[20][];
		for (int i = 0; i < 20; i++) {
			float[] v = t.at(102 + i);
			same[i] = new double[] {100 + i, v[0], v[1]};
			other[i] = new double[] {100 + i, i * 9, 40};
			still[i] = new double[] {100 + i, 5, 5};
		}
		assertEquals(2, t.match(same), 0.13);
		assertTrue(Double.isNaN(t.match(other)));
		assertTrue(Double.isNaN(t.match(still)));
	}

	@Test void brokenLinesAreSkipped() {
		assertNull(FightParser.parse(""));
		assertNull(FightParser.parse("{\"store_key\":\"x\"}"));
		assertNull(FightParser.parse(line("1 / 2", "0", "WIN").substring(0, 60)));
	}

	@Test void smallDifferencesAreCalledNormal() {
		assertEquals(Stats.Verdict.USUAL, Stats.compare(List.of(fight("A", 12, 20)), List.of(fight("A", 55, 100)), Metric.LANDED));
		assertEquals(Stats.Verdict.BETTER, Stats.compare(List.of(fight("A", 48, 50)), List.of(fight("A", 55, 100)), Metric.LANDED));
		assertEquals(Stats.Verdict.UNKNOWN, Stats.compare(List.of(fight("A", 3, 4)), List.of(fight("A", 55, 100)), Metric.LANDED));
	}

	@Test void averagesPoolSwingsInsteadOfFights() {
		assertEquals(10.0 / 101 * 100, Stats.average(List.of(fight("A", 1, 1), fight("A", 9, 100)), Metric.LANDED).value(), 0.001);
	}

	@Test void baselineUsesTheSameKitWhenThereIsEnough() {
		Fight f = fight("A", 10, 20);
		var all = new ArrayList<>(List.of(f, fight("A", 1, 20), fight("A", 1, 20), fight("B", 1, 20)));
		assertEquals(3, Stats.baseline(all, List.of(f)).fights().size());
		all.add(fight("A", 2, 20));
		assertTrue(Stats.baseline(all, List.of(f)).fights().stream().allMatch(x -> x.kit().equals("A")));
	}

	@Test void coachStaysQuietWithoutEvidence() {
		assertTrue(Coach.review(List.of()).isEmpty());
		assertTrue(Coach.review(List.of(fight("A", 3, 5))).isEmpty());
		assertTrue(Coach.winPatterns(List.of(fight("A", 3, 5))).isEmpty());
	}

	@Test void streaksCountHitsInARow() {
		var t = new Timeline(90, List.of(new Timeline.Event(1, Timeline.Kind.HIT), new Timeline.Event(2, Timeline.Kind.HIT), new Timeline.Event(40, Timeline.Kind.TAKEN),
				new Timeline.Event(80, Timeline.Kind.TAKEN), new Timeline.Event(85, Timeline.Kind.HIT)), List.of());
		assertArrayEquals(new int[] {2, 2}, t.streaks());
		assertArrayEquals(new int[] {2, -1, 0}, t.thirds());
	}

	@Test void layoutAlwaysFitsAndTextStaysReadable() {
		int[][] sizes = {{640, 480}, {854, 480}, {1280, 720}, {1920, 1080}, {2560, 1080}, {2560, 1440}, {3440, 1440}, {3840, 2160}, {1080, 1920}};
		for (int[] s : sizes) for (float pref : new float[] {0.75f, 1, 1.75f}) for (int gui = 1; gui <= 6; gui++) {
			float u = Scale.pick(s[0], s[1], 1, gui, 6, pref);
			assertTrue(s[0] / u >= Scale.MIN_W - 0.01 && s[1] / u >= Scale.MIN_H - 0.01, s[0] + "x" + s[1]);
			assertTrue(10 * u >= 7.5);
			if (pref == 1) assertTrue(10 * u >= 10 - 0.01);
		}
		assertTrue(Scale.pick(3840, 2160, 1, 4, 8, 1) > Scale.pick(1920, 1080, 1, 4, 8, 1));
	}

	@Test @EnabledIfSystemProperty(named = "companion.gameDir", matches = ".+")
	void readsRealFights() throws Exception {
		Path dir = Path.of(System.getProperty("companion.gameDir"));
		var lines = Files.readAllLines(dir.resolve("config/pvpinsight/insight-sealed-index.jsonl"));
		var fights = lines.stream().map(FightParser::parse).toList();
		assertFalse(fights.contains(null));
		for (Fight f : fights) {
			Path p = dir.resolve("cwa-m7/" + f.key() + ".canonical.json");
			Timeline t;
			try (var in = new InputStreamReader(new GZIPInputStream(Files.newInputStream(p)))) {
				var record = RecordReader.read(in);
				t = Timeline.from(record);
				Replay r = Replay.from(record);
				if (r == null) System.out.println("  NO REPLAY");
				else for (var m : Moments.find(r)) System.out.println("  * " + m.title() + " | " + m.facts());
			}
			System.out.println(f.opponent() + " | " + Coach.recap(f) + " | events " + t.events().size() + " streaks " + t.streaks()[0] + "/" + t.streaks()[1]);
		}
		System.out.println(Report.markdown("Test", fights));
	}
}
