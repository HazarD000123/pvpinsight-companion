package dev.pvpinsight.companion.ui;

import com.mojang.blaze3d.platform.NativeImage;
import dev.pvpinsight.companion.Companion;
import dev.pvpinsight.companion.Settings;
import dev.pvpinsight.companion.data.FightStore;
import dev.pvpinsight.companion.logic.Fight;
import dev.pvpinsight.companion.logic.FightCard;
import dev.pvpinsight.companion.logic.Moments;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;

/** Makes a fight's card off the game thread, previews it, and saves it. */
final class CardView {
	private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("pvpinsight_companion", "fight_card");
	/** What the picture on screen was made from; anything different means making it again. */
	private record Key(String fight, boolean hide, Settings.Look look, boolean colourSafe) {}

	private Key wanted, ready;
	private byte[] png;
	private boolean failed;
	private String saved;

	float draw(Ui ui, Fight f, FightStore.Detail d, float[] r, float y) {
		Settings s = Settings.get();
		Key key = new Key(f.key(), s.hideNames, s.look, s.colourSafe);
		if (!key.equals(wanted) && !d.loading()) make(f, d, key);
		float w = Math.min(r[2], 420), h = w * FightCard.H / FightCard.W;
		if (failed) y = ui.body("The card couldn't be made. The reason is in logs/latest.log.", r[0], y, r[2]) + 6;
		else {
			if (ui.drawing()) {
				if (key.equals(ready)) ui.c.image(TEXTURE, r[0], y, w, h, FightCard.W, FightCard.H);
				else {
					ui.c.rect(r[0], y, w, h, 8, Theme.track());
					ui.c.text("Making the card...", r[0] + 14, y + h / 2, Ui.BODY, false, Theme.muted());
				}
				ui.c.ring(r[0], y, w, h, 2, 0.6f, Theme.line());
			}
			y += h + 9;
		}
		y = ui.toggle("Hide their name", "Use this if they might not want to be shown.", s.hideNames, r[0], y, r[2], () -> {
			s.hideNames ^= true;
			s.save();
			saved = null;
		}) - 2;
		if (png != null && key.equals(ready)) {
			ui.button("Save picture", r[0], y, true, () -> save(f, s.hideNames));
			y += 22;
		}
		return saved == null ? y : ui.para(saved, r[0], y + 5, r[2], Ui.SMALL, false, Theme.muted());
	}

	/** The picture and its memory are only kept while the companion is open. */
	void close() {
		if (ready != null) Minecraft.getInstance().getTextureManager().release(TEXTURE);
		wanted = ready = null;
		png = null;
	}

	private void make(Fight f, FightStore.Detail d, Key key) {
		wanted = key;
		failed = false;
		saved = null;
		var p = key.look.palette;
		var look = new FightCard.Look(rgb(p.top()), rgb(p.bottom()), rgb(p.glow()), rgb(p.card()), rgb(p.text()), rgb(p.muted()), rgb(p.accent()), rgb(p.deep()), rgb(Theme.good()), rgb(Theme.bad()));
		String best = d.moments().stream().filter(Moments.Moment::good).map(m -> m.title().replace("Your best run: ", "")).findFirst().orElse(null);
		String you = Minecraft.getInstance().getUser().getName(), them = key.hide ? null : f.opponent(), date = Pages.when(f);
		Companion.STORE.run(() -> {
			try {
				byte[] made = FightCard.png(f, d.timeline(), best, you, them, date, look);
				NativeImage image = NativeImage.read(new ByteArrayInputStream(made));
				Minecraft.getInstance().execute(() -> {
					if (!Objects.equals(wanted, key)) {
						image.close();
						return;
					}
					// Registering under the same name lets the old picture go.
					Minecraft.getInstance().getTextureManager().register(TEXTURE, new DynamicTexture(() -> "PvPInsight Companion fight card", image));
					png = made;
					ready = key;
				});
			} catch (IOException | RuntimeException | LinkageError e) {
				// LinkageError: a Java without the drawing parts. The rest of the companion still works.
				Companion.LOGGER.warn("Couldn't make a fight card", e);
				Minecraft.getInstance().execute(() -> failed = Objects.equals(wanted, key));
			}
		});
	}

	private void save(Fight f, boolean hide) {
		Path dir = FabricLoader.getInstance().getGameDir().resolve("pvpinsight-companion");
		String name = FightCard.fileName(f, hide);
		try {
			Files.createDirectories(dir);
			Files.write(dir.resolve(name), png);
			saved = String.format(Locale.ROOT, "Saved as %s in the pvpinsight-companion folder.", name);
			Util.getPlatform().openPath(dir);
		} catch (IOException e) {
			Companion.LOGGER.warn("Couldn't save the card", e);
			saved = "The card couldn't be saved: " + e.getMessage();
		}
	}

	private static int rgb(int argb) {
		return argb & 0xFFFFFF;
	}
}
