package dev.pvpinsight.companion.ui;

import dev.pvpinsight.companion.Companion;
import dev.pvpinsight.companion.Settings;

import java.util.List;

/** First start: what this is, how much to show, how big, and whether PvPInsight is there. */
final class SetupPage {
	private final CompanionScreen screen;
	private int step;

	SetupPage(CompanionScreen screen) {
		this.screen = screen;
	}

	void restart() {
		step = 0;
	}

	float draw(Ui ui, float x, float y, float w) {
		Settings s = Settings.get();
		y += 10;
		for (int i = 0; i < 4; i++) ui.c.rect(x + i * 22, y, 18, 3, 1.5f, i <= step ? Theme.accent() : Theme.track());
		y += 20;
		switch (step) {
			case 0 -> {
				ui.logo(x, y, 44);
				y += 56;
				y = ui.hero("Understand your fights", "PvPInsight records what happens when you fight. This companion explains it in plain words and helps you pick one thing to practise.", x, y, w);
				y = ui.card(x, y, w, r -> {
					float cy = ui.title("What it does", r[0], r[1], r[2]);
					return ui.body("Shows the most important thing first. You can always open more detail.\nCompares you with your own fights, never with made-up scores.\nOnly reads your saved fights. It never changes them or sends them anywhere.", r[0], cy, r[2]);
				});
				if (!Companion.installed()) y = ui.card(x, y, w, r -> {
					float cy = ui.title("PvPInsight isn't installed", r[0], r[1], r[2]);
					return ui.body("You can look around, but there will be no new fights until you add PvPInsight.", r[0], cy, r[2]);
				});
			}
			case 1 -> {
				y = ui.hero("How much do you want to see?", "You can change this at any time.", x, y, w);
				for (var l : Settings.Level.values()) {
					String[] t = LEVELS[l.ordinal()];
					boolean on = s.level == l;
					float top = y;
					y = ui.card(x, y, w, t[0] + (on ? ", selected" : ""), () -> {
						s.level = l;
						s.save();
					}, r -> ui.body(t[1], r[0], ui.title(t[0], r[0], r[1], r[2]), r[2]));
					if (on) ui.c.ring(x, top, w, y - top - ui.gap(), 9, 1f, Theme.accent());
				}
			}
			case 2 -> {
				y = ui.hero("Make it comfortable", "The size was picked for your screen. Change anything that doesn't feel right.", x, y, w);
				y = Pages.sizeSlider(ui, x, y, w);
				y = Pages.looks(ui, x, y, w);
				y = ui.toggle("Less motion", "No sliding or smooth scrolling.", s.reducedMotion, x, y, w, () -> {
					s.reducedMotion ^= true;
					s.save();
				});
				y = ui.toggle("Stronger contrast", "Brighter text and outlines.", s.highContrast, x, y, w, () -> {
					s.highContrast ^= true;
					s.save();
				});
				y = ui.toggle("Blue and orange", "Instead of green and red.", s.colourSafe, x, y, w, () -> {
					s.colourSafe ^= true;
					s.save();
				});
			}
			default -> {
				y = ui.hero("You're ready", "Press " + Companion.open.getTranslatedKeyMessage().getString() + " in game to open this. You can change the key in Options > Controls.", x, y, w);
				y = ui.toggle("Show a line after each fight", "How your focus went. It stays a few seconds in a corner.", s.fightMessage, x, y, w, () -> {
					s.fightMessage ^= true;
					s.save();
				});
			}
		}
		float bx = x;
		if (step > 0) bx = ui.button("Back", bx, y, false, () -> step--);
		if (step < 3) {
			bx = ui.button("Next", bx, y, true, () -> step++);
			if (step == 0) ui.button("Skip setup", bx, y, false, () -> finish(false));
		} else {
			bx = ui.button("Show me around", bx, y, true, () -> finish(true));
			ui.button("Start", bx, y, false, () -> finish(false));
		}
		return y + 30;
	}

	static final String[][] LEVELS = {
			{"Simple", "The main point of each fight, in plain words."},
			{"Standard", "Plain words plus the numbers behind them."},
			{"Detailed", "Every number, how it is worked out, and how sure it is."}};

	private void finish(boolean tour) {
		Settings.get().setupDone = true;
		Settings.get().save();
		if (tour) screen.startTour();
	}
}
