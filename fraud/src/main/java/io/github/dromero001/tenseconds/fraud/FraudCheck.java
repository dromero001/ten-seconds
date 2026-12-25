package io.github.dromero001.tenseconds.fraud;

import io.github.dromero001.tenseconds.domain.Money;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

/** Answers whether a payment may go out, and remembers why. Each answer is one transaction: what it read and what it wrote agree. */
public final class FraudCheck {

    /** A warning read this long ago no longer counts as read. */
    static final Duration A_WARNING_LASTS = Duration.ofMinutes(15);

    private final FraudTransactions transactions;
    private final Rules rules;
    private final Clock clock;
    private final Supplier<UUID> newId;

    public FraudCheck(FraudTransactions transactions, Rules rules, Clock clock, Supplier<UUID> newId) {
        this.transactions = transactions;
        this.rules = rules;
        this.clock = clock;
        this.newId = newId;
    }

    public Decision check(Candidate candidate) {
        Instant now = clock.instant();
        return transactions.run(data -> {
            Facts facts = facts(data, candidate, now);
            Assessment assessment = rules.assess(facts);
            boolean accepted = assessment.verdict() == Verdict.WARN && candidate.acceptedWarning().flatMap(data::find)
                    .filter(earlier -> hasRead(earlier, candidate, assessment, now)).isPresent();
            Decision decision = new Decision(newId.get(), now, candidate, facts, rules.version(), assessment, accepted);
            data.add(decision);
            return decision;
        });
    }

    private static Facts facts(History history, Candidate candidate, Instant now) {
        Instant aDayAgo = now.minus(Rules.A_DAY);
        return new Facts(candidate.amount(), candidate.balance(), candidate.name(),
                history.firstPaid(candidate.payer(), candidate.payee()).map(first -> Duration.between(first, now)),
                // our history comes through Kafka and may be a moment behind: the bank's own count is never lower than the truth
                Math.max(candidate.recentPayments(), history.paymentsSince(candidate.payer(), now.minus(Rules.RECENT))),
                history.receivedSince(candidate.payer(), aDayAgo), history.sentSince(candidate.payer(), aDayAgo),
                history.sentToSince(candidate.payer(), candidate.payee(), aDayAgo));
    }

    /** The warning was for this same order, not another one like it; was recent; and said everything we would say now. */
    private static boolean hasRead(Decision earlier, Candidate now, Assessment assessment, Instant when) {
        Candidate then = earlier.candidate();
        return then.order().equals(now.order())
                && then.payer().equals(now.payer()) && then.payee().equals(now.payee()) && then.amount().equals(now.amount())
                && earlier.assessment().verdict() == Verdict.WARN
                && earlier.assessment().reasons().containsAll(assessment.reasons())
                && earlier.at().plus(A_WARNING_LASTS).isAfter(when);
    }
}
