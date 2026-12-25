package io.github.dromero001.tenseconds.clearing;

import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.PaymentOrder;
import io.github.dromero001.tenseconds.protocol.Outcome;
import java.util.Objects;
import java.util.Optional;

/**
 * A payment as the clearing system sees it. Without an order it is one that a bank asked about and never arrived: it is closed,
 * so that if the order arrives later it does not go ahead. Without an outcome it is waiting for the payee's bank.
 */
public record ClearedPayment(PaymentId id, Optional<PaymentOrder> order, Optional<Outcome> outcome) {
    public ClearedPayment {
        Objects.requireNonNull(id);
        if (order.isEmpty() && outcome.isEmpty()) {
            throw new IllegalArgumentException("a payment that never arrived must be closed");
        }
    }

    ClearedPayment closed(Outcome how) {
        if (outcome.isPresent()) {
            throw new IllegalStateException("payment " + id + " is already closed");
        }
        return new ClearedPayment(id, order, Optional.of(how));
    }
}
