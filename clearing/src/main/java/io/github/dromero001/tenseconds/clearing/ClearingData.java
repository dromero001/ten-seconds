package io.github.dromero001.tenseconds.clearing;

import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.protocol.Envelope;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port: what one transaction of the clearing system can read and write. */
public interface ClearingData {

    boolean takesPart(BankId bank);

    /** What the bank can still use as cover, locked until the transaction ends; empty if it does not take part. */
    Optional<Money> cover(BankId bank);

    void changeCover(BankId bank, Money change);

    Optional<ClearedPayment> payment(PaymentId id);

    void save(ClearedPayment payment);

    /** Open payments whose time stamp is before the given one, oldest first. */
    List<PaymentId> openBefore(Instant timeStamp, int atMost);

    void send(Envelope envelope);

    /** Leaves a message that made no sense for a person to look at; the payment itself is not touched. */
    void report(Incident incident);
}
