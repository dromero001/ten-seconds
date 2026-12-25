package io.github.dromero001.tenseconds.domain;

/** An account in a bank's own books. */
public sealed interface LedgerAccount {

    record Customer(Iban iban) implements LedgerAccount {
    }

    enum Internal implements LedgerAccount {
        /** Money reserved for payments that have no answer yet. */
        PAYMENTS_IN_FLIGHT,
        /** What the bank has at the clearing system, seen from its books: the opposite of its position there. */
        CLEARING,
        /** Late confirmations the customer could not cover; somebody has to recover them (ADR 3). */
        LATE_CONFIRMATIONS_TO_RECOVER,
        /** The other side of the balances the books started with. */
        OPENING
    }

    static LedgerAccount of(Iban iban) {
        return new Customer(iban);
    }
}
