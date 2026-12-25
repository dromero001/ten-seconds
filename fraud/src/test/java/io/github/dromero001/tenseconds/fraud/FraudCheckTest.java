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

@DisplayName("The fraud check")
class FraudCheckTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final Iban ANE = Iban.withCheckDigits("ES", "90010000000000000001");
    private static final Iban JON = Iban.withCheckDigits("ES", "90020000000000000001");
    private static final Iban MIREN = Iban.withCheckDigits("ES", "90020000000000000002");
    private final InMemory store = new InMemory();

    private Decision check(Instant when, Iban payee, long cents, NameCheck name, UUID accepted) {
        return check("k1", when, payee, cents, name, accepted);
    }

    private Decision check(String order, Instant when, Iban payee, long cents, NameCheck name, UUID accepted) {
        return check(order, when, payee, cents, name, accepted, 0);
    }

    private Decision check(String order, Instant when, Iban payee, long cents, NameCheck name, UUID accepted, int recentPayments) {
        return new FraudCheck(store, Rules.CURRENT, Clock.fixed(when, ZoneOffset.UTC), UUID::randomUUID)
                .check(new Candidate(order, ANE, payee, Money.ofCents(cents), Money.ofCents(220_000), name, Optional.ofNullable(accepted), recentPayments));
    }

    @Test
    @DisplayName("ADR 6: the bank's own count of recent payments is used when it is higher: our history may be a moment behind")
    void theBankKnowsFirst() {
        store.sent(ANE, MIREN, Money.ofCents(300), NOW.minus(Duration.ofMinutes(9)));
        assertThat(check("k1", NOW, JON, 1_000, NameCheck.MATCH, null, 4).facts().recentPayments()).isEqualTo(4);
        assertThat(check("k2", NOW, JON, 1_000, NameCheck.MATCH, null, 0).facts().recentPayments()).isEqualTo(1);
    }

    @Test
    @DisplayName("a warning read is good for that one order: the same payment again, under another key, is warned again")
    void onlyForThatOrder() {
        UUID read = check("k1", NOW, JON, 200_000, NameCheck.MATCH, null).id();
        assertThat(check("k1", NOW, JON, 200_000, NameCheck.MATCH, read).verdict()).isEqualTo(Verdict.ALLOW);
        assertThat(check("k2", NOW, JON, 200_000, NameCheck.MATCH, read).verdict()).isEqualTo(Verdict.WARN);
    }

    @Test
    @DisplayName("reads the history of the customer who pays, each part in its own window")
    void readsTheHistory() {
        store.sent(ANE, JON, Money.ofCents(100), NOW.minus(Duration.ofDays(3)));
        store.sent(ANE, MIREN, Money.ofCents(200), NOW.minus(Duration.ofHours(2)));
        store.sent(ANE, MIREN, Money.ofCents(300), NOW.minus(Duration.ofMinutes(9)));
        store.sent(JON, ANE, Money.ofCents(9_999), NOW.minus(Duration.ofMinutes(1)));
        store.received(ANE, JON, Money.ofCents(9_999), NOW.minus(Duration.ofMinutes(1)));
        store.received(ANE, JON, Money.ofCents(5_000), NOW.minus(Duration.ofDays(2)));
        store.sent(ANE, JON, Money.ofCents(400), NOW.minus(Duration.ofHours(5)));
        assertThat(check(NOW, JON, 1_000, NameCheck.MATCH, null).facts()).isEqualTo(new Facts(Money.ofCents(1_000),
                Money.ofCents(220_000), NameCheck.MATCH, Optional.of(Duration.ofDays(3)), 1, Money.ofCents(9_999), Money.ofCents(900),
                Money.ofCents(400)));
    }

    @Test
    @DisplayName("what is stored is enough to reach the same conclusion again")
    void canBeRepeated() {
        Decision decision = check(NOW, JON, 200_000, NameCheck.NO_MATCH, null);
        Decision stored = store.find(decision.id()).orElseThrow();
        assertThat(stored.rulesVersion()).isEqualTo(Rules.CURRENT.version());
        assertThat(Rules.CURRENT.assess(stored.facts())).isEqualTo(stored.assessment());
        assertThat(stored.verdict()).isEqualTo(Verdict.STOP);
    }

    @Test
    @DisplayName("a customer who has read the warning can go ahead with that same payment")
    void warningRead() {
        Decision warning = check(NOW, JON, 200_000, NameCheck.MATCH, null);
        assertThat(warning.verdict()).isEqualTo(Verdict.WARN);
        Decision second = check(NOW.plusSeconds(60), JON, 200_000, NameCheck.MATCH, warning.id());
        assertThat(second.verdict()).isEqualTo(Verdict.ALLOW);
        assertThat(second.warningAccepted()).isTrue();
        assertThat(second.assessment().verdict()).isEqualTo(Verdict.WARN);
    }

    @Test
    @DisplayName("a warning read for another payment, long ago or with fewer reasons does not count")
    void notThatWarning() {
        UUID read = check(NOW, JON, 200_000, NameCheck.MATCH, null).id();
        assertThat(check(NOW, MIREN, 200_000, NameCheck.MATCH, read).verdict()).isEqualTo(Verdict.WARN);
        assertThat(check(NOW, JON, 200_001, NameCheck.MATCH, read).verdict()).isEqualTo(Verdict.WARN);
        assertThat(check(NOW.plus(FraudCheck.A_WARNING_LASTS), JON, 200_000, NameCheck.MATCH, read).verdict()).isEqualTo(Verdict.WARN);
        assertThat(check(NOW, JON, 200_000, NameCheck.MATCH, UUID.randomUUID()).verdict()).isEqualTo(Verdict.WARN);
        UUID other = check(NOW, JON, 150_000, NameCheck.NO_MATCH, null).id();
        store.received(ANE, MIREN, Money.ofCents(100_000), NOW);
        assertThat(check(NOW, JON, 150_000, NameCheck.MATCH, other).verdict()).as("new reason").isEqualTo(Verdict.WARN);
    }

    @Test
    @DisplayName("a stop cannot be accepted")
    void stopIsStop() {
        UUID read = check(NOW, JON, 200_000, NameCheck.NO_MATCH, null).id();
        assertThat(check(NOW, JON, 200_000, NameCheck.NO_MATCH, read).verdict()).isEqualTo(Verdict.STOP);
    }
}
