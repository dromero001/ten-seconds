package io.github.dromero001.tenseconds.bank;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.VerificationResult;
import java.util.Optional;
import java.util.UUID;

/** Port: looks for fraud before the money is reserved. It answers soon, even if only to say that it could not find out. */
public interface FraudScreen {

    /**
     * @param order the idempotency key: a warning accepted is good for this one order only
     * @param balance what the account has before this payment
     * @param recentPayments the payer's payments in the last minutes as the bank counts them, which is sooner than the check learns of them
     */
    record Question(String order, Iban payer, Iban payee, Money amount, Money balance, VerificationResult nameCheck, Optional<UUID> acceptedWarning,
                    int recentPayments) {
    }

    Screening screen(Question question);
}
