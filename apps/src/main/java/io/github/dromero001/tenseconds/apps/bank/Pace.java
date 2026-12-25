package io.github.dromero001.tenseconds.apps.bank;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** So many times per key within a window, and no more. In memory: see the known limits of the design. */
final class Pace<K> {

    private final Clock clock;
    private final int atMost;
    private final Duration window;
    private final Map<K, Deque<Instant>> times = new ConcurrentHashMap<>();

    Pace(Clock clock, int atMost, Duration window) {
        this.clock = clock;
        this.atMost = atMost;
        this.window = window;
    }

    /** Counts one more for that key and says whether it was still within the pace. */
    boolean allows(K key) {
        Instant now = clock.instant();
        boolean[] allowed = {true};
        times.compute(key, (_, earlier) -> {
            Deque<Instant> recent = earlier == null ? new ArrayDeque<>() : earlier;
            while (!recent.isEmpty() && recent.peekFirst().isBefore(now.minus(window))) {
                recent.removeFirst();
            }
            if (recent.size() >= atMost) {
                allowed[0] = false;
            } else {
                recent.addLast(now);
            }
            return recent;
        });
        return allowed[0];
    }
}
