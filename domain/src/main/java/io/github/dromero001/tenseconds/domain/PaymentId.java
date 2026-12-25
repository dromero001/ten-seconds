package io.github.dromero001.tenseconds.domain;

import java.util.Objects;
import java.util.UUID;

/** Identifies one payment in both banks and in the clearing system. */
public record PaymentId(UUID value) {
    public PaymentId {
        Objects.requireNonNull(value);
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
