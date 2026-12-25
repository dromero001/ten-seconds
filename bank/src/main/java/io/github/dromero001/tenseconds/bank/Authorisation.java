package io.github.dromero001.tenseconds.bank;

/** What happened to an order. */
public sealed interface Authorisation {

    /** The money is reserved and the payment on its way, now or since an earlier request with the same key. */
    record Sent(OutgoingPayment payment) implements Authorisation {
    }

    /** Nothing was recorded; the customer can correct it and try again with the same key. */
    record Refused(Why why) implements Authorisation {
    }

    /** The fraud check has something to say first. Nothing was recorded either. */
    record Held(Screening.Suspicious screening) implements Authorisation {
    }

    enum Why {
        NOT_A_POSITIVE_AMOUNT, NOT_A_VALID_NAME, NOT_OUR_CUSTOMER, SAME_ACCOUNT, BANK_NOT_REACHABLE, NOT_ENOUGH_MONEY,
        /** The key was already used for a different payment. */
        KEY_ALREADY_USED,
        /** The fraud check does not answer and the amount is too high to go without it. */
        CANNOT_BE_CHECKED
    }
}
