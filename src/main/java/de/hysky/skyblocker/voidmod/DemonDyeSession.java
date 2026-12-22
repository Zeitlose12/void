package de.hysky.skyblocker.voidmod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * Demon: a farming session for one dye - progress and kills per hour (idea from DyeAddons by Anlg). You start it once;
 * breaks don't ruin the numbers because time without kills only counts for a moment.
 */
public final class DemonDyeSession {
	private static final Map<String, DemonDyeSession> ALL = new HashMap<>();
	private static final List<String> SLAYERS = List.of("MATCHA", "BRICK_RED", "CELESTE", "BYZANTIUM", "FLAME", "SANGRIA");

	/** this long without a kill still counts as farming (a slayer boss takes longer than a mob) */
	private final long idle;
	private double gained;
	private double kills;
	private long active;
	private long last;
	private boolean running;

	DemonDyeSession(long idle, long now) {
		this.idle = idle;
		this.last = now;
		this.running = true;
	}

	/** The dye's session, null if none was started. */
	public static @Nullable DemonDyeSession of(DemonDyes.Dye d) {
		return ALL.get(d.id());
	}

	/** Starts, pauses or goes on. */
	public static void toggle(DemonDyes.Dye d) {
		DemonDyeSession s = ALL.get(d.id());
		long now = System.currentTimeMillis();
		if (s == null) ALL.put(d.id(), new DemonDyeSession(SLAYERS.contains(d.id()) ? 300_000 : 90_000, now));
		else if (s.running) s.pause(now);
		else s.resume(now);
	}

	public static void reset(DemonDyes.Dye d) {
		ALL.remove(d.id());
	}

	void pause(long now) {
		active = elapsed(now);
		running = false;
	}

	void resume(long now) {
		last = now;
		running = true;
	}

	void add(double gain, double n) {
		add(gain, n, System.currentTimeMillis());
	}

	void add(double gain, double n, long now) {
		if (!running) return;
		active = elapsed(now);
		last = now;
		gained += gain;
		kills += n;
	}

	long elapsed(long now) {
		return running ? active + Math.min(Math.max(0, now - last), idle) : active;
	}

	public boolean running() {
		return running;
	}

	/** Farming right now (not paused and a kill not long ago). */
	public boolean farming() {
		return running && System.currentTimeMillis() - last < idle;
	}

	public long elapsed() {
		return elapsed(System.currentTimeMillis());
	}

	public double kills() {
		return kills;
	}

	private static double perHour(double value, long ms) {
		return ms < 1000 ? 0 : value * 3_600_000d / ms;
	}

	/** Progress per hour (0.01 = 1 %). */
	public double progressPerHour() {
		return perHour(gained, elapsed());
	}

	public double killsPerHour() {
		return perHour(kills, elapsed());
	}
}
