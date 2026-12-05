package dev.pvpinsight.companion.logic;

import java.util.Locale;

/** Every statistic the companion explains: what it is, why it matters and how to work on it. */
public enum Metric {
	LANDED("Swings landed", Group.OFFENCE, Unit.PERCENT, Better.HIGHER,
			"How many of your swings hit.",
			"Confirmed hits ÷ swings PvPInsight counted in the fight. A hit is one your client saw confirmed. It is not proof of damage.",
			"Every swing that misses resets your attack charge, which gives the other player a free moment.",
			"Swing a little later and only when they are clearly in range. One clean hit beats three rushed ones.", true),
	AIM("Aim on target", Group.AIM, Unit.PERCENT, Better.HIGHER,
			"How often your crosshair was on them when you swung.",
			"Swings where your look ray met the target's hitbox ÷ swings where that could be judged.",
			"It separates aim from distance. High aim with few landed swings means distance or timing is the problem.",
			"Keep your crosshair at chest height and move your feet to help your aim, not just your mouse.", true),
	CENTER_ERROR("Aim distance from centre", Group.AIM, Unit.DEGREES, Better.LOWER,
			"How far your crosshair was from the middle of them, on average.",
			"Mean angle between your look and the target's centre, over your swings. Closer fights give bigger angles for the same miss.",
			"Aiming near the middle leaves room for error when they move.",
			"Track the middle of their body between swings instead of snapping back just before you click.", false),
	REACH_MISS("Swings out of reach", Group.SPACING, Unit.PERCENT, Better.LOWER,
			"How many swings you made too far away to hit.",
			"Swings beyond reach ÷ swings PvPInsight counted in the fight.",
			"These can never hit, however good your aim is.",
			"Wait for one step more before you swing. Let them walk into your range.", true),
	SPACING("Attack distance", Group.SPACING, Unit.METRES, Better.NEITHER,
			"How far apart you were when you attacked.",
			"Mean distance between both players' feet at attacks that counted. It is not your reach.",
			"It shows the range you like to fight at. No single number is right for everyone.",
			"Compare the fights you won and lost before changing it.", false),
	CRITS("Critical hits", Group.OFFENCE, Unit.PERCENT, Better.NEITHER,
			"How many of your hits were critical hits.",
			"Hits that met critical conditions at your client ÷ confirmed hits.",
			"Crits do more damage but need you to be falling and not sprinting, so they trade away knockback.",
			"Use them when the other player can't easily hit you back. More is not always better.", true),
	SPRINT_HITS("Sprint hits", Group.OFFENCE, Unit.PERCENT, Better.NEITHER,
			"How many of your hits were made while sprinting.",
			"Sprint hits ÷ confirmed hits.",
			"Sprint hits push the other player further, which helps you keep control.",
			"Mix them with crits: sprint hits to make space, crits to deal damage.", true),
	SPRINT_RESTORE("Sprint restored", Group.MOVEMENT, Unit.PERCENT, Better.HIGHER,
			"After losing sprint, how often you had it back before your next swing.",
			"Sprint restored before next attack ÷ recorded sprint drops. It is not time spent sprinting.",
			"You need sprint back for the next hit to push them.",
			"After a hit, let go of forward for a moment, then press it again before the next swing.", false),
	W_TAP("Clean W-taps", Group.MOVEMENT, Unit.PERCENT, Better.HIGHER,
			"How often a W-tap fully worked.",
			"Clean W-tap sequences ÷ W-tap attempts: sprint dropped, then restored before the next attack, with no wall in the way.",
			"A clean W-tap gives your next hit full knockback.",
			"Tap right after the hit lands. Too early or too late and sprint won't be back in time.", false),
	S_TAP("Clean S-taps", Group.MOVEMENT, Unit.PERCENT, Better.HIGHER,
			"How often an S-tap fully worked.",
			"Clean S-tap sequences ÷ S-tap attempts.",
			"It resets sprint and also steps you back out of their range.",
			"Tap back briefly after your hit. Holding it makes you lose ground.", false),
	JUMP_RESET("Clean jump resets", Group.MOVEMENT, Unit.PERCENT, Better.NEITHER,
			"How many of your jumps were clean jump resets.",
			"Clean resets ÷ all accepted jumps in the fight. Ordinary jumps count too, so this is always low and is not a success rate.",
			"Jumping on the same tick as their knockback can change how far you are pushed.",
			"Look at the change over time, not the size of the number. Jumping less also raises it.", false),
	HIT_SHARE("Share of hits", Group.OUTCOME, Unit.PERCENT, Better.HIGHER,
			"Of all the hits in the fight, how many were yours.",
			"Your confirmed hits ÷ (your hits + their hits on you). Hits, not damage.",
			"Above 50% means you hit them more often than they hit you.",
			"After two hits against you, step out and reset instead of trading.", true),
	FIRST_HIT("Got the first hit", Group.OUTCOME, Unit.PERCENT, Better.HIGHER,
			"How often you hit first.",
			"Fights where PvPInsight saw your hit come first ÷ fights where it could tell. Your hit counts once the server confirms it, so very close calls lean towards the other player.",
			"The first hit pushes them away and lets you set the pace.",
			"Let them start their approach, then swing just as they enter your range.", true);

	public enum Group { OUTCOME, OFFENCE, AIM, SPACING, MOVEMENT;
		public String label() {
			return switch (this) {
				case OUTCOME -> "The fight";
				case OFFENCE -> "Hitting";
				case AIM -> "Aim";
				case SPACING -> "Distance";
				case MOVEMENT -> "Movement";
			};
		}
	}

	public enum Unit { PERCENT, DEGREES, METRES }

	public enum Better { HIGHER, LOWER, NEITHER }

	public final String label, simple, exact, why, advice;
	public final Group group;
	public final Unit unit;
	public final Better better;
	/** True when PvPInsight's summary has the counts behind the rate, so fights can be pooled and chance judged. */
	public final boolean counted;

	Metric(String label, Group group, Unit unit, Better better, String simple, String exact, String why, String advice, boolean counted) {
		this.label = label;
		this.group = group;
		this.unit = unit;
		this.better = better;
		this.simple = simple;
		this.exact = exact;
		this.why = why;
		this.advice = advice;
		this.counted = counted;
	}

	public String format(double v) {
		return switch (unit) {
			case PERCENT -> String.format(Locale.ROOT, "%.0f%%", v);
			case DEGREES -> String.format(Locale.ROOT, "%.1f°", v);
			case METRES -> String.format(Locale.ROOT, "%.2f m", v);
		};
	}
}
