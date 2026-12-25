package io.github.dromero001.tenseconds.domain;

/** One line of a journal entry. A positive amount raises the balance of the account. */
public record Posting(LedgerAccount account, Money amount) {
}
