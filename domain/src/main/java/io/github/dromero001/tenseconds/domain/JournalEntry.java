package io.github.dromero001.tenseconds.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A movement of money: postings that sum to zero. One that does not balance cannot be created.
 *
 * @param reference what it is for, in words
 * @param payment the payment it belongs to, if it belongs to one: what a statement is looked up by
 */
public record JournalEntry(String reference, Reason reason, Optional<PaymentId> payment, List<Posting> postings) {

    public enum Reason { OPENING, RESERVED, RELEASED, PAID, PAID_LATE, PAID_LATE_BY_THE_BANK, RECEIVED }

    public JournalEntry {
        Objects.requireNonNull(reference);
        Objects.requireNonNull(reason);
        Objects.requireNonNull(payment);
        postings = List.copyOf(postings);
        if (postings.size() < 2) {
            throw new IllegalArgumentException("an entry needs at least two postings");
        }
        Money sum = postings.stream().map(Posting::amount).reduce(Money.ZERO, Money::plus);
        if (!sum.equals(Money.ZERO)) {
            throw new IllegalArgumentException("the entry does not balance: " + sum.cents() + " cents left over");
        }
    }

    public JournalEntry(String reference, Reason reason, List<Posting> postings) {
        this(reference, reason, Optional.empty(), postings);
    }

    /** A movement that is not about a payment: opening balances, cover. */
    public static JournalEntry move(String reference, Reason reason, LedgerAccount from, LedgerAccount to, Money amount) {
        return new JournalEntry(reference, reason, Optional.empty(), between(from, to, amount));
    }

    /** A movement of a payment's money. */
    public static JournalEntry forPayment(PaymentId payment, Reason reason, LedgerAccount from, LedgerAccount to, Money amount) {
        return new JournalEntry(payment.toString(), reason, Optional.of(payment), between(from, to, amount));
    }

    private static List<Posting> between(LedgerAccount from, LedgerAccount to, Money amount) {
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("only a positive amount can be moved");
        }
        return List.of(new Posting(from, amount.negated()), new Posting(to, amount));
    }
}
