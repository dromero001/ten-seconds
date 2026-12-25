package io.github.dromero001.tenseconds.fraud;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import java.time.Instant;
import java.util.Optional;

/** Port: what the customers of this bank have done, learnt from payment events. */
public interface History {

    /** When this customer first paid this payee, counting only payments that arrived. */
    Optional<Instant> firstPaid(Iban payer, Iban payee);

    int paymentsSince(Iban payer, Instant since);

    Money sentSince(Iban payer, Instant since);

    /** What this customer sent to this payee since then, counted like {@link #sentSince}: a large amount in parts is still large. */
    Money sentToSince(Iban payer, Iban payee, Instant since);

    Money receivedSince(Iban account, Instant since);
}
