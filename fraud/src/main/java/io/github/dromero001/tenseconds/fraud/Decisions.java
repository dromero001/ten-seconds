package io.github.dromero001.tenseconds.fraud;

import java.util.Optional;
import java.util.UUID;

/** Port: decisions are kept for ever and never changed. */
public interface Decisions {

    void add(Decision decision);

    Optional<Decision> find(UUID id);
}
