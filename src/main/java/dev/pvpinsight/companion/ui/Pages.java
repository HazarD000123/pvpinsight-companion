package dev.pvpinsight.companion.ui;

import dev.pvpinsight.companion.Companion;
import dev.pvpinsight.companion.Settings;
import dev.pvpinsight.companion.data.FightStore;
import dev.pvpinsight.companion.logic.Coach;
import dev.pvpinsight.companion.logic.Fight;
import dev.pvpinsight.companion.logic.Library;
import dev.pvpinsight.companion.logic.Metric;
import dev.pvpinsight.companion.logic.PopupSwitch;
import dev.pvpinsight.companion.logic.Report;
import dev.pvpinsight.companion.logic.Stats;
import dev.pvpinsight.companion.logic.Timeline;
import dev.pvpinsight.companion.replay.PvpReplay;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/** Every page. Pages only read the store and settings; all the judging is in the logic package. */
final class Pages {
	static final String[] SETTING_NAMES = {"Detail level", "Size", "Compact spacing", "Less motion", "Click sounds", "Stronger contrast", "Blue and orange",
			"Show a line after each fight", "Button in PvPInsight", "Don't record 3D replays (less lag)", "Clean controls for 3D replays", "Smooth aim in 3D replays", "Hide the recording popup", "Hide PvPInsight popups: fight started, victory, defeat, fight ended", "Colours", "Background", "First page", "Where the line appears", "Keep my focus on screen", "Which fights count", "Home cards", "Hidden statistics", "Run setup again", "Take the tour"};
	private static final String DATA = "From your fights", ADVICE = "General advice";

	private final CompanionScreen screen;
	private final Ui.TextBox fightSearch = new Ui.TextBox(), learnSearch = new Ui.TextBox();
	private final Set<Metric> open = EnumSet.noneOf(Metric.class);
	private final Map<String, float[]> sliders = new HashMap<>();
	private String kit, outcome, session, evidenceOpen;
	private Metric.Group groupOpen;
	private int shown = 25;
	private Metric chart = Metric.LANDED;
	private Fight picking;
	private boolean glossary;
	private String tabFight;
	private int tab, settingsPage;
	private final MomentView moments = new MomentView();
	final CardView card = new CardView();
	String notice;

	// Worked out once per change instead of every frame.
	private List<Fight> from;
	private List<Coach.Finding> findings = List.of();
	private final Map<String, Object> memo = new HashMap<>();

	Pages(CompanionScreen screen) {
		this.screen = screen;
		fightSearch.changed = () -> shown = 25;
	}

	void leavePicking() {
		picking = null;
	}

	void nudge(Ui.Hit hit, int by) {
		float[] v = sliders.get(hit.label().split(",")[0]);
		float now = hit.label().startsWith("Replay,") ? moments.progress() : v != null ? v[0] : (Settings.get().size - 75) / 100f;
		hit.drag().to(Math.max(0, Math.min(1, now + by * 0.05f)));
		Settings.get().save();
	}

	private List<Fight> fights() {
		return Companion.STORE.fights();
	}

	@SuppressWarnings("unchecked")
	private <T> T memo(String key, java.util.function.Supplier<T> make) {
		// Not computeIfAbsent: one entry may need another while it is made.
		if (!memo.containsKey(key)) memo.put(key, make.get());
		return (T) memo.get(key);
	}

	/** The window's title for a place. */
	String titleOf(CompanionScreen.Place p) {
		if (p.fight() != null) return p.fight().opponent();
		if (p.metric() != null) return p.metric().label;
		if (p.article() != null) return p.article().title();
		if (p.compare() != null) return "Compare";
		if (p.section() != CompanionScreen.Section.HOME) return p.section().label;
		int hour = java.time.LocalTime.now().getHour();
		return hour < 5 ? "Late night practice?" : hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";
	}

	private record Asked(Metric m, List<Fight> b) {
		// By identity: the lists are kept between frames, and comparing their contents would cost more than it saves.
		@Override
		public boolean equals(Object o) {
			return o instanceof Asked a && a.m == m && a.b == b;
		}

		@Override
		public int hashCode() {
			return m.hashCode() * 31 + System.identityHashCode(b);
		}
	}

	private final Map<List<Fight>, Map<Object, Object>> worked = new java.util.IdentityHashMap<>();

	/** Averages are worked out once per list, not every frame. */
	private Stats.Average average(List<Fight> fights, Metric m) {
		var kept = worked(fights);
		if (!kept.containsKey(m)) kept.put(m, Stats.average(fights, m));
		return (Stats.Average) kept.get(m);
	}

	private Stats.Verdict verdict(List<Fight> a, List<Fight> b, Metric m) {
		return (Stats.Verdict) worked(a).computeIfAbsent(new Asked(m, b), k -> Stats.compare(a, b, m));
	}

	private Map<Object, Object> worked(List<Fight> fights) {
		if (worked.size() > 200) worked.clear();
		return worked.computeIfAbsent(fights, k -> new HashMap<>());
	}

	float draw(CompanionScreen.Place p, Ui ui, float x, float y, float w) {
		if (from != fights()) {
			from = fights();
			memo.clear();
			worked.clear();
			findings = Coach.review(recent());
		}
		if (notice != null) {
			String n = notice;
			y = ui.card(x, y, w, n + " Click to close.", () -> notice = null, r -> ui.body(n, r[0], r[1], r[2]));
		}
		if (p.fight() != null) return fight(p.fight(), ui, x, y, w);
		if (p.metric() != null) return metric(p.metric(), ui, x, y, w);
		if (p.article() != null) return article(p.article(), ui, x, y, w);
		if (p.compare() != null) return compare(p.compare(), ui, x, y, w);
		return switch (p.section()) {
			case HOME -> home(ui, x, y, w);
			case FIGHTS -> list(ui, x, y, w);
			case PROGRESS -> progress(ui, x, y, w);
			case LEARN -> learn(ui, x, y, w);
			case SETTINGS -> settings(ui, x, y, w);
		};
	}

	private List<Fight> recent() {
		return memo("recent", () -> counted().stream().filter(Fight::substantial).limit(Settings.get().lookBack).toList());
	}

	/** Fights that count towards averages. */
	private List<Fight> counted() {
		return memo("counted", () -> fights().stream().filter(Settings.get()::counts).toList());
	}

	private void recount() {
		Settings.get().save();
		from = null;
	}

	/** "Today", "Yesterday" or the date. */
	private static String day(Fight f) {
		if (f.endedAt() <= 0) return "Unknown date";
		var d = Instant.ofEpochMilli(f.endedAt()).atZone(ZoneId.systemDefault()).toLocalDate();
		long ago = java.time.temporal.ChronoUnit.DAYS.between(d, java.time.LocalDate.now());
		return ago == 0 ? "Today" : ago == 1 ? "Yesterday" : d.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ROOT));
	}

	static String when(Fight f) {
		if (f.endedAt() <= 0) return "unknown date";
		LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(f.endedAt()), ZoneId.systemDefault());
		return t.format(DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ROOT));
	}

	private static String count(int n, String thing) {
		return n + " " + thing + (n == 1 ? "" : "s");
	}

	/** Shown instead of a page when there is nothing to show yet. */
	private float empty(Ui ui, float x, float y, float w) {
		return ui.card(x, y, w, r -> {
			String t, b;
			switch (Companion.STORE.state()) {
				case LOADING -> {
					t = "Reading your fights...";
					b = "This only takes a moment.";
				}
				case FAILED -> {
					t = "Your fights couldn't be read";
					b = "PvPInsight's fight list exists, but reading it failed. The reason is in logs/latest.log. Your fights are untouched.";
				}
				default -> {
					t = "No fights yet";
					b = Companion.installed() ? "Fight another player with PvPInsight on. A fight shows up here a few seconds after it ends."
							: "PvPInsight isn't installed, so nothing is being recorded. Add it to your mods folder to start.";
				}
			}
			float cy = ui.title(t, r[0], r[1], r[2]);
			cy = ui.body(b, r[0], cy, r[2]) + 8;
			ui.button("Read what PvPInsight does", r[0], cy, false, () -> screen.go(Library.get("what")));
			return cy + 22;
		});
	}

	// ---- home ----

	private float home(Ui ui, float x, float y, float w) {
		Settings s = Settings.get();
		if (fights().isEmpty()) return empty(ui, x, y, w);
		if (!s.hiddenCards.contains(Settings.Card.FOCUS)) y = s.focus != null ? focusCard(ui, x, y, w) : suggestion(ui, x, y, w);
		boolean two = w >= 500 && !s.hiddenCards.contains(Settings.Card.LAST) && good() != null && !s.hiddenCards.contains(Settings.Card.GOOD);
		float half = (w - ui.gap()) / 2, start = y;
		if (!s.hiddenCards.contains(Settings.Card.LAST)) {
			Fight last = fights().stream().filter(Fight::substantial).findFirst().orElse(fights().getFirst());
			y = ui.card(x, y, two ? half : w, "Last fight, " + last.opponent(), () -> screen.go(last), r -> {
				float cy = ui.heading(Icon.HISTORY, Theme.tint(Metric.Group.AIM), "Last fight", r, r[1]);
				ui.badge(last.opponent(), r[0] + 13, cy + 14, 13);
				ui.line(last.opponent(), r[0] + 34, cy + 14, r[2] - 34, 12, false, Theme.text());
				cy += 34;
				if (last.hits() + last.hitsTaken() > 0) cy = ui.tug("You", last.hits(), "Them", last.hitsTaken(), r[0], cy, r[2]);
				else cy = ui.body(Coach.recap(last), r[0], cy, r[2]);
				return ui.para(last.outcomeLabel() + ", " + last.kitLabel() + ", " + when(last), r[0], cy + 3, r[2], Ui.SMALL, false, Theme.subtle());
			});
		}
		if (!s.hiddenCards.contains(Settings.Card.GOOD) && good() != null) {
			Coach.Finding g = good();
			float end = ui.card(two ? x + half + ui.gap() : x, two ? start : y, two ? half : w, r -> {
				float cy = ui.heading(Icon.SPARKLES, Theme.good(), "Going well", r, r[1]);
				cy = ui.title(g.title(), r[0], cy, r[2]);
				return ui.body(g.evidence(), r[0], cy, r[2]);
			});
			y = Math.max(y, end);
		}
		if (!s.hiddenCards.contains(Settings.Card.PINNED)) {
			if (!s.pinned.isEmpty()) y = ui.card(x, y, w, r -> {
				float cy = ui.heading(Icon.PIN, Theme.tint(Metric.Group.MOVEMENT), "Pinned statistics", r, r[1]);
				for (Metric m : s.pinned) cy = row(ui, m, recent(), null, r[0], cy, r[2], false);
				return cy;
			});
			else if (!s.beginner()) y = ui.para("Tip: pin a statistic from its page in Learn to keep it here.", x, y, w, Ui.SMALL, false, Theme.subtle()) + ui.gap();
		}
		if (!s.hiddenCards.contains(Settings.Card.RECORD)) {
			y = ui.card(x, y, w, r -> {
				float cy = ui.heading(Icon.TROPHY, Theme.gold(), "Results", r, r[1]);
				int[] rec = Stats.record(fights());
				float total = Math.max(1, fights().size()), cx = r[0];
				int[] n = {rec[0], rec[2] + rec[3], rec[1]}, col = {Theme.good(), Paint.alpha(Theme.subtle(), 0.5f), Theme.bad()};
				for (int i = 0; i < 3; i++) {
					float part = r[2] * n[i] / total;
					if (n[i] > 0 && ui.drawing()) ui.c.rect(cx, cy, Math.max(4, part - 2), 6, 3, col[i]);
					cx += part;
				}
				return ui.body((rec[0] == 1 ? "1 win" : rec[0] + " wins") + ", " + (rec[1] == 1 ? "1 loss" : rec[1] + " losses") + ", " + count(rec[2] + rec[3], "fight") + " without a winner.", r[0], cy + 18, r[2]);
			});
		}
		return y;
	}

	private Coach.Finding good() {
		return findings.stream().filter(Coach.Finding::good).findFirst().orElse(null);
	}

	private float suggestion(Ui ui, float x, float y, float w) {
		Coach.Finding f = findings.stream().filter(a -> !a.good()).findFirst().orElse(null);
		return ui.card(x, y, w, r -> {
			float cy = ui.heading(Icon.LIGHTBULB, Theme.gold(), "Work on next", r, r[1]);
			if (f == null) {
				cy = ui.title("Nothing stands out yet", r[0], cy, r[2]);
				return ui.body("There isn't enough data to suggest one thing honestly. Play a few more fights.", r[0], cy, r[2]);
			}
			Stats.Average now = average(recent(), f.metric());
			boolean ring = now != null && f.metric().unit == Metric.Unit.PERCENT && r[2] > 260;
			if (ring) {
				ui.gauge((float) now.value() / 100, -1, f.metric().format(now.value()), r[0] + r[2] - 40, cy + 22, 34, Theme.deep(), Theme.accent());
				ui.tip(r[0] + r[2] - 78, cy - 16, 76, 76, f.metric().label);
				r = new float[] {r[0], r[1], r[2] - 92};
			}
			cy = ui.para(f.title(), r[0], cy, r[2], 14, false, Theme.text()) + 4;
			cy = ui.body(f.evidence(), r[0], cy, r[2]) + 12;
			boolean more = f.id().equals(evidenceOpen) || !Settings.get().beginner();
			if (more) {
				cy = ui.label(ADVICE, r[0], cy + 2, r[2]);
				cy = ui.body(f.advice(), r[0], cy, r[2]) + 4;
				cy = ui.para(f.confidence() + ". Based on your last " + count(recent().size(), "useful fight") + ".", r[0], cy, r[2], Ui.SMALL, false, Theme.subtle()) + 6;
			}
			float bx = ui.button("Make this my focus", r[0], cy, true, () -> focus(f.metric()));
			bx = wrapButton(ui, bx, r, "What can I do?", () -> { if (!more) evidenceOpen = f.id(); else screen.go(f.metric()); }, cy, more ? "Learn more" : null);
			return cy + 24 + (bx < 0 ? 30 : 0);
		});
	}

	/** Places a second button beside the first, or under it when the card is narrow (then returns -1). */
	private float wrapButton(Ui ui, float bx, float[] r, String s, Runnable a, float cy, String other) {
		String label = other == null ? s : other;
		boolean fits = bx + ui.buttonWidth(label) <= r[0] + r[2];
		ui.button(label, fits ? bx : r[0], fits ? cy : cy + 28, false, a);
		return fits ? bx : -1;
	}

	private void focus(Metric m) {
		Settings s = Settings.get();
		s.focus = m;
		s.focusSince = System.currentTimeMillis();
		s.save();
	}

	private float focusCard(Ui ui, float x, float y, float w) {
		Settings s = Settings.get();
		Metric m = s.focus;
		List<Fight> since = memo("since" + s.focusSince + m, () -> counted().stream().filter(f -> f.endedAt() > s.focusSince && f.values().containsKey(m)).toList());
		List<Fight> before = memo("before" + s.focusSince + m, () -> counted().stream().filter(f -> f.endedAt() <= s.focusSince && f.values().containsKey(m)).toList());
		Stats.Average a = average(since, m), b = average(before, m);
		Stats.Verdict v = verdict(since, before, m);
		return ui.card(x, y, w, r -> {
			float cy = ui.heading(Icon.FLAME, Theme.accent(), "Your focus", r, r[1]);
			if (a != null && m.unit == Metric.Unit.PERCENT && r[2] > 260) {
				ui.gauge((float) a.value() / 100, b == null ? -1 : (float) b.value() / 100, m.format(a.value()), r[0] + r[2] - 40, cy + 22, 34, Theme.deep(), Theme.accent());
				ui.tip(r[0] + r[2] - 78, cy - 16, 76, 76, "Since you chose it. White dot: before.");
				r = new float[] {r[0], r[1], r[2] - 92};
			}
			cy = ui.para(m.label, r[0], cy, r[2], 14, false, Theme.text()) + 4;
			String text;
			if (since.isEmpty()) text = "No fights since you chose this. " + m.advice;
			else if (b == null) text = "Now " + m.format(a.value()) + " over " + count(since.size(), "fight") + ". There is nothing from before to compare it with.";
			else text = "Before: " + m.format(b.value()) + ". Since then: " + m.format(a.value()) + " over " + count(since.size(), "fight") + ".";
			cy = ui.body(text, r[0], cy, r[2]) + 3;
			if (a != null && b != null) {
				String says = switch (v) {
					case BETTER -> "Better than before, and probably not just luck.";
					case WORSE -> "Worse than before. One change at a time can feel worse at first.";
					case HIGHER, LOWER -> "It has changed, and probably not just by luck.";
					case USUAL -> "No clear change yet.";
					case UNKNOWN -> "Too early to tell. Keep going.";
				};
				cy = ui.para(says, r[0], cy, r[2], Ui.BODY, true, Theme.verdict(v)) + 4;
			}
			cy += 4;
			float bx = ui.button("Learn more", r[0], cy, true, () -> screen.go(m));
			ui.button("Stop", bx, cy, false, () -> {
				s.focus = null;
				s.save();
			});
			return cy + 22;
		});
	}

	// ---- statistics ----

	/** One statistic: its value, how it compares, and on click what it means. */
	private float row(Ui ui, Metric m, List<Fight> these, Stats.Baseline usual, float x, float y, float w, boolean details) {
		Settings s = Settings.get();
		Stats.Average a = average(these, m);
		Stats.Average b = usual == null ? null : average(usual.fights(), m);
		boolean isOpen = details && open.contains(m);
		float h = s.compact ? 34 : 46, mid = y + h / 2;
		boolean over = ui.hit(x - 6, y + 1, w + 12, h - 2, m.label + (a == null ? ", not measured" : ", " + m.format(a.value())), () -> {
			if (!details) screen.go(m);
			else if (!open.remove(m)) {
				open.add(m);
				s.viewed(m);
			}
		});
		if (over) ui.c.rect(x - 6, y + 1, w + 12, h - 2, 9, 0x12FFFFFF);
		ui.tip(x, y, w, h, m.simple);
		int tint = Theme.tint(m.group);
		ui.line(m.label, x, mid - 8, w - 110, Ui.BODY, false, Theme.text());
		ui.right(a == null ? "Not measured" : m.format(a.value()), x + w, mid - 8, a == null ? Ui.SMALL : 11, false, a == null ? Theme.subtle() : tint);
		if (a != null && m.unit == Metric.Unit.PERCENT) {
			if (ui.drawing()) {
				ui.c.rect(x, mid + 6, w, 4, 2, Theme.track());
				ui.c.rect(x, mid + 6, Math.max(4, w * (float) a.value() / 100 * ui.grow("row" + m, 1)), 4, 2, tint);
				if (b != null) ui.c.rect(x + w * (float) b.value() / 100 - 1, mid + 4, 1.5f, 8, 0.7f, Theme.text());
			}
		} else if (a != null && b != null && ui.drawing()) {
			// No natural 0 to 100 here: show this fight's dot around your usual.
			float span = (float) Math.max(Math.abs(a.value() - b.value()) * 1.5, b.value() * 0.4), cx = x + w / 2;
			ui.c.rect(x, mid + 7, w, 3, 1.5f, Theme.track());
			ui.c.rect(cx - 1, mid + 4, 1.5f, 8, 0.7f, Theme.text());
			ui.c.dot(cx + w / 2 * (float) ((a.value() - b.value()) / span), mid + 8.5f, 5, tint);
		}
		if (a != null && usual != null) {
			Stats.Verdict v = verdict(these, usual.fights(), m);
			if (v != Stats.Verdict.UNKNOWN && v != Stats.Verdict.USUAL) {
				String mark = switch (v) {
					case BETTER -> "Better";
					case WORSE -> "Worse";
					case HIGHER -> "Higher";
					default -> "Lower";
				};
				float pw = ui.drawing() ? ui.c.width(mark, 8, true) + 12 : 0, right = x + w - 56;
				if (ui.drawing()) ui.c.rect(right - pw, mid - 15, pw, 14, 5, Paint.alpha(Theme.verdict(v), 0.14f));
				ui.right(mark, right - 6, mid - 8, 8, true, Theme.verdict(v));
			}
		}
		y += h;
		if (!isOpen) return y;
		y += 2;
		if (b != null) y = ui.para("Your usual: " + m.format(b.value()) + ", from " + usual.label() + (m.counted && a != null ? ". This is " + Math.round(a.count()) + " of " + Math.round(a.of()) + "." : "."), x, y, w, Ui.SMALL, false, Theme.subtle());
		if (a == null) y = ui.para("PvPInsight didn't measure this here. That is not the same as zero.", x, y, w, Ui.SMALL, false, Theme.subtle());
		y = ui.body(m.simple + " " + m.why, x, y + 2, w) + 2;
		if (s.advanced()) y = ui.para(m.exact, x, y, w, Ui.SMALL, false, Theme.subtle()) + 2;
		y = ui.label(ADVICE, x, y + 2, w);
		y = ui.body(m.advice, x, y, w) + 5;
		ui.button("Open page", x, y, false, () -> screen.go(m));
		return y + 22 + 8;
	}

	private boolean hidden(Metric m) {
		return Settings.get().hiddenGroups.contains(m.group);
	}

	private float groups(Ui ui, List<Fight> these, Stats.Baseline usual, float x, float y, float w) {
		var cards = new ArrayList<CompanionScreen.Content>();
		for (Metric.Group g : Metric.Group.values()) {
			if (Settings.get().hiddenGroups.contains(g)) continue;
			cards.add((in, cx, top, cw) -> ui.card(cx, top, cw, r -> {
				float cy = ui.heading(Icon.of(g), Theme.tint(g), g.label(), r, r[1]);
				for (Metric m : Metric.values()) if (m.group == g) cy = row(ui, m, these, usual, r[0], cy, r[2], true);
				return cy;
			}));
		}
		return ui.columns(cards, x, y, w);
	}

	// ---- fights ----

	private List<Fight> filtered() {
		return memo("filter" + fightSearch.text + "|" + kit + "|" + outcome + "|" + session, () -> fights().stream().filter(f ->
				(kit == null || f.kitLabel().equals(kit)) && (outcome == null || outcome.equals("Starred") ? outcome == null || Settings.get().starred.contains(f.key()) : f.outcomeLabel().equals(outcome))
						&& (session == null || f.session().equals(session))
						&& (fightSearch.text.isBlank() || Library.matches(fightSearch.text, f.opponent(), f.kitLabel(), f.outcomeLabel(), when(f)))).toList());
	}

	private float list(Ui ui, float x, float y, float w) {
		if (picking != null) y = ui.body("Pick a fight to show next to the one against " + picking.opponent() + ".", x, y, w) + 6;
		if (fights().isEmpty()) return empty(ui, x, y, w);
		y = ui.textBox(fightSearch, "Search by player, kit or date", x, y, w);
		var chips = new ArrayList<Ui.Chip>();
		for (String o : new String[] {"Win", "Loss", "No result", "Starred"}) {
			chips.add(new Ui.Chip(o, o.equals(outcome), () -> {
				outcome = o.equals(outcome) ? null : o;
				memo.keySet().removeIf(k -> k.startsWith("filter"));
			}, null));
		}
		if (!Settings.get().beginner()) {
			String latest = fights().getFirst().session();
			chips.add(new Ui.Chip("This session", latest.equals(session), () -> session = latest.equals(session) ? null : latest, "Since the game was last started with a fight in it"));
			for (String k : memo("kits", () -> fights().stream().map(Fight::kitLabel).distinct().limit(8).toList())) {
				chips.add(new Ui.Chip(k, k.equals(kit), () -> kit = k.equals(kit) ? null : k, null));
			}
		}
		y = ui.chips(chips, x, y, w);
		List<Fight> found = filtered();
		boolean narrowed = found.size() != fights().size();
		if (found.isEmpty()) return ui.body("No fights match. Try removing a filter.", x, y, w);
		if (narrowed) {
			// A search for one player doubles as a head-to-head.
			int[] rec = Stats.record(found);
			Stats.Average share = average(found, Metric.HIT_SHARE);
			y = ui.para(count(found.size(), "fight") + ": " + (rec[0] == 1 ? "1 win" : rec[0] + " wins") + ", " + (rec[1] == 1 ? "1 loss" : rec[1] + " losses")
					+ (share == null ? "." : ". " + Metric.HIT_SHARE.format(share.value()) + " of the hits were yours."), x, y, w, Ui.BODY, true, Theme.text()) + 6;
		}
		String day = null;
		for (Fight f : found.subList(0, Math.min(shown, found.size()))) {
			String d = day(f);
			if (!d.equals(day)) y = ui.label(d, x, y + (day == null ? 0 : 8), w) + 3;
			day = d;
			y = fightRow(ui, f, x, y, w);
		}
		if (found.size() > shown) {
			ui.button("Show more", x, y + 4, false, () -> shown += 25);
			y += 30;
		}
		if (picking == null && !Settings.get().beginner()) {
			y += 6;
			ui.button(narrowed ? "Save these as a report" : "Save a report", x, y, false, () -> export(found));
			y += 30;
		}
		return y;
	}

	private float fightRow(Ui ui, Fight f, float x, float y, float w) {
		float h = Settings.get().compact ? 38 : 50;
		boolean over = ui.hit(x, y, w, h, f.opponent() + ", " + f.outcomeLabel() + ", " + when(f), () -> {
			if (picking == null) screen.go(f);
			else if (!f.equals(picking)) {
				Fight a = picking;
				picking = null;
				screen.go(new CompanionScreen.Compare(a.opponent() + ", " + when(a), List.of(a), f.opponent() + ", " + when(f), List.of(f)));
			}
		});
		int col = Theme.outcome(f.outcome());
		ui.c.rect(x, y, w, h, 9, over ? Theme.hover() : Theme.card());
		float br = Math.min(14, h / 2 - 8);
		ui.badge(f.opponent(), x + 13 + br, y + h / 2, br);
		float tx = x + 26 + br * 2, gr = Math.min(14, h / 2 - 8);
		Fight.Sample landed = f.values().get(Metric.LANDED);
		boolean ring = landed != null && landed.of() >= 5;
		if (ring) {
			ui.gauge((float) landed.value() / 100, -1, Math.round(landed.value()) + "", x + w - 16 - gr, y + h / 2, gr, Theme.deep(), Theme.accent());
			ui.tip(x + w - 14 - gr * 2, y, gr * 2 + 8, h, Metric.LANDED.format(landed.value()) + " of your swings landed");
		}
		float right = x + w - 32 - gr * 2;
		boolean star = Settings.get().starred.contains(f.key());
		if (star) ui.c.icon(Icon.STAR, tx + 4, y + h / 2 - 7, 9, Theme.gold());
		ui.line(f.opponent(), tx + (star ? 12 : 0), y + h / 2 - 7, right - tx - 92, Ui.BODY, true, Theme.text());
		ui.line(f.kitLabel() + " · " + when(f), tx, y + h / 2 + 8, right - tx - 40, Ui.SMALL, false, Theme.subtle());
		ui.right(f.outcomeLabel() + (f.inferred() ? " (inferred)" : ""), right, y + h / 2 - 7, Ui.SMALL, true, col);
		ui.right(f.length(), right, y + h / 2 + 8, Ui.SMALL, false, Theme.subtle());
		return y + h + 9;
	}

	private float fight(Fight f, Ui ui, float x, float y, float w) {
		Settings s = Settings.get();
		List<Fight> these = memo("one" + f.key(), () -> List.of(f));
		Stats.Baseline usual = memo("base" + f.key(), () -> Stats.baseline(counted(), these));
		y = ui.body(f.outcomeLabel() + (f.inferred() ? " (worked out by PvPInsight, not seen)" : "") + " · " + f.kitLabel() + " · " + f.length() + " · " + when(f), x, y, w) + 6;
		FightStore.Detail d = Companion.STORE.detail(f);
		if (!f.key().equals(tabFight)) {
			tabFight = f.key();
			tab = 0;
		}
		y = ui.tabs("fight", List.of("Overview", "Moments", "Aim", "Numbers", "Card"), tab, x, y, w, n -> {
			tab = n;
			screen.scrollTop();
		});
		switch (tab) {
			case 0 -> {
				y = ui.card(x, y, w, r -> {
					float cy = r[1];
					if (f.hits() + f.hitsTaken() > 0) cy = ui.tug("You", f.hits(), f.opponent(), f.hitsTaken(), r[0], cy, r[2]) + 4;
					cy = ui.para(Coach.recap(f), r[0], cy, r[2], 11, false, Theme.text()) + 4;
					int n = 0;
					for (Metric m : Metric.values()) {
						Stats.Verdict v = verdict(these, usual.fights(), m);
						if (hidden(m) || v != Stats.Verdict.BETTER && v != Stats.Verdict.WORSE || n++ == 3) continue;
						cy = ui.para(m.label + ": " + m.format(f.values().get(m).value()) + ". " + v.label + " (" + m.format(average(usual.fights(), m).value()) + ").", r[0], cy, r[2], Ui.BODY, false, Theme.verdict(v));
					}
					if (n == 0 && f.substantial()) cy = ui.body("Nothing here is clearly different from " + usual.label() + ".", r[0], cy, r[2]);
					return cy;
				});
				y = timeline(f, ui, x, y, w);
				boolean star = s.starred.contains(f.key());
				float bx = ui.button(star ? "Unstar" : "Star", x, y, false, () -> {
					s.toggle(s.starred, f.key());
					memo.keySet().removeIf(k -> k.startsWith("filter"));
				});
				ui.button("Compare with another", bx, y, false, () -> {
					picking = f;
					screen.go(CompanionScreen.Place.of(CompanionScreen.Section.FIGHTS));
				});
				y += 24 + ui.gap();
			}
			case 1 -> {
				if (d.loading()) return ui.loading(x, y, w);
				if (PvpReplay.available() && d.replay() != null) {
					boolean some = !d.moments().isEmpty();
					ui.button(some ? "Watch this moment in 3D" : "Watch in 3D", x, y, true, () -> {
						long at = some ? Math.max(0, d.replay().start + moments.current(d.moments()).at() - 40) : -1;
						if (!ReplayControls.watch(screen, f, at)) notice = "PvPInsight has no 3D replay of this fight any more.";
					});
					y += 24 + ui.gap();
				}
				if (d.replay() != null && !d.moments().isEmpty()) y = ui.card(x, y, w, r -> moments.draw(ui, d.replay(), d.moments(), r, r[1]));
				else y = ui.body(d.replay() == null ? "The recording of this fight isn't available, so it can't be replayed." : "No single moment in this fight clearly cost you much health.", x, y, w);
			}
			case 2 -> {
				float before = y;
				y = body(f, ui, x, y, w);
				if (y == before) y = ui.body("Too few measured swings to show where they went.", x, y, w) + ui.gap();
				Coach.Finding top = memo("find" + f.key(), () -> Coach.review(these).stream().filter(q -> !q.good()).findFirst()).orElse(null);
				if (top != null && !s.beginner()) y = ui.card(x, y, w, r -> {
					float cy = ui.title(top.title(), r[0], r[1], r[2]);
					cy = ui.label(DATA, r[0], cy, r[2]);
					cy = ui.body(top.evidence() + " " + top.confidence() + ".", r[0], cy, r[2]) + 8;
					cy = ui.label(ADVICE, r[0], cy, r[2]);
					return ui.body(top.advice(), r[0], cy, r[2]);
				});
			}
			case 3 -> {
				y = ui.para("Click a statistic to see what it means. The line marks your usual, from " + usual.label() + ".", x, y, w, Ui.SMALL, false, Theme.subtle()) + ui.gap();
				y = groups(ui, these, usual, x, y, w);
				if (!s.beginner()) y = ui.toggle("Count this fight in my averages", "Turn off for practice, bots or friends messing around.", !s.leftOut.contains(f.key()), x, y, w, () -> {
					s.toggle(s.leftOut, f.key());
					recount();
				});
			}
			default -> {
				if (d.loading()) return ui.loading(x, y, w);
				y = ui.card(x, y, w, r -> card.draw(ui, f, d, r, r[1]));
			}
		}
		return y;
	}

	/** A figure showing where hits landed and which side misses went. */
	private float body(Fight f, Ui ui, float x, float y, float w) {
		var m = f.misses();
		Fight.Regions g = f.regions();
		boolean hits = g != null && g.hits() >= 5, misses = m.sides() >= 5;
		if (!hits && !misses || Settings.get().hiddenGroups.contains(Metric.Group.AIM)) return y;
		return ui.card(x, y, w, r -> {
			float cy = ui.heading(Icon.TARGET, Theme.tint(Metric.Group.AIM), "Where your swings went", r, r[1]) + 4;
			float cx = r[0] + Math.min(r[2] / 2, 90), mid = cy + 52;
			if (ui.drawing()) {
				double[] v = hits ? new double[] {g.head(), g.torso(), g.legs()} : new double[3];
				part(ui, cx - 11, cy, 22, 22, v[0], "Head", hits);
				part(ui, cx - 14, cy + 24, 28, 38, v[1], "Body", hits);
				part(ui, cx - 24, cy + 24, 8, 36, v[1], "Body", hits);
				part(ui, cx + 16, cy + 24, 8, 36, v[1], "Body", hits);
				part(ui, cx - 14, cy + 64, 13, 40, v[2], "Legs", hits);
				part(ui, cx + 1, cy + 64, 13, 40, v[2], "Legs", hits);
				if (misses) {
					miss(ui, cx - 54, mid, m.left(), "left of");
					miss(ui, cx + 54, mid, m.right(), "right of");
					if (r[2] > 220) {
						miss(ui, cx + 40, cy + 6, m.above(), "above");
						miss(ui, cx + 40, cy + 98, m.below(), "below");
					}
				}
			}
			float tx = cx + 84, tw = r[0] + r[2] - tx, ty = cy + 6;
			boolean beside = tw > 120;
			if (!beside) {
				tx = r[0];
				tw = r[2];
				ty = cy + 116;
			}
			if (hits) ty = ui.para("Brighter: where you aimed when you hit. Head " + Math.round(g.head()) + "%, body " + Math.round(g.torso()) + "%, legs " + Math.round(g.legs()) + "%.", tx, ty, tw, Ui.BODY, false, Theme.muted()) + 5;
			if (misses) ty = ui.para("Circles: misses on each side. Left " + m.left() + ", right " + m.right() + ", above " + m.above() + ", below " + m.below() + ".", tx, ty, tw, Ui.BODY, false, Theme.muted()) + 5;
			ty = ui.para("Estimated from where you looked, not from damage.", tx, ty, tw, Ui.SMALL, false, Theme.subtle());
			return Math.max(ty, cy + 106);
		});
	}

	private static void part(Ui ui, float x, float y, float w, float h, double share, String name, boolean known) {
		float t = known ? (float) Math.min(1, share / 60) : 0;
		ui.c.rect(x, y, w, h, 3, Paint.lerpColor(Theme.raised(), Theme.accent(), t));
		if (known) ui.tip(x, y, w, h, name + ": " + Math.round(share) + "% of hits");
	}

	private static void miss(Ui ui, float cx, float cy, int n, String where) {
		if (n <= 0) return;
		float r = Math.min(15, 6 + (float) Math.sqrt(n) * 2);
		ui.c.dot(cx, cy, r, Paint.alpha(Theme.bad(), 0.3f));
		String s = Integer.toString(n);
		ui.c.text(s, cx - ui.c.width(s, Ui.SMALL, true) / 2, cy, Ui.SMALL, true, Theme.text());
		ui.tip(cx - r, cy - r, r * 2, r * 2, n + (n == 1 ? " miss " : " misses ") + where + " them");
	}

	/** Hits given above the line, hits taken below, with your health behind them. */
	private float timeline(Fight f, Ui ui, float x, float y, float w) {
		FightStore.Detail d = Companion.STORE.detail(f);
		return ui.card(x, y, w, r -> {
			float cy = ui.heading(Icon.HEART, Theme.bad(), "How it went", r, r[1]);
			if (d.loading()) return ui.loading(r[0], cy, r[2]);
			Timeline t = d.timeline();
			if (t == null) return ui.body("The full recording of this fight isn't available any more. PvPInsight may have removed it to save space.", r[0], cy, r[2]);
			if (t.events().isEmpty()) return ui.body("No hits were recorded in this fight.", r[0], cy, r[2]);
			float px = r[0], pw = r[2], top = cy + 4, half = 34, mid = top + half;
			if (ui.drawing()) {
				float max = 10;
				for (var h : t.health()) max = Math.max(max, h.hearts());
				float lastX = px;
				var hs = t.health();
				for (int i = 0; i < hs.size(); i++) {
					float x0 = px + pw * Math.min(1, hs.get(i).tick() / (float) t.ticks()), x1 = i + 1 < hs.size() ? px + pw * Math.min(1, hs.get(i + 1).tick() / (float) t.ticks()) : px + pw;
					if (x1 - lastX < 0.6f && i + 1 < hs.size()) continue;
					float hh = half * 2 * hs.get(i).hearts() / max;
					ui.c.rect(Math.max(lastX, x0), mid + half - hh, x1 - Math.max(lastX, x0), hh, 0, Paint.alpha(Theme.good(), 0.16f));
					lastX = x1;
				}
				ui.c.rect(px, mid - 0.25f, pw, 0.5f, 0, Theme.line());
				for (var e : t.events()) {
					float ex = px + (pw - 2) * Math.min(1, e.tick() / (float) t.ticks());
					switch (e.kind()) {
						case HIT -> ui.c.rect(ex, mid - 20, 1.5f, 18, 0.7f, Theme.you());
						case TAKEN -> ui.c.rect(ex, mid + 2, 1.5f, 18, 0.7f, Theme.bad());
						case POP, OPPONENT_POP -> {
							boolean mine = e.kind() == Timeline.Kind.POP;
							float py = mine ? mid + half - 3 : mid - half + 3;
							ui.c.dot(ex, py, 3, Theme.gold());
							ui.tip(ex - 4, py - 4, 8, 8, mine ? "Your totem popped" : "Their totem popped");
						}
					}
				}
				ui.tip(px, top, pw, half * 2, "Marks above: your hits. Marks below: hits on you. Shaded: your health. Yellow dots: totem pops.");
			}
			cy = top + half * 2 + 5;
			cy = ui.para("Above the line: your hits. Below: hits on you. Shaded: your health.", r[0], cy, r[2], Ui.SMALL, false, Theme.subtle()) + 3;
			int[] st = t.streaks(), th = t.thirds();
			cy = ui.body("Most hits in a row: you " + st[0] + ", them " + st[1] + ".", r[0], cy, r[2]);
			if (t.events().size() >= 15) {
				int worst = 0, best = 0;
				for (int i = 1; i < 3; i++) {
					if (th[i] < th[worst]) worst = i;
					if (th[i] > th[best]) best = i;
				}
				String[] part = {"start", "middle", "end"};
				if (th[best] - th[worst] >= 4) {
					String text = th[best] > 0 && th[worst] < 0 ? "You out-hit them at the " + part[best] + " and they out-hit you at the " + part[worst] + "."
							: th[worst] < 0 ? "The " + part[worst] + " was your hardest part, by hits." : "The " + part[best] + " was your strongest part, by hits.";
					cy = ui.body(text.replace("at the middle", "in the middle"), r[0], cy, r[2]);
				}
			}
			return cy;
		});
	}

	// ---- comparing ----

	void compareSessions() {
		var sessions = counted().stream().filter(Fight::substantial).map(Fight::session).distinct().limit(2).toList();
		if (sessions.size() < 2) return;
		screen.go(new CompanionScreen.Compare("Latest session", counted().stream().filter(f -> f.session().equals(sessions.get(0))).toList(),
				"Session before", counted().stream().filter(f -> f.session().equals(sessions.get(1))).toList()));
	}

	private float compare(CompanionScreen.Compare c, Ui ui, float x, float y, float w) {
		y = ui.card(x, y, w, r -> {
			if (ui.drawing()) {
				ui.c.dot(r[0] + 6, r[1] + 7, 6, Theme.accent());
				ui.c.ring(r[0] + r[2] / 2, r[1] + 1, 12, 12, 6, 2, Theme.muted());
			}
			ui.line(c.nameA(), r[0] + 18, r[1] + 7, r[2] / 2 - 24, Ui.BODY, true, Theme.text());
			ui.line(c.nameB(), r[0] + r[2] / 2 + 18, r[1] + 7, r[2] / 2 - 20, Ui.BODY, true, Theme.muted());
			float cy = r[1] + 22;
			int[] t = new int[4];
			c.a().forEach(f -> { t[0] += f.hits(); t[1] += f.hitsTaken(); });
			c.b().forEach(f -> { t[2] += f.hits(); t[3] += f.hitsTaken(); });
			if (t[0] + t[1] > 0) cy = ui.tug("You", t[0], "Them", t[1], r[0], cy, r[2]);
			if (t[2] + t[3] > 0) cy = ui.tug("You", t[2], "Them", t[3], r[0], cy, r[2]);
			return ui.para("Hits, " + (t[0] + t[1] > 0 && t[2] + t[3] > 0 ? "top: " + c.nameA() + ", below: " + c.nameB() + "." : "where they were recorded."), r[0], cy, r[2], Ui.SMALL, false, Theme.subtle());
		});
		var skipped = new ArrayList<String>();
		for (Metric.Group g : Metric.Group.values()) {
			if (Settings.get().hiddenGroups.contains(g)) continue;
			var usable = new ArrayList<Metric>();
			for (Metric m : Metric.values()) {
				if (m.group != g || m == Metric.HIT_SHARE) continue;
				if (enough(average(c.a(), m), m) && enough(average(c.b(), m), m)) usable.add(m);
				else skipped.add(m.label);
			}
			if (!usable.isEmpty()) y = ui.card(x, y, w, r -> {
				float cy = ui.heading(Icon.of(g), Theme.tint(g), g.label(), r, r[1]);
				for (Metric m : usable) cy = track(ui, m, c, r, cy);
				return cy;
			});
		}
		return skipped.isEmpty() ? y : ui.para("Left out, because one side has too little data: " + String.join(", ", skipped) + ".", x, y, w, Ui.SMALL, false, Theme.subtle()) + ui.gap();
	}

	/** A rate from one or two tries would only mislead in a picture. */
	private static boolean enough(Stats.Average a, Metric m) {
		return a != null && (!m.counted || a.of() >= 5);
	}

	/** Two dots on one track: where you were, and where you are. */
	private float track(Ui ui, Metric m, CompanionScreen.Compare c, float[] r, float y) {
		Stats.Average a = average(c.a(), m), b = average(c.b(), m);
		Stats.Verdict v = verdict(c.a(), c.b(), m);
		int tint = Theme.tint(m.group), col = v == Stats.Verdict.BETTER || v == Stats.Verdict.WORSE ? Theme.verdict(v) : tint;
		boolean over = ui.hit(r[0] - 6, y, r[2] + 12, 46, m.label, () -> screen.go(m));
		if (over) ui.c.rect(r[0] - 6, y, r[2] + 12, 46, 9, 0x12FFFFFF);
		String says = switch (v) {
			case BETTER -> "Better";
			case WORSE -> "Worse";
			case HIGHER -> "Higher";
			case LOWER -> "Lower";
			case USUAL -> "About the same";
			case UNKNOWN -> "Too early to tell";
		};
		ui.line(m.label, r[0], y + 10, r[2] - 110, Ui.BODY, true, Theme.text());
		ui.right(says, r[0] + r[2], y + 10, Ui.SMALL, true, Theme.verdict(v));
		float top = m.unit == Metric.Unit.PERCENT ? 100 : (float) Math.max(a.value(), b.value()) * 1.3f, tw = r[2] - 12;
		float ax = r[0] + 6 + tw * (float) a.value() / top, bx = r[0] + 6 + tw * (float) b.value() / top, ty = y + 25;
		if (ui.drawing()) {
			ui.c.rect(r[0], ty - 3, r[2], 6, 3, Theme.track());
			ui.c.rect(Math.min(ax, bx), ty - 3, Math.abs(ax - bx), 6, 3, Paint.alpha(col, 0.55f));
			ui.c.dot(bx, ty, 5.5f, Theme.card());
			ui.c.ring(bx - 5.5f, ty - 5.5f, 11, 11, 5.5f, 2, Theme.muted());
			ui.c.dot(ax, ty, 6, col);
			// The two numbers step apart when the dots are close.
			String sa = m.format(a.value()), sb = m.format(b.value());
			float wa = ui.c.width(sa, 8, true), wb = ui.c.width(sb, 8, false), la = ax - wa / 2, lb = bx - wb / 2, need = (wa + wb) / 2 + 5;
			if (Math.abs(ax - bx) < need) {
				float push = (need - Math.abs(ax - bx)) / 2;
				la += ax >= bx ? push : -push;
				lb += ax >= bx ? -push : push;
			}
			// Keeping them inside must not push one back over the other.
			float out = Math.max(0, r[0] - Math.min(la, lb)) - Math.max(0, Math.max(la + wa, lb + wb) - r[0] - r[2]);
			ui.c.text(sa, la + out, y + 39, 8, true, col);
			ui.c.text(sb, lb + out, y + 39, 8, false, Theme.muted());
		}
		return y + 48;
	}

	// ---- progress ----

	private float progress(Ui ui, float x, float y, float w) {
		if (fights().isEmpty()) return empty(ui, x, y, w);
		var chips = new ArrayList<Ui.Chip>();
		for (Metric m : Metric.values()) {
			if (hidden(m) || Settings.get().beginner() && m != Metric.LANDED && m != Metric.HIT_SHARE && m != Metric.AIM && m != Settings.get().focus && m != chart) continue;
			chips.add(new Ui.Chip(m.label, m == chart, () -> {
				chart = m;
				Settings.get().viewed(m);
			}, m.simple));
		}
		y = ui.chips(chips, x, y, w);
		y = chart(ui, chart, x, y, w);
		List<String> patterns = memo("patterns", () -> Coach.winPatterns(counted()));
		if (!Settings.get().beginner() && !patterns.isEmpty()) y = ui.card(x, y, w, r -> {
			float cy = ui.title("Your wins and losses look different here", r[0], r[1], r[2]);
			for (String p : patterns) cy = ui.body(p, r[0], cy, r[2]);
			return ui.para("This is a pattern in your fights. It doesn't prove that one caused the other.", r[0], cy + 3, r[2], Ui.SMALL, false, Theme.subtle());
		});
		long sessions = memo("sessions", () -> counted().stream().filter(Fight::substantial).map(Fight::session).distinct().limit(2).count());
		if (sessions == 2) {
			ui.button("Compare your last two sessions", x, y, false, this::compareSessions);
			y += 30;
		}
		return y;
	}

	private float chart(Ui ui, Metric m, float x, float y, float w) {
		List<Fight> with = memo("chart" + m, () -> {
			var l = new ArrayList<>(counted().stream().filter(f -> f.values().containsKey(m) && (!m.counted || m == Metric.FIRST_HIT || f.values().get(m).of() >= 5)).limit(40).toList());
			java.util.Collections.reverse(l);
			return l;
		});
		return ui.card(x, y, w, r -> {
			float cy = ui.heading(Icon.of(m.group), Theme.tint(m.group), m.label, r, r[1]);
			cy = ui.body(m.simple, r[0], cy, r[2]) + 6;
			if (with.size() < 2) return ui.body("At least two fights that measured this are needed for a chart.", r[0], cy, r[2]);
			Stats.Average avg = average(with, m);
			double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
			for (Fight f : with) {
				lo = Math.min(lo, f.values().get(m).value());
				hi = Math.max(hi, f.values().get(m).value());
			}
			double pad = Math.max((hi - lo) * 0.15, m.unit == Metric.Unit.METRES ? 0.1 : 2);
			lo = Math.max(0, lo - pad);
			hi = m.unit == Metric.Unit.PERCENT ? Math.min(100, hi + pad) : hi + pad;
			float left = r[0] + 34, cw = r[2] - 42, ch = 130, top = cy + 4;
			if (ui.drawing()) {
				for (int i = 0; i <= 2; i++) {
					float gy = top + ch * i / 2;
					ui.divider(left, gy, cw);
					ui.right(m.format(hi - (hi - lo) * i / 2), left - 6, gy, 8, false, Theme.subtle());
				}
				if (m.counted && m != Metric.FIRST_HIT) {
					float b0 = at(avg.high(), lo, hi, top, ch), b1 = at(avg.low(), lo, hi, top, ch);
					ui.c.rect(left, b0, cw, Math.max(1, b1 - b0), 0, Paint.alpha(Theme.tint(m.group), 0.13f));
				}
				float px = 0, py = 0;
				for (int i = 0; i < with.size(); i++) {
					float dx = left + 4 + (cw - 8) * i / (with.size() - 1), dy = at(with.get(i).values().get(m).value(), lo, hi, top, ch);
					if (i > 0) ui.c.line(px, py, dx, dy, 1.8f, Paint.alpha(Theme.tint(m.group), 0.75f));
					px = dx;
					py = dy;
				}
				for (int i = 0; i < with.size(); i++) {
					Fight f = with.get(i);
					float dx = left + 4 + (cw - 8) * i / (with.size() - 1), dy = at(f.values().get(m).value(), lo, hi, top, ch);
					boolean over = ui.hit(dx - 5, dy - 5, 10, 10, f.opponent() + ", " + m.format(f.values().get(m).value()), () -> screen.go(f));
					ui.c.dot(dx, dy, over ? 7 : 5.5f, Paint.alpha(Theme.tint(m.group), 0.3f));
					ui.c.dot(dx, dy, over ? 4.5f : 3.2f, Theme.tint(m.group));
					ui.tip(dx - 5, dy - 5, 10, 10, f.opponent() + " · " + m.format(f.values().get(m).value()) + " · " + when(f));
				}
			}
			cy = top + ch + 10;
			cy = ui.para("Oldest fight on the left. Average: " + m.format(avg.value())
					+ (m.counted && m != Metric.FIRST_HIT ? ", probably between " + m.format(avg.low()) + " and " + m.format(avg.high()) + " (shaded band)." : "."), r[0], cy, r[2], Ui.SMALL, false, Theme.subtle()) + 4;
			int n = with.size();
			if (n >= 6) {
				// The newest third against the rest, so a trend is called with the same care as anything else.
				Stats.Verdict v = memo("trend" + m, () -> Stats.compare(with.subList(n - n / 3, n), with.subList(0, n - n / 3), m));
				String says = switch (v) {
					case BETTER -> "Your newest fights are better than the ones before.";
					case WORSE -> "Your newest fights are worse than the ones before.";
					case HIGHER -> "Higher in your newest fights.";
					case LOWER -> "Lower in your newest fights.";
					case USUAL -> "No clear change. The ups and downs could be luck.";
					case UNKNOWN -> "Not enough data to call a trend.";
				};
				cy = ui.para(says, r[0], cy, r[2], Ui.BODY, true, Theme.verdict(v)) + 4;
			} else cy = ui.body("Six fights are needed before the companion looks for a trend.", r[0], cy, r[2]) + 4;
			ui.button("What is this?", r[0], cy, false, () -> screen.go(m));
			float bx = r[0] + ui.buttonWidth("What is this?") + 6;
			if (m != Settings.get().focus && bx + ui.buttonWidth("Make it my focus") < r[0] + r[2]) ui.button("Make it my focus", bx, cy, false, () -> {
				focus(m);
				screen.go(CompanionScreen.Section.HOME);
			});
			return cy + 22;
		});
	}

	private static float at(double v, double lo, double hi, float top, float h) {
		return (float) (top + h - (v - lo) / (hi - lo) * h);
	}

	// ---- learn ----

	private float learn(Ui ui, float x, float y, float w) {
		y = ui.textBox(learnSearch, "Search", x, y, w);
		String q = learnSearch.text;
		var cards = new ArrayList<CompanionScreen.Content>();
		cards.add((in, cx, top, cw) -> articles(ui, Library.START, q, cx, top, cw));
		List<Metric> ms = Library.metrics(q);
		for (Metric.Group g : Metric.Group.values()) {
			var in = ms.stream().filter(m -> m.group == g).toList();
			if (in.isEmpty()) continue;
			// Closed until asked for, so the page stays short.
			boolean isOpen = groupOpen == g || !q.isBlank();
			cards.add((page, cx, top, cw) -> ui.card(cx, top, cw, isOpen ? null : g.label() + " statistics", isOpen ? null : () -> groupOpen = g, r -> {
				float cy = ui.heading(Icon.of(g), Theme.tint(g), g.label(), r, r[1]);
				if (!isOpen) return ui.body(String.join(", ", in.stream().map(m -> m.label).toList()), r[0], cy, r[2]);
				for (Metric m : in) cy = item(ui, m.label, m.simple, () -> screen.go(m), r, cy);
				return cy;
			}));
		}
		cards.add((in, cx, top, cw) -> articles(ui, Library.READING, q, cx, top, cw));
		if (glossary || !q.isBlank()) cards.add((in, cx, top, cw) -> articles(ui, Library.TERMS, q, cx, top, cw));
		else cards.add((in, cx, top, cw) -> ui.card(cx, top, cw, "Glossary", () -> glossary = true, r -> ui.body("Short meanings of PvP words. Click to open.", r[0], ui.heading(Icon.BOOK, Theme.tint(Metric.Group.MOVEMENT), Library.TERMS, r, r[1]), r[2])));
		y = ui.columns(cards, x, y, w);
		if (ms.isEmpty() && Library.articles(q).isEmpty()) y = ui.body("Nothing found. Try a shorter word.", x, y, w);
		return y;
	}

	private float articles(Ui ui, String section, String q, float x, float y, float w) {
		var in = Library.articles(q).stream().filter(a -> a.section().equals(section)).toList();
		if (in.isEmpty()) return y;
		return ui.card(x, y, w, r -> {
			float cy = section.equals(Library.START) ? ui.heading(Icon.SPARKLES, Theme.gold(), section, r, r[1]) : section.equals(Library.READING) ? ui.heading(Icon.EYE, Theme.tint(Metric.Group.AIM), section, r, r[1])
					: ui.heading(Icon.BOOK, Theme.tint(Metric.Group.MOVEMENT), section, r, r[1]);
			for (var a : in) cy = item(ui, a.title(), a.summary(), () -> screen.go(a), r, cy);
			return cy;
		});
	}

	private float item(Ui ui, String title, String sub, Runnable go, float[] r, float y) {
		float end = ui.para(title, r[0], y + 3, r[2], Ui.BODY, true, Theme.text());
		boolean over = ui.hover(r[0] - 5, y, r[2] + 10, end - y + 16);
		if (over) ui.c.rect(r[0] - 5, y, r[2] + 10, ui.wrap(sub, Ui.SMALL, false, r[2]).size() * 13 + end - y + 3, 8, 0x10FFFFFF);
		end = ui.para(sub, r[0], end, r[2], Ui.SMALL, false, Theme.subtle()) + 3;
		ui.hit(r[0] - 5, y, r[2] + 10, end - y, title, go);
		return end + 2;
	}

	private float metric(Metric m, Ui ui, float x, float y, float w) {
		Settings s = Settings.get();
		y = ui.body(m.simple, x, y, w) + 8;
		float bx = x;
		if (s.focus != m) bx = ui.button("Make it my focus", bx, y, true, () -> focus(m));
		ui.button(s.pinned.contains(m) ? "Unpin from Home" : "Pin to Home", bx, y, false, () -> s.toggle(s.pinned, m));
		y += 22 + ui.gap();
		Stats.Average a = average(recent(), m);
		y = ui.card(x, y, w, r -> {
			float cy = ui.label(DATA, r[0], r[1], r[2]);
			if (a == null) return ui.body("Not measured in your recent fights.", r[0], cy, r[2]);
			if (m.unit == Metric.Unit.PERCENT) {
				int tint = Theme.tint(m.group);
				ui.gauge((float) a.value() / 100, -1, m.format(a.value()), r[0] + 46, cy + 44, 40, Paint.lerpColor(tint, 0xFF000000, 0.25f), tint);
				float end = ui.body(Math.round(a.count()) > 0 || m.counted ? Math.round(a.count()) + " of " + Math.round(a.of()) + " in your last " + count(a.fights(), "fight") + ". The true rate is probably between " + m.format(a.low()) + " and " + m.format(a.high()) + "."
						: "The average of " + count(a.fights(), "fight") + ". PvPInsight's summary doesn't give the counts behind it, so short fights weigh as much as long ones.", r[0] + 104, cy + 14, r[2] - 104);
				return Math.max(end, cy + 90);
			}
			cy = ui.para(m.format(a.value()), r[0], cy, r[2], 24, true, Theme.text()) + 2;
			return ui.body(m.counted ? Math.round(a.count()) + " of " + Math.round(a.of()) + " in your last " + count(a.fights(), "fight") + ". The true rate is probably between " + m.format(a.low()) + " and " + m.format(a.high()) + "."
					: "The average of " + count(a.fights(), "fight") + ". PvPInsight's summary doesn't give the counts behind it, so short fights weigh as much as long ones.", r[0], cy, r[2]);
		});
		y = ui.card(x, y, w, r -> {
			float cy = ui.heading(Icon.LIGHTBULB, Theme.gold(), "Why it matters", r, r[1]);
			cy = ui.body(m.why, r[0], cy, r[2]) + 3;
			return ui.para(switch (m.better) {
				case HIGHER -> "Higher is usually better.";
				case LOWER -> "Lower is usually better.";
				case NEITHER -> "Neither high nor low is always better.";
			}, r[0], cy, r[2], Ui.SMALL, false, Theme.subtle());
		});
		y = ui.card(x, y, w, r -> {
			float cy = ui.heading(Icon.GRADUATION, Theme.good(), "How to work on it", r, r[1]);
			cy = ui.label(ADVICE, r[0], cy, r[2]);
			return ui.body(m.advice, r[0], cy, r[2]);
		});
		if (!s.beginner()) y = ui.card(x, y, w, r -> ui.body(m.exact, r[0], ui.heading(Icon.CALCULATOR, Theme.tint(Metric.Group.AIM), "How it is worked out", r, r[1]), r[2]));
		return a == null ? y : chart(ui, m, x, y, w);
	}



	private float article(Library.Article a, Ui ui, float x, float y, float w) {
		y = ui.body(a.summary(), x, y, w) + 8;
		y = ui.card(x, y, w, r -> ui.body(a.body(), r[0], r[1], r[2]));
		return switch (a.demo()) {
			case NONE -> y;
			case LUCK -> ui.card(x, y, w, r -> {
				float[] v = sliders.computeIfAbsent("Swings", k -> new float[] {0.15f});
				int n = (int) Math.round(5 * Math.pow(200, v[0]));
				int landed = Math.round(n * 0.6f);
				double[] ci = Stats.wilson(landed, n);
				float cy = ui.slider("Swings", landed + " of " + n + " landed", v[0], r[0], r[1], r[2], t -> v[0] = t);
				if (ui.drawing()) {
					ui.c.rect(r[0], cy + 4, r[2], 8, 4, Theme.track());
					ui.c.rect(r[0] + r[2] * (float) ci[0], cy + 4, r[2] * (float) (ci[1] - ci[0]), 8, 4, Theme.accent());
					ui.c.rect(r[0] + r[2] * landed / n - 1, cy, 2, 16, 1, 0xFFFFFFFF);
				}
				return ui.body(String.format(Locale.ROOT, "You see %d%%. The truth is probably between %.0f%% and %.0f%%.", Math.round(100f * landed / n), ci[0] * 100, ci[1] * 100), r[0], cy + 22, r[2]);
			});
			case ANGLE -> ui.card(x, y, w, r -> {
				float[] v = sliders.computeIfAbsent("Distance", k -> new float[] {0.5f});
				double d = 1 + v[0] * 2, deg = Math.toDegrees(Math.atan(0.3 / d));
				float cy = ui.slider("Distance", String.format(Locale.ROOT, "%.1f blocks", d), v[0], r[0], r[1], r[2], t -> v[0] = t);
				if (ui.drawing()) {
					float pw = (float) (deg * 5), cx = r[0] + r[2] / 2;
					ui.c.rect(cx - pw / 2, cy, pw, 70, 6, Theme.accent(), Theme.deep());
					ui.c.rect(cx - 7, cy + 34.5f, 14, 1, 0, 0xFFFFFFFF);
					ui.c.rect(cx - 0.5f, cy + 28, 1, 14, 0, 0xFFFFFFFF);
				}
				return ui.body(String.format(Locale.ROOT, "You can be about %.0f° off to either side and still hit. (Distance from your eyes to their middle.)", deg), r[0], cy + 78, r[2]);
			});
			case MISSES -> ui.card(x, y, w, r -> {
				float[] v = sliders.computeIfAbsent("Out of reach", k -> new float[] {0.3f});
				int far = Math.round(v[0] * 20);
				float cy = ui.slider("Out of reach", far + " of 20 misses", v[0], r[0], r[1], r[2], t -> v[0] = t);
				ui.bar(far / 20f, -1, r[0], cy + 2, r[2], Theme.accent());
				return ui.body(far > 10 ? "Mostly out of reach: wait until they are closer." : far == 10 ? "An even split: work on distance first, since it also makes aiming easier." : "Mostly off target: work on keeping your crosshair on them.", r[0], cy + 14, r[2]);
			});
		};
	}

	// ---- settings ----

	static float sizeSlider(Ui ui, float x, float y, float w) {
		Settings s = Settings.get();
		return ui.slider("Size", s.size + "%" + (s.size == 100 ? " (automatic)" : ""), (s.size - 75) / 100f, x, y, w, t -> s.size = 75 + Math.round(t * 20) * 5);
	}

	/** The looks as little rooms to click on. */
	static float looks(Ui ui, float x, float y, float w) {
		y = ui.label("Colours", x, y, w);
		Settings s = Settings.get();
		float tw = 62, cx = x;
		for (Settings.Look l : Settings.Look.values()) {
			if (cx > x && cx + tw > x + w) {
				cx = x;
				y += 52;
			}
			if (ui.drawing()) {
				var p = l.palette;
				boolean over = ui.hit(cx, y, tw, 46, l.label + (s.look == l ? ", selected" : ""), () -> {
					s.look = l;
					s.save();
				});
				ui.c.rect(cx, y, tw, 46, 8, p.top());
				ui.c.rect(cx + 7, y + 8, tw - 30, 13, 4, p.raised());
				ui.c.rect(cx + tw - 19, y + 8, 12, 13, 4, p.accent());
				ui.c.text(l.label, cx + 8, y + 34, 8, false, p.text());
				ui.c.ring(cx, y, tw, 46, 8, s.look == l ? 1f : 0.5f, s.look == l ? p.accent() : over ? p.muted() : p.line());
			}
			cx += tw + 6;
		}
		return y + 46 + ui.gap();
	}

	private float settings(Ui ui, float x, float y, float w) {
		Settings s = Settings.get();
		y = ui.tabs("settings", List.of("General", "Look", "In game", "PvPInsight"), settingsPage, x, y, w, n -> {
			settingsPage = n;
			screen.scrollTop();
		});
		var cards = new ArrayList<CompanionScreen.Content>();
		if (settingsPage == 0) cards.add((in, cx, top, cw) -> ui.card(cx, top, cw, r -> {
			float cy = ui.heading(Icon.EYE, Theme.tint(Metric.Group.AIM), "Detail level", r, r[1]);
			var chips = new ArrayList<Ui.Chip>();
			for (var l : Settings.Level.values()) {
				chips.add(new Ui.Chip(SetupPage.LEVELS[l.ordinal()][0], s.level == l, () -> {
					s.level = l;
					s.save();
				}, null));
			}
			cy = ui.chips(chips, r[0], cy, r[2]) - 4;
			return ui.body(SetupPage.LEVELS[s.level.ordinal()][1], r[0], cy, r[2]);
		}));
		if (settingsPage == 1) cards.add((in, cx, top, cw) -> ui.card(cx, top, cw, r -> {
			float cy = ui.heading(Icon.PALETTE, Theme.accent(), "Look", r, r[1]);
			cy = sizeSlider(ui, r[0], cy, r[2]);
			cy = ui.slider("Background", s.solid + "% solid", (s.solid - 40) / 60f, r[0], cy, r[2], t -> s.solid = 40 + Math.round(t * 60));
			cy = looks(ui, r[0], cy, r[2]);
			cy = ui.label("First page", r[0], cy, r[2]);
			cy = ui.chips(choices(Settings.Start.values(), a -> a.label, s.start, a -> s.start = a), r[0], cy, r[2]);
			cy = ui.toggle("Compact spacing", "Fits more on the screen.", s.compact, r[0], cy, r[2], () -> flip(() -> s.compact ^= true));
			cy = ui.toggle("Less motion", "No sliding or smooth scrolling.", s.reducedMotion, r[0], cy, r[2], () -> flip(() -> s.reducedMotion ^= true));
			cy = ui.toggle("Stronger contrast", "Brighter text and outlines.", s.highContrast, r[0], cy, r[2], () -> flip(() -> s.highContrast ^= true));
			cy = ui.toggle("Click sounds", "A soft tick when you press something.", s.sounds, r[0], cy, r[2], () -> flip(() -> s.sounds ^= true));
			return ui.toggle("Blue and orange", "Instead of green and red.", s.colourSafe, r[0], cy, r[2], () -> flip(() -> s.colourSafe ^= true)) - ui.gap();
		}));
		if (settingsPage == 0) cards.add((in, cx, top, cw) -> ui.card(cx, top, cw, r -> {
			float cy = ui.heading(Icon.HOUSE, Theme.gold(), "Home cards", r, r[1]);
			var chips = new ArrayList<Ui.Chip>();
			for (var c : Settings.Card.values()) chips.add(new Ui.Chip(c.label, !s.hiddenCards.contains(c), () -> s.toggle(s.hiddenCards, c), null));
			cy = ui.chips(chips, r[0], cy, r[2]);
			cy = ui.title("Statistics to show", r[0], cy, r[2]);
			chips.clear();
			for (var g : Metric.Group.values()) chips.add(new Ui.Chip(g.label(), !s.hiddenGroups.contains(g), () -> s.toggle(s.hiddenGroups, g), null));
			return ui.chips(chips, r[0], cy, r[2]) - ui.gap();
		}));
		if (settingsPage == 2) cards.add((in, cx, top, cw) -> ui.card(cx, top, cw, r -> {
			float cy = ui.heading(Icon.BELL, Theme.tint(Metric.Group.MOVEMENT), "In game", r, r[1]);
			cy = ui.toggle("Show a line after each fight", "How your focus went. Example appears now if you are in a world.", s.fightMessage, r[0], cy, r[2], () -> flip(() -> {
				s.fightMessage ^= true;
				if (s.fightMessage) Companion.MESSAGE.preview();
			}));
			cy = ui.toggle("Keep my focus on screen", "A small reminder of your focus while you play.", s.reminder, r[0], cy, r[2], () -> flip(() -> s.reminder ^= true));
			if (s.fightMessage || s.reminder) {
				cy = ui.label("Where the line appears", r[0], cy, r[2]);
				cy = ui.chips(choices(Settings.Corner.values(), a -> a.label, s.corner, a -> s.corner = a), r[0], cy, r[2]);
			}
			if (s.fightMessage) cy = ui.slider("Show it for", s.messageSeconds + " seconds", (s.messageSeconds - 3) / 12f, r[0], cy, r[2], t -> s.messageSeconds = 3 + Math.round(t * 12));
			cy = ui.toggle("Button in PvPInsight", "Adds \"Explain my stats\" to PvPInsight's menu.", s.buttonInPvPInsight, r[0], cy, r[2], () -> flip(() -> s.buttonInPvPInsight ^= true));
			return ui.para("Keys: " + Companion.open.getTranslatedKeyMessage().getString() + " opens this (change it in Options > Controls). Inside: " + CompanionScreen.SEARCH_KEY + " searches, 1 to 5 change page, Tab and Enter work without a mouse, Backspace goes back.", r[0], cy, r[2], Ui.SMALL, false, Theme.subtle());
		}));
		if (settingsPage == 0) cards.add((in, cx, top, cw) -> ui.card(cx, top, cw, r -> {
			float cy = ui.heading(Icon.CALCULATOR, Theme.good(), "Which fights count", r, r[1]);
			cy = ui.body("Used for averages and suggestions. No fight is ever deleted.", r[0], cy, r[2]) + 6;
			cy = ui.label("Look at the newest", r[0], cy, r[2]);
			cy = ui.chips(choices(new Integer[] {10, 20, 50, 1000}, n -> n == 1000 ? "All fights" : n + " fights", s.lookBack, n -> s.lookBack = n), r[0], cy, r[2]);
			cy = ui.label("Skip fights shorter than", r[0], cy, r[2]);
			cy = ui.chips(choices(new Integer[] {0, 5, 10, 20, 30}, n -> n == 0 ? "Skip none" : n + " seconds", s.minSeconds, n -> s.minSeconds = n), r[0], cy, r[2]);
			if (!s.leftOut.isEmpty()) {
				ui.button("Count the " + count(s.leftOut.size(), "fight") + " I left out again", r[0], cy, false, () -> {
					s.leftOut.clear();
					recount();
				});
				cy += 22;
			} else cy -= ui.gap();
			return cy;
		}));
		if (settingsPage == 3) cards.add((in, cx, top, cw) -> ui.card(cx, top, cw, r -> {
			float cy = ui.heading(Icon.BELL, Theme.bad(), "PvPInsight's popups", r, r[1]);
			for (PopupSwitch p : PopupSwitch.values()) {
				boolean hide = s.popups.get(p) == PopupSwitch.Want.HIDE;
				cy = ui.toggle(p.label, p.help, hide, r[0], cy, r[2], () -> flip(() -> s.popups.put(p, hide ? PopupSwitch.Want.SHOW_AGAIN : PopupSwitch.Want.HIDE)));
			}
			return ui.para("Takes effect the next time you start Minecraft.", r[0], cy, r[2], Ui.SMALL, false, Theme.subtle());
		}));
		if (settingsPage == 3) cards.add((in, cx, top, cw) -> ui.card(cx, top, cw, r -> {
			float cy = ui.heading(Icon.EYE, Theme.accent(), "PvPInsight's 3D replay", r, r[1]);
			if (Companion.installed() && !PvpReplay.available()) cy = ui.body("This PvPInsight version's replay wasn't recognised, so these do nothing for now.", r[0], cy, r[2]) + 8;
			cy = ui.toggle("Clean controls", "One clickable bar with your moments on it, instead of PvPInsight's panels.", s.cleanReplay, r[0], cy, r[2], () -> flip(() -> s.cleanReplay ^= true));
			return ui.toggle("Smooth aim", "Keeps your aim every frame while you play, so new fights replay smoothly. Uses up to 200 MB; the oldest is removed first.", s.smoothReplay, r[0], cy, r[2], () -> flip(() -> s.smoothReplay ^= true)) - ui.gap();
		}));
		if (settingsPage == 3) cards.add((in, cx, top, cw) -> ui.card(cx, top, cw, r -> {
			float cy = ui.heading(Icon.HISTORY, Theme.gold(), "Less work while you play", r, r[1]);
			cy = ui.toggle("Don't record 3D replays", "PvPInsight stops saving its 3D replays, which means less work and fewer big files. New fights won't have \"Watch replay\". Statistics and Moments still work.",
					s.noReplays, r[0], cy, r[2], () -> flip(() -> s.noReplays ^= true));
			return ui.para("Takes effect the next time you start Minecraft.", r[0], cy, r[2], Ui.SMALL, false, Theme.subtle());
		}));
		for (var card : cards) y = card.draw(ui, x, y, w);
		if (settingsPage != 0) return y;
		float bx = ui.button("Take the tour", x, y, false, screen::startTour);
		ui.button("Run setup again", bx, y, false, screen::restartSetup);
		return y + 30;
	}

	private <T> List<Ui.Chip> choices(T[] all, Function<T, String> name, T now, Consumer<T> set) {
		var out = new ArrayList<Ui.Chip>();
		for (T t : all) out.add(new Ui.Chip(name.apply(t), t.equals(now), () -> {
			set.accept(t);
			recount();
		}, null));
		return out;
	}

	private void flip(Runnable r) {
		r.run();
		Settings.get().save();
	}

	private void export(List<Fight> fights) {
		Path dir = FabricLoader.getInstance().getGameDir().resolve("pvpinsight-companion");
		String name = "report-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")) + ".md";
		try {
			Files.createDirectories(dir);
			Files.writeString(dir.resolve(name), Report.markdown("My PvP report", fights));
			notice = "Saved as " + name + " in the pvpinsight-companion folder. It contains other players' names, so think before sharing it.";
			Util.getPlatform().openPath(dir);
		} catch (IOException e) {
			Companion.LOGGER.warn("Couldn't save the report", e);
			notice = "The report couldn't be saved: " + e.getMessage();
		}
	}
} 
