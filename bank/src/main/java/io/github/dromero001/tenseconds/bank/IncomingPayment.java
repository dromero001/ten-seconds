package io.github.dromero001.tenseconds.bank;

import io.github.dromero001.tenseconds.domain.PaymentOrder;
import io.github.dromero001.tenseconds.domain.RejectReason;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** A payment one of our customers receives. */
public record IncomingPayment(PaymentOrder order, Status status, Optional<RejectReason> reason, int inquiries,
                              Instant nextInquiry) {

    public enum Status {
        /** We said yes, but do not know yet whether our answer arrived in time: the customer cannot use the money. */
        ACCEPTED,
        /** Our answer arrived in time and the customer has the money. */
        CREDITED,
        /** We said no. */
        REJECTED,
        /** We said yes too late: the clearing system had already closed the payment. */
        CANCELLED
    }

    public IncomingPayment {
        Objects.requireNonNull(order);
        Objects.requireNonNull(nextInquiry);
        if ((status == Status.REJECTED) != reason.isPresent()) {
            throw new IllegalArgumentException("a rejected payment, and only that, has a reason");
        }
    }

    IncomingPayment to(Status next) {
        if (status != Status.ACCEPTED || next != Status.CREDITED && next != Status.CANCELLED) {
            throw new IllegalStateException("payment " + order.id() + " cannot go from " + status + " to " + next);
        }
        return new IncomingPayment(order, next, reason, inquiries, nextInquiry);
    }

    IncomingPayment asked(Instant now) {
        return new IncomingPayment(order, status, reason, inquiries + 1, InquiryPace.next(now, inquiries));
    }
}
