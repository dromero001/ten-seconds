package io.github.dromero001.tenseconds.bank;

import java.time.Duration;
import java.time.Instant;

/** How often we ask again for a payment without an answer: 2, 4, 8… seconds, up to a minute, until there is one. */
final class InquiryPace {

    private InquiryPace() {
    }

    static Instant next(Instant now, int alreadyAsked) {
        return now.plus(Duration.ofSeconds(Math.min(60, 2L << Math.min(alreadyAsked, 5))));
    }
}
