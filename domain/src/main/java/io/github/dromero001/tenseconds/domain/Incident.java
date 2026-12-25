package io.github.dromero001.tenseconds.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * A message that said something that cannot be true about a payment we know, or spoke of one we do not. The payment is left as it
 * was and a person has to look: no program guesses which side is right.
 */
public record Incident(PaymentId payment, Kind kind, Instant at) {

    public enum Kind {
        /** An answer that contradicts the outcome this payment already had. */
        CONTRADICTION,
        /** An answer, or a settlement, for a payment that was never sent or received here. */
        UNKNOWN_PAYMENT
    }

    public Incident {
        Objects.requireNonNull(payment);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(at);
    }
}
