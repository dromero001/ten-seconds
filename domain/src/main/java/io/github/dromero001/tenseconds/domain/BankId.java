package io.github.dromero001.tenseconds.domain;

/** The short code that identifies a bank between banks (its BIC, in the real messages). */
public record BankId(String code) {
    public BankId {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("a bank needs a code");
        }
    }

    @Override
    public String toString() {
        return code;
    }
}
