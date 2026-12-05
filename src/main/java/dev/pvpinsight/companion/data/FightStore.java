package dev.pvpinsight.companion.data;

import dev.pvpinsight.companion.Companion;
import dev.pvpinsight.companion.logic.Fight;
import dev.pvpinsight.companion.logic.FightParser;
import dev.pvpinsight.companion.logic.Moments;
import dev.pvpinsight.companion.logic.RecordReader;
import dev.pvpinsight.companion.logic.Replay;
import dev.pvpinsight.companion.logic.Timeline;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

/** Reads PvPInsight's saved fights, off the game thread. Never writes to them. */
public final class FightStore {
	public enum State { LOADING, NONE, READY, FAILED }

	/** Other slow work, one thing at a time. */
	public void run(Runnable work) {
		io.execute(work);
	}

	/** A fight's details while they load; {@code timeline} is null when they can't be read. */
	public record Detail(boolean loading, Timeline timeline, Replay replay, List<Moments.Moment> moments) {}

	private record Seen(int length, int hash, String start) {}

	private static final int KEEP_DETAILS = 8;
	private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "pvpinsight-companion-io");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});
	private final AtomicBoolean busy = new AtomicBoolean();
	private final Path index = FabricLoader.getInstance().getConfigDir().resolve("pvpinsight/insight-sealed-index.jsonl");
	private final Path records = FabricLoader.getInstance().getGameDir().resolve("cwa-m7");
	private final Map<String, Detail> details = new LinkedHashMap<>();
	private final Consumer<Fight> onNewFight;
	private FileTime seen; // io thread only
	private Map<Seen, Fight> known = Map.of(); // io thread only
	private boolean loadedOnce;
	private List<Fight> fights = List.of();
	private State state = State.LOADING;

	public FightStore(Consumer<Fight> onNewFight) {
		this.onNewFight = onNewFight;
	}

	/** Newest first. */
	public List<Fight> fights() {
		return fights;
	}

	public State state() {
		return state;
	}

	/** Looks for new fights if none are being read already. Cheap: one file time check when nothing changed. */
	public void refresh() {
		if (!busy.compareAndSet(false, true)) return;
		io.execute(() -> {
			try {
				if (!Files.exists(index)) {
					publish(List.of(), State.NONE);
					seen = null;
					return;
				}
				FileTime time = Files.getLastModifiedTime(index);
				if (time.equals(seen)) return;
				var read = new ArrayList<Fight>();
				var keys = new HashSet<String>();
				var now = new HashMap<Seen, Fight>();
				try (var lines = Files.newBufferedReader(index)) {
					for (String line; (line = lines.readLine()) != null; ) {
						// Only new lines are parsed; the rest are known from last time.
						Seen id = new Seen(line.length(), line.hashCode(), line.substring(0, Math.min(140, line.length())));
						Fight f = known.get(id);
						if (f == null) f = FightParser.parse(line);
						if (f != null) now.put(id, f);
						if (f != null && keys.add(f.key())) read.add(f);
					}
				}
				read.sort(Comparator.comparingLong(Fight::endedAt).reversed());
				seen = time;
				known = now;
				publish(List.copyOf(read), read.isEmpty() ? State.NONE : State.READY);
			} catch (IOException | RuntimeException e) {
				Companion.LOGGER.warn("Couldn't read PvPInsight's fights", e);
				Minecraft.getInstance().execute(() -> {
					if (fights.isEmpty()) state = State.FAILED;
				});
			} finally {
				busy.set(false);
			}
		});
	}

	private void publish(List<Fight> now, State s) {
		Minecraft.getInstance().execute(() -> {
			Fight newest = now.isEmpty() ? null : now.getFirst();
			boolean isNew = loadedOnce && newest != null && fights.stream().noneMatch(f -> f.key().equals(newest.key()))
					&& (fights.isEmpty() || newest.endedAt() > fights.getFirst().endedAt());
			fights = now;
			state = s;
			loadedOnce = true;
			if (isNew) onNewFight.accept(newest);
		});
	}

	/** The moment-by-moment record of a fight, loaded the first time it's asked for. */
	public Detail detail(Fight f) {
		Detail d = details.get(f.key());
		if (d != null) return d;
		Detail loading = new Detail(true, null, null, List.of());
		details.put(f.key(), loading);
		if (details.size() > KEEP_DETAILS) details.remove(details.keySet().iterator().next());
		io.execute(() -> {
			Timeline t = null;
			Replay replay = null;
			List<Moments.Moment> moments = List.of();
			Path file = records.resolve(f.key() + ".canonical.json").normalize();
			// The key comes from a file: it must not lead anywhere else.
			if (file.getParent().equals(records.normalize()) && Files.exists(file)) {
				try (var in = new InputStreamReader(new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8)) {
					var record = RecordReader.read(in);
					t = Timeline.from(record);
					replay = Replay.from(record);
					if (replay != null) moments = Moments.find(replay);
				} catch (IOException | RuntimeException e) {
					Companion.LOGGER.warn("Couldn't read fight {}", f.key(), e);
				}
			}
			Detail done = new Detail(false, t, replay, moments);
			Minecraft.getInstance().execute(() -> details.computeIfPresent(f.key(), (k, v) -> done));
		});
		return loading;
	}
}
