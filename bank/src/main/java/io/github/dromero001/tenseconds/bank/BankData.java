package io.github.dromero001.tenseconds.bank;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.JournalEntry;
import io.github.dromero001.tenseconds.domain.LedgerAccount;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.protocol.Envelope;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Port: what one transaction can read and write. A payment or a balance that is read here stays locked until the
 * transaction ends, so that an answer and the ten-second deadline cannot both win.
 */
public interface BankData {

    Optional<CustomerAccount> account(Iban iban);

    Money balance(LedgerAccount account);

    void append(JournalEntry entry);

    Optional<OutgoingPayment> outgoing(PaymentId id);

    Optional<OutgoingPayment> outgoingByKey(String idempotencyKey);

    void save(OutgoingPayment payment);

    Optional<IncomingPayment> incoming(PaymentId id);

    void save(IncomingPayment payment);

    /** How many payments this customer has ordered since then, whatever became of them. */
    int outgoingSince(Iban payer, Instant since);

    /** Payments {@code SENT} whose time stamp is at or before the given one, oldest first. */
    List<PaymentId> sentUntil(Instant timeStamp, int atMost);

    /** Outgoing payments without a final answer whose next inquiry is due. */
    List<PaymentId> outgoingToAskAbout(Instant now, int atMost);

    /** Incoming payments {@code ACCEPTED} whose next inquiry is due. */
    List<PaymentId> incomingToAskAbout(Instant now, int atMost);

    /** Leaves a message to be sent, at least once, if and only if the transaction commits. */
    void send(Envelope envelope);

    /** Tells whoever wants to know, at least once and in order, if and only if the transaction commits. */
    void publish(PaymentEvent event);

    /** Leaves a message that made no sense for a person to look at; the payment itself is not touched. */
    void report(Incident incident);
}
