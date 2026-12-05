package dev.pvpinsight.companion.replay;

import com.google.gson.JsonParser;
import dev.pvpinsight.companion.Companion;
import dev.pvpinsight.companion.Settings;
import dev.pvpinsight.companion.logic.AimTrack;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Keeps where you look every frame while you play (PvPInsight keeps it 20 times a second), and gives it back while its
 * replay shows your view. Everything stays on this computer.
 */
public final class AimRecorder {
	private static final Path DIR = FabricLoader.getInstance().getGameDir().resolve("pvpinsight-companion/aim");
	private static final int FLUSH = AimTrack.SAMPLE * 4000;
	private static final long KEEP = 200L << 20, LAUNCHED = System.currentTimeMillis();

	private static ByteBuffer now = ByteBuffer.allocate(FLUSH);
	private static int ticks;
	private static String launch; // io thread only

	// Watching.
	private static Object watching;
	private static AimTrack track;
	private static final List<double[]> seen = new ArrayList<>();
	private static double offset = Double.NaN, shownAt = Double.NaN;
	private static float[] shown;
	private static long frameTick;

	private AimRecorder() {}

	public static void register() {
		// Counted exactly as PvPInsight counts, from the same event.
		ClientTickEvents.START_CLIENT_TICK.register(mc -> ticks++);
		ClientTickEvents.END_CLIENT_TICK.register(AimRecorder::watch);
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> flush());
	}

	/** Once per frame while playing. */
	public static void sample(float part) {
		Minecraft mc = Minecraft.getInstance();
		if (!PvpReplay.available() || !Settings.get().smoothReplay || mc.player == null || PvpReplay.current() != null) return;
		now.putInt(ticks).put((byte) (Math.max(0, Math.min(0.999f, part)) * 256)).putFloat(mc.player.getYRot()).putFloat(mc.player.getXRot());
		if (!now.hasRemaining()) flush();
	}

	private static void flush() {
		if (now.position() == 0) return;
		byte[] data = Arrays.copyOf(now.array(), now.position());
		now = ByteBuffer.allocate(FLUSH);
		Companion.STORE.run(() -> {
			try {
				if (launch == null) launch = launchId();
				if (launch == null) return;
				Files.createDirectories(DIR);
				// Each part is a whole gzip of its own, so a crash loses only the last few seconds.
				try (var out = new GZIPOutputStream(Files.newOutputStream(file(launch), StandardOpenOption.CREATE, StandardOpenOption.APPEND))) {
					out.write(data);
				}
				prune();
			} catch (IOException | RuntimeException e) {
				Companion.LOGGER.warn("Couldn't save the aim recording", e);
			}
		});
	}

	/** This launch's name, as PvPInsight writes it down at start; null when that note is from an older launch. */
	private static String launchId() throws IOException {
		Path note = FabricLoader.getInstance().getGameDir().resolve("cwa-m7/session.json");
		if (!Files.exists(note) || Files.getLastModifiedTime(note).toMillis() < LAUNCHED - 60_000) return null;
		return JsonParser.parseString(Files.readString(note)).getAsJsonObject().get("capture_launch_id").getAsString();
	}

	/** Oldest first, once there is too much. Only files this class made. */
	private static void prune() throws IOException {
		List<Path> all;
		try (var s = Files.list(DIR)) {
			all = new ArrayList<>(s.filter(p -> p.getFileName().toString().endsWith(".aim.gz")).sorted(Comparator.comparing(p -> p.toFile().lastModified())).toList());
		}
		long total = 0;
		for (Path p : all) total += Files.size(p);
		while (total > KEEP && all.size() > 1) {
			Path old = all.removeFirst();
			total -= Files.size(old);
			Files.delete(old);
		}
	}

	private static Path file(String launch) {
		// The name comes from a file: only a real launch id may become part of a path.
		return DIR.resolve(UUID.fromString(launch) + ".aim.gz");
	}

	// ---- watching ----

	private static void watch(Minecraft mc) {
		if (mc.level == null) flush();
		Object replay = PvpReplay.current();
		if (replay != watching) {
			watching = replay;
			track = null;
			seen.clear();
			offset = Double.NaN;
			shown = null;
			if (replay != null && Settings.get().smoothReplay) load(replay, PvpReplay.launchOf(replay));
		}
		if (replay == null || mc.player == null) return;
		frameTick = (long) Math.floor(PvpReplay.tick(replay));
		if (track == null || !Double.isNaN(offset) || PvpReplay.paused(replay) || !ownView(mc, replay)) return;
		if (!seen.isEmpty() && frameTick != (long) seen.getLast()[0] + 1) seen.clear(); // a jump
		seen.add(new double[] {frameTick, mc.player.getYRot(), mc.player.getXRot()});
		if (seen.size() < 15) return;
		offset = track.match(seen.toArray(double[][]::new));
		if (!Double.isNaN(offset)) Companion.LOGGER.info("Smooth aim matched the replay (offset {} ticks)", offset);
		else if (seen.size() > 100) seen.subList(0, 50).clear();
	}

	private static void load(Object replay, String launch) {
		Companion.STORE.run(() -> {
			try {
				Path f = file(launch);
				if (!Files.exists(f)) return;
				AimTrack t;
				try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(f), 1 << 16), 1 << 16))) {
					t = AimTrack.read(in);
				}
				Minecraft.getInstance().execute(() -> {
					if (watching == replay) track = t;
				});
			} catch (IOException | RuntimeException e) {
				Companion.LOGGER.warn("Couldn't read the aim recording", e);
			}
		});
	}

	private static boolean ownView(Minecraft mc, Object replay) {
		return mc.getCameraEntity() == mc.player && PvpReplay.camera(replay).equals("FIRST_PERSON");
	}

	/** The recorded look for this frame, or null to leave the replay's own. */
	public static float[] view(float part) {
		Object replay = watching;
		if (replay == null || track == null || Double.isNaN(offset) || !Settings.get().smoothReplay) return null;
		Minecraft mc = Minecraft.getInstance();
		if (!ownView(mc, replay)) return null;
		// Paused: hold the last picture instead of drifting within the tick.
		if (PvpReplay.paused(replay)) part = Math.abs(shownAt - offset - frameTick) <= 1 && shown != null ? (float) (shownAt - offset - frameTick) : 0;
		double t = frameTick + part + offset;
		if (t == shownAt) return shown;
		float[] v = track.at(t);
		// A last check against the replay itself: a wrong match must never show a wrong aim.
		if (v != null && Math.abs(AimTrack.turn(v[0], mc.player.getYRot())) > 45 && Math.abs(AimTrack.turn(v[0], mc.player.yRotO)) > 45) v = null;
		shownAt = t;
		shown = v;
		return v;
	}
}
