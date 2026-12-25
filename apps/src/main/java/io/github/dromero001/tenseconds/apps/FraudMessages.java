package io.github.dromero001.tenseconds.apps;

import io.github.dromero001.tenseconds.bank.PaymentEvent;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.fraud.NameCheck;
import io.github.dromero001.tenseconds.fraud.Reason;
import io.github.dromero001.tenseconds.fraud.Verdict;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What a bank and its fraud check tell each other, in JSON. */
public final class FraudMessages {

    private FraudMessages() {
    }

    /**
     * @param order the key of the order: a warning accepted is good for this one only
     * @param recentPayments the payer's payments in the last minutes as the bank counts them
     */
    public record Question(String order, String payer, String payee, long amountInCents, long balanceInCents, NameCheck nameCheck,
                           UUID acceptedWarning, int recentPayments) {
    }

    public record Answer(UUID decision, Verdict verdict, List<Reason> reasons) {
    }

    /** Through Kafka, with the account as key: what happens to one account is read in order. */
    public record Event(PaymentEvent.Kind kind, UUID payment, String account, String other, long cents, Instant at) {

        public static Event of(PaymentEvent e) {
            return new Event(e.kind(), e.payment().value(), e.account().value(), e.other().value(), e.amount().cents(), e.at());
        }

        public PaymentEvent toDomain() {
            return new PaymentEvent(kind, new PaymentId(payment), new Iban(account), new Iban(other), Money.ofCents(cents), at);
        }
    }
}
