package io.github.dromero001.tenseconds.bank;

import io.github.dromero001.tenseconds.domain.PaymentOrder;
import io.github.dromero001.tenseconds.domain.RejectReason;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A payment one of our customers sends.
 *
 * @param fraudDecision empty if it went out without being checked, because the check did not answer
 * @param orderedBy who signed in and ordered it, if a person did
 * @param code the one-time code it was confirmed with, if there was one
 * @param answeredAt when the first answer arrived, to measure the five seconds (EPC004-16 2025 v1.1, 4.2.3 B); empty while waiting
 */
public record OutgoingPayment(PaymentOrder order, String idempotencyKey, Status status, Optional<RejectReason> reason,
                              int inquiries, Instant nextInquiry, Optional<UUID> fraudDecision, Optional<String> orderedBy,
                              Optional<UUID> code, Optional<Instant> answeredAt) {

    public enum Status {
        /** The money is reserved and the order is on its way. */
        SENT,
        /** The payee has the money. */
        COMPLETED,
        /** It did not happen; the money is available again. */
        REJECTED,
        /** Ten seconds without an answer: the money is available again, but the payment may still have happened. */
        UNCONFIRMED,
        /** It had happened, and we learnt it after releasing the money (ADR 3). */
        COMPLETED_LATE;

        public boolean isFinal() {
            return this != SENT && this != UNCONFIRMED;
        }

        public boolean payeeWasPaid() {
            return this == COMPLETED || this == COMPLETED_LATE;
        }

        private boolean canBecome(Status next) {
            return switch (this) {
                case SENT -> next == COMPLETED || next == REJECTED || next == UNCONFIRMED;
                case UNCONFIRMED -> next == COMPLETED_LATE || next == REJECTED;
                case COMPLETED, REJECTED, COMPLETED_LATE -> false;
            };
        }
    }

    public OutgoingPayment {
        Objects.requireNonNull(order);
        Objects.requireNonNull(idempotencyKey);
        Objects.requireNonNull(nextInquiry);
        Objects.requireNonNull(orderedBy);
        Objects.requireNonNull(code);
        Objects.requireNonNull(answeredAt);
        if ((status == Status.REJECTED) != reason.isPresent()) {
            throw new IllegalArgumentException("a rejected payment, and only that, has a reason");
        }
    }

    /** The ten seconds passed without an answer. */
    OutgoingPayment unconfirmed() {
        return change(Status.UNCONFIRMED, Optional.empty(), answeredAt);
    }

    /** An answer arrived: the first one is what the five seconds are measured against. */
    OutgoingPayment answered(Status next, Instant now) {
        return change(next, Optional.empty(), answeredAt.or(() -> Optional.of(now)));
    }

    OutgoingPayment rejected(RejectReason why, Instant now) {
        return change(Status.REJECTED, Optional.of(why), answeredAt.or(() -> Optional.of(now)));
    }

    private OutgoingPayment change(Status next, Optional<RejectReason> why, Optional<Instant> answered) {
        if (!status.canBecome(next)) {
            throw new IllegalStateException("payment " + order.id() + " cannot go from " + status + " to " + next);
        }
        return new OutgoingPayment(order, idempotencyKey, next, why, inquiries, nextInquiry, fraudDecision, orderedBy, code, answered);
    }

    OutgoingPayment asked(Instant now) {
        return new OutgoingPayment(order, idempotencyKey, status, reason, inquiries + 1, InquiryPace.next(now, inquiries), fraudDecision,
                orderedBy, code, answeredAt);
    }
}
