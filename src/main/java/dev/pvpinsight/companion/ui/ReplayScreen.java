package dev.pvpinsight.companion.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
//#if MC >= 1.21.9
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//#endif
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Frees the mouse for {@link ReplayControls}. Every other key still goes to the replay. */
final class ReplayScreen extends Screen {
	private final Ui ui = new Ui();
	private Ui.Hit dragging;

	ReplayScreen() {
		super(Component.literal("Replay controls"));
		ReplayControls.hidden = ReplayControls.lookAround = false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void tick() {
		if (!ReplayControls.active() || !dev.pvpinsight.companion.Settings.get().cleanReplay) minecraft.setScreen(null);
	}

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		// The replay is the background.
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		if (!ReplayControls.active()) return;
		var win = minecraft.getWindow();
		Canvas c = new Canvas(g, CompanionScreen.scale());
		float px = (float) win.getWidth() / Math.max(1, win.getScreenWidth()), w = win.getWidth() / c.u, h = win.getHeight() / c.u;
		ui.begin(c, (float) minecraft.mouseHandler.xpos() * px / c.u, (float) minecraft.mouseHandler.ypos() * px / c.u);
		ReplayControls.bar(ui, w, h);
		ui.finish(w, h);
		c.end();
	}

	@Override
	//#if MC >= 1.21.9
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		int button = e.button();
	//#else
	public boolean mouseClicked(double ex, double ey, int button) {
	//#endif
		if (button != 0) return false;
		for (int i = ui.live.size() - 1; i >= 0; i--) {
			Ui.Hit hit = ui.live.get(i);
			if (!hit.at(ui.mx, ui.my)) continue;
			if (hit.drag() == null) hit.action().run();
			else {
				dragging = hit;
				drag();
			}
			return true;
		}
		return true;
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
		// Dragging beside the bar turns the free camera. On the bar it waits for the release: a jump back rebuilds the world.
		if (dragging == null && ReplayControls.free() && minecraft.player != null) {
			double k = minecraft.getWindow().getGuiScale();
			minecraft.player.turn(dx * k, dy * k);
		}
		return true;
	}

	@Override
	//#if MC >= 1.21.9
	public boolean mouseReleased(MouseButtonEvent e) {
	//#else
	public boolean mouseReleased(double ex, double ey, int button) {
	//#endif
		if (dragging != null) drag();
		dragging = null;
		return true;
	}

	@Override
	//#if MC >= 1.21.9
	public boolean keyPressed(KeyEvent e) {
		int key = e.key(), scan = e.scancode();
	//#else
	public boolean keyPressed(int key, int scan, int mods) {
	//#endif
		if (key == GLFW.GLFW_KEY_ESCAPE) {
			minecraft.setScreen(new PauseScreen(true));
			return true;
		}
		if (key == GLFW.GLFW_KEY_TAB && !ui.live.isEmpty()) {
			ui.focus = (ui.focus + 1) % ui.live.size();
			minecraft.getNarrator().saySystemNow(ui.live.get(ui.focus).label());
			return true;
		}
		if (key == GLFW.GLFW_KEY_ENTER && ui.focus >= 0 && ui.focus < ui.live.size() && ui.live.get(ui.focus).action() != null) {
			ui.live.get(ui.focus).action().run();
			return true;
		}
		KeyMapping cursor = KeyMapping.get("key.pvpinsight.replay.cursor");
		//#if MC >= 1.21.9
		boolean close = cursor != null && cursor.matches(e);
		InputConstants.Key k = InputConstants.getKey(e);
		//#else
		boolean close = cursor != null && cursor.matches(key, scan);
		InputConstants.Key k = InputConstants.getKey(key, scan);
		//#endif
		if (close) {
			if (ReplayControls.free()) {
				ReplayControls.lookAround = true;
				minecraft.setScreen(null);
			}
			return true;
		}
		KeyMapping.set(k, true);
		KeyMapping.click(k);
		return true;
	}

	@Override
	//#if MC >= 1.21.9
	public boolean keyReleased(KeyEvent e) {
		KeyMapping.set(InputConstants.getKey(e), false);
	//#else
	public boolean keyReleased(int key, int scan, int mods) {
		KeyMapping.set(InputConstants.getKey(key, scan), false);
	//#endif
		return true;
	}

	@Override
	public void removed() {
		KeyMapping.releaseAll();
	}
}
