package com.listily.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory fixed-window counter. Good enough for a single app server; counts reset on restart.
 */
public class RateLimiter {

    /** Result of a check: allowed, or blocked with how long until the window resets. */
    public record Decision(boolean allowed, Duration retryAfter) {}

    private record Window(long startMillis, int count) {}

    private static final int CLEANUP_THRESHOLD = 10_000;

    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimiter(Clock clock) {
        this.clock = clock;
    }

    public Decision check(String key, int limit, Duration window) {
        long now = clock.millis();
        long size = window.toMillis();
        if (windows.size() > CLEANUP_THRESHOLD) {
            windows.values().removeIf(w -> now - w.startMillis() >= size);
        }
        Window w = windows.compute(key, (k, old) ->
                old == null || now - old.startMillis() >= size ? new Window(now, 1) : new Window(old.startMillis(), old.count() + 1));
        if (w.count() <= limit) {
            return new Decision(true, Duration.ZERO);
        }
        return new Decision(false, Duration.ofMillis(w.startMillis() + size - now));
    }
}
