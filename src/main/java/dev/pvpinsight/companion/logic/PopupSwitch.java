package dev.pvpinsight.companion.logic;

import java.util.Map;
import java.util.Properties;

/** PvPInsight's own popup settings, which its menu does not show. Every other setting is left as it is. */
public enum PopupSwitch {
	RECORDING("recording_in_progress", "Hide the recording popup", "The one that stays up during a fight. Recording itself keeps working."),
	STARTED("notify_fight_started", "Hide \"Fight started\"", "Shown when a fight begins."),
	RESULT("notify_victory_defeat", "Hide \"Victory\" and \"Defeat\"", "Shown when a fight has a result."),
	ENDED("notify_unresolved_end", "Hide \"Fight ended\"", "Shown when a fight ends with no result."),
	ALL("combat_notifications", "Hide all PvPInsight popups", "All of the above at once.");

	/** SHOW_AGAIN is applied once and then forgotten, so PvPInsight's own choice counts again. */
	public enum Want { HIDE, SHOW_AGAIN }

	public final String key, label, help;

	PopupSwitch(String key, String label, String help) {
		this.key = key;
		this.label = label;
		this.help = help;
	}

	/** Returns true when something changed and the file has to be written. */
	public static boolean apply(Properties p, Map<PopupSwitch, Want> wants) {
		boolean changed = false;
		for (var e : wants.entrySet()) {
			String value = Boolean.toString(e.getValue() == Want.SHOW_AGAIN);
			changed |= !value.equals(p.setProperty(e.getKey().key, value));
		}
		return changed;
	}
}
