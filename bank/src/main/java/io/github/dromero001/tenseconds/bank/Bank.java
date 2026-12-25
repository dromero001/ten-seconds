package io.github.dromero001.tenseconds.bank;

import io.github.dromero001.tenseconds.bank.Authorisation.Held;
import io.github.dromero001.tenseconds.bank.Authorisation.Refused;
import io.github.dromero001.tenseconds.bank.Authorisation.Sent;
import io.github.dromero001.tenseconds.bank.Authorisation.Why;
import io.github.dromero001.tenseconds.bank.PaymentEvent.Kind;
import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Deadlines;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.JournalEntry;
import io.github.dromero001.tenseconds.domain.JournalEntry.Reason;
import io.github.dromero001.tenseconds.domain.LedgerAccount;
import io.github.dromero001.tenseconds.domain.LedgerAccount.Internal;
import io.github.dromero001.tenseconds.domain.PayeeNameMatcher;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.PaymentOrder;
import io.github.dromero001.tenseconds.domain.RejectReason;
import io.github.dromero001.tenseconds.domain.VerificationResult;
import io.github.dromero001.tenseconds.protocol.Envelope;
import io.github.dromero001.tenseconds.protocol.Message;
import io.github.dromero001.tenseconds.protocol.Message.Side;
import io.github.dromero001.tenseconds.protocol.Outcome;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** What a bank does with instant payments, sending and receiving. Each public method is one or more whole transactions. */
public final class Bank {

    private static final int BATCH = 100;
    /** The fraud check's window for "many payments"; it hears of ours a moment late, so we tell it what we already know. */
    private static final Duration RECENT_PAYMENTS = Duration.ofMinutes(10);

    private final BankId id;
    private final Transactions transactions;
    private final BankDirectory directory;
    private final FraudScreen fraud;
    private final Money alwaysCheckedFrom;
    private final Clock clock;
    private final Supplier<PaymentId> newId;

    /** @param alwaysCheckedFrom from this amount on, nothing goes out if the fraud check does not answer */
    public Bank(BankId id, Transactions transactions, BankDirectory directory, FraudScreen fraud, Money alwaysCheckedFrom, Clock clock,
                Supplier<PaymentId> newId) {
        this.id = id;
        this.transactions = transactions;
        this.directory = directory;
        this.fraud = fraud;
        this.alwaysCheckedFrom = alwaysCheckedFrom;
        this.clock = clock;
        this.newId = newId;
    }

    /** Another bank asks whether a name belongs to one of our accounts. */
    public VerificationResult verifyPayee(Iban iban, String name) {
        return transactions.run(data -> data.account(iban)
                .map(account -> PayeeNameMatcher.compare(name, account.holders()))
                .orElseGet(VerificationResult.NoMatch::new));
    }

    // --- sending -------------------------------------------------------------------------------------------------

    /**
     * Checks for fraud, reserves the money and sends the order. The same key twice is the same payment. The check is asked with no
     * transaction open, so that a slow answer keeps nobody else waiting, and everything is looked at again afterwards.
     */
    public Authorisation authorise(AuthorisePayment request) {
        Instant timeStamp = clock.instant();
        Checked.Accepted first;
        switch (transactions.run(data -> check(data, request))) {
            case Checked.Answered(Authorisation answer) -> {
                return answer;
            }
            case Checked.Accepted accepted -> first = accepted;
        }
        Optional<UUID> decision;
        switch (fraud.screen(new FraudScreen.Question(request.idempotencyKey(), request.payer(), request.payee(), request.amount(), first.balance(),
                request.nameCheck(), request.acceptedWarning(), first.recentPayments()))) {
            case Screening.Allowed(UUID id) -> decision = Optional.of(id);
            case Screening.Suspicious suspicious -> {
                return new Held(suspicious);
            }
            case Screening.NotAvailable() -> {
                if (!request.amount().isLessThan(alwaysCheckedFrom)) {
                    return new Refused(Why.CANNOT_BE_CHECKED);
                }
                decision = Optional.empty();
            }
        }
        return transactions.run(data -> switch (check(data, request)) {
            case Checked.Answered(Authorisation answer) -> answer;
            case Checked.Accepted(CustomerAccount payer, BankId payeeBank, Money _, int _) ->
                    send(data, request, payer, payeeBank, timeStamp, decision);
        });
    }

    private Authorisation send(BankData data, AuthorisePayment request, CustomerAccount payer, BankId payeeBank, Instant timeStamp,
                               Optional<UUID> fraudDecision) {
        PaymentOrder order = new PaymentOrder(newId.get(), timeStamp, id, payeeBank, request.payer(),
                payer.holders().getFirst().name(), request.payee(), request.payeeName(), request.amount());
        OutgoingPayment payment = new OutgoingPayment(order, request.idempotencyKey(), OutgoingPayment.Status.SENT,
                Optional.empty(), 0, timeStamp.plus(Deadlines.CONFIRMATION_ARRIVES), fraudDecision, request.orderedBy(), request.code(),
                Optional.empty());
        data.append(move(order, Reason.RESERVED, LedgerAccount.of(request.payer()), Internal.PAYMENTS_IN_FLIGHT));
        data.save(payment);
        data.publish(PaymentEvent.ofPayer(Kind.SENT, order));
        toClearing(data, new Message.Order(order));
        return new Sent(payment);
    }

    /** Either there is already an answer, or the order can go ahead. */
    private sealed interface Checked {
        record Answered(Authorisation answer) implements Checked {
        }

        /** @param recentPayments what the payer has ordered in the last minutes, for the fraud check */
        record Accepted(CustomerAccount payer, BankId payeeBank, Money balance, int recentPayments) implements Checked {
        }
    }

    /**
     * What an earlier request with this key already got, if there was one: the same payment again, or that the key is taken. To be
     * asked before anything else is checked, so that a customer whose answer got lost is not asked to confirm again.
     */
    public Optional<Authorisation> earlierAnswer(String idempotencyKey, Iban payer, Iban payee, String payeeName, Money amount) {
        return transactions.run(data -> data.outgoingByKey(idempotencyKey))
                .map(earlier -> isTheSame(payer, payee, payeeName, amount, earlier.order()) ? new Sent(earlier) : new Refused(Why.KEY_ALREADY_USED));
    }

    private Checked check(BankData data, AuthorisePayment request) {
        Optional<OutgoingPayment> earlier = data.outgoingByKey(request.idempotencyKey());
        if (earlier.isPresent()) {
            return new Checked.Answered(isTheSame(request, earlier.get().order())
                    ? new Sent(earlier.get()) : new Refused(Why.KEY_ALREADY_USED));
        }
        if (!request.amount().isPositive()) {
            return refused(Why.NOT_A_POSITIVE_AMOUNT);
        }
        if (!PaymentOrder.isValidName(request.payeeName())) {
            return refused(Why.NOT_A_VALID_NAME);
        }
        if (request.payer().equals(request.payee())) {
            return refused(Why.SAME_ACCOUNT);
        }
        Optional<CustomerAccount> payer = data.account(request.payer());
        if (payer.isEmpty()) {
            return refused(Why.NOT_OUR_CUSTOMER);
        }
        Optional<BankId> payeeBank = directory.bankOf(request.payee());
        if (payeeBank.isEmpty()) {
            return refused(Why.BANK_NOT_REACHABLE);
        }
        Money balance = data.balance(LedgerAccount.of(request.payer()));
        if (balance.isLessThan(request.amount())) {
            return refused(Why.NOT_ENOUGH_MONEY);
        }
        return new Checked.Accepted(payer.get(), payeeBank.get(), balance, data.outgoingSince(request.payer(), clock.instant().minus(RECENT_PAYMENTS)));
    }

    private static Checked refused(Why why) {
        return new Checked.Answered(new Refused(why));
    }

    private static boolean isTheSame(AuthorisePayment request, PaymentOrder order) {
        return isTheSame(request.payer(), request.payee(), request.payeeName(), request.amount(), order);
    }

    private static boolean isTheSame(Iban payer, Iban payee, String payeeName, Money amount, PaymentOrder order) {
        return payer.equals(order.payer()) && payee.equals(order.payee()) && payeeName.equals(order.payeeName()) && amount.equals(order.amount());
    }

    /** At ten seconds without an answer the customer gets the money back (EPC004-16 2025 v1.1, 4.2.3 D). */
    public void releaseExpired() {
        Instant now = clock.instant();
        List<PaymentId> expired =
                transactions.run(data -> data.sentUntil(now.minus(Deadlines.RELEASE_THE_MONEY), BATCH));
        for (PaymentId payment : expired) {
            update(data -> data.outgoing(payment)
                    .filter(p -> p.status() == OutgoingPayment.Status.SENT)
                    .filter(p -> Deadlines.mustReleaseTheMoney(p.order().timeStamp(), now))
                    .ifPresent(p -> {
                        release(data, p.order());
                        data.save(p.unconfirmed());
                    }));
        }
    }

    private void onResult(BankData data, Message.PaymentResult result) {
        Optional<OutgoingPayment> payment = data.outgoing(result.paymentId());
        if (payment.isEmpty()) {
            data.report(incident(result.paymentId(), Incident.Kind.UNKNOWN_PAYMENT));
            return;
        }
        switch (result.outcome()) {
            case Outcome.Accepted() -> onAccepted(data, payment.get());
            case Outcome.Rejected(RejectReason reason) -> onRejected(data, payment.get(), reason);
        }
    }

    private void onAccepted(BankData data, OutgoingPayment payment) {
        PaymentOrder order = payment.order();
        Instant now = clock.instant();
        switch (payment.status()) {
            case SENT -> {
                data.append(move(order, Reason.PAID, Internal.PAYMENTS_IN_FLIGHT, Internal.CLEARING));
                data.save(payment.answered(OutgoingPayment.Status.COMPLETED, now));
                data.publish(PaymentEvent.ofPayer(Kind.ARRIVED, order));
            }
            case UNCONFIRMED -> {
                LedgerAccount customer = LedgerAccount.of(order.payer());
                boolean covered = !data.balance(customer).isLessThan(order.amount());
                data.append(covered
                        ? move(order, Reason.PAID_LATE, customer, Internal.CLEARING)
                        : move(order, Reason.PAID_LATE_BY_THE_BANK, Internal.LATE_CONFIRMATIONS_TO_RECOVER, Internal.CLEARING));
                data.save(payment.answered(OutgoingPayment.Status.COMPLETED_LATE, now));
                data.publish(PaymentEvent.ofPayer(Kind.ARRIVED, order));
            }
            case COMPLETED, COMPLETED_LATE -> { }
            case REJECTED -> data.report(contradiction(order));
        }
    }

    private void onRejected(BankData data, OutgoingPayment payment, RejectReason reason) {
        Instant now = clock.instant();
        switch (payment.status()) {
            case SENT -> {
                release(data, payment.order());
                data.save(payment.rejected(reason, now));
            }
            case UNCONFIRMED -> data.save(payment.rejected(reason, now));
            case REJECTED -> { }
            case COMPLETED, COMPLETED_LATE -> data.report(contradiction(payment.order()));
        }
    }

    private static void release(BankData data, PaymentOrder order) {
        data.append(move(order, Reason.RELEASED, Internal.PAYMENTS_IN_FLIGHT, LedgerAccount.of(order.payer())));
        data.publish(PaymentEvent.ofPayer(Kind.RETURNED, order));
    }

    // --- receiving -----------------------------------------------------------------------------------------------

    private void onOrder(BankData data, PaymentOrder order) {
        IncomingPayment payment = data.incoming(order.id()).orElseGet(() -> {
            IncomingPayment decided = decide(data, order);
            data.save(decided);
            return decided;
        });
        // asked again, we repeat the same answer, whatever has changed since
        Outcome answer = payment.reason().map(Outcome::rejected).orElseGet(Outcome::accepted);
        toClearing(data, new Message.PayeeBankAnswer(order.id(), answer));
    }

    private IncomingPayment decide(BankData data, PaymentOrder order) {
        Optional<RejectReason> no = Optional.empty();
        Instant now = clock.instant();
        if (Deadlines.isFromTheFuture(order.timeStamp(), now)) {
            no = Optional.of(RejectReason.CLOCK_AHEAD);
        } else if (!Deadlines.canStillConfirm(order.timeStamp(), now)) {
            no = Optional.of(RejectReason.TIME_OUT);
        } else if (data.account(order.payee()).isEmpty()) {
            no = Optional.of(RejectReason.UNKNOWN_ACCOUNT);
        }
        return new IncomingPayment(order, no.isPresent() ? IncomingPayment.Status.REJECTED : IncomingPayment.Status.ACCEPTED,
                no, 0, order.timeStamp().plus(Deadlines.CONFIRMATION_ARRIVES));
    }

    /** Only now is it certain that our answer arrived in time, and only now can the customer use the money. */
    private void onNotice(BankData data, Message.SettlementNotice notice) {
        boolean settled = notice.outcome() instanceof Outcome.Accepted;
        Optional<IncomingPayment> known = data.incoming(notice.paymentId());
        if (known.isEmpty()) {
            if (settled) {
                data.report(incident(notice.paymentId(), Incident.Kind.UNKNOWN_PAYMENT));
            }
            return; // the order never reached us and has been closed without us
        }
        IncomingPayment payment = known.get();
        PaymentOrder order = payment.order();
        switch (payment.status()) {
            case ACCEPTED -> {
                if (settled) {
                    data.append(move(order, Reason.RECEIVED, Internal.CLEARING, LedgerAccount.of(order.payee())));
                    data.publish(PaymentEvent.received(order));
                }
                data.save(payment.to(settled ? IncomingPayment.Status.CREDITED : IncomingPayment.Status.CANCELLED));
            }
            case CREDITED -> {
                if (!settled) {
                    data.report(contradiction(order));
                }
            }
            case REJECTED, CANCELLED -> {
                if (settled) {
                    data.report(contradiction(order));
                }
            }
        }
    }

    // --- both ----------------------------------------------------------------------------------------------------

    public void receive(Message message) {
        update(data -> {
            switch (message) {
                case Message.Order(PaymentOrder order) -> onOrder(data, order);
                case Message.PaymentResult result -> onResult(data, result);
                case Message.SettlementNotice notice -> onNotice(data, notice);
                case Message.PayeeBankAnswer _, Message.Inquiry _ ->
                        throw new IllegalArgumentException("a message for the clearing system: " + message);
            }
        });
    }

    /** Asks how the payments without an answer ended, more and more slowly, for as long as it takes. */
    public void askAboutTheUnanswered() {
        Instant now = clock.instant();
        for (PaymentId payment : transactions.run(data -> data.outgoingToAskAbout(now, BATCH))) {
            update(data -> data.outgoing(payment).filter(p -> !p.status().isFinal()).ifPresent(p -> {
                data.save(p.asked(now));
                toClearing(data, new Message.Inquiry(payment, Side.PAYER_BANK));
            }));
        }
        for (PaymentId payment : transactions.run(data -> data.incomingToAskAbout(now, BATCH))) {
            update(data -> data.incoming(payment).filter(p -> p.status() == IncomingPayment.Status.ACCEPTED).ifPresent(p -> {
                data.save(p.asked(now));
                toClearing(data, new Message.Inquiry(payment, Side.PAYEE_BANK));
            }));
        }
    }

    private void toClearing(BankData data, Message message) {
        data.send(new Envelope(id, Envelope.CLEARING, message));
    }

    private void update(Consumer<BankData> work) {
        transactions.run(data -> {
            work.accept(data);
            return true;
        });
    }

    private static JournalEntry move(PaymentOrder order, Reason reason, LedgerAccount from, LedgerAccount to) {
        return JournalEntry.forPayment(order.id(), reason, from, to, order.amount());
    }

    /**
     * Two answers that cannot both be true. Nobody guesses which one is: the payment stays as it was, the message counts as read, so
     * that it is not sent again for ever, and a person looks.
     */
    private Incident contradiction(PaymentOrder order) {
        return incident(order.id(), Incident.Kind.CONTRADICTION);
    }

    private Incident incident(PaymentId payment, Incident.Kind kind) {
        return new Incident(payment, kind, clock.instant());
    }
}
