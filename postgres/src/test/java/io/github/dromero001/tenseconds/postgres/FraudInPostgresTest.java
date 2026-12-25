package io.github.dromero001.tenseconds.postgres;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.fraud.Candidate;
import io.github.dromero001.tenseconds.fraud.Decision;
import io.github.dromero001.tenseconds.fraud.FraudCheck;
import io.github.dromero001.tenseconds.fraud.NameCheck;
import io.github.dromero001.tenseconds.fraud.Rules;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What only the real database can promise; the rest of the contract is in {@code PostgresFraudContractTest}. */
@DisplayName("The fraud check in PostgreSQL")
class FraudInPostgresTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final Iban ANE = Iban.withCheckDigits("ES", "90010000000000000001");
    private static final Iban JON = Iban.withCheckDigits("ES", "90020000000000000001");

    private final Database database = Database.ofFraud(TestDatabase.empty());
    private final FraudCheck check = new FraudCheck(new PostgresFraud(database), Rules.CURRENT, Clock.fixed(NOW, ZoneOffset.UTC), UUID::randomUUID);

    @Test
    @DisplayName("nobody can change a decision afterwards")
    void decisionsDoNotChange() {
        Decision decision = check.check(new Candidate("k1", ANE, JON, Money.ofCents(100), Money.ofCents(220_000), NameCheck.MATCH, Optional.empty(), 0));
        assertThatThrownBy(() -> database.transaction(s -> {
            s.one("update decision set verdict = 'ALLOW' where id = ?", decision.id());
            return true;
        })).hasMessageContaining("never changed");
    }
}
