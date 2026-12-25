package io.github.dromero001.tenseconds.bank;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.PaymentOrder;
import java.time.Instant;

/**
 * Something that happened to the money of one of our customers, for whoever wants to know. No names: nobody needs them.
 *
 * @param account our customer's
 * @param other the one at the other end
 * @param at when the payment was ordered
 */
public record PaymentEvent(Kind kind, PaymentId payment, Iban account, Iban other, Money amount, Instant at) {

    public enum Kind {
        /** The money was reserved and the order left. */
        SENT,
        /** The payee has the money. */
        ARRIVED,
        /** Our customer has the money again. After {@code RETURNED} there can still be an {@code ARRIVED} (ADR 3). */
        RETURNED,
        /** Our customer was paid. */
        RECEIVED
    }

    static PaymentEvent ofPayer(Kind kind, PaymentOrder order) {
        return new PaymentEvent(kind, order.id(), order.payer(), order.payee(), order.amount(), order.timeStamp());
    }

    static PaymentEvent received(PaymentOrder order) {
        return new PaymentEvent(Kind.RECEIVED, order.id(), order.payee(), order.payer(), order.amount(), order.timeStamp());
    }
}
