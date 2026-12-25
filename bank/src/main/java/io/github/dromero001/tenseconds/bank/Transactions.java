package io.github.dromero001.tenseconds.bank;

import java.util.function.Function;

/** Port: runs the work in one transaction. If it throws, nothing it did remains. */
public interface Transactions {

    <T> T run(Function<BankData, T> work);
}
