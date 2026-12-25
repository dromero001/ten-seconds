package io.github.dromero001.tenseconds.apps.bank;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * After five wrong passwords in a row the door closes for a quarter of an hour, counted from the fifth (Regulation (EU) 2018/389,
 * article 4.3 b). When it reopens, the count starts again.
 */
final class SignInAttempts {

    static final int AT_MOST = 5;
    static final Duration CLOSED_FOR = Duration.ofMinutes(15);

    /** Wrong passwords in a row, when the last one was, and until when the door is closed because of them. */
    private record Door(int failures, Instant lastFailure, Instant closedUntil) {

        boolean isClosedAt(Instant now) {
            return closedUntil.isAfter(now);
        }

        /** It reopened, or the last failure is too long ago to go on counting. */
        boolean isForgottenAt(Instant now) {
            return !isClosedAt(now) && !lastFailure.plus(CLOSED_FOR).isAfter(now);
        }
    }

    private final Clock clock;
    private final Map<String, Door> doors = new ConcurrentHashMap<>();

    SignInAttempts(Clock clock) {
        this.clock = clock;
    }

    boolean closed(String username) {
        Door door = doors.get(username);
        return door != null && door.isClosedAt(clock.instant());
    }

    void failed(String username) {
        Instant now = clock.instant();
        doors.values().removeIf(door -> door.isForgottenAt(now));
        doors.compute(username, (_, earlier) -> {
            if (earlier != null && earlier.isClosedAt(now)) {
                return earlier;
            }
            int failures = earlier == null || earlier.isForgottenAt(now) ? 1 : earlier.failures() + 1;
            return new Door(failures, now, failures >= AT_MOST ? now.plus(CLOSED_FOR) : Instant.MIN);
        });
    }

    void succeeded(String username) {
        doors.remove(username);
    }
}
