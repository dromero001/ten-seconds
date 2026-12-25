package io.github.dromero001.tenseconds.failure;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.dromero001.tenseconds.bank.Authorisation;
import io.github.dromero001.tenseconds.bank.IncomingPayment;
import io.github.dromero001.tenseconds.bank.OutgoingPayment;
import io.github.dromero001.tenseconds.bank.OutgoingPayment.Status;
import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.JournalEntry;
import io.github.dromero001.tenseconds.domain.LedgerAccount.Internal;
import io.github.dromero001.tenseconds.protocol.Envelope;
import io.github.dromero001.tenseconds.protocol.Outcome;
import io.github.dromero001.tenseconds.bank.PaymentEvent.Kind;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Comparator;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The reason for the project: thousands of payments while messages are lost, repeated, delayed and reordered and the processes
 * die in the middle of a transaction. When the storm passes, three sets of books that never met agree to the cent.
 */
@DisplayName("Payments in a storm")
class StormTest {

    private static final int CUSTOMERS = 40;

    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {1, 2, 3, 4, 5, 6, 7, 8})
    void inMemory(long seed) {
        theBooksAgreeToTheCent(World.inMemory(), seed, 5_000);
    }

    @Test
    @DisplayName("the same, on real PostgreSQL databases and with ISO 20022 messages")
    void onPostgres() {
        theBooksAgreeToTheCent(World.onPostgres(), 1, 1_500);
    }

    private static void theBooksAgreeToTheCent(World world, long seed, int payments) {
        Random random = new Random(seed);
        List<Iban> customers = new ArrayList<>();
        for (int i = 1; i <= CUSTOMERS; i++) {
            customers.add(world.open(i % 2 == 0 ? World.A : World.B, i, "Customer " + i, 20_000 + random.nextInt(80_000)));
        }
        List<Iban> payees = new ArrayList<>(customers);
        payees.add(world.nobodys(World.A));
        payees.add(world.nobodys(World.B));
        long moneyAtTheStart = world.moneyInTheWorld();

        unleash(world, random);
        for (int i = 0; i < payments; i++) {
            Iban from = customers.get(random.nextInt(CUSTOMERS));
            Iban to = payees.get(random.nextInt(payees.size()));
            // one in five spends all there is: whoever just got their money back may no longer have it (ADR 3)
            long cents = random.nextInt(5) == 0 ? Math.max(1, world.balance(from)) : 100 + random.nextInt(40_000);
            String key = "payment " + i;
            BankId bank = customers.indexOf(from) % 2 == 1 ? World.A : World.B;
            // impatient customers: one in five presses twice, perhaps after a crash
            for (int press = random.nextInt(5) == 0 ? 2 : 1; press > 0; press--) {
                world.alive(bank, () -> world.pay(key, from, to, cents));
            }
            world.pass(World.TICK.multipliedBy(1 + random.nextInt(3)));
            if (i % 25 == 0) {
                world.assertNobodyOwesTheBank();
                assertThat(world.moneyInTheWorld() + inTransitBetweenBanks(world)).isEqualTo(moneyAtTheStart);
            }
        }
        calm(world);
        world.pass(Duration.ofMinutes(5));

        assertEveryPaymentEndedTheSameEverywhere(world);
        assertTheEventsTellWhatHappened(world);
        world.books.values().forEach(b -> assertThat(b.incidents()).as("nothing contradictory reached a bank").isEmpty());
        assertThat(world.clearingBooks.incidents()).as("nothing contradictory reached the clearing system").isEmpty();
        assertThat(world.moneyInTheWorld()).as("money in the world").isEqualTo(moneyAtTheStart);
        for (BankId bank : List.of(World.A, World.B)) {
            assertThat(world.balance(bank, Internal.PAYMENTS_IN_FLIGHT)).as("in flight at %s", bank).isZero();
            assertThat(-world.balance(bank, Internal.CLEARING)).as("%s and the clearing system agree", bank)
                    .isEqualTo(world.clearingBooks.cover(bank).cents());
        }
        assertTheStormWasReal(world, payments);
    }

    private static void unleash(World world, Random random) {
        world.network = envelope -> {
            List<Duration> arrivals = new ArrayList<>();
            int copies = random.nextInt(100) < 6 ? 0 : random.nextInt(100) < 6 ? 2 : 1;
            for (int i = 0; i < copies; i++) {
                arrivals.add(Duration.ofMillis(random.nextInt(100) < 8 ? 2_000 + random.nextInt(20_000) : 10 + random.nextInt(600)));
            }
            return arrivals;
        };
        world.beforeEachWrite = () -> {
            if (random.nextInt(2_000) == 0) {
                throw new Undo.Crash();
            }
        };
        world.forgetsItWasSent = () -> random.nextInt(50) == 0;
    }

    private static void calm(World world) {
        world.network = World.Network.PERFECT;
        world.beforeEachWrite = () -> { };
        world.forgetsItWasSent = () -> false;
    }

    /** Already taken from one bank's books and not yet in the other's, or the other way round. */
    private static long inTransitBetweenBanks(World world) {
        long start = 2 * 50_000_000L;
        return start + world.balance(World.A, Internal.CLEARING) + world.balance(World.B, Internal.CLEARING);
    }

    private static void assertEveryPaymentEndedTheSameEverywhere(World world) {
        Map<Object, IncomingPayment> received = new HashMap<>();
        world.books.values().forEach(b -> b.allIncoming().forEach(p -> received.put(p.order().id(), p)));
        for (BankBooks bank : world.books.values()) {
            for (OutgoingPayment sent : bank.allOutgoing()) {
                var id = sent.order().id();
                assertThat(sent.status().isFinal()).as("payment %s has ended", id).isTrue();
                boolean cleared = world.clearingBooks.payment(id).outcome().orElseThrow() instanceof Outcome.Accepted;
                IncomingPayment there = received.get(id);
                boolean credited = there != null && there.status() == IncomingPayment.Status.CREDITED;
                assertThat(sent.status().payeeWasPaid()).as("payer's bank and clearing, %s", id).isEqualTo(cleared);
                assertThat(credited).as("payee's bank and clearing, %s", id).isEqualTo(cleared);
                assertThat(there == null || there.status() != IncomingPayment.Status.ACCEPTED).as("no doubts left, %s", id).isTrue();
            }
        }
    }

    /** Whoever only reads the events knows the same as the books, with nothing missing and nothing twice. */
    private static void assertTheEventsTellWhatHappened(World world) {
        for (BankBooks bank : world.books.values()) {
            Map<Object, List<Kind>> told = new HashMap<>();
            bank.events().forEach(e -> told.computeIfAbsent(e.payment(), _ -> new ArrayList<>()).add(e.kind()));
            Map<Object, List<Kind>> happened = new HashMap<>();
            bank.allOutgoing().forEach(p -> happened.put(p.order().id(), switch (p.status()) {
                case COMPLETED -> List.of(Kind.SENT, Kind.ARRIVED);
                case COMPLETED_LATE -> List.of(Kind.SENT, Kind.RETURNED, Kind.ARRIVED);
                case REJECTED -> List.of(Kind.SENT, Kind.RETURNED);
                case SENT, UNCONFIRMED -> throw new AssertionError("not finished");
            }));
            bank.allIncoming().stream().filter(p -> p.status() == IncomingPayment.Status.CREDITED).forEach(p -> happened.merge(
                    p.order().id(), List.of(Kind.RECEIVED), (sent, received) -> Stream.concat(sent.stream(), received.stream()).toList()));
            // a payment between two customers of the same bank is told from both sides, in either order
            told.values().forEach(kinds -> kinds.sort(Comparator.comparing(k -> k == Kind.RECEIVED)));
            assertThat(told).isEqualTo(happened);
        }
    }

    /** A test that nothing disturbs proves nothing: each kind of trouble has to have happened. */
    private static void assertTheStormWasReal(World world, int payments) {
        Map<Status, Integer> endings = new EnumMap<>(Status.class);
        long charged = 0;
        long carried = 0;
        int cancelled = 0;
        for (BankBooks bank : world.books.values()) {
            bank.allOutgoing().forEach(p -> endings.merge(p.status(), 1, Integer::sum));
            charged += bank.entries(JournalEntry.Reason.PAID_LATE);
            carried += bank.entries(JournalEntry.Reason.PAID_LATE_BY_THE_BANK);
            cancelled += (int) bank.allIncoming().stream().filter(p -> p.status() == IncomingPayment.Status.CANCELLED).count();
        }
        System.out.printf("%s, crashes %d, late and charged %d, late and carried by the bank %d, accepted too late %d%n", endings,
                world.crashes, charged, carried, cancelled);
        assertThat(endings.get(Status.COMPLETED)).isGreaterThan(payments / 10);
        assertThat(endings.get(Status.REJECTED)).isGreaterThan(50);
        assertThat(charged).isPositive();
        assertThat(carried).isPositive();
        assertThat(cancelled).isPositive();
        assertThat(world.crashes).isGreaterThan(5);
    }
}
