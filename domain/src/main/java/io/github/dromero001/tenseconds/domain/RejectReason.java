package io.github.dromero001.tenseconds.domain;

/** Why a payment did not happen. The ISO 20022 codes belong to the adapter that writes the messages. */
public enum RejectReason {
    /** The deadline to confirm passed. */
    TIME_OUT,
    /** No account with that IBAN at the payee's bank. */
    UNKNOWN_ACCOUNT,
    /** The payer's bank has not enough money set aside at the clearing system. */
    NOT_ENOUGH_COVER,
    /** The clearing system does not know a bank that takes part in the payment. */
    UNKNOWN_BANK,
    /** The clearing system never received the payment. */
    NEVER_RECEIVED,
    /** The order's time stamp is in the future: the clock that put it is ahead, and the deadlines could not be trusted. */
    CLOCK_AHEAD
}
