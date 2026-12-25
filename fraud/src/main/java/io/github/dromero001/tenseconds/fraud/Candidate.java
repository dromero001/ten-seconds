package io.github.dromero001.tenseconds.fraud;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import java.util.Optional;
import java.util.UUID;

/**
 * A payment about to be made.
 *
 * @param order the key of the order, the same each time this one payment is sent again and different for any other
 * @param acceptedWarning the decision the customer has read and wants to go ahead with
 * @param recentPayments what the bank itself counts as this customer's payments in the last minutes: it knows before we do
 */
public record Candidate(String order, Iban payer, Iban payee, Money amount, Money balance, NameCheck name, Optional<UUID> acceptedWarning,
                        int recentPayments) {
}
