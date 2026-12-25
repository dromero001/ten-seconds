package io.github.dromero001.tenseconds.clearing;

import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Deadlines;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.PaymentOrder;
import io.github.dromero001.tenseconds.domain.RejectReason;
import io.github.dromero001.tenseconds.protocol.Envelope;
import io.github.dromero001.tenseconds.protocol.Message;
import io.github.dromero001.tenseconds.protocol.Message.Side;
import io.github.dromero001.tenseconds.protocol.Outcome;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Stands between the banks: sets the payer's bank's money aside, passes the order on and decides, once and for ever, how each
 * payment ended. Whoever asks later gets that same answer.
 */
public final class ClearingSystem {

    private static final int BATCH = 100;

    private final ClearingTransactions transactions;
    private final Clock clock;

    public ClearingSystem(ClearingTransactions transactions, Clock clock) {
        this.transactions = transactions;
        this.clock = clock;
    }

    public void receive(BankId from, Message message) {
        transactions.run(data -> {
            switch (message) {
                case Message.Order(PaymentOrder order) -> onOrder(data, from, order);
                case Message.PayeeBankAnswer answer -> onAnswer(data, from, answer);
                case Message.Inquiry inquiry -> onInquiry(data, from, inquiry);
                case Message.PaymentResult _, Message.SettlementNotice _ ->
                        throw new IllegalArgumentException("a message for a bank: " + message);
            }
            return true;
        });
    }

    /** Only the payer's bank may spend its own cover, and only the payee's bank may answer for its customer. */
    private static void onlyFrom(BankId from, BankId whoseTurn, Message message) {
        if (!from.equals(whoseTurn)) {
            throw new IllegalArgumentException("a message that is " + whoseTurn + "'s to send, sent by " + from + ": " + message);
        }
    }

    private void onOrder(ClearingData data, BankId from, PaymentOrder order) {
        onlyFrom(from, order.payerBank(), new Message.Order(order));
        Optional<ClearedPayment> known = data.payment(order.id());
        if (known.isPresent()) {
            // a repeated order, or one we closed because it had not arrived
            known.get().outcome().ifPresent(outcome -> tellPayerBank(data, order.payerBank(), order.id(), outcome));
            return;
        }
        ClearedPayment payment = new ClearedPayment(order.id(), Optional.of(order), Optional.empty());
        Optional<RejectReason> no = whyNot(data, order);
        if (no.isPresent()) {
            Outcome outcome = Outcome.rejected(no.get());
            data.save(payment.closed(outcome));
            tellPayerBank(data, order.payerBank(), order.id(), outcome);
            return;
        }
        data.changeCover(order.payerBank(), order.amount().negated());
        data.save(payment);
        data.send(new Envelope(Envelope.CLEARING, order.payeeBank(), new Message.Order(order)));
    }

    private Optional<RejectReason> whyNot(ClearingData data, PaymentOrder order) {
        Optional<Money> cover = data.cover(order.payerBank());
        if (cover.isEmpty() || !data.takesPart(order.payeeBank())) {
            return Optional.of(RejectReason.UNKNOWN_BANK);
        }
        Instant now = clock.instant();
        if (Deadlines.isFromTheFuture(order.timeStamp(), now)) {
            return Optional.of(RejectReason.CLOCK_AHEAD);
        }
        if (!Deadlines.canStillConfirm(order.timeStamp(), now)) {
            return Optional.of(RejectReason.TIME_OUT);
        }
        return cover.get().isLessThan(order.amount()) ? Optional.of(RejectReason.NOT_ENOUGH_COVER) : Optional.empty();
    }

    private void onAnswer(ClearingData data, BankId from, Message.PayeeBankAnswer answer) {
        Optional<ClearedPayment> known = data.payment(answer.paymentId());
        if (known.isEmpty() || known.get().order().isEmpty()) {
            // an answer to an order we never passed on: nothing to decide, and a person should know
            data.report(new Incident(answer.paymentId(), Incident.Kind.UNKNOWN_PAYMENT, clock.instant()));
            return;
        }
        ClearedPayment payment = known.get();
        PaymentOrder order = payment.order().get();
        onlyFrom(from, order.payeeBank(), answer);
        if (payment.outcome().isPresent()) {
            tellPayeeBank(data, order.payeeBank(), order.id(), payment.outcome().get());
        } else if (Deadlines.canStillConfirm(order.timeStamp(), clock.instant())) {
            close(data, payment, order, answer.outcome());
        } else {
            close(data, payment, order, Outcome.rejected(RejectReason.TIME_OUT));
        }
    }

    /** Seven seconds without the payee's bank's answer: rejected, and both banks are told (EPC004-16 2025 v1.1, 4.2.3 C). */
    public void rejectExpired() {
        Instant now = clock.instant();
        List<PaymentId> expired =
                transactions.run(data -> data.openBefore(now.minus(Deadlines.CONFIRM_TO_CLEARING), BATCH));
        for (PaymentId id : expired) {
            transactions.run(data -> {
                data.payment(id).filter(p -> p.outcome().isEmpty()).ifPresent(p ->
                        close(data, p, p.order().orElseThrow(), Outcome.rejected(RejectReason.TIME_OUT)));
                return true;
            });
        }
    }

    private static void close(ClearingData data, ClearedPayment payment, PaymentOrder order, Outcome outcome) {
        BankId whoGetsTheMoney = outcome instanceof Outcome.Accepted ? order.payeeBank() : order.payerBank();
        data.changeCover(whoGetsTheMoney, order.amount());
        data.save(payment.closed(outcome));
        tellPayerBank(data, order.payerBank(), order.id(), outcome);
        tellPayeeBank(data, order.payeeBank(), order.id(), outcome);
    }

    private static void onInquiry(ClearingData data, BankId from, Message.Inquiry inquiry) {
        Optional<ClearedPayment> known = data.payment(inquiry.paymentId());
        if (known.isEmpty()) {
            if (inquiry.asking() == Side.PAYER_BANK) {
                Outcome outcome = Outcome.rejected(RejectReason.NEVER_RECEIVED);
                data.save(new ClearedPayment(inquiry.paymentId(), Optional.empty(), Optional.of(outcome)));
                tellPayerBank(data, from, inquiry.paymentId(), outcome);
            }
            return;
        }
        // still open: its own deadline will close it and tell both
        known.get().outcome().ifPresent(outcome -> {
            if (inquiry.asking() == Side.PAYER_BANK) {
                tellPayerBank(data, from, inquiry.paymentId(), outcome);
            } else {
                tellPayeeBank(data, from, inquiry.paymentId(), outcome);
            }
        });
    }

    private static void tellPayerBank(ClearingData data, BankId bank, PaymentId payment, Outcome outcome) {
        data.send(new Envelope(Envelope.CLEARING, bank, new Message.PaymentResult(payment, outcome)));
    }

    /**
     * The payee's bank is told that its yes arrived in time or that it did not. Its own no needs no reply: a time-out is the only
     * rejection it may be sent (EPC122-16 2025 v1.0, 2.2.1).
     */
    private static void tellPayeeBank(ClearingData data, BankId bank, PaymentId payment, Outcome outcome) {
        if (outcome instanceof Outcome.Rejected(RejectReason reason) && reason != RejectReason.TIME_OUT) {
            return;
        }
        data.send(new Envelope(Envelope.CLEARING, bank, new Message.SettlementNotice(payment, outcome)));
    }
}
