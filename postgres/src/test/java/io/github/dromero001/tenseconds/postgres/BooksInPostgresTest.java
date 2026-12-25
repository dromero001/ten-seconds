package io.github.dromero001.tenseconds.postgres;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.dromero001.tenseconds.bank.Authorisation;
import io.github.dromero001.tenseconds.bank.Authorisation.Refused;
import io.github.dromero001.tenseconds.bank.Authorisation.Sent;
import io.github.dromero001.tenseconds.bank.Authorisation.Why;
import io.github.dromero001.tenseconds.bank.AuthorisePayment;
import io.github.dromero001.tenseconds.bank.Bank;
import io.github.dromero001.tenseconds.bank.CustomerAccount;
import io.github.dromero001.tenseconds.bank.FraudScreen;
import io.github.dromero001.tenseconds.bank.OutgoingPayment;
import io.github.dromero001.tenseconds.bank.PaymentEvent;
import io.github.dromero001.tenseconds.bank.Screening;
import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Holder;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.JournalEntry;
import io.github.dromero001.tenseconds.domain.JournalEntry.Reason;
import io.github.dromero001.tenseconds.domain.LedgerAccount;
import io.github.dromero001.tenseconds.domain.LedgerAccount.Internal;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.RejectReason;
import io.github.dromero001.tenseconds.domain.VerificationResult;
import io.github.dromero001.tenseconds.iso20022.Iso20022Codec;
import io.github.dromero001.tenseconds.protocol.Message;
import io.github.dromero001.tenseconds.protocol.Outcome;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

@DisplayName("A bank's books in PostgreSQL")
class BooksInPostgresTest {

    private static final BankId A = new BankId("TSBKZZAA");
    private static final BankId B = new BankId("TSBKZZBB");
    private static final Iban ANE = new Iban("ES9121000418450200051332");
    private static final Iban JON = new Iban("DE89370400440532013000");
    private static final int AT_ONCE = 8;
    private static final UUID DECISION = UUID.randomUUID();

    private final Clock clock = Clock.systemUTC();
    private Database database;
    private PostgresBank store;
    private Bank bank;
    private FraudScreen screen = _ -> new Screening.Allowed(DECISION);

    @BeforeEach
    void aBankWithOneCustomer() {
        database = Database.ofBank(TestDatabase.empty());
        store = new PostgresBank(database, new Iso20022Codec(clock));
        store.open(new CustomerAccount(ANE, List.of(Holder.person("Ane Etxebarria"))));
        store.run(data -> {
            data.append(JournalEntry.move("opening", Reason.OPENING, Internal.OPENING, LedgerAccount.of(ANE), Money.ofCents(10_000)));
            return true;
        });
        bank = bankAt(clock);
    }

    private Bank bankAt(Clock when) {
        return new Bank(A, store, iban -> Optional.of(B), screen, Money.ofCents(5_000), when, () -> new PaymentId(UUID.randomUUID()));
    }

    private long balance(LedgerAccount account) {
        return store.run(data -> data.balance(account)).cents();
    }

    private static <T> List<T> allAtOnce(IntFunction<Callable<T>> work) throws Exception {
        try (var threads = Executors.newFixedThreadPool(AT_ONCE)) {
            CountDownLatch ready = new CountDownLatch(AT_ONCE);
            List<Future<T>> results = new ArrayList<>();
            for (int i = 0; i < AT_ONCE; i++) {
                Callable<T> one = work.apply(i);
                results.add(threads.submit(() -> {
                    ready.countDown();
                    ready.await();
                    return one.call();
                }));
            }
            List<T> done = new ArrayList<>();
            for (Future<T> result : results) {
                done.add(result.get());
            }
            return done;
        }
    }

    @RepeatedTest(5)
    @DisplayName("the same order, pressed eight times at once, is one payment")
    void sameKeyAtOnce() throws Exception {
        List<Authorisation> answers = allAtOnce(i -> () -> bank.authorise(new AuthorisePayment("k", ANE, JON, "Jon", Money.ofCents(3_000), new VerificationResult.Match(), Optional.empty())));
        assertThat(answers).hasOnlyElementsOfType(Sent.class);
        assertThat(answers.stream().map(a -> ((Sent) a).payment().order().id()).distinct()).hasSize(1);
        assertThat(balance(LedgerAccount.of(ANE))).isEqualTo(7_000);
    }

    private Authorisation pay(String key, long cents) {
        return bankAt(clock).authorise(new AuthorisePayment(key, ANE, JON, "Jon", Money.ofCents(cents), new VerificationResult.NoMatch(),
                Optional.of(DECISION)));
    }

    @Test
    @DisplayName("the fraud check sees what the customer saw, and its decision stays with the payment")
    void screened() {
        List<FraudScreen.Question> asked = new ArrayList<>();
        screen = question -> {
            asked.add(question);
            return new Screening.Allowed(DECISION);
        };
        PaymentId payment = ((Sent) pay("k", 6_000)).payment().order().id();
        assertThat(asked).containsExactly(new FraudScreen.Question("k", ANE, JON, Money.ofCents(6_000), Money.ofCents(10_000),
                new VerificationResult.NoMatch(), Optional.of(DECISION), 0));
        pay("another", 100);
        assertThat(asked.getLast().recentPayments()).as("the bank tells the check what it has already sent").isEqualTo(1);
        assertThat(store.run(data -> data.outgoing(payment)).orElseThrow().fraudDecision()).contains(DECISION);
        pay("k", 6_000);
        assertThat(asked).as("the same key is the same payment: nothing to check again").hasSize(2);
    }

    @Test
    @DisplayName("the entries of a payment carry its id as a key, not only as text")
    void entriesKnowTheirPayment() {
        PaymentId payment = ((Sent) pay("k", 6_000)).payment().order().id();
        List<UUID> of = database.transaction(s -> s.list("select payment from journal_entry where reason = 'RESERVED'",
                row -> row.getObject("payment", UUID.class)));
        assertThat(of).containsExactly(payment.value());
        List<UUID> opening = database.transaction(s -> s.list("select payment from journal_entry where reason = 'OPENING'",
                row -> row.getObject("payment", UUID.class)));
        assertThat(opening).containsExactly((UUID) null);
    }

    @Test
    @DisplayName("a suspicious payment reserves nothing and says why")
    void held() {
        var suspicious = new Screening.Suspicious(DECISION, false, List.of("MANY_PAYMENTS"));
        screen = _ -> suspicious;
        assertThat(pay("k", 100)).isEqualTo(new Authorisation.Held(suspicious));
        assertThat(balance(LedgerAccount.of(ANE))).isEqualTo(10_000);
        assertThat(Events.publishWaiting(database, _ -> { }, 10)).isZero();
    }

    @Test
    @DisplayName("if the fraud check does not answer, a small payment goes out marked and a large one does not go out")
    void notAvailable() {
        screen = _ -> new Screening.NotAvailable();
        assertThat(((Sent) pay("small", 4_999)).payment().fraudDecision()).isEmpty();
        assertThat(pay("large", 5_000)).isEqualTo(new Refused(Why.CANNOT_BE_CHECKED));
    }

    @Test
    @DisplayName("money spent while the fraud check was thinking cannot be spent again")
    void looksAgain() {
        screen = _ -> {
            screen = _ -> new Screening.Allowed(DECISION);
            assertThat(pay("other", 8_000)).isInstanceOf(Sent.class);
            return new Screening.Allowed(DECISION);
        };
        assertThat(pay("k", 8_000)).isEqualTo(new Refused(Why.NOT_ENOUGH_MONEY));
        assertThat(balance(LedgerAccount.of(ANE))).isEqualTo(2_000);
    }

    @Test
    @DisplayName("events that could not be published go again, in the same order")
    void eventsGoAgain() {
        pay("1", 100);
        pay("2", 200);
        assertThatThrownBy(() -> Events.publishWaiting(database, _ -> {
            throw new IllegalStateException("nobody there");
        }, 10)).hasMessage("nobody there");
        List<PaymentEvent> published = new ArrayList<>();
        assertThat(Events.publishWaiting(database, published::addAll, 10)).isEqualTo(2);
        assertThat(published).extracting(PaymentEvent::kind, e -> e.amount().cents(), PaymentEvent::account, PaymentEvent::other).containsExactly(
                tuple(PaymentEvent.Kind.SENT, 100L, ANE, JON), tuple(PaymentEvent.Kind.SENT, 200L, ANE, JON));
        assertThat(Events.publishWaiting(database, published::addAll, 10)).isZero();
    }

    @RepeatedTest(5)
    @DisplayName("eight different orders at once cannot spend the same money")
    void differentOrdersAtOnce() throws Exception {
        List<Authorisation> answers = allAtOnce(i -> () -> bank.authorise(new AuthorisePayment("k" + i, ANE, JON, "Jon", Money.ofCents(3_000), new VerificationResult.Match(), Optional.empty())));
        assertThat(answers.stream().filter(Sent.class::isInstance)).hasSize(3);
        assertThat(answers.stream().filter(new Refused(Why.NOT_ENOUGH_MONEY)::equals)).hasSize(5);
        assertThat(balance(LedgerAccount.of(ANE))).isEqualTo(1_000);
    }

    @RepeatedTest(5)
    @DisplayName("ADR 2: the answer and the ten-second deadline arrive at once: the customer is charged once, whoever wins")
    void answerAgainstDeadline() throws Exception {
        PaymentId payment = ((Sent) bank.authorise(new AuthorisePayment("k", ANE, JON, "Jon", Money.ofCents(3_000), new VerificationResult.Match(), Optional.empty()))).payment().order().id();
        Bank tenSecondsLater = bankAt(Clock.offset(clock, Duration.ofSeconds(10)));
        allAtOnce(i -> () -> {
            if (i % 2 == 0) {
                tenSecondsLater.releaseExpired();
            } else {
                tenSecondsLater.receive(new Message.PaymentResult(payment, Outcome.accepted()));
            }
            return true;
        });
        OutgoingPayment ended = store.run(data -> data.outgoing(payment)).orElseThrow();
        assertThat(ended.status().payeeWasPaid()).isTrue();
        assertThat(ended.answeredAt()).as("when the answer arrived, to measure the five seconds").isPresent();
        assertThat(balance(LedgerAccount.of(ANE))).isEqualTo(7_000);
        assertThat(balance(Internal.PAYMENTS_IN_FLIGHT)).isZero();
        assertThat(balance(Internal.CLEARING)).isEqualTo(3_000);
    }

    @Test
    @DisplayName("the database itself refuses to change the past or to keep an entry that does not balance")
    void theDatabaseDefendsTheLedger() {
        for (String sql : List.of("update posting set cents = cents + 1 where line = 1", "delete from journal_entry where id = 1",
                "insert into journal_entry (reference, reason) values ('nothing', 'x')",
                "insert into posting (entry_id, line, account, cents) values (1, 9, 'CLEARING', 5)")) {
            assertThatThrownBy(() -> database.transaction(session -> {
                session.one(sql);
                return true;
            })).as(sql).isInstanceOf(DatabaseException.class);
        }
        assertThat(balance(LedgerAccount.of(ANE))).isEqualTo(10_000);
    }

    @Test
    @DisplayName("if the transaction fails, neither the reservation nor the message remains")
    void nothingIsLeftHalfDone() {
        assertThatThrownBy(() -> store.run(data -> {
            data.append(JournalEntry.move("x", Reason.RESERVED, LedgerAccount.of(ANE), Internal.PAYMENTS_IN_FLIGHT, Money.ofCents(1)));
            throw new IllegalStateException("the process dies here");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(balance(LedgerAccount.of(ANE))).isEqualTo(10_000);
    }

    private static final Outbox.Sender NOBODY_THERE = (to, message) -> new Outbox.Delivery.NotNow();
    private static final Outbox.Sender TAKEN = (to, message) -> new Outbox.Delivery.Delivered();

    private void dueNow() {
        database.transaction(s -> {
            s.one("update outbox set next_attempt = now()");
            return true;
        });
    }

    private <T> T outboxColumn(String column, Class<T> type) {
        return database.transaction(s -> s.first("select " + column + " as it from outbox", r -> r.getObject("it", type))).orElseThrow();
    }

    @Test
    @DisplayName("a message that cannot be delivered waits; one that was delivered is not sent again")
    void outbox() {
        bank.authorise(new AuthorisePayment("k", ANE, JON, "Jon", Money.ofCents(3_000), new VerificationResult.Match(), Optional.empty()));
        assertThat(Outbox.sendWaiting(database, NOBODY_THERE, 10)).isEqualTo(1);
        boolean waits = database.transaction(s -> s.first("select next_attempt > created_at as waits from outbox", r -> r.getBoolean("waits"))).orElseThrow();
        assertThat(waits).isTrue();
        database.transaction(s -> {
            s.one("update outbox set next_attempt = now() + interval '1 hour'");
            return true;
        });
        assertThat(Outbox.sendWaiting(database, TAKEN, 10)).as("too soon to try again").isZero();
        dueNow();
        assertThat(Outbox.sendWaiting(database, TAKEN, 10)).isEqualTo(1);
        assertThat(Outbox.sendWaiting(database, TAKEN, 10)).isZero();
    }

    @Test
    @DisplayName("ADR 5: a message nobody takes is given up after fifty tries, and Operations can count it")
    void givenUp() {
        bank.authorise(new AuthorisePayment("k", ANE, JON, "Jon", Money.ofCents(3_000), new VerificationResult.Match(), Optional.empty()));
        for (int i = 0; i < Outbox.ATTEMPTS; i++) {
            assertThat(Outbox.sendWaiting(database, NOBODY_THERE, 10)).as("attempt %d", i + 1).isEqualTo(1);
            dueNow();
        }
        assertThat(Outbox.sendWaiting(database, TAKEN, 10)).as("given up: not even when somebody is there").isZero();
        assertThat(outboxColumn("given_up_at is not null", Boolean.class)).isTrue();
        assertThat(database.transaction(Outbox::notDelivered)).isEqualTo(1);
    }

    @Test
    @DisplayName("ADR 5: a message its reader refuses is not sent again, and the answer is kept")
    void refused() {
        bank.authorise(new AuthorisePayment("k", ANE, JON, "Jon", Money.ofCents(3_000), new VerificationResult.Match(), Optional.empty()));
        assertThat(Outbox.sendWaiting(database, (to, message) -> new Outbox.Delivery.Refused(400), 10)).isEqualTo(1);
        assertThat(Outbox.sendWaiting(database, TAKEN, 10)).isZero();
        assertThat(outboxColumn("refused_status", Integer.class)).isEqualTo(400);
        assertThat(database.transaction(Outbox::notDelivered)).isEqualTo(1);
    }

    @Test
    @DisplayName("two answers that contradict each other leave the payment as it was and a note for a person; the message is not an error")
    void contradiction() {
        PaymentId payment = ((Sent) pay("k", 3_000)).payment().order().id();
        bank.receive(new Message.PaymentResult(payment, Outcome.accepted()));
        bank.receive(new Message.PaymentResult(payment, Outcome.rejected(RejectReason.TIME_OUT)));
        bank.receive(new Message.PaymentResult(new PaymentId(UUID.randomUUID()), Outcome.accepted()));
        assertThat(store.run(data -> data.outgoing(payment)).orElseThrow().status()).isEqualTo(OutgoingPayment.Status.COMPLETED);
        assertThat(balance(LedgerAccount.of(ANE))).isEqualTo(7_000);
        List<Incident> incidents = database.transaction(s -> Incidents.latest(s, 10));
        assertThat(incidents).extracting(Incident::kind).containsExactly(Incident.Kind.UNKNOWN_PAYMENT, Incident.Kind.CONTRADICTION);
        assertThat(incidents.getLast().payment()).isEqualTo(payment);
    }
}
