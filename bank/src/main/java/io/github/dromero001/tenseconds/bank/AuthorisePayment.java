package io.github.dromero001.tenseconds.bank;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.VerificationResult;
import java.util.Optional;
import java.util.UUID;

/**
 * The customer has seen the result of the name check and confirms this amount to this payee.
 *
 * @param acceptedWarning the fraud warning the customer has read and wants to go ahead with
 * @param orderedBy who signed in and ordered it, for the day somebody asks
 * @param code the one-time code it was confirmed with
 */
public record AuthorisePayment(String idempotencyKey, Iban payer, Iban payee, String payeeName, Money amount,
                               VerificationResult nameCheck, Optional<UUID> acceptedWarning, Optional<String> orderedBy,
                               Optional<UUID> code) {

    /** An order of which nobody signed in and no code is known: the tests, and the banks talking to each other. */
    public AuthorisePayment(String idempotencyKey, Iban payer, Iban payee, String payeeName, Money amount, VerificationResult nameCheck,
                            Optional<UUID> acceptedWarning) {
        this(idempotencyKey, payer, payee, payeeName, amount, nameCheck, acceptedWarning, Optional.empty(), Optional.empty());
    }
}
