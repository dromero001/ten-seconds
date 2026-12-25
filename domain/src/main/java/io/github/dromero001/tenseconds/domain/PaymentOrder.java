package io.github.dromero001.tenseconds.domain;

import java.time.Instant;
import java.util.Objects;

/** An authorised instant payment. The time stamp is put once, by the payer's bank, and every deadline counts from it. */
public record PaymentOrder(PaymentId id, Instant timeStamp, BankId payerBank, BankId payeeBank, Iban payer, String payerName,
                           Iban payee, String payeeName, Money amount) {
    public PaymentOrder {
        Objects.requireNonNull(id);
        Objects.requireNonNull(timeStamp);
        Objects.requireNonNull(payerBank);
        Objects.requireNonNull(payeeBank);
        Objects.requireNonNull(payer);
        Objects.requireNonNull(payerName);
        Objects.requireNonNull(payee);
        Objects.requireNonNull(payeeName);
        Objects.requireNonNull(amount);
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("a payment needs a positive amount");
        }
        if (!isValidName(payerName) || !isValidName(payeeName)) {
            throw new IllegalArgumentException("a name that does not fit in the messages between banks");
        }
    }

    /** SEPA messages take names of up to 70 characters (EPC122-16 2025 v1.0). */
    public static boolean isValidName(String name) {
        return !name.isBlank() && name.length() <= 70 && name.codePoints().noneMatch(Character::isISOControl)
                && name.codePoints().allMatch(Character::isDefined) && name.equals(name.strip());
    }
}
