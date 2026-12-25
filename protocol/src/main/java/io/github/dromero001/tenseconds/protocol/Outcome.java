package io.github.dromero001.tenseconds.protocol;

import io.github.dromero001.tenseconds.domain.RejectReason;

public sealed interface Outcome {

    record Accepted() implements Outcome {
    }

    record Rejected(RejectReason reason) implements Outcome {
    }

    static Outcome accepted() {
        return new Accepted();
    }

    static Outcome rejected(RejectReason reason) {
        return new Rejected(reason);
    }
}
