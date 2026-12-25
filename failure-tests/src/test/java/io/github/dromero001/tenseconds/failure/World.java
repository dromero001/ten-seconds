package io.github.dromero001.tenseconds.failure;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.dromero001.tenseconds.bank.Authorisation;
import io.github.dromero001.tenseconds.bank.AuthorisePayment;
import io.github.dromero001.tenseconds.bank.Bank;
import io.github.dromero001.tenseconds.bank.CustomerAccount;
import io.github.dromero001.tenseconds.bank.OutgoingPayment;
import io.github.dromero001.tenseconds.bank.Screening;
import io.github.dromero001.tenseconds.clearing.ClearingSystem;
import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Holder;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.JournalEntry;
import io.github.dromero001.tenseconds.domain.JournalEntry.Reason;
import io.github.dromero001.tenseconds.domain.LedgerAccount;
import io.github.dromero001.tenseconds.domain.LedgerAccount.Internal;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.PaymentOrder;
import io.github.dromero001.tenseconds.domain.VerificationResult;
import io.github.dromero001.tenseconds.protocol.Envelope;
import io.github.dromero001.tenseconds.protocol.Message;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;

/**
 * Two banks and the clearing system joined by a network, with a clock that only moves when told: hours of payments take
 * seconds and the same seed always gives the same story.
 */
final class World {

    static final BankId A = new BankId("TSBKZZAA");
    static final BankId B = new BankId("TSBKZZBB");
    static final Duration TICK = Duration.ofMillis(100);
    private static final Money COVER = Money.ofCents(50_000_000);

    /** What the network does with a message: one arrival per element, after that delay. None: it is lost. */
    interface Network {
        List<Duration> arrivals(Envelope envelope);

        Network PERFECT = envelope -> List.of(Duration.ofMillis(20));
    }

    private record Arrival(Instant at, long sequence, Envelope envelope) {
    }

    private final class MovingClock extends Clock {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private Instant now = Instant.parse("2026-12-24T10:00:00Z");
    private final PriorityQueue<Arrival> onTheWire =
            new PriorityQueue<>(Comparator.comparing(Arrival::at).thenComparing(Arrival::sequence));
    private long sequence;
    private long ids;
    Network network = Network.PERFECT;
    /** Called before each write of a transaction; it may throw {@link Undo.Crash}. */
    Runnable beforeEachWrite = () -> { };
    /** Whether the sender forgets that it has already sent a message, and so sends it again. */
    BooleanSupplier forgetsItWasSent = () -> false;
    private final Map<BankId, Instant> downUntil = new HashMap<>();
    int crashes;

    final Map<BankId, BankBooks> books = new HashMap<>();
    final ClearingBooks clearingBooks;
    private final Map<BankId, Bank> banks = new HashMap<>();
    private final ClearingSystem clearing;
    private final Map<Iban, BankId> whereIs = new HashMap<>();

    static World inMemory() {
        return new World((_, write) -> new InMemoryBank(write), (_, write) -> new InMemoryClearing(write));
    }

    static World onPostgres() {
        return new World(OnPostgres.Bank::new, OnPostgres.Clearing::new);
    }

    private World(BiFunction<Clock, Runnable, BankBooks> bankBooks, BiFunction<Clock, Runnable, ClearingBooks> booksOfClearing) {
        MovingClock clock = new MovingClock();
        clearingBooks = booksOfClearing.apply(clock, () -> beforeEachWrite.run());
        for (BankId id : List.of(A, B)) {
            BankBooks store = bankBooks.apply(clock, () -> beforeEachWrite.run());
            store.append(JournalEntry.move("cover", Reason.OPENING, Internal.CLEARING, Internal.OPENING, COVER));
            books.put(id, store);
            clearingBooks.admit(id, COVER);
            banks.put(id, new Bank(id, store, iban -> Optional.ofNullable(whereIs.get(iban)),
                    _ -> new Screening.Allowed(new UUID(0, 0)), Money.ZERO, clock,
                    () -> new PaymentId(new UUID(0, ++ids))));
        }
        clearing = new ClearingSystem(clearingBooks, clock);
    }

    // --- setting the scene ---------------------------------------------------------------------------------------

    Iban open(BankId bank, int number, String holder, long cents) {
        Iban iban = spanishIban(bank.equals(A) ? 1 : 2, number);
        whereIs.put(iban, bank);
        books.get(bank).open(new CustomerAccount(iban, List.of(Holder.person(holder))));
        if (cents > 0) {
            books.get(bank).append(JournalEntry.move("opening " + iban, Reason.OPENING, Internal.OPENING,
                    LedgerAccount.of(iban), Money.ofCents(cents)));
        }
        return iban;
    }

    /** An IBAN of the bank that nobody has opened. */
    Iban nobodys(BankId bank) {
        Iban iban = spanishIban(bank.equals(A) ? 1 : 2, 999_999);
        whereIs.put(iban, bank);
        return iban;
    }

    private static Iban spanishIban(int bank, int number) {
        return Iban.withCheckDigits("ES", String.format("%04d%016d", bank, number));
    }

    // --- what happens --------------------------------------------------------------------------------------------

    Authorisation pay(String key, Iban from, Iban to, long cents) {
        return banks.get(whereIs.get(from))
                .authorise(new AuthorisePayment(key, from, to, "whoever", Money.ofCents(cents), new VerificationResult.Match(),
                        Optional.empty()));
    }

    PaymentId paid(String key, Iban from, Iban to, long cents) {
        return ((Authorisation.Sent) pay(key, from, to, cents)).payment().order().id();
    }

    Instant now() {
        return now;
    }

    void stop(BankId who, Duration howLong) {
        crashes++;
        downUntil.put(who, now.plus(howLong));
    }

    boolean isDown(BankId who) {
        return downUntil.getOrDefault(who, Instant.MIN).isAfter(now);
    }

    void pass(Duration time) {
        Instant end = now.plus(time);
        while (now.isBefore(end)) {
            now = now.plus(TICK);
            while (!onTheWire.isEmpty() && !onTheWire.peek().at().isAfter(now)) {
                deliver(onTheWire.poll().envelope());
            }
            alive(Envelope.CLEARING, clearing::rejectExpired);
            banks.forEach((id, bank) -> {
                alive(id, bank::releaseExpired);
                alive(id, bank::askAboutTheUnanswered);
            });
            alive(Envelope.CLEARING, () -> clearingBooks.post(this::post));
            books.forEach((id, store) -> alive(id, () -> store.post(this::post)));
        }
    }

    /** A message handed to the clearing system straight away, as if that bank had sent it. */
    void clearingReceives(BankId from, Message message) {
        clearing.receive(from, message);
    }

    /** A message handed to that bank straight away, as if the clearing system had sent it. */
    void bankReceives(BankId bank, Message message) {
        banks.get(bank).receive(message);
    }

    /** An order as a bank would write it, except for the time stamp. */
    PaymentOrder order(Iban from, Iban to, long cents, Instant timeStamp) {
        return new PaymentOrder(new PaymentId(new UUID(0, ++ids)), timeStamp, whereIs.get(from), whereIs.get(to), from, "whoever", to, "whoever",
                Money.ofCents(cents));
    }

    private void deliver(Envelope envelope) {
        alive(envelope.to(), () -> {
            if (envelope.to().equals(Envelope.CLEARING)) {
                clearing.receive(envelope.from(), envelope.message());
            } else {
                banks.get(envelope.to()).receive(envelope.message());
            }
        });
    }

    /** Runs it unless they are down; if the process dies in the middle, they are down for two seconds. */
    void alive(BankId who, Runnable work) {
        if (!isDown(who)) {
            try {
                work.run();
            } catch (Undo.Crash e) {
                stop(who, Duration.ofSeconds(2));
            }
        }
    }

    private void post(List<Envelope> outbox) {
        List<Envelope> again = new ArrayList<>();
        for (Envelope envelope : outbox) {
            for (Duration delay : network.arrivals(envelope)) {
                onTheWire.add(new Arrival(now.plus(delay), sequence++, envelope));
            }
            if (forgetsItWasSent.getAsBoolean()) {
                again.add(envelope);
            }
        }
        outbox.clear();
        outbox.addAll(again);
    }

    // --- what can be seen ----------------------------------------------------------------------------------------

    long balance(Iban iban) {
        return books.get(whereIs.get(iban)).balance(LedgerAccount.of(iban)).cents();
    }

    long balance(BankId bank, Internal account) {
        return books.get(bank).balance(account).cents();
    }

    OutgoingPayment.Status status(PaymentId id) {
        return books.values().stream().flatMap(b -> b.run(data -> data.outgoing(id)).stream()).findFirst().orElseThrow().status();
    }

    /** Everything the customers have, plus what the banks are carrying for them: it never changes. */
    long moneyInTheWorld() {
        return books.values().stream().mapToLong(b ->
                b.accounts().stream().mapToLong(a -> b.balance(LedgerAccount.of(a.iban())).cents()).sum()
                        + b.balance(Internal.PAYMENTS_IN_FLIGHT).cents()
                        + b.balance(Internal.LATE_CONFIRMATIONS_TO_RECOVER).cents()).sum();
    }

    void assertNobodyOwesTheBank() {
        books.values().forEach(b -> b.accounts().forEach(a ->
                assertThat(b.balance(LedgerAccount.of(a.iban())).cents()).as("balance of %s", a.iban()).isNotNegative()));
    }
}
