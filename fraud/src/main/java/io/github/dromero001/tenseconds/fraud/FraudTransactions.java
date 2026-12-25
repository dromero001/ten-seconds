package io.github.dromero001.tenseconds.fraud;

import java.util.function.Function;

/** Port: runs the work in one transaction. If it throws, nothing it did remains. */
public interface FraudTransactions {

    <T> T run(Function<FraudData, T> work);
}
