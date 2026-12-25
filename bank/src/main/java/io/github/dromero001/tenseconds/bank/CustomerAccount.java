package io.github.dromero001.tenseconds.bank;

import io.github.dromero001.tenseconds.domain.Holder;
import io.github.dromero001.tenseconds.domain.Iban;
import java.util.List;

public record CustomerAccount(Iban iban, List<Holder> holders) {
    public CustomerAccount {
        holders = List.copyOf(holders);
        if (holders.isEmpty()) {
            throw new IllegalArgumentException("an account needs a holder");
        }
    }
}
