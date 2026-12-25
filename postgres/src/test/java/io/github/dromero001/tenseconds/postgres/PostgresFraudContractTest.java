package io.github.dromero001.tenseconds.postgres;

import io.github.dromero001.tenseconds.bank.PaymentEvent;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.fraud.FraudDataContract;
import io.github.dromero001.tenseconds.fraud.FraudTransactions;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;

@DisplayName("The fraud check's history and decisions in PostgreSQL")
class PostgresFraudContractTest extends FraudDataContract {

    private final PostgresFraud store = new PostgresFraud(Database.ofFraud(TestDatabase.empty()));

    @Override
    protected FraudTransactions store() {
        return store;
    }

    @Override
    protected void learn(UUID payment, Movement kind, Iban account, Iban other, Money amount, Instant at) {
        store.learn(new PaymentEvent(PaymentEvent.Kind.valueOf(kind.name()), new PaymentId(payment), account, other, amount, at));
    }
}
