package io.github.dromero001.tenseconds.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What every store of the fraud check's history and decisions must do, so that the one the tests use and the real one agree. Each
 * store says how it learns a movement.
 */
public abstract class FraudDataContract {

    /** What the bank's events say happened to a payment, as the fraud check learns it. */
    public enum Movement { SENT, ARRIVED, RETURNED, RECEIVED }

    protected static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    protected static final Iban ANE = Iban.withCheckDigits("ES", "90010000000000000001");
    protected static final Iban JON = Iban.withCheckDigits("ES", "90020000000000000001");

    protected abstract FraudTransactions store();

    /** Learns one movement of one payment; the same one twice is one. */
    protected abstract void learn(UUID payment, Movement kind, Iban account, Iban other, Money amount, Instant at);

    private void event(Movement kind, int payment, long cents, Duration ago) {
        learn(new UUID(0, payment), kind, ANE, JON, Money.ofCents(cents), NOW.minus(ago));
    }

    private int payments(Iban payer, Instant since) {
        return store().run(d -> d.paymentsSince(payer, since));
    }

    private Money sent(Iban payer, Instant since) {
        return store().run(d -> d.sentSince(payer, since));
    }

    private Money received(Iban account, Instant since) {
        return store().run(d -> d.receivedSince(account, since));
    }

    private Optional<Instant> firstPaid(Iban payer, Iban payee) {
        return store().run(d -> d.firstPaid(payer, payee));
    }

    private Decision check(long cents, NameCheck name, UUID accepted) {
        return new FraudCheck(store(), Rules.CURRENT, Clock.fixed(NOW, ZoneOffset.UTC), UUID::randomUUID)
                .check(new Candidate("k1", ANE, JON, Money.ofCents(cents), Money.ofCents(220_000), name, Optional.ofNullable(accepted), 0));
    }

    @Test
    @DisplayName("learns each event once, however many times it arrives")
    void learnsOnce() {
        for (int i = 0; i < 3; i++) {
            event(Movement.SENT, 1, 100, Duration.ofMinutes(5));
            event(Movement.RECEIVED, 2, 700, Duration.ofMinutes(5));
        }
        assertThat(payments(ANE, NOW.minus(Rules.RECENT))).isEqualTo(1);
        assertThat(sent(ANE, NOW.minus(Rules.A_DAY))).isEqualTo(Money.ofCents(100));
        assertThat(received(ANE, NOW.minus(Rules.A_DAY))).isEqualTo(Money.ofCents(700));
        assertThat(received(ANE, NOW)).isEqualTo(Money.ZERO);
        assertThat(received(JON, NOW.minus(Rules.A_DAY))).isEqualTo(Money.ZERO);
    }

    @Test
    @DisplayName("a payee is known from the first payment that arrived, not from one that came back")
    void knownPayee() {
        event(Movement.SENT, 1, 100, Duration.ofDays(9));
        event(Movement.RETURNED, 1, 100, Duration.ofDays(9));
        assertThat(firstPaid(ANE, JON)).isEmpty();
        event(Movement.ARRIVED, 2, 100, Duration.ofDays(2));
        event(Movement.ARRIVED, 3, 100, Duration.ofDays(5));
        assertThat(firstPaid(ANE, JON)).contains(NOW.minus(Duration.ofDays(5)));
    }

    @Test
    @DisplayName("money that came back was not sent, unless in the end it had arrived")
    void returned() {
        event(Movement.SENT, 1, 100, Duration.ofHours(1));
        event(Movement.RETURNED, 1, 100, Duration.ofHours(1));
        assertThat(sent(ANE, NOW.minus(Rules.A_DAY))).isEqualTo(Money.ZERO);
        event(Movement.ARRIVED, 1, 100, Duration.ofHours(1));
        assertThat(sent(ANE, NOW.minus(Rules.A_DAY))).isEqualTo(Money.ofCents(100));
    }

    @Test
    @DisplayName("what went to one payee is counted apart, with the same rules as what went anywhere")
    void sentToOnePayee() {
        Iban miren = Iban.withCheckDigits("ES", "90020000000000000002");
        event(Movement.SENT, 1, 100, Duration.ofHours(1));
        learn(new UUID(0, 2), Movement.SENT, ANE, miren, Money.ofCents(500), NOW.minus(Duration.ofHours(1)));
        event(Movement.SENT, 3, 70, Duration.ofHours(2));
        event(Movement.RETURNED, 3, 70, Duration.ofHours(2));
        event(Movement.SENT, 4, 9, Duration.ofDays(2));
        Money toJon = store().run(d -> d.sentToSince(ANE, JON, NOW.minus(Rules.A_DAY)));
        assertThat(toJon).isEqualTo(Money.ofCents(100));
        assertThat(sent(ANE, NOW.minus(Rules.A_DAY))).isEqualTo(Money.ofCents(600));
    }

    @Test
    @DisplayName("a decision is read back exactly as it was taken, and gives the same answer again")
    void decisionsLast() {
        event(Movement.ARRIVED, 1, 100, Duration.ofMinutes(30));
        Decision warning = check(200_000, NameCheck.MATCH, null);
        assertThat(warning.verdict()).isEqualTo(Verdict.WARN);
        Optional<Decision> kept = store().run(d -> d.find(warning.id()));
        assertThat(kept).contains(warning);
        Decision accepted = check(200_000, NameCheck.MATCH, warning.id());
        assertThat(accepted.verdict()).isEqualTo(Verdict.ALLOW);
        Optional<Decision> keptToo = store().run(d -> d.find(accepted.id()));
        Decision stored = keptToo.orElseThrow();
        assertThat(stored).isEqualTo(accepted);
        assertThat(Rules.CURRENT.assess(stored.facts())).isEqualTo(accepted.assessment());
        assertThat(check(100, NameCheck.NOT_CHECKED, UUID.randomUUID()).verdict()).as("an unknown warning is not an error").isEqualTo(Verdict.ALLOW);
    }
}
