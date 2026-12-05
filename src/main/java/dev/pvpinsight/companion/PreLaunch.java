package dev.pvpinsight.companion;

import dev.pvpinsight.companion.logic.PopupSwitch;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Sets PvPInsight's popup switches before it starts. PvPInsight reads its settings once and later saves its own copy
 * over the file, so this is the only moment a change is safe and sticks.
 */
public final class PreLaunch implements PreLaunchEntrypoint {
	private static final String NO_REPLAYS = "pvpinsight.nativeReplay.record";

	@Override
	public void onPreLaunch() {
		Settings s = Settings.get();
		// PvPInsight's own switch. Anything set by hand in the launcher wins.
		if (s.noReplays && System.getProperty(NO_REPLAYS) == null) System.setProperty(NO_REPLAYS, "false");
		if (s.popups.isEmpty()) return;
		if (!FabricLoader.getInstance().isModLoaded("simplecore_fabric_bridge")) return;
		Path file = FabricLoader.getInstance().getConfigDir().resolve("pvpinsight-gui.properties");
		try {
			Properties p = new Properties();
			if (Files.exists(file)) try (var in = Files.newBufferedReader(file)) {
				p.load(in);
			}
			if (PopupSwitch.apply(p, s.popups)) {
				Path tmp = file.resolveSibling(file.getFileName() + ".companion.tmp");
				try (var out = Files.newBufferedWriter(tmp)) {
					p.store(out, "PvPInsight in-game GUI preferences");
				}
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			}
			if (s.popups.values().removeIf(w -> w == PopupSwitch.Want.SHOW_AGAIN)) s.save();
		} catch (IOException | IllegalArgumentException e) {
			LoggerFactory.getLogger("PvPInsight Companion").warn("Couldn't change PvPInsight's popup settings", e);
		}
	}
}
