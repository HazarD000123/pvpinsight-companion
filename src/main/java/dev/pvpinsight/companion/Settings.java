package dev.pvpinsight.companion;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pvpinsight.companion.logic.Fight;
import dev.pvpinsight.companion.logic.Metric;
import dev.pvpinsight.companion.logic.PopupSwitch;
import dev.pvpinsight.companion.ui.Theme.Palette;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Stored at config/pvpinsight-companion.json. */
public final class Settings {
	public enum Level { BEGINNER, INTERMEDIATE, ADVANCED }

	/** Cards on the home page. */
	public enum Card {
		FOCUS("Practice focus"), LAST("Last fight"), GOOD("Going well"), RECORD("Results"), PINNED("Pinned statistics");
		public final String label;
		Card(String label) { this.label = label; }
	}

	/** Colours of the whole companion. */
	public enum Look {
		OCEAN("Ocean", new Palette(0xFF171C24, 0xFF12161C, 0xFF7E9CB8, 0xFF6F9A96, 0xFF1F2630, 0xFF1F2630, 0xFF2C3541, 0xFF2A323D, 0xFFE4E8EC, 0xFFB3BCC6, 0xFF8A949F, 0xFF93AFC8, 0xFF7E9CB8, 0xFF12181F)),
		EMBER("Ember", new Palette(0xFF211C1A, 0xFF191514, 0xFFB58A68, 0xFFA06A5C, 0xFF2B2522, 0xFF2B2522, 0xFF3A322E, 0xFF38302C, 0xFFECE5DF, 0xFFC4B8AE, 0xFF9A8D83, 0xFFCFAA86, 0xFFBA9270, 0xFF1E1612)),
		DUSK("Dusk", new Palette(0xFF1E1B25, 0xFF16141C, 0xFF9384AD, 0xFFA67F96, 0xFF282431, 0xFF282431, 0xFF373243, 0xFF332E3F, 0xFFE9E5EE, 0xFFBDB6C9, 0xFF9089A0, 0xFFB3A4CB, 0xFF9A8AB5, 0xFF17131F)),
		FOREST("Forest", new Palette(0xFF1A201D, 0xFF141816, 0xFF86A08C, 0xFFA39B78, 0xFF232B27, 0xFF232B27, 0xFF313B35, 0xFF2E3832, 0xFFE5EAE6, 0xFFB5C0B8, 0xFF8B978F, 0xFFA3BBA6, 0xFF88A38D, 0xFF121814)),
		ROSE("Rose", new Palette(0xFF221B1E, 0xFF1A1517, 0xFFB0868F, 0xFFB09078, 0xFF2D2428, 0xFF2D2428, 0xFF3C3136, 0xFF392E33, 0xFFEEE5E7, 0xFFC8B8BC, 0xFF9E8D92, 0xFFCBA3AB, 0xFFB48993, 0xFF1F1417)),
		MIDNIGHT("Midnight", new Palette(0xFF16171B, 0xFF101114, 0xFF8A8F9E, 0xFF858390, 0xFF1D1F24, 0xFF1D1F24, 0xFF2B2D34, 0xFF282A31, 0xFFE6E7EA, 0xFFB4B6BD, 0xFF8A8C95, 0xFFB6BAC6, 0xFF9CA0AE, 0xFF131418));
		public final String label;
		public final Palette palette;
		Look(String label, Palette palette) {
			this.label = label;
			this.palette = palette;
		}
	}

	public enum Start { HOME("Home"), FIGHTS("Fights"), PROGRESS("Progress"), LEARN("Learn"), LAST_FIGHT("Last fight");
		public final String label;
		Start(String label) { this.label = label; }
	}

	public enum Corner { TOP_LEFT("Top left"), TOP_RIGHT("Top right"), BOTTOM_LEFT("Bottom left"), BOTTOM_RIGHT("Bottom right");
		public final String label;
		Corner(String label) { this.label = label; }
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("pvpinsight-companion.json");
	/** Its own logger: settings load before the game, when the main class must not. */
	private static final Logger LOGGER = LoggerFactory.getLogger("PvPInsight Companion");
	private static Settings instance;

	public boolean setupDone, tourDone;
	public Level level = Level.BEGINNER;
	/** Percent on top of the automatic size. */
	public int size = 100;
	public boolean compact, reducedMotion, highContrast, colourSafe, fightMessage;
	public boolean sounds = true;
	/** Fight cards without the other player's name. */
	public boolean hideNames;
	/** PvPInsight without its 3D replay recorder; applied when the game starts. */
	public boolean noReplays;
	/** PvPInsight's replay with one clean bar instead of its panels. */
	public boolean cleanReplay = true;
	/** Keeps the aim of every frame, for smoother replays. */
	public boolean smoothReplay = true;
	public boolean buttonInPvPInsight = true;
	/** PvPInsight's own popups; applied the next time the game starts. */
	public Map<PopupSwitch, PopupSwitch.Want> popups = new HashMap<>();
	public Look look = Look.OCEAN;
	/** How solid the background is, in percent. */
	public int solid = 100;
	public Start start = Start.HOME;
	public Corner corner = Corner.TOP_RIGHT;
	public int messageSeconds = 6;
	/** Keeps the focus on screen while playing. */
	public boolean reminder;
	/** How many of the newest fights suggestions look at. */
	public int lookBack = 20;
	/** Fights shorter than this many seconds don't count towards averages. */
	public int minSeconds;
	/** Fights the player took out of their averages. */
	public List<String> leftOut = new ArrayList<>();
	public List<Card> hiddenCards = new ArrayList<>(List.of(Card.RECORD));
	public List<Metric> pinned = new ArrayList<>();
	public List<Metric> recent = new ArrayList<>();
	public List<Metric.Group> hiddenGroups = new ArrayList<>();
	public List<String> starred = new ArrayList<>();
	/** What the player chose to work on, and when. */
	public Metric focus;
	public long focusSince;

	public static Settings get() {
		if (instance == null) instance = load();
		return instance;
	}

	private static Settings load() {
		Settings s = null;
		if (Files.exists(PATH)) {
			try {
				s = GSON.fromJson(Files.readString(PATH), Settings.class);
			} catch (IOException | RuntimeException e) {
				LOGGER.warn("Settings unreadable, using defaults", e);
			}
		}
		if (s == null) s = new Settings();
		// Names from another version read as null.
		if (s.level == null) s.level = Level.BEGINNER;
		s.size = Math.max(75, Math.min(175, s.size));
		if (s.popups == null) s.popups = new HashMap<>();
		s.popups.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
		if (s.look == null) s.look = Look.OCEAN;
		if (s.start == null) s.start = Start.HOME;
		if (s.corner == null) s.corner = Corner.TOP_RIGHT;
		s.solid = Math.max(40, Math.min(100, s.solid));
		s.messageSeconds = Math.max(3, Math.min(15, s.messageSeconds));
		s.lookBack = Math.max(10, Math.min(1000, s.lookBack));
		s.minSeconds = Math.max(0, Math.min(60, s.minSeconds));
		s.leftOut = clean(s.leftOut);
		s.hiddenCards = clean(s.hiddenCards);
		s.pinned = clean(s.pinned);
		s.recent = clean(s.recent);
		s.hiddenGroups = clean(s.hiddenGroups);
		s.starred = clean(s.starred);
		return s;
	}

	private static <T> List<T> clean(List<T> in) {
		var out = new ArrayList<T>();
		if (in != null) for (T t : in) if (Objects.nonNull(t) && !out.contains(t)) out.add(t);
		return out;
	}

	public void save() {
		try {
			Files.createDirectories(PATH.getParent());
			// Written beside and moved over, so a crash can't leave half a file.
			Path tmp = PATH.resolveSibling(PATH.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(this));
			Files.move(tmp, PATH, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.warn("Couldn't save settings", e);
		}
	}

	public <T> void toggle(List<T> list, T value) {
		if (!list.remove(value)) list.add(value);
		save();
	}

	public void viewed(Metric m) {
		if (!recent.isEmpty() && recent.getFirst() == m) return;
		recent.remove(m);
		recent.addFirst(m);
		while (recent.size() > 6) recent.removeLast();
		save();
	}

	/** Whether a fight counts towards averages and suggestions. */
	public boolean counts(Fight f) {
		return f.seconds() >= minSeconds && !leftOut.contains(f.key());
	}

	public boolean advanced() {
		return level == Level.ADVANCED;
	}

	public boolean beginner() {
		return level == Level.BEGINNER;
	}
}
