package io.github.dromero001.tenseconds.fraud;

import java.time.Instant;
import java.util.UUID;

/**
 * An answer, with all it takes to explain it and to repeat it.
 *
 * @param warningAccepted the rules said {@link Verdict#WARN}, and the customer had already read those same reasons
 */
public record Decision(UUID id, Instant at, Candidate candidate, Facts facts, String rulesVersion, Assessment assessment,
                       boolean warningAccepted) {

    /** What to do with the payment. */
    public Verdict verdict() {
        return warningAccepted ? Verdict.ALLOW : assessment.verdict();
    }
}
