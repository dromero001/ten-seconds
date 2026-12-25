package io.github.dromero001.tenseconds.clearing;

import java.util.function.Function;

/** Port: runs the work in one transaction. If it throws, nothing it did remains. */
public interface ClearingTransactions {

    <T> T run(Function<ClearingData, T> work);
}
