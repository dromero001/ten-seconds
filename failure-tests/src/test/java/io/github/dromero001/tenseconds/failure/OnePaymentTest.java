package io.github.dromero001.tenseconds.failure;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.dromero001.tenseconds.bank.Authorisation;
import io.github.dromero001.tenseconds.bank.Authorisation.Why;
import io.github.dromero001.tenseconds.bank.IncomingPayment;
import io.github.dromero001.tenseconds.bank.OutgoingPayment.Status;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.LedgerAccount.Internal;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.domain.RejectReason;
import io.github.dromero001.tenseconds.protocol.Envelope;
import io.github.dromero001.tenseconds.protocol.Message;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("One payment, second by second (EPC004-16 2025 v1.1, sections 1.4 and 4.2.3)")
class OnePaymentTest {

    private final World world = World.inMemory();
    private Iban ane;
    private Iban jon;

    @BeforeEach
    void twoCustomers() {
        ane = world.open(World.A, 1, "Ane Etxebarria", 10_000);
        jon = world.open(World.B, 1, "Jon Agirre", 0);
    }

    /** The answers of the clearing system to the payer's bank take this long; everything else is fast. */
    private void resultsTake(Duration delay) {
        world.network = e -> List.of(e.message() instanceof Message.PaymentResult ? delay : Duration.ofMillis(20));
    }

    private void lose(Class<? extends Message> what) {
        world.network = e -> what.isInstance(e.message()) ? List.of() : List.of(Duration.ofMillis(20));
    }

    @Test
    @DisplayName("when everything works the payee has the money in under a second")
    void everythingWorks() {
        PaymentId payment = world.paid("k", ane, jon, 2_500);
        assertThat(world.balance(ane)).as("reserved at once").isEqualTo(7_500);
        world.pass(Duration.ofSeconds(1));
        assertThat(world.status(payment)).isEqualTo(Status.COMPLETED);
        assertThat(world.balance(jon)).isEqualTo(2_500);
    }

    @Test
    @DisplayName("pressing twice pays once")
    void sameKey() {
        assertThat(world.paid("k", ane, jon, 2_500)).isEqualTo(world.paid("k", ane, jon, 2_500));
        world.pass(Duration.ofSeconds(1));
        assertThat(world.pay("k", ane, jon, 2_500)).as("also when it has finished").isInstanceOf(Authorisation.Sent.class);
        assertThat(world.balance(ane)).isEqualTo(7_500);
    }

    @Test
    @DisplayName("the same key for another payment is refused, not paid and not confused with the first")
    void keyOfAnotherPayment() {
        world.pay("k", ane, jon, 2_500);
        assertThat(world.pay("k", ane, jon, 2_600)).isEqualTo(new Authorisation.Refused(Why.KEY_ALREADY_USED));
    }

    @Test
    @DisplayName("what is reserved cannot be spent again")
    void reservedMoney() {
        world.pay("k1", ane, jon, 6_000);
        assertThat(world.pay("k2", ane, jon, 6_000)).isEqualTo(new Authorisation.Refused(Why.NOT_ENOUGH_MONEY));
    }

    @Test
    @DisplayName("1.4 step 7a: an account that does not exist rejects the payment and the money comes back")
    void unknownAccount() {
        PaymentId payment = world.paid("k", ane, world.nobodys(World.B), 2_500);
        world.pass(Duration.ofSeconds(1));
        assertThat(world.status(payment)).isEqualTo(Status.REJECTED);
        assertThat(world.balance(ane)).isEqualTo(10_000);
    }

    @Test
    @DisplayName("4.2.3 C: seven seconds without the payee's bank and the payment is rejected; nobody is paid")
    void payeeBankIsDown() {
        world.stop(World.B, Duration.ofSeconds(8));
        PaymentId payment = world.paid("k", ane, jon, 2_500);
        world.pass(Duration.ofSeconds(7));
        assertThat(world.status(payment)).isEqualTo(Status.SENT);
        world.pass(Duration.ofMillis(300));
        assertThat(world.status(payment)).isEqualTo(Status.REJECTED);
        world.pass(Duration.ofSeconds(60));
        assertThat(world.balance(ane)).isEqualTo(10_000);
        assertThat(world.balance(jon)).isZero();
    }

    @Test
    @DisplayName("4.2.3 C: if the payee's bank says yes too late, its customer does not get the money")
    void answerTooLate() {
        world.network = e -> List.of(e.message() instanceof Message.PayeeBankAnswer ? Duration.ofSeconds(8) : Duration.ofMillis(20));
        PaymentId payment = world.paid("k", ane, jon, 2_500);
        world.pass(Duration.ofSeconds(60));
        assertThat(world.status(payment)).isEqualTo(Status.REJECTED);
        assertThat(world.balance(jon)).isZero();
        assertThat(world.balance(ane)).isEqualTo(10_000);
    }

    @Test
    @DisplayName("4.2.3 C: the clearing system was stopped at second seven: an answer read at second eight is still too late")
    void clearingStopsAtTheDeadline() {
        world.network = e -> List.of(e.message() instanceof Message.PayeeBankAnswer ? Duration.ofMillis(7_750) : Duration.ofMillis(20));
        PaymentId payment = world.paid("k", ane, jon, 2_500);
        world.pass(Duration.ofSeconds(1));
        // it comes back just when the answer arrives, before it has had time to look at its deadlines
        world.stop(Envelope.CLEARING, Duration.ofMillis(7_100));
        world.pass(Duration.ofSeconds(60));
        assertThat(world.status(payment)).isEqualTo(Status.REJECTED);
        assertThat(world.balance(jon)).isZero();
    }

    @Test
    @DisplayName("1.4 step 5: until it knows that its answer arrived in time, the payee's bank does not give the money")
    void creditOnlyWhenCertain() {
        lose(Message.SettlementNotice.class);
        world.pay("k", ane, jon, 2_500);
        world.pass(Duration.ofSeconds(30));
        assertThat(world.balance(jon)).isZero();
        world.network = World.Network.PERFECT;
        world.pass(Duration.ofSeconds(60));
        assertThat(world.balance(jon)).as("it asked, and now it knows").isEqualTo(2_500);
    }

    @Test
    @DisplayName("4.2.3 D: ten seconds without an answer: the money comes back, but the payment is not called rejected")
    void tenSeconds() {
        resultsTake(Duration.ofSeconds(30));
        PaymentId payment = world.paid("k", ane, jon, 2_500);
        world.pass(Duration.ofMillis(9_900));
        assertThat(world.balance(ane)).isEqualTo(7_500);
        world.pass(World.TICK);
        assertThat(world.balance(ane)).isEqualTo(10_000);
        assertThat(world.status(payment)).isEqualTo(Status.UNCONFIRMED);
    }

    @Test
    @DisplayName("ADR 3: it had been paid after all, and the customer still has the money: it is charged")
    void lateWithMoney() {
        resultsTake(Duration.ofSeconds(30));
        PaymentId payment = world.paid("k", ane, jon, 2_500);
        world.pass(Duration.ofSeconds(60));
        assertThat(world.status(payment)).isEqualTo(Status.COMPLETED_LATE);
        assertThat(world.balance(ane)).isEqualTo(7_500);
        assertThat(world.balance(World.A, Internal.LATE_CONFIRMATIONS_TO_RECOVER)).isZero();
    }

    @Test
    @DisplayName("ADR 3: it had been paid after all, and the money is gone: the bank carries it, the customer has no overdraft")
    void lateWithoutMoney() {
        resultsTake(Duration.ofSeconds(30));
        PaymentId payment = world.paid("k", ane, jon, 8_000);
        world.pass(Duration.ofSeconds(11));
        world.network = World.Network.PERFECT;
        world.pay("k2", ane, jon, 9_000);
        world.pass(Duration.ofSeconds(60));
        assertThat(world.status(payment)).isEqualTo(Status.COMPLETED_LATE);
        assertThat(world.balance(ane)).isEqualTo(1_000);
        assertThat(world.balance(jon)).isEqualTo(17_000);
        assertThat(world.balance(World.A, Internal.LATE_CONFIRMATIONS_TO_RECOVER)).isEqualTo(-8_000);
    }

    @Test
    @DisplayName("an order that never reached the clearing system is closed when the bank asks, and cannot go ahead later")
    void orderLostAndFound() {
        world.network = e -> List.of(e.message() instanceof Message.Order ? Duration.ofSeconds(40) : Duration.ofMillis(20));
        PaymentId payment = world.paid("k", ane, jon, 2_500);
        world.pass(Duration.ofSeconds(120));
        assertThat(world.status(payment)).isEqualTo(Status.REJECTED);
        assertThat(world.balance(ane)).isEqualTo(10_000);
        assertThat(world.balance(jon)).isZero();
    }

    @Test
    @DisplayName("an order stamped in the future is rejected by the clearing system and by the payee's bank: its deadlines could not be trusted")
    void clockAhead() {
        Money coverOfA = world.clearingBooks.cover(World.A);
        world.clearingReceives(World.A, new Message.Order(world.order(ane, jon, 2_500, world.now().plusSeconds(5))));
        world.pass(Duration.ofSeconds(1));
        assertThat(world.clearingBooks.cover(World.A)).as("no cover spent").isEqualTo(coverOfA);
        assertThat(world.books.get(World.A).incidents()).as("the payer's bank is told of a payment it never sent").hasSize(1);

        world.bankReceives(World.B, new Message.Order(world.order(ane, jon, 2_500, world.now().plusSeconds(5))));
        world.pass(Duration.ofSeconds(60));
        assertThat(world.books.get(World.B).allIncoming()).extracting(p -> p.reason().orElseThrow()).containsExactly(RejectReason.CLOCK_AHEAD);
        assertThat(world.balance(jon)).isZero();

        // a clock a little ahead is only a clock a little ahead
        world.bankReceives(World.B, new Message.Order(world.order(ane, jon, 2_500, world.now().plusSeconds(1))));
        assertThat(world.books.get(World.B).allIncoming()).extracting(p -> p.status()).contains(IncomingPayment.Status.ACCEPTED);
    }

    @Test
    @DisplayName("the payer's bank stops at second three: when it comes back, the customer is not left waiting")
    void payerBankRestarts() {
        lose(Message.PaymentResult.class);
        PaymentId payment = world.paid("k", ane, jon, 2_500);
        world.pass(Duration.ofSeconds(3));
        world.stop(World.A, Duration.ofSeconds(20));
        world.pass(Duration.ofMillis(19_900));
        assertThat(world.status(payment)).isEqualTo(Status.SENT);
        world.pass(World.TICK);
        assertThat(world.status(payment)).isEqualTo(Status.UNCONFIRMED);
    }
}
