package io.github.dromero001.tenseconds.domain;

/** The answer to "do this name and this IBAN belong together?". EPC103-24 v1.1.1, section 4.2.5. */
public sealed interface VerificationResult {

    /** {@code MTCH}. */
    record Match() implements VerificationResult {
    }

    /** {@code CMTC}: a small difference. Carries the registered name of that holder and of no other (EPC288-23 v1.0, II.2). */
    record CloseMatch(String registeredName) implements VerificationResult {
    }

    /** {@code NMTC}. */
    record NoMatch() implements VerificationResult {
    }

    /** {@code NOAP}: it could not be checked. Never to be shown as a match. */
    record NotPossible() implements VerificationResult {
    }
}
