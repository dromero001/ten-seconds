package io.github.dromero001.tenseconds.bank;

import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Iban;
import java.util.Optional;

/** Port: which bank holds an IBAN. Empty if none that takes instant payments does. */
public interface BankDirectory {

    Optional<BankId> bankOf(Iban iban);
}
