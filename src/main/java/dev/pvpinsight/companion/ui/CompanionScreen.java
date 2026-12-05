package dev.pvpinsight.companion.ui;

import dev.pvpinsight.companion.Companion;
import dev.pvpinsight.companion.Settings;
import dev.pvpinsight.companion.logic.Fight;
import dev.pvpinsight.companion.logic.Library;
import dev.pvpinsight.companion.logic.Metric;
import dev.pvpinsight.companion.logic.Scale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
//#if MC >= 1.21.9
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//#endif
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.List;

/** The companion's window: navigation, scrolling, input, and whichever page is open. */
public final class CompanionScreen extends Screen {
	public enum Section { HOME("Home", "What to work on next", Icon.HOUSE), FIGHTS("Fights", "Every fight, with search", Icon.SWORDS), PROGRESS("Progress", "Changes over time", Icon.TRENDING),
		LEARN("Learn", "What everything means", Icon.BOOK), SETTINGS("Settings", "Make it yours", Icon.SETTINGS);
		final String label, tip;
		final Icon icon;
		Section(String label, String tip, Icon icon) {
			this.label = label;
			this.icon = icon;
			this.tip = tip;
		}
	}

	/** Where we are. Only the part that fits the section is set. */
	public record Place(Section section, Fight fight, Metric metric, Library.Article article, Compare compare) {
		static Place of(Section s) { return new Place(s, null, null, null, null); }

		boolean root() { return fight == null && metric == null && article == null && compare == null; }
	}

	public record Compare(String nameA, List<Fight> a, String nameB, List<Fight> b) {}

	private static final String[][] TOUR = {
			{"Home", "Start here. It shows your last fight and the one thing most worth working on."},
			{"Fights", "Every fight PvPInsight saved. Open one to see what stood out."},
			{"Progress", "See whether a number is really changing, or just jumping around."},
			{"Learn", "Every statistic in plain words. You can also click any statistic to find out what it means."},
			{"Settings", "Show more or less detail, change the size, or hide what you don't use."}};

	static final String SEARCH_KEY = net.minecraft.util.Util.getPlatform() == net.minecraft.util.Util.OS.OSX ? "Cmd F" : "Ctrl F";
	private final Screen parent;
	final Ui ui = new Ui();
	final Pages pages = new Pages(this);
	private final SetupPage setup = new SetupPage(this);
	private final SearchOverlay search = new SearchOverlay(this);
	private final ArrayDeque<Place> back = new ArrayDeque<>();
	private Place place = Place.of(Section.HOME);
	private float scroll, scrollTo, contentH, viewH;
	private Ui.Hit dragging;
	private float u = 1, wx, wy, ww, wh;
	private final long createdAt = System.currentTimeMillis();
	private long openedAt = System.currentTimeMillis();
	private int tour = -1;
	private boolean started;
	boolean searching;

	public CompanionScreen(Screen parent) {
		super(Component.literal("PvPInsight Companion"));
		this.parent = parent;
	}

	/** Pixels per layout unit, worked out again whenever the window or a setting changes. */
	public static float scale() {
		var w = Minecraft.getInstance().getWindow();
		float dpr = w.getScreenWidth() > 0 ? (float) w.getWidth() / w.getScreenWidth() : 1;
		return Scale.pick(w.getWidth(), w.getHeight(), dpr, w.getGuiScale(), w.calculateScale(0, false), Settings.get().size / 100f);
	}

	@Override
	protected void init() {
		Ui.forget();
		Companion.STORE.refresh();
		if (started) return;
		started = true;
		Settings.Start start = Settings.get().start;
		if (start == Settings.Start.LAST_FIGHT) Companion.STORE.fights().stream().filter(Fight::substantial).findFirst().ifPresent(f -> show(new Place(Section.FIGHTS, f, null, null, null)));
		else show(Place.of(Section.valueOf(start.name())));
	}

	@Override
	public void removed() {
		pages.card.close();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}

	// ---- moving around ----

	public void go(Place p) {
		if (p.equals(place)) return;
		back.push(place);
		if (back.size() > 30) back.removeLast();
		show(p);
	}

	public void go(Section s) {
		pages.leavePicking();
		go(Place.of(s));
	}

	public void go(Fight f) {
		go(new Place(Section.FIGHTS, f, null, null, null));
	}

	public void go(Metric m) {
		Settings.get().viewed(m);
		go(new Place(Section.LEARN, null, m, null, null));
	}

	public void go(Library.Article a) {
		go(new Place(Section.LEARN, null, null, a, null));
	}

	public void go(Compare c) {
		go(new Place(Section.PROGRESS, null, null, null, c));
	}

	public void goBack() {
		if (!back.isEmpty()) show(back.pop());
	}

	private void show(Place p) {
		place = p;
		scroll = scrollTo = 0;
		ui.focus = -1;
		ui.typing = null;
		searching = false;
		openedAt = System.currentTimeMillis();
	}

	void scrollTop() {
		scroll = scrollTo = 0;
		openedAt = System.currentTimeMillis();
	}

	void openSearch() {
		searching = true;
		ui.focus = -1;
		search.open();
	}

	void startTour() {
		show(Place.of(Section.HOME));
		tour = 0;
	}

	void restartSetup() {
		setup.restart();
		Settings.get().setupDone = false;
	}

	// ---- drawing ----

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		// The companion draws its own.
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		var win = minecraft.getWindow();
		u = scale();
		float w = win.getWidth() / u, h = win.getHeight() / u;
		Canvas c = new Canvas(g, u);
		var mouse = minecraft.mouseHandler;
		float px = (float) win.getWidth() / Math.max(1, win.getScreenWidth());
		ui.openedAt = openedAt;
		ui.pressed = mouse.isLeftPressed();
		ui.begin(c, (float) mouse.xpos() * px / u, (float) mouse.ypos() * px / u);
		ui.blocked = searching || tour >= 0;
		boolean wide = w >= 560 && h >= 260;
		// A window in the middle, with the game dimmed around it. Small screens use all of it.
		wx = wide ? Math.max(14, (w - 860) / 2) : 0;
		wy = wide ? Math.max(12, (h - 560) / 2) : 0;
		ww = w - 2 * wx;
		wh = h - 2 * wy;
		// The window rises into place when it opens.
		float rise = Settings.get().reducedMotion ? 0 : 1 - Math.min(1, (System.currentTimeMillis() - createdAt) / 220f);
		wy += rise * rise * 12;
		c.rect(0, 0, w, h, 0, 0x73000000);
		if (wide) c.shadow(wx, wy, ww, wh, 14);
		c.rect(wx, wy, ww, wh, wide ? 14 : 0, Theme.top(), Theme.bottom());
		// A hint of light, kept well inside the corners.
		c.clip(wx + 8, wy + 8, ww - 16, wh - 16);
		c.glow(wx + ww * 0.62f, wy + wh * 0.2f, ww * 0.34f, wh * 0.5f, Paint.alpha(Theme.glow(), 0.055f));
		c.unclip();
		if (!Settings.get().setupDone) {
			ui.blocked = false;
			float cw = Math.min(440, ww - 32);
			scrolled(wx + (ww - cw) / 2, wy + 4, cw, wh - 8, setup::draw);
		} else if (wide) {
			float nav = 126, head = 44, foot = 24;
			c.clip(wx, wy, nav, wh);
			c.rect(wx, wy, nav + 30, wh, 14, Theme.nav());
			c.unclip();
			ui.logo(wx + nav / 2 - 13, wy + 16, 26);
			c.rect(wx + nav, wy, 0.5f, wh, 0, Theme.line());
			c.rect(wx + nav, wy + head, ww - nav, 0.5f, 0, Theme.line());
			c.rect(wx + nav, wy + wh - foot, ww - nav, 0.5f, 0, Theme.line());
			float ny = wy + 64 + ui.ease("nav", place.section.ordinal() * 36, 16);
			c.rect(wx + 11, ny, nav - 22, 30, 8, Theme.raised());
			float y = wy + 64;
			for (Section s : Section.values()) {
				nav(s, wx + 11, y, nav - 22, 30, false);
				y += 36;
			}
			if (wh > 320) navExtras(wx + 11, wy + wh - 62, nav - 22);
			header(wx + nav + 26, wy, ww - nav - 50, head);
			footer(wx + nav + 26, wy + wh - foot, ww - nav - 50, foot);
			scrolled(wx + nav + 26, wy + head + 1, ww - nav - 52, wh - head - foot - 1, this::page);
		} else {
			float each = (w - 12) / 5;
			float x = 6;
			c.rect(0, h - 32, w, 32, 0, Theme.nav());
			c.rect(ui.ease("navx", 7 + place.section.ordinal() * each, 16), h - 29, each - 2, 26, 8, Theme.raised());
			for (Section s : Section.values()) {
				nav(s, x + 1, h - 29, each - 2, 26, true);
				x += each;
			}
			header(14, 0, w - 28, 30);
			scrolled(12, 30, w - 28, h - 63, this::page);
		}
		if (tour >= 0) drawTour(w, h);
		ui.blocked = false;
		if (searching) search.draw(ui, w, h);
		ui.finish(w, h);
		c.end();
	}

	private void header(float x, float y, float w, float h) {
		float tx = x;
		if (!place.root()) {
			boolean over = ui.hit(x - 5, y + h / 2 - 10, 20, 20, "Back", this::goBack);
			if (over) ui.c.rect(x - 5, y + h / 2 - 10, 20, 20, 6, Theme.raised());
			ui.c.icon(Icon.ARROW_LEFT, x + 5, y + h / 2, 11, over ? Theme.text() : Theme.muted());
			tx += 22;
		}
		ui.line(pages.titleOf(place), tx, y + h / 2, w - 60, 13, false, Theme.text());
		boolean over = ui.hit(x + w - 14, y + h / 2 - 10, 20, 20, "Close", this::onClose);
		if (over) ui.c.rect(x + w - 14, y + h / 2 - 10, 20, 20, 6, Theme.raised());
		float cx = x + w - 4, cy = y + h / 2;
		int col = over ? Theme.text() : Theme.subtle();
		ui.c.line(cx - 3.2f, cy - 3.2f, cx + 3.2f, cy + 3.2f, 1, col);
		ui.c.line(cx - 3.2f, cy + 3.2f, cx + 3.2f, cy - 3.2f, 1, col);
	}

	private void footer(float x, float y, float w, float h) {
		int n = Companion.STORE.fights().size();
		ui.c.dot(x + 2, y + h / 2, 1.8f, Theme.accent());
		ui.c.text(n + (n == 1 ? " fight saved" : " fights saved"), x + 9, y + h / 2, 8, false, Theme.muted());
		ui.right(Companion.installed() ? "PvPInsight is installed" : "PvPInsight isn't installed", x + w, y + h / 2, 8, false, Theme.subtle());
	}

	private void nav(Section s, float x, float y, float w, float h, boolean small) {
		boolean on = place.section == s, lit = tour >= 0 && TOUR[tour][0].equals(s.label);
		boolean over = ui.hit(x, y, w, h, s.label, () -> go(s));
		float warm = ui.ease("nav" + s, over && !on ? 1 : 0, 14);
		if (warm > 0.01f) ui.c.rect(x, y, w, h, 8, Paint.alpha(0x0EFFFFFF, warm));
		if (lit) ui.c.ring(x, y, w, h, 8, 1, Theme.accent());
		int col = on || lit ? Theme.text() : Theme.muted();
		if (small) {
			float tw = ui.c.width(s.label, Ui.SMALL, false);
			boolean room = tw + 16 < w;
			if (room) ui.c.icon(s.icon, x + (w - tw) / 2 - 7, y + h / 2, 10, col);
			ui.c.text(s.label, x + (w - tw) / 2 + (room ? 4 : 0), y + h / 2, Ui.SMALL, false, col);
		} else {
			ui.c.icon(s.icon, x + 15, y + h / 2, 12, col);
			ui.c.text(s.label, x + 28, y + h / 2, Ui.BODY, false, col);
			ui.tip(x, y, w, h, s.tip);
		}
	}

	private void navExtras(float x, float y, float w) {
		extra(Icon.SEARCH, "Search", SEARCH_KEY, x, y, w, this::openSearch);
		if (Companion.installed()) extra(Icon.EXTERNAL, "Open PvPInsight", "", x, y + 25, w, () -> {
			if (!Companion.openPvPInsight()) pages.notice = "PvPInsight's menu key isn't set. Set it in Options > Controls.";
		});
	}

	private void extra(Icon icon, String s, String key, float x, float y, float w, Runnable r) {
		boolean over = ui.hit(x, y, w, 22, s, r);
		if (over) ui.c.rect(x, y, w, 22, 7, 0x0EFFFFFF);
		ui.c.icon(icon, x + 11, y + 11, 10, over ? Theme.text() : Theme.subtle());
		ui.c.text(s, x + 20, y + 11, Ui.SMALL, false, over ? Theme.text() : Theme.subtle());
		ui.right(key, x + w - 6, y + 11, 8, false, Theme.subtle());
	}

	interface Content { float draw(Ui ui, float x, float y, float w); }

	private float page(Ui ui, float x, float y, float w) {
		return pages.draw(place, ui, x, y, w);
	}

	private void scrolled(float x, float y, float w, float h, Content content) {
		viewH = h;
		scrollTo = Math.max(0, Math.min(scrollTo, Math.max(0, contentH - h)));
		scroll = Settings.get().reducedMotion ? scrollTo : scroll + (scrollTo - scroll) * 0.35f;
		if (Math.abs(scroll - scrollTo) < 0.5f) scroll = scrollTo;
		ui.c.clip(x - 6, y, w + 18, h);
		ui.clip = new float[] {x - 6, y, w + 18, h};
		float end = content.draw(ui, x, y + 18 - scroll, w);
		contentH = end - y + scroll + 10;
		ui.clip = null;
		// Content fades out at the edges instead of being cut off.
		if (scroll > 1) ui.c.rect(x - 6, y, w + 18, 14, 0, Theme.top(), Theme.top() & 0xFFFFFF);
		if (contentH - h - scroll > 1) ui.c.rect(x - 6, y + h - 16, w + 18, 16, 0, Theme.bottom() & 0xFFFFFF, Theme.bottom());
		ui.c.unclip();
		if (contentH > h + 1) {
			float bar = Math.max(20, h * h / contentH);
			ui.c.rect(x + w + 6, y + 3 + (h - 6 - bar) * (scroll / (contentH - h)), 2, bar, 1, Paint.alpha(Theme.text(), ui.ease("bar", ui.hover(x, y, w + 24, h) && Math.abs(scroll - scrollTo) > 0.5f || ui.hover(x + w, y, 24, h) ? 0.5f : 0.16f, 6)));
		}
	}

	private void drawTour(float w, float h) {
		ui.blocked = false;
		float bw = Math.min(260, w - 24), x = wx > 0 ? wx + 136 : 12, y = wx > 0 ? wy + 60 + tour * 36 : h - 40 - 112;
		List<String> lines = ui.wrap(TOUR[tour][1], Ui.BODY, false, bw - 28);
		float bh = 70 + lines.size() * 15;
		y = Math.min(y, h - bh - 10);
		ui.c.shadow(x, y, bw, bh, 12);
		ui.c.rect(x, y, bw, bh, 10, Theme.raised());
		ui.c.text(TOUR[tour][0], x + 14, y + 17, Ui.TITLE, false, Theme.text());
		ui.right((tour + 1) + " of " + TOUR.length, x + bw - 14, y + 17, Ui.SMALL, false, Theme.subtle());
		ui.para(TOUR[tour][1], x + 14, y + 29, bw - 28, Ui.BODY, false, Theme.muted());
		boolean last = tour == TOUR.length - 1;
		float bx = ui.button(last ? "Done" : "Next", x + 14, y + bh - 31, true, () -> {
			if (last) endTour();
			else tour++;
		});
		if (!last) ui.button("Skip", bx, y + bh - 31, false, this::endTour);
	}

	private void endTour() {
		tour = -1;
		Settings.get().tourDone = true;
		Settings.get().save();
	}

	// ---- input ----

	@Override
	//#if MC >= 1.21.9
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		int button = e.button();
	//#else
	public boolean mouseClicked(double ex, double ey, int button) {
	//#endif
		if (button == GLFW.GLFW_MOUSE_BUTTON_4) {
			goBack();
			return true;
		}
		if (button != 0) return false;
		ui.focus = -1;
		ui.typing = null;
		for (int i = ui.live.size() - 1; i >= 0; i--) {
			Ui.Hit hit = ui.live.get(i);
			if (!hit.at(ui.mx, ui.my)) continue;
			if (hit.drag() != null) {
				dragging = hit;
				drag();
			} else {
				click();
				hit.action().run();
			}
			return true;
		}
		if (searching) searching = search.keepOpen(ui.mx, ui.my);
		return true;
	}

	private void click() {
		if (Settings.get().sounds) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.25f, 0.12f));
	}

	private void drag() {
		dragging.drag().to(Math.max(0, Math.min(1, (ui.mx - dragging.x()) / dragging.w())));
	}

	@Override
	//#if MC >= 1.21.9
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
	//#else
	public boolean mouseDragged(double ex, double ey, int button, double dx, double dy) {
	//#endif
		if (dragging == null) return false;
		drag();
		return true;
	}

	@Override
	//#if MC >= 1.21.9
	public boolean mouseReleased(MouseButtonEvent e) {
	//#else
	public boolean mouseReleased(double ex, double ey, int button) {
	//#endif
		if (dragging != null) Settings.get().save();
		dragging = null;
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double h, double v) {
		if (!searching && tour < 0) scrollTo -= (float) v * 36;
		return true;
	}

	@Override
	//#if MC >= 1.21.9
	public boolean keyPressed(KeyEvent e) {
	//#else
	public boolean keyPressed(int key, int scan, int mods) {
	//#endif
		//#if MC >= 1.21.9
		int key = e.key();
		boolean ctrl = net.minecraft.util.Util.getPlatform() == net.minecraft.util.Util.OS.OSX ? (e.modifiers() & GLFW.GLFW_MOD_SUPER) != 0 : e.hasControlDown(), shift = e.hasShiftDown(), same = Companion.open.matches(e);
		//#else
		boolean ctrl = hasControlDown(), shift = hasShiftDown(), same = Companion.open.matches(key, scan);
		//#endif
		if (key == GLFW.GLFW_KEY_ESCAPE) {
			if (searching) searching = false;
			else if (tour >= 0) endTour();
			else if (Settings.get().setupDone && !place.root()) goBack();
			else onClose();
			return true;
		}
		if (key == GLFW.GLFW_KEY_F && ctrl && Settings.get().setupDone && tour < 0) {
			openSearch();
			return true;
		}
		if (key == GLFW.GLFW_KEY_TAB && !ui.live.isEmpty()) {
			int n = ui.live.size();
			ui.focus = ui.focus < 0 ? (shift ? n - 1 : 0) : Math.floorMod(ui.focus + (shift ? -1 : 1), n);
			Ui.Hit hit = ui.live.get(ui.focus);
			if (hit.clip() != null) {
				if (hit.y() < hit.clip()[1] + 8) scrollTo -= hit.clip()[1] + 8 - hit.y();
				else if (hit.y() + hit.h() > hit.clip()[1] + viewH - 8) scrollTo += hit.y() + hit.h() - hit.clip()[1] - viewH + 8;
			}
			ui.typing = null;
			minecraft.getNarrator().saySystemNow(hit.label());
			return true;
		}
		if (ui.typing != null) {
			String t = ui.typing.text;
			if (key == GLFW.GLFW_KEY_BACKSPACE) {
				if (!t.isEmpty()) ui.typing.text = ctrl ? "" : t.substring(0, t.offsetByCodePoints(t.length(), -1));
				ui.typing.changed.run();
				return true;
			}
			if (key == GLFW.GLFW_KEY_V && ctrl) {
				type(minecraft.keyboardHandler.getClipboard().replaceAll("\\p{Cntrl}", " "));
				return true;
			}
			if (key == GLFW.GLFW_KEY_ENTER) {
				if (searching) search.first();
				return true;
			}
			return true;
		}
		if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE) && ui.focus >= 0 && ui.focus < ui.live.size()) {
			Runnable r = ui.live.get(ui.focus).action();
			if (r != null) {
				click();
				r.run();
			}
			return true;
		}
		if ((key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) && ui.focus >= 0 && ui.focus < ui.live.size() && ui.live.get(ui.focus).drag() != null) {
			pages.nudge(ui.live.get(ui.focus), key == GLFW.GLFW_KEY_RIGHT ? 1 : -1);
			return true;
		}
		switch (key) {
			case GLFW.GLFW_KEY_DOWN -> scrollTo += 30;
			case GLFW.GLFW_KEY_UP -> scrollTo -= 30;
			case GLFW.GLFW_KEY_PAGE_DOWN -> scrollTo += viewH * 0.8f;
			case GLFW.GLFW_KEY_PAGE_UP -> scrollTo -= viewH * 0.8f;
			case GLFW.GLFW_KEY_HOME -> scrollTo = 0;
			case GLFW.GLFW_KEY_END -> scrollTo = contentH;
			case GLFW.GLFW_KEY_BACKSPACE -> goBack();
			default -> {
				if (same) {
					onClose();
					return true;
				}
				if (Settings.get().setupDone && tour < 0 && key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_5) go(Section.values()[key - GLFW.GLFW_KEY_1]);
				else return false;
			}
		}
		return true;
	}

	@Override
	//#if MC >= 1.21.9
	public boolean charTyped(CharacterEvent e) {
	//#else
	public boolean charTyped(char ch, int mods) {
	//#endif
		//#if MC >= 26.1
		boolean ok = net.minecraft.util.StringUtil.isAllowedChatCharacter(e.codepoint());
		String s = e.codepointAsString();
		//#elif MC >= 1.21.9
		boolean ok = e.isAllowedChatCharacter();
		String s = e.codepointAsString();
		//#else
		boolean ok = net.minecraft.util.StringUtil.isAllowedChatCharacter(ch);
		String s = String.valueOf(ch);
		//#endif
		if (ui.typing == null || !ok) return false;
		type(s);
		return true;
	}

	private void type(String s) {
		String t = ui.typing.text + s;
		ui.typing.text = t.length() > 60 ? t.substring(0, 60) : t;
		ui.typing.changed.run();
	}

}
