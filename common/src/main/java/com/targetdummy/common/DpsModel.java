package com.targetdummy.common;

import java.util.ArrayDeque;

/**
 * Version-independent DPS math. No Minecraft types: the per-version renderer
 * wraps this and turns {@link Snapshot} into cached text.
 *
 * <p>While a session is live, DPS uses a rolling 3-second window so each hit is
 * reflected immediately and the number falls off when you stop. After the idle
 * timeout the whole display is hidden until the next hit starts a fresh session.
 */
public final class DpsModel {
    private static final int WINDOW_TICKS = 60;
    private static final float WINDOW_SECONDS = WINDOW_TICKS / 20.0f;

    private long tickCounter;
    private long startTick;
    private long lastHitTick;
    private float total;
    private float peakDps;
    private int hits;
    private float windowSum;
    private boolean sessionActive;
    private boolean hasData;
    private final ArrayDeque<Hit> window = new ArrayDeque<>();

    public void recordHit(float damage) {
        if (!this.sessionActive) {
            this.startTick = this.tickCounter;
            this.total = 0.0f;
            this.peakDps = 0.0f;
            this.hits = 0;
            this.window.clear();
            this.windowSum = 0.0f;
            this.sessionActive = true;
            this.hasData = true;
        }
        this.total += damage;
        this.hits++;
        this.lastHitTick = this.tickCounter;
        this.window.addLast(new Hit(this.tickCounter, damage));
        this.windowSum += damage;
    }

    /** Advance one client tick. {@code worldPresent} false clears all state. */
    public void tick(boolean worldPresent, int resetTicks) {
        this.tickCounter++;
        if (!worldPresent) {
            this.sessionActive = false;
            this.hasData = false;
        }
        if (this.sessionActive && this.tickCounter - this.lastHitTick > resetTicks) {
            this.sessionActive = false;
            this.hasData = false;
        }
        while (!this.window.isEmpty() && this.tickCounter - this.window.peekFirst().tick() > WINDOW_TICKS) {
            this.windowSum -= this.window.removeFirst().damage();
        }
    }

    public boolean hasData() {
        return this.hasData;
    }

    /** Current display values; also advances the recorded peak. Call only when {@link #hasData()} is true. */
    public Snapshot sample() {
        float elapsed = Math.max(0.0f, (this.tickCounter - this.startTick) / 20.0f);
        // Divisor clamped to [0.5s, 3s]: avoids first-hit inflation, then settles to the window length.
        float divisor = Math.max(0.5f, Math.min(elapsed, WINDOW_SECONDS));
        float dps = this.windowSum / divisor;
        this.peakDps = Math.max(this.peakDps, dps);
        return new Snapshot(dps, this.total, this.peakDps, elapsed, this.hits,
                this.hits > 0 ? this.total / this.hits : 0.0f);
    }

    public record Snapshot(float dps, float total, float peak, float elapsed, int hits, float average) {
    }

    private record Hit(long tick, float damage) {
    }
}