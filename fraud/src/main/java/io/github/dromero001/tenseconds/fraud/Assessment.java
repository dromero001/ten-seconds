package io.github.dromero001.tenseconds.fraud;

import java.util.List;

/** What the rules say of a payment, and why. */
public record Assessment(Verdict verdict, int points, List<Reason> reasons) {

    public Assessment {
        reasons = List.copyOf(reasons);
    }
}
