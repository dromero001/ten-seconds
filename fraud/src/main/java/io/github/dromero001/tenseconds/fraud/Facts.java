package io.github.dromero001.tenseconds.fraud;

import io.github.dromero001.tenseconds.domain.Money;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * Everything the rules look at. It is stored with each decision, so that months later the same facts and the same rules give the
 * same answer.
 *
 * @param balance what the account had before this payment
 * @param payeeKnownFor time since this customer first paid this payee; empty if never
 * @param recentPayments payments of this customer in the last minutes, without this one: the bank's own count or ours, whichever
 *                       is higher, because our history may be a moment behind
 * @param receivedInADay money received in the last day
 * @param sentInADay money sent in the last day, without this payment
 * @param sentToPayeeInADay of that, what went to this same payee: a large amount in parts is still a large amount
 */
public record Facts(Money amount, Money balance, NameCheck name, Optional<Duration> payeeKnownFor, int recentPayments,
                    Money receivedInADay, Money sentInADay, Money sentToPayeeInADay) {

    public Facts {
        Objects.requireNonNull(amount);
        Objects.requireNonNull(balance);
        Objects.requireNonNull(name);
        Objects.requireNonNull(payeeKnownFor);
        Objects.requireNonNull(receivedInADay);
        Objects.requireNonNull(sentInADay);
        Objects.requireNonNull(sentToPayeeInADay);
    }
}
