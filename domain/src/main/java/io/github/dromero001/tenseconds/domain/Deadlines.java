package io.github.dromero001.tenseconds.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * The deadlines of an instant payment, all counted from the time stamp: the moment the payer's bank received the
 * authorised order. EPC004-16, SEPA Instant Credit Transfer Rulebook 2025 v1.1, section 4.2.3.
 */
public final class Deadlines {

    /** 4.2.3 C: the payee's bank must have confirmed to the clearing system. */
    public static final Duration CONFIRM_TO_CLEARING = Duration.ofSeconds(7);
    /** 4.2.3 C: the confirmation must have reached the payer's bank; from here it may investigate (4.2.3 D). */
    public static final Duration CONFIRMATION_ARRIVES = Duration.ofSeconds(9);
    /** 4.2.3 D: without an answer, the payer's money is released. */
    public static final Duration RELEASE_THE_MONEY = Duration.ofSeconds(10);
    /** Clocks kept in time still differ a little; one further ahead than this would give a payment more time than it has. */
    public static final Duration CLOCKS_MAY_DIFFER = Duration.ofSeconds(2);

    private Deadlines() {
    }

    public static boolean canStillConfirm(Instant timeStamp, Instant now) {
        return !now.isAfter(timeStamp.plus(CONFIRM_TO_CLEARING));
    }

    /** A time stamp that is still to come, by more than clocks are allowed to differ. */
    public static boolean isFromTheFuture(Instant timeStamp, Instant now) {
        return timeStamp.isAfter(now.plus(CLOCKS_MAY_DIFFER));
    }

    public static boolean mustReleaseTheMoney(Instant timeStamp, Instant now) {
        return !now.isBefore(timeStamp.plus(RELEASE_THE_MONEY));
    }
}
