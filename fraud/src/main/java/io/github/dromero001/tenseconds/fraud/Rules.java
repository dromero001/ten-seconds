package io.github.dromero001.tenseconds.fraud;

import io.github.dromero001.tenseconds.domain.Money;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The rules with their limits. Changing any number needs a new version: decisions name the one they were taken with.
 *
 * @param newPayeeFor a payee is new until this long after the first payment, so that a cent sent first does not make it known
 * @param passingFrom money received in a day below which we do not look at whether it leaves again
 */
public record Rules(String version, Money highAmount, Duration newPayeeFor, int manyPayments, int mostPercent, Money mostFrom,
                    Money passingFrom, int passingPercent, Map<Reason, Integer> points, int warnAt, int stopAt) {

    /** The window for {@link Facts#recentPayments()}. */
    public static final Duration RECENT = Duration.ofMinutes(10);
    /** The window for {@link Facts#receivedInADay()} and {@link Facts#sentInADay()}. */
    public static final Duration A_DAY = Duration.ofDays(1);

    /** No reason is enough on its own: it takes two to bother a customer. */
    public static final Rules CURRENT = new Rules("2026-12-26", Money.ofCents(100_000), Duration.ofDays(1), 4, 80,
            Money.ofCents(30_000), Money.ofCents(50_000), 90,
            Map.of(Reason.HIGH_AMOUNT_TO_NEW_PAYEE, 40, Reason.NAME_DOES_NOT_MATCH, 40, Reason.MANY_PAYMENTS, 30,
                    Reason.MOST_OF_THE_BALANCE, 30, Reason.MONEY_PASSING_THROUGH, 40), 60, 100);

    public Rules {
        if (!points.keySet().containsAll(List.of(Reason.values()))) {
            throw new IllegalArgumentException("a reason without points");
        }
        if (warnAt <= 0 || stopAt <= warnAt) {
            throw new IllegalArgumentException("first a warning, then a stop");
        }
        points = Map.copyOf(new EnumMap<>(points));
    }

    public Assessment assess(Facts facts) {
        List<Reason> reasons = new ArrayList<>();
        boolean newPayee = facts.payeeKnownFor().filter(known -> known.compareTo(newPayeeFor) >= 0).isEmpty();
        // in parts or at once: what went to the same new payee today counts with this payment
        if (newPayee && !facts.amount().plus(facts.sentToPayeeInADay()).isLessThan(highAmount)) {
            reasons.add(Reason.HIGH_AMOUNT_TO_NEW_PAYEE);
        }
        if (facts.name() == NameCheck.NO_MATCH) {
            reasons.add(Reason.NAME_DOES_NOT_MATCH);
        }
        if (facts.recentPayments() >= manyPayments) {
            reasons.add(Reason.MANY_PAYMENTS);
        }
        if (!facts.amount().isLessThan(mostFrom) && isAtLeast(facts.amount(), mostPercent, facts.balance())) {
            reasons.add(Reason.MOST_OF_THE_BALANCE);
        }
        if (!facts.receivedInADay().isLessThan(passingFrom)
                && isAtLeast(facts.sentInADay().plus(facts.amount()), passingPercent, facts.receivedInADay())) {
            reasons.add(Reason.MONEY_PASSING_THROUGH);
        }
        int total = reasons.stream().mapToInt(points::get).sum();
        return new Assessment(total >= stopAt ? Verdict.STOP : total >= warnAt ? Verdict.WARN : Verdict.ALLOW, total, reasons);
    }

    private static boolean isAtLeast(Money part, int percent, Money whole) {
        return Math.multiplyExact(part.cents(), 100L) >= Math.multiplyExact(whole.cents(), (long) percent);
    }
}
