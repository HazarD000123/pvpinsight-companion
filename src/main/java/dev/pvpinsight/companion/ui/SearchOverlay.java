package dev.pvpinsight.companion.ui;

import dev.pvpinsight.companion.Companion;
import dev.pvpinsight.companion.Settings;
import dev.pvpinsight.companion.logic.Fight;
import dev.pvpinsight.companion.logic.Library;
import dev.pvpinsight.companion.logic.Metric;

import java.util.ArrayList;
import java.util.List;

/** Finds statistics, guides, fights, settings and pages from one box. */
final class SearchOverlay {
	private record Result(String kind, String title, String sub, Runnable open) {}

	private final CompanionScreen screen;
	private final Ui.TextBox box = new Ui.TextBox();
	private List<Result> results = List.of();
	private float[] area = new float[4];

	SearchOverlay(CompanionScreen screen) {
		this.screen = screen;
		box.changed = this::find;
	}

	void open() {
		box.text = "";
		screen.ui.typing = box;
		find();
	}

	boolean keepOpen(float mx, float my) {
		return mx >= area[0] && mx < area[0] + area[2] && my >= area[1] && my < area[1] + area[3];
	}

	void first() {
		if (!results.isEmpty()) results.getFirst().open.run();
	}

	private void find() {
		var out = new ArrayList<Result>();
		String q = box.text.trim();
		if (q.isEmpty()) {
			for (Metric m : Settings.get().recent) out.add(new Result("Recent", m.label, m.simple, () -> screen.go(m)));
			results = out;
			return;
		}
		for (Metric m : Library.metrics(q)) out.add(new Result("Statistic", m.label, m.simple, () -> screen.go(m)));
		// The closest names first.
		out.sort((a, b) -> Boolean.compare(Library.matches(q, b.title), Library.matches(q, a.title)));
		for (var a : Library.articles(q)) out.add(new Result(a.section().equals(Library.TERMS) ? "Word" : "Guide", a.title(), a.summary(), () -> screen.go(a)));
		for (Fight f : Companion.STORE.fights()) {
			if (Library.matches(q, f.opponent(), f.kitLabel())) out.add(new Result("Fight", f.opponent(), f.kitLabel() + ", " + f.outcomeLabel() + ", " + Pages.when(f), () -> screen.go(f)));
		}
		for (var s : CompanionScreen.Section.values()) if (Library.matches(q, s.label, s.tip)) out.add(new Result("Page", s.label, s.tip, () -> screen.go(s)));
		for (String s : Pages.SETTING_NAMES) if (Library.matches(q, s)) out.add(new Result("Setting", s, "", () -> screen.go(CompanionScreen.Section.SETTINGS)));
		results = out;
	}

	void draw(Ui ui, float w, float h) {
		ui.c.rect(0, 0, w, h, 0, 0x99000000);
		float bw = Math.min(420, w - 24), x = (w - bw) / 2, y = Math.min(90, h * 0.14f);
		int fits = Math.max(1, Math.min(9, (int) ((h - y - 60) / 30))), n = Math.min(fits, results.size());
		float bh = 48 + Math.max(1, n) * 30 + 4;
		area = new float[] {x, y, bw, bh};
		ui.c.shadow(x, y, bw, bh, 10);
		ui.c.rect(x, y, bw, bh, 10, Theme.card());
		ui.textBox(box, "Search statistics, fights, guides and settings", x + 10, y + 10, bw - 20);
		float ry = y + 44;
		if (n == 0) ui.line(box.text.isBlank() ? "Type to search." : "Nothing found. Try a shorter word.", x + 14, ry + 13, bw - 28, Ui.BODY, false, Theme.subtle());
		for (int i = 0; i < n; i++) {
			Result r = results.get(i);
			boolean over = ui.hit(x + 6, ry, bw - 12, 28, r.kind + ", " + r.title, r.open);
			if (over || i == 0 && !box.text.isBlank()) ui.c.rect(x + 6, ry, bw - 12, 28, 8, Theme.raised());
			ui.line(r.title, x + 14, ry + 9, bw - 90, Ui.BODY, false, Theme.text());
			ui.line(r.sub, x + 14, ry + 20.5f, bw - 90, 8, false, Theme.subtle());
			ui.right(r.kind, x + bw - 14, ry + 14, 8, false, Theme.subtle());
			ry += 30;
		}
	}
}
