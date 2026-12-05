package dev.pvpinsight.companion.logic;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;

/** Where the player looked, many times per tick, so a replay can show aim as smooth as it was. */
public final class AimTrack {
	/** Bytes of one sample: tick, part of the tick, yaw, pitch. */
	public static final int SAMPLE = 13;
	/** Further apart than this many ticks, samples are not joined up. */
	private static final double GAP = 3;

	private double[] time = new double[1024];
	private float[] yaw = new float[1024], pitch = new float[1024];
	private int n;

	public static AimTrack read(DataInputStream in) throws IOException {
		var t = new AimTrack();
		try {
			while (true) t.add(in.readInt() + (in.readByte() & 255) / 256.0, in.readFloat(), in.readFloat());
		} catch (EOFException end) {
			// Also how a file cut off by a crash ends: what came before is still good.
			return t;
		}
	}

	public void add(double at, float y, float p) {
		if (n > 0 && at <= time[n - 1] || !Float.isFinite(y) || !Float.isFinite(p)) return;
		if (n == time.length) {
			time = Arrays.copyOf(time, n * 2);
			yaw = Arrays.copyOf(yaw, n * 2);
			pitch = Arrays.copyOf(pitch, n * 2);
		}
		time[n] = at;
		yaw[n] = y;
		pitch[n++] = p;
	}

	/** {yaw, pitch}, or null where nothing was recorded. */
	public float[] at(double t) {
		int i = Arrays.binarySearch(time, 0, n, t);
		if (i >= 0) return new float[] {yaw[i], pitch[i]};
		i = -i - 2;
		if (i < 0 || i + 1 >= n || time[i + 1] - time[i] > GAP) return null;
		float k = (float) ((t - time[i]) / (time[i + 1] - time[i]));
		return new float[] {yaw[i] + turn(yaw[i], yaw[i + 1]) * k, pitch[i] + (pitch[i + 1] - pitch[i]) * k};
	}

	/**
	 * How far this track's ticks are from a replay's, in ticks, or NaN when they don't clearly agree. Nothing is shown from
	 * a track that fails this.
	 *
	 * @param seen rows of {tick, yaw, pitch} as the replay itself shows them
	 */
	public double match(double[][] seen) {
		double best = Double.NaN, least = 2.0, stay = 0;
		for (int i = 1; i < seen.length; i++) stay += Math.abs(turn((float) seen[i - 1][1], (float) seen[i][1]));
		// Standing still looks the same at every offset.
		if (stay < 30) return Double.NaN;
		for (double off = -4; off <= 4; off += 0.125) {
			double sum = 0;
			int got = 0;
			for (double[] s : seen) {
				float[] a = at(s[0] + off);
				if (a == null) continue;
				sum += Math.abs(turn(a[0], (float) s[1])) + Math.abs(a[1] - s[2]);
				got++;
			}
			if (got * 5 >= seen.length * 4 && sum / got < least) {
				least = sum / got;
				best = off;
			}
		}
		return best;
	}

	/** From one yaw to another, the short way round. */
	public static float turn(float from, float to) {
		return ((to - from) % 360 + 540) % 360 - 180;
	}
}
