package io.github.dromero001.tenseconds.protocol;

import io.github.dromero001.tenseconds.domain.BankId;

/** A message, who sends it and who must read it. */
public record Envelope(BankId from, BankId to, Message message) {

    /** The clearing system's own address: a BIC of a country that does not exist, like those of our banks. */
    public static final BankId CLEARING = new BankId("TSCLZZCC");
}
