package io.github.dromero001.tenseconds.iso20022;

import io.github.dromero001.tenseconds.domain.RejectReason;

/** The codes of the EPC guidelines (EPC122-16, Inter-PSP Implementation Guidelines 2025 v1.0, section 2.2.2). */
final class ReasonCodes {

    /** The only one allowed towards the payee's bank, and not allowed towards the payer's (section 2.2.1). */
    static final String TIME_OUT_FOR_THE_PAYEE_BANK = "TM01";

    private ReasonCodes() {
    }

    static String of(RejectReason reason) {
        return switch (reason) {
            case TIME_OUT -> "AB05";
            case UNKNOWN_ACCOUNT -> "AC01";
            case NOT_ENOUGH_COVER -> "AM23";
            case UNKNOWN_BANK -> "CNOR";
            case NEVER_RECEIVED -> "AG09";
            case CLOCK_AHEAD -> "DT01"; // invalid date: the acceptance date and time is still to come
        };
    }

    static RejectReason parse(String code) {
        return switch (code) {
            case "AB05", TIME_OUT_FOR_THE_PAYEE_BANK -> RejectReason.TIME_OUT;
            case "AC01" -> RejectReason.UNKNOWN_ACCOUNT;
            case "AM23" -> RejectReason.NOT_ENOUGH_COVER;
            case "CNOR" -> RejectReason.UNKNOWN_BANK;
            case "AG09" -> RejectReason.NEVER_RECEIVED;
            case "DT01" -> RejectReason.CLOCK_AHEAD;
            default -> throw new InvalidMessageException("unknown reason code " + code);
        };
    }
}
