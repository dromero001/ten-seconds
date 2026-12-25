package io.github.dromero001.tenseconds.fraud;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;

@DisplayName("The history and decisions the tests use mean the same as the real ones")
class InMemoryContractTest extends FraudDataContract {

    private final InMemory store = new InMemory();

    @Override
    protected FraudTransactions store() {
        return store;
    }

    @Override
    protected void learn(UUID payment, Movement kind, Iban account, Iban other, Money amount, Instant at) {
        store.learn(new InMemory.Movement(payment, InMemory.Kind.valueOf(kind.name()), account, other, amount, at));
    }
}
