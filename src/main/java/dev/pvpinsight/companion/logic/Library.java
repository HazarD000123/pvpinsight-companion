package dev.pvpinsight.companion.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The guides and the glossary. Statistics explain themselves in {@link Metric}. */
public final class Library {
	public enum Demo { NONE, LUCK, ANGLE, MISSES }

	public record Article(String id, String section, String title, String summary, String body, Demo demo) {}

	public static final String START = "Start here", READING = "Reading your numbers", TERMS = "Glossary";

	public static final List<Article> ALL = List.of(
			new Article("what", START, "What PvPInsight does", "It watches your fights and saves what happened.",
					"While you fight, PvPInsight writes down things your game can see: your swings, which ones hit, where you were looking, and how you moved. When the fight ends it saves everything on your computer.\n\nThe companion reads those saved fights and explains them. It never changes them, never sends them anywhere, and never helps you fight.", Demo.NONE),
			new Article("use", START, "How to improve with it", "One thing at a time works better than ten.",
					"1. Open Home and read the one thing it suggests.\n2. If you agree, make it your focus.\n3. Play normally and think about only that.\n4. After a few fights, Home tells you whether the number really moved.\n\nIf the suggestion doesn't feel right, look at the numbers behind it, or watch the replay in PvPInsight. The numbers can miss things you can see.", Demo.NONE),
			new Article("trust", START, "What the numbers can't know", "Some things are measured, some are guesses, some are missing.",
					"PvPInsight only sees what your game sees. It can't see the other player's mouse or inventory.\n\nA result marked \"inferred\" was worked out from signs instead of seen. A dash means \"not measured\", which is not the same as zero.\n\nText under \"From your fights\" is what your data shows. Text under \"General advice\" is ordinary PvP advice. Your data doesn't prove it.", Demo.NONE),
			new Article("luck", READING, "Is it skill or luck?", "Small numbers jump around by chance.",
					"If you land 6 of 10 swings, your real rate could be almost anything. If you land 600 of 1000, it is close to 60%. The bar below shows the range your true rate is probably in. Drag to add more swings.\n\nThis is why the companion says \"Normal for you\" when a change could just be luck.", Demo.LUCK),
			new Article("angle", READING, "What aim error means", "A player looks smaller from further away.",
					"Aim error is an angle. The same angle matters more at a distance, because the other player fills less of your screen. A player is 0.6 blocks wide. Drag to see how many degrees you can be off to either side and still hit, when aiming level at their middle.", Demo.ANGLE),
			new Article("misses", READING, "Why a swing misses", "Out of reach and off target need different fixes.",
					"PvPInsight sorts misses by cause. Out of reach means no aim could have hit. Off target means you were close enough but your crosshair wasn't on them. Drag to change the mix and see which one to work on.", Demo.MISSES),
			new Article("usual", READING, "What \"your usual\" means", "You are compared with yourself.",
					"There is no official list of good and bad numbers, and they change with kit, ping and opponent. So the companion compares a fight with your other fights, using the same kit when you have at least three of them.\n\nA white mark on a bar is your usual. \"Better\" and \"Worse\" are only shown when chance is an unlikely reason.", Demo.NONE),
			new Article("chart", READING, "How to read the charts", "Each dot is one fight, oldest on the left.",
					"Point at a dot to see which fight it is, and click it to open that fight. The shaded band is the range your average is probably in. Dots jump around, so look at whether many dots in a row sit above or below the band.", Demo.NONE),
			new Article("wtap", TERMS, "W-tap", "Let go of forward and press it again after a hit.", "This resets your sprint so that your next hit pushes the other player back further.", Demo.NONE),
			new Article("stap", TERMS, "S-tap", "Tap backwards after a hit.", "It resets sprint like a W-tap and also steps you out of their range.", Demo.NONE),
			new Article("jumpreset", TERMS, "Jump reset", "Jump just as you are hit.", "It can change how far their hit pushes you. It only counts as clean on the exact tick the push happens.", Demo.NONE),
			new Article("crit", TERMS, "Critical hit", "A stronger hit made while falling.", "You must be falling and not sprinting. A fully charged critical hit does one and a half times the base damage.", Demo.NONE),
			new Article("pcrit", TERMS, "Punish crit", "A crit made while their knockback has you in the air.", "You don't jump for it. Their hit lifts you, and you hit back as you fall.", Demo.NONE),
			new Article("sweep", TERMS, "Sweep hit", "A charged sword swing while on the ground and not sprinting.", "It also hits others close to the target for a little damage.", Demo.NONE),
			new Article("trade", TERMS, "Trade", "When both players hit each other at about the same time.", "Trading is fine when you are ahead. When you are behind it usually keeps you behind.", Demo.NONE),
			new Article("tick", TERMS, "Tick", "The game's smallest step of time: 1/20 of a second.", "20 ticks are one second.", Demo.NONE),
			new Article("pop", TERMS, "Pop", "When a totem of undying saves someone.", "The timeline marks pops with a diamond.", Demo.NONE),
			new Article("cooldown", TERMS, "Attack charge", "How ready your weapon is.", "Swinging before it is full does less damage. Every swing, hit or miss, starts it again.", Demo.NONE),
			new Article("reach", TERMS, "Reach", "How far you can hit: normally 3 blocks in survival.", "It is measured from your eyes to the edge of their hitbox, not to their middle. Some weapons and servers change it.", Demo.NONE),
			new Article("reset", TERMS, "Reset", "Stepping out of a fight to heal and start again.", "It costs a moment but stops a bad exchange from getting worse.", Demo.NONE));

	private Library() {}

	public static Article get(String id) {
		return ALL.stream().filter(a -> a.id.equals(id)).findFirst().orElseThrow();
	}

	/** Every word of the search has to appear somewhere in the text. */
	public static boolean matches(String query, String... texts) {
		String all = String.join(" ", texts).toLowerCase(Locale.ROOT);
		for (String word : query.toLowerCase(Locale.ROOT).trim().split("\\s+")) if (!all.contains(word)) return false;
		return true;
	}

	public static List<Metric> metrics(String query) {
		var out = new ArrayList<Metric>();
		for (Metric m : Metric.values()) if (matches(query, m.label, m.simple, m.group.label(), m.exact)) out.add(m);
		return out;
	}

	public static List<Article> articles(String query) {
		return ALL.stream().filter(a -> matches(query, a.title, a.summary, a.body)).toList();
	}
}
