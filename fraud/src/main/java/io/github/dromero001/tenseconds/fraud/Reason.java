package io.github.dromero001.tenseconds.fraud;

/** Why a payment looks suspicious. Each one has a text for the customer in every language. */
public enum Reason {
    /** A high amount to somebody this customer had never paid until a day ago. */
    HIGH_AMOUNT_TO_NEW_PAYEE,
    NAME_DOES_NOT_MATCH,
    /** Many payments in a few minutes. */
    MANY_PAYMENTS,
    /** Almost everything in the account leaves at once. */
    MOST_OF_THE_BALANCE,
    /** Money that came in today and leaves today: the account may be lent to move somebody else's money. */
    MONEY_PASSING_THROUGH
}
