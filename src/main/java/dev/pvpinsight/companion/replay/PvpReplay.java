package dev.pvpinsight.companion.replay;

import com.google.gson.JsonObject;
import dev.pvpinsight.companion.Companion;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Reads and steers PvPInsight's 3D replay. Its names are scrambled differently in every release, so each piece is
 * recognised by its shape. Unless every piece has exactly one match, the replay extras stay off and nothing else changes.
 */
public final class PvpReplay {
	private record Found(String name, ClassNode node, String raw) {}

	private static volatile boolean ready;
	private static volatile String controllerName;
	private static Class<?> cursor;
	private static Method session, recordingId, seek, pause, setSpeed, launch, start, end;
	private static Field clock, tick, paused, speed, mode, manifest;
	private static float[] speeds;

	private PvpReplay() {}

	/** Looks for the pieces; call off the game thread. */
	public static void find() {
		var mod = FabricLoader.getInstance().getModContainer(Companion.PVPINSIGHT);
		if (mod.isEmpty()) return;
		try {
			var all = new ArrayList<Found>();
			for (Path root : mod.get().getRootPaths()) {
				Path dir = root.resolve("com/simplecore");
				if (!Files.isDirectory(dir)) continue;
				try (var files = Files.walk(dir)) {
					for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".class"))::iterator) {
						byte[] bytes = Files.readAllBytes(p);
						var node = new ClassNode();
						new ClassReader(bytes).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
						all.add(new Found(node.name.replace('/', '.'), node, new String(bytes, StandardCharsets.ISO_8859_1)));
					}
				}
			}
			Found c = one(all, "clock", f -> has(f, "<init>", "(JJ)V") && has(f, "startTick", "()J") && has(f, "endTick", "()J")
					&& f.node.fields.stream().anyMatch(x -> x.desc.equals("[F")) && f.node.fields.stream().filter(x -> x.desc.equals("D")).count() == 1);
			Found s = one(all, "session", f -> has(f, "recordingId", "()Ljava/lang/String;") && f.node.fields.stream().anyMatch(x -> x.desc.equals("L" + c.node.name + ";"))
					&& f.node.methods.stream().anyMatch(x -> (x.access & Opcodes.ACC_STATIC) != 0 && x.desc.equals("()L" + f.node.name + ";")));
			Found camera = one(all, "camera", f -> (f.node.access & Opcodes.ACC_ENUM) != 0 && f.node.fields.stream().map(x -> x.name).toList().containsAll(List.of("FREE", "FIRST_PERSON", "THIRD_PERSON")));
			Found screen = one(all, "cursor screen", f -> f.raw.contains("PvPInsight replay - cursor"));
			Found keys = one(all, "controller", f -> f.raw.contains("key.pvpinsight.replay."));
			Found open = one(all, "launcher", f -> f.node.methods.stream().anyMatch(PvpReplay::launches));

			Class<?> clockType = load(c), sessionType = load(s), cameraType = load(camera);
			cursor = load(screen);
			session = only(sessionType, m -> Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0 && m.getReturnType() == sessionType);
			recordingId = sessionType.getMethod("recordingId");
			seek = only(sessionType, m -> Modifier.isPublic(m.getModifiers()) && takes(m, void.class, long.class));
			clock = field(sessionType, clockType);
			mode = field(sessionType, cameraType);
			manifest = field(sessionType, JsonObject.class);
			tick = field(clockType, double.class);
			paused = field(clockType, boolean.class);
			pause = only(clockType, m -> takes(m, void.class, boolean.class));
			setSpeed = only(clockType, m -> takes(m, void.class, float.class));
			start = clockType.getMethod("startTick");
			end = clockType.getMethod("endTick");
			Field list = field(clockType, float[].class);
			speeds = (float[]) list.get(null);
			speed = speedField(clockType);
			String method = open.node.methods.stream().filter(PvpReplay::launches).findFirst().orElseThrow().name;
			launch = only(load(open), m -> m.getName().equals(method) && m.getParameterCount() == 4 && m.getReturnType() == boolean.class);
			controllerName = keys.name;
			ready = true;
			Companion.LOGGER.info("PvPInsight's replay was recognised");
		} catch (IOException | ReflectiveOperationException | RuntimeException | LinkageError e) {
			Companion.LOGGER.warn("PvPInsight's replay wasn't recognised, so the replay extras are off: {}", e.toString());
		}
	}

	public static boolean available() {
		return ready;
	}

	/** Whether something belongs to PvPInsight's replay panels. Works before everything is found. */
	public static boolean isPanel(Object listener) {
		String name = controllerName;
		return name != null && listener.getClass().getName().startsWith(name + "$$");
	}

	/** The replay being watched, or null. */
	public static Object current() {
		if (!ready) return null;
		try {
			return session.invoke(null);
		} catch (ReflectiveOperationException e) {
			return off(e, null);
		}
	}

	public static boolean isCursor(Screen s) {
		return ready && s != null && s.getClass() == cursor;
	}

	public static double tick(Object replay) {
		return get(replay, tick, 0.0);
	}

	public static boolean paused(Object replay) {
		return get(replay, paused, true);
	}

	public static float speed(Object replay) {
		return speeds[Math.max(0, Math.min(speeds.length - 1, get(replay, speed, 3)))];
	}

	public static long start(Object replay) {
		return call(replay, start, 0L);
	}

	public static long end(Object replay) {
		return call(replay, end, 1L);
	}

	/** FREE, FIRST_PERSON or THIRD_PERSON. */
	public static String camera(Object replay) {
		try {
			return ((Enum<?>) mode.get(replay)).name();
		} catch (ReflectiveOperationException e) {
			return off(e, "FREE");
		}
	}

	/** The launch the recording is from, as in a fight's session. */
	public static String launchOf(Object replay) {
		try {
			JsonObject m = (JsonObject) manifest.get(replay);
			return m != null && m.has("capture_launch_id") ? m.get("capture_launch_id").getAsString() : "";
		} catch (ReflectiveOperationException e) {
			return off(e, "");
		}
	}

	public static void seek(Object replay, long to) {
		try {
			seek.invoke(replay, to);
		} catch (ReflectiveOperationException e) {
			off(e, null);
		}
	}

	public static void pause(Object replay, boolean on) {
		clockCall(replay, pause, on);
	}

	/** The next faster or slower speed, stopping at the ends. */
	public static void faster(Object replay, int by) {
		int i = Math.max(0, Math.min(speeds.length - 1, get(replay, speed, 3) + by));
		clockCall(replay, setSpeed, speeds[i]);
	}

	/** Opens a fight's replay the way PvPInsight does, with its own questions. False when it has no replay. */
	public static boolean open(Screen back, String fightKey) {
		if (!ready) return false;
		try {
			return (boolean) launch.invoke(null, back, Minecraft.getInstance(), fightKey, -1L);
		} catch (ReflectiveOperationException e) {
			return off(e, false);
		}
	}

	// ---- finding ----

	private static boolean launches(org.objectweb.asm.tree.MethodNode m) {
		return (m.access & Opcodes.ACC_STATIC) != 0 && m.desc.matches("\\(L[^;]+;L[^;]+;Ljava/lang/String;J\\)Z");
	}

	private static boolean has(Found f, String name, String desc) {
		return f.node.methods.stream().anyMatch(m -> m.name.equals(name) && m.desc.equals(desc));
	}

	private static Found one(List<Found> all, String what, Predicate<Found> is) throws NoSuchFieldException {
		var hits = all.stream().filter(is).toList();
		if (hits.size() != 1) throw new NoSuchFieldException(what + ": " + hits.size() + " matches");
		return hits.getFirst();
	}

	/** Without running it: PvPInsight starts its classes when it wants to. */
	private static Class<?> load(Found f) throws ClassNotFoundException {
		return Class.forName(f.name, false, PvpReplay.class.getClassLoader());
	}

	private static boolean takes(Method m, Class<?> back, Class<?> in) {
		return !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == back && m.getParameterCount() == 1 && m.getParameterTypes()[0] == in;
	}

	private static Method only(Class<?> c, Predicate<Method> is) throws NoSuchMethodException {
		var hits = java.util.Arrays.stream(c.getDeclaredMethods()).filter(is).toList();
		if (hits.size() != 1) throw new NoSuchMethodException(c.getName() + ": " + hits.size() + " matches");
		hits.getFirst().setAccessible(true);
		return hits.getFirst();
	}

	private static Field field(Class<?> c, Class<?> type) throws NoSuchFieldException {
		var hits = java.util.Arrays.stream(c.getDeclaredFields()).filter(f -> f.getType() == type).toList();
		if (hits.size() != 1) throw new NoSuchFieldException(c.getName() + " " + type.getSimpleName() + ": " + hits.size() + " matches");
		hits.getFirst().setAccessible(true);
		return hits.getFirst();
	}

	/** Two numbers look alike; only the speed starts at the place of 1x in the list. */
	private static Field speedField(Class<?> c) throws ReflectiveOperationException {
		var made = c.getDeclaredConstructor(long.class, long.class);
		made.setAccessible(true);
		Object fresh = made.newInstance(0L, 100L);
		for (Field f : c.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers()) || f.getType() != int.class) continue;
			f.setAccessible(true);
			int i = f.getInt(fresh);
			if (i > 0 && i < speeds.length && speeds[i] == 1f) return f;
		}
		throw new NoSuchFieldException("speed");
	}

	// ---- plumbing ----

	@SuppressWarnings("unchecked")
	private static <T> T get(Object replay, Field f, T other) {
		try {
			return (T) f.get(clock.get(replay));
		} catch (ReflectiveOperationException e) {
			return off(e, other);
		}
	}

	private static long call(Object replay, Method m, long other) {
		try {
			return (long) m.invoke(clock.get(replay));
		} catch (ReflectiveOperationException e) {
			return off(e, other);
		}
	}

	private static void clockCall(Object replay, Method m, Object value) {
		try {
			m.invoke(clock.get(replay), value);
		} catch (ReflectiveOperationException e) {
			off(e, null);
		}
	}

	private static <T> T off(Exception e, T other) {
		ready = false;
		Companion.LOGGER.warn("The replay extras are off until the game restarts", e);
		return other;
	}
}
