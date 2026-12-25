package io.github.dromero001.tenseconds.failure;

import io.github.dromero001.tenseconds.clearing.ClearedPayment;
import io.github.dromero001.tenseconds.clearing.ClearingTransactions;
import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.protocol.Envelope;
import java.util.List;
import java.util.function.Consumer;

/** The clearing system's books as the tests need them. */
interface ClearingBooks extends ClearingTransactions {

    void admit(BankId bank, Money cover);

    default Money cover(BankId bank) {
        return run(data -> data.cover(bank)).orElseThrow();
    }

    default ClearedPayment payment(PaymentId id) {
        return run(data -> data.payment(id)).orElseThrow();
    }

    void post(Consumer<List<Envelope>> postman);

    /** Messages that made no sense, for a person to look at. */
    List<Incident> incidents();
}
